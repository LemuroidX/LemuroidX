package com.swordfish.lemuroid.app.mobile.feature.walker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.lemuroid.plugins.GameLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** A sensor reading is a cumulative count since boot. Never count time before registration. */
internal class StepCounter(initial: Int, baseline: Int? = null) {
    var steps = initial
        private set
    private var last: Int? = baseline

    fun update(reading: Int) {
        if (reading < 0) return
        val delta = reading - (last ?: reading)
        last = reading
        if (delta > 0) steps = (steps.toLong() + delta).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

internal class WalkService : Service(), SensorEventListener {
    private val manager by lazy { getSystemService(SensorManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private lateinit var walk: Walk
    private lateinit var counter: StepCounter
    private var lastUpdate = 0
    private val boot by lazy { Settings.Global.getInt(contentResolver, "boot_count", -1) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val saved =
            runCatching {
                Json.decodeFromString(Walk.serializer(), File(noBackupFilesDir, "walker/$WALK_FILE").readText())
            }.getOrNull()
        if (saved == null || (intent != null && intent.getStringExtra("id") != saved.id)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (running.value == saved.id) return START_STICKY
        walk = saved
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val sameBoot = boot >= 0 && prefs.getInt("boot", -1) == boot && prefs.getString("id", null) == walk.id
        val previous = if (sameBoot) prefs.getInt("reading", -1).takeIf { it >= 0 } else null
        counter = StepCounter(progress(this, walk), previous)
        lastUpdate = counter.steps
        manager.unregisterListener(this)
        try {
            check(permitted(this)) { "Allow physical activity to count steps." }
            val sensor =
                checkNotNull(manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)) {
                    "No step counter found on this device."
                }
            if (Build.VERSION.SDK_INT >= 26) {
                notifications.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Walks", NotificationManager.IMPORTANCE_LOW),
                )
            }
            ServiceCompat.startForeground(
                this,
                NOTICE,
                notification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0,
            )
            check(manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                "Android could not start the step counter."
            }
            steps.value = counter.steps
            running.value = saved.id
            error.value = null
        } catch (e: RuntimeException) {
            error.value = e.message ?: "Step counting stopped. Try resuming the walk."
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        val previous = counter.steps
        val reading = event.values.first().toInt()
        if (reading < 0) return
        counter.update(reading)
        // Keep count and hardware baseline together, including the first event.
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("id", walk.id).putInt("steps", counter.steps)
            .putInt("boot", boot).putInt("reading", reading).apply()
        if (counter.steps == previous) return
        steps.value = counter.steps
        if (counter.steps - lastUpdate >= 20 || (previous < walk.target && counter.steps >= walk.target)) {
            lastUpdate = counter.steps
            if (notificationsEnabled()) runCatching { notifications.notify(NOTICE, notification()) }
        }
    }

    private fun notificationsEnabled() =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

    private fun notification() =
        NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Walking with ${walk.name}")
            .setContentText("${counter.steps} steps · Review levels when you return")
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    packageManager.getLaunchIntentForPackage(GameLink.HOST) ?: Intent(),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            ).build()

    override fun onAccuracyChanged(
        sensor: Sensor?,
        accuracy: Int,
    ) = Unit

    override fun onDestroy() {
        manager.unregisterListener(this)
        running.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "walker"
        private const val NOTICE = 1501
        private const val PREFS = "walker-steps"
        val running = MutableStateFlow<String?>(null)
        val steps = MutableStateFlow(0)
        val error = MutableStateFlow<String?>(null)

        fun permitted(context: Context) =
            Build.VERSION.SDK_INT < 29 ||
                context.checkSelfPermission(
                    Manifest.permission.ACTIVITY_RECOGNITION,
                ) == PackageManager.PERMISSION_GRANTED

        fun progress(
            context: Context,
            walk: Walk,
        ): Int {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            return if (prefs.getString("id", null) == walk.id) prefs.getInt("steps", 0) else 0
        }

        fun begin(
            context: Context,
            walk: Walk,
        ) {
            val intent = Intent(context, WalkService::class.java).putExtra("id", walk.id)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
