package com.swordfish.lemuroid.app.mobile.feature.walker

import android.Manifest
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.SavesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.EOFException

private enum class Export { SAVE, BEFORE_WALK, BEFORE_IMPORT }

@Composable
internal fun WalkerDialog(
    game: Game,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(game) { WalkStore(context.applicationContext, game) }
    val saveName = SavesManager.getSaveRAMFileName(game)
    var original by remember { mutableStateOf<ByteArray?>(null) }
    var walk by remember { mutableStateOf<Walk?>(null) }
    var selected by remember { mutableStateOf<Gen1Save.BoxEntry?>(null) }
    var incoming by remember { mutableStateOf<ByteArray?>(null) }
    var export by rememberSaveable { mutableStateOf(Export.SAVE) }
    var backups by remember { mutableStateOf(emptyList<Export>()) }
    var busy by remember { mutableStateOf(false) }
    var canceling by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val running by WalkService.running.collectAsState()
    val liveSteps by WalkService.steps.collectAsState()
    val serviceError by WalkService.error.collectAsState()
    val parsed = remember(original) { original?.let { runCatching { Gen1Save(it) }.getOrNull() } }
    val trip = walk
    val active = trip != null && running == trip.id
    val count = if (active) liveSteps else trip?.let { WalkService.progress(context, it) } ?: 0
    val hasCounter =
        remember {
            context.getSystemService(
                SensorManager::class.java,
            ).getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        }

    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not complete that action. Check your save and try again."
            } finally {
                busy = false
            }
        }
    }

    suspend fun refresh() {
        walk = withContext(Dispatchers.IO) { store.current() }
        selected = null
        if (walk != null) return
        val (bytes, available) =
            withContext(Dispatchers.IO) {
                store.edit {
                    load() to
                        buildList {
                            if (beforeWalk.isFile) add(Export.BEFORE_WALK)
                            if (beforeImport.isFile) add(Export.BEFORE_IMPORT)
                        }
                }
            }
        backups = available
        original = bytes
        if (bytes != null) Gen1Save(bytes)
    }

    LaunchedEffect(game) { perform { refresh() } }

    fun start() =
        perform {
            val current =
                walk ?: withContext(Dispatchers.IO) {
                    store.edit { start(checkNotNull(original), checkNotNull(selected).slot) }
                }
            walk = current
            WalkService.begin(context, current)
        }

    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (WalkService.permitted(context)) start() else error = "Allow physical activity to count steps."
        }

    fun requestWalk() {
        if (WalkService.permitted(context) &&
            (
                Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            )
        ) {
            start()
        } else {
            val names =
                buildList {
                    if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }
            permission.launch(names.toTypedArray())
        }
    }

    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                perform {
                    incoming =
                        withContext(Dispatchers.IO) {
                            val bytes = ByteArray(Gen1Save.SIZE)
                            DataInputStream(checkNotNull(context.contentResolver.openInputStream(uri))).use { input ->
                                try {
                                    input.readFully(bytes)
                                } catch (_: EOFException) {
                                    error("This save is too short. Choose a 32 KB .sav or .srm file.")
                                }
                                require(
                                    input.read() == -1,
                                ) { "Choose a 32 KB battery save. Emulator states cannot be imported." }
                            }
                            Gen1Save(bytes)
                            bytes
                        }
                }
            }
        }
    val exporter =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) {
                perform {
                    withContext(Dispatchers.IO) {
                        val bytes =
                            store.edit {
                                when (export) {
                                    Export.SAVE -> checkNotNull(load())
                                    Export.BEFORE_WALK -> beforeWalk.readBytes()
                                    Export.BEFORE_IMPORT -> beforeImport.readBytes()
                                }
                            }
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    }
                    message = "Saved a copy."
                }
            }
        }

    fun end(
        current: Walk,
        discard: Boolean,
    ) = perform {
        context.stopService(Intent(context, WalkService::class.java))
        val earned = minOf(count, current.target)
        withContext(Dispatchers.IO) {
            store.edit { if (discard) cancel(current) else finish(current, count) }
        }
        canceling = false
        refresh()
        message =
            when {
                discard -> "Walk canceled. Your save is unchanged."
                earned == current.target -> "${current.name} reached level ${current.level + 1}! Choose Continue."
                else -> "${current.name} gained $earned XP. Choose Continue in the game."
            }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(stringResource(R.string.walker_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    game.displayName(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when {
                    incoming != null -> {
                        val preview = Gen1Save(checkNotNull(incoming))
                        Text("Import this save?", style = MaterialTheme.typography.titleMedium)
                        Text("Box ${preview.box} · ${preview.companions.size} stored")
                        Text(
                            if (original == null) {
                                "This copies the save into Lemuroid Walker. The source file stays untouched."
                            } else {
                                "Replace the save and resume point? We’ll back up the current save."
                            },
                        )
                        TextButton(enabled = !busy, onClick = { incoming = null }) { Text("Cancel import") }
                    }
                    trip != null && trip.file != saveName -> {
                        Text("A walk is open for ${trip.file}. Finish it there first.")
                        if (canceling) Text("Discard the walk and its XP? The save will stay unchanged.")
                        TextButton(enabled = !busy, onClick = {
                            if (canceling) end(trip, true) else canceling = true
                        }) { Text(if (canceling) "Discard XP" else "Cancel other walk") }
                    }
                    trip != null -> {
                        val earned = minOf(count, trip.target)
                        Text("${trip.name}  ·  Lv. ${trip.level}", style = MaterialTheme.typography.titleLarge)
                        Text("$count steps", style = MaterialTheme.typography.headlineMedium)
                        LinearProgressIndicator(
                            progress = { earned.toFloat() / trip.target },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("$earned / ${trip.target} XP  ·  Lv. ${trip.level + 1}")
                        when {
                            canceling -> Text("Discard the XP from this walk? Your save will stay unchanged.")
                            earned == trip.target -> Text("Level reached! Return to the PC to finish this walk.")
                            !active -> {
                                Text(serviceError ?: "Step counting is paused. Recorded steps are saved.")
                                if (hasCounter) {
                                    TextButton(
                                        onClick = { requestWalk() },
                                        enabled = !busy,
                                    ) { Text("Resume counting") }
                                }
                            }
                            else -> Text("You can lock your phone. Long-press this game to return here.")
                        }
                        TextButton(enabled = !busy, onClick = { canceling = !canceling }) {
                            Text(if (canceling) "Keep walking" else "Cancel walk")
                        }
                    }
                    else -> {
                        if (parsed == null) {
                            Text("Save in the game and quit, or import a 32 KB .sav or .srm from Red, Blue or Yellow.")
                        } else {
                            Text("PC Box ${parsed.box}", style = MaterialTheme.typography.titleMedium)
                            if (parsed.companions.isEmpty()) {
                                Text("Deposit a Pokémon in the current box, then save and quit.")
                            } else {
                                BoxList(parsed, selected) { selected = it }
                            }
                            Text(
                                "1 XP per step, up to one level. No moves or evolutions. " +
                                    "The game stays closed until you return.",
                            )
                            if (!hasCounter) {
                                Text(
                                    "This device has no step counter.",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Row {
                            TextButton(
                                onClick = { importer.launch(arrayOf("*/*")) },
                                enabled = !busy,
                            ) { Text("Import save") }
                            if (original != null) {
                                TextButton(enabled = !busy, onClick = {
                                    export = Export.SAVE
                                    exporter.launch(saveName)
                                }) { Text("Export save") }
                            }
                        }
                        for (source in backups) {
                            val label = if (source == Export.BEFORE_WALK) "walk" else "import"
                            TextButton(enabled = !busy, onClick = {
                                export = source
                                exporter.launch("before-$label-$saveName")
                            }) { Text("Export backup before $label") }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Close") } },
        confirmButton = {
            val replacement = incoming
            when {
                replacement != null ->
                    Button(enabled = !busy, onClick = {
                        perform {
                            withContext(Dispatchers.IO) { store.edit { importSave(original, replacement) } }
                            incoming = null
                            refresh()
                            message = "Save imported. Choose Continue when you open the game."
                        }
                    }) { Text("Import copy") }
                trip != null && trip.file == saveName ->
                    Button(enabled = !busy, onClick = { end(trip, canceling) }) {
                        Text(if (canceling) "Discard XP" else "Return to PC")
                    }
                trip == null && parsed != null ->
                    Button(
                        enabled = !busy && selected != null && hasCounter,
                        onClick = { requestWalk() },
                    ) { Text("Start walk") }
            }
        },
    )
}

@Composable
private fun BoxList(
    save: Gen1Save,
    selected: Gen1Save.BoxEntry?,
    select: (Gen1Save.BoxEntry) -> Unit,
) {
    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
        save.companions.forEach { mon ->
            val enabled = mon.remaining > 0
            Row(
                Modifier.fillMaxWidth()
                    .selectable(mon == selected, enabled, Role.RadioButton) { select(mon) }
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = mon == selected, enabled = enabled, onClick = null)
                Column {
                    Text("${mon.name}  ·  Lv. ${mon.level}", style = MaterialTheme.typography.titleSmall)
                    Text(if (enabled) "${mon.remaining} steps to level ${mon.level + 1}" else "Max level")
                }
            }
        }
    }
}
