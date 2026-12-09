package com.swordfish.lemuroid.app.mobile.feature.walker

import android.Manifest
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.lemuroid.plugins.GameLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.EOFException

private enum class Export { SAVE, BEFORE_WALK, BEFORE_IMPORT }

@Composable
internal fun WalkerDialog(
    game: GameLink,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    var readout by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val store = remember(game) { WalkStore(context.applicationContext, game) }
    val saveName = game.saveName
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
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val running by WalkService.running.collectAsState()
    val liveSteps by WalkService.steps.collectAsState()
    val serviceError by WalkService.error.collectAsState()
    val sprites by produceState<BlueCartridge?>(null, game.sha256) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    game.openRom().use { BlueCartridge(it) }
                }.getOrNull()
            }
    }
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
        if (walk != null) {
            if (walk?.file == saveName) {
                original = withContext(Dispatchers.IO) { store.edit { beforeWalk.readBytes() } }
            }
            return
        }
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
        if (bytes != null) selected = Gen1Save(bytes).companions.firstOrNull()
    }

    LaunchedEffect(game) { perform { refresh() } }

    fun start() =
        perform {
            val current =
                walk ?: withContext(Dispatchers.IO) {
                    store.edit { start(checkNotNull(original), checkNotNull(selected).slot) }
                }
            walk = current
            readout = 0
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
        answers: List<Int> = emptyList(),
    ) = perform {
        // Sample on the main thread, shared with the sensor callback. While the
        // player reads the prompts the same walk keeps accumulating steps.
        val finalSteps = if (WalkService.running.value == current.id) WalkService.steps.value else count
        val finalProgress = if (discard) null else checkNotNull(parsed).progress(current.slot, finalSteps)
        if (!discard && finalProgress?.level != parsed?.progress(current.slot, count)?.level) return@perform
        context.stopService(Intent(context, WalkService::class.java))
        val earned = finalProgress?.earned ?: 0
        withContext(Dispatchers.IO) {
            store.edit { if (discard) cancel(current) else finish(current, finalSteps, sprites, answers) }
        }
        canceling = false
        reviewing = false
        refresh()
        if (current.file == saveName) selected = original?.let { Gen1Save(it).companions.getOrNull(current.slot) }
        message =
            when {
                discard -> "Walk canceled. Your save is unchanged."
                finalProgress != null && finalProgress.level > current.level ->
                    "+$earned XP · Level ${finalProgress.level}. Choose Continue in Blue."
                else -> "${current.name} gained $earned XP. Choose Continue in the game."
            }
    }

    val others = trip != null && trip.file != saveName
    val entries = parsed?.companions.orEmpty()
    val slot = trip?.slot ?: selected?.slot ?: 0
    val mon = if (others) null else entries.getOrNull(slot)
    val sprite =
        remember(sprites, parsed, slot, others) {
            if (mon == null || parsed == null) null else runCatching { sprites?.read(parsed.species(slot)) }.getOrNull()
        }
    val progress = if (trip != null && mon != null) parsed?.progress(slot, count) else null
    val earned = progress?.earned ?: 0
    val name = mon?.name ?: trip?.name
    val level = trip?.level ?: mon?.level
    val page =
        when {
            others || mon == null -> Readout.BOX
            trip == null -> Readout.BOX
            readout == 1 -> Readout.XP
            readout == 2 -> Readout.LEVEL
            else -> Readout.STEPS
        }
    val digits =
        when (page) {
            Readout.BOX -> if (mon == null) "--/--" else "${(slot + 1).twoDigits()}/${entries.size.twoDigits()}"
            Readout.XP -> earned.toString().padStart(6, '0')
            Readout.STEPS -> count.toString().padStart(6, '0')
            Readout.LEVEL -> (progress?.level ?: level ?: 0).toString().padStart(2, '0')
        }
    val canBrowse = !busy && !others && (trip != null || entries.size > 1)
    val change: (Int) -> Unit = change@{ direction ->
        if (!canBrowse) return@change
        message = null
        if (trip != null) {
            readout = (readout + direction + 3) % 3
        } else {
            selected = entries[(slot + direction + entries.size) % entries.size]
        }
    }
    val button =
        when {
            others -> "Cancel other walk"
            trip != null -> "Return to PC"
            parsed == null -> "Import save"
            entries.isEmpty() -> "Import save"
            else -> "Start walk"
        }
    val canPress = !busy && (trip != null || mon == null || (hasCounter && mon.remaining > 0 && sprites != null))
    val primary: () -> Unit = primary@{
        if (!canPress) return@primary
        when {
            others -> canceling = true
            trip != null -> {
                error = null
                reviewing = true
            }
            mon == null -> importer.launch(arrayOf("*/*"))
            else -> requestWalk()
        }
    }
    val status =
        when {
            busy -> "Checking save…"
            others -> "Walking in ${trip?.file}"
            progress?.level == 100 -> "Level 100 reached"
            trip != null && !active -> "Walk paused"
            trip != null -> "On a walk"
            parsed == null -> "PC storage"
            else -> "PC Box ${parsed.box.twoDigits()}"
        }
    val detail =
        when {
            others -> "Open ${trip?.file} to collect the XP from this walk."
            progress != null -> "$count steps  ·  +$earned XP  ·  Lv. ${progress.level}"
            trip != null -> "$count steps"
            parsed == null -> "Use a 32 KB .sav or .srm from your game."
            entries.isEmpty() -> "Deposit a Pokémon in this box, save and quit."
            mon?.remaining == 0 -> "Already at level 100"
            mon != null -> "${mon.remaining} steps to level ${mon.level + 1}"
            else -> ""
        }
    val note =
        when {
            busy -> null
            error != null -> error
            message != null -> message
            others -> null
            trip != null && !active -> serviceError ?: "Counting is paused. Your steps are saved."
            mon != null && sprites == null -> "Select the original English Blue .gb file to enable level-ups."
            progress?.level == 100 -> "Blue caps XP at level 100."
            progress != null -> "${progress.next} XP to level ${progress.level + 1} · No need to stop"
            mon != null && !hasCounter -> "This device has no step counter."
            mon != null -> "1 XP per step. Review all levels when you return."
            else -> "Your original save stays untouched."
        }

    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color(0xFF15181C)).drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0xFF454B52), Color(0xFF252A30), Color(0xFF15181C)),
                        center = Offset(size.width * .46f, size.height * .39f),
                        radius = size.minDimension * .84f,
                    ),
                )
            }.windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compact = maxHeight < 685.dp
            val top = if (compact) 6.dp else 12.dp
            val shell = minOf(maxWidth - 22.dp, maxOf(280.dp, maxHeight * .49f), 500.dp)
            val gap = ((maxHeight - shell - 340.dp) / 4).coerceIn(6.dp, 38.dp)
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(top = top, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    IconButton(enabled = !busy, onClick = dismiss, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.Rounded.Close, "Close walker", tint = Color.White)
                    }
                    Text("Gen 1 Walker", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        IconButton(enabled = !busy, onClick = { showMenu = true }) {
                            Icon(Icons.Rounded.MoreHoriz, "Save and walk options", tint = Color.White)
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            if (trip == null) {
                                DropdownMenuItem(text = { Text("Import save") }, onClick = {
                                    showMenu = false
                                    importer.launch(arrayOf("*/*"))
                                })
                                if (original != null) {
                                    DropdownMenuItem(text = { Text("Export save") }, onClick = {
                                        showMenu = false
                                        export = Export.SAVE
                                        exporter.launch(saveName)
                                    })
                                }
                                for (source in backups) {
                                    val label = if (source == Export.BEFORE_WALK) "walk" else "import"
                                    DropdownMenuItem(text = { Text("Export backup before $label") }, onClick = {
                                        showMenu = false
                                        export = source
                                        exporter.launch("before-$label-$saveName")
                                    })
                                }
                            } else {
                                DropdownMenuItem(text = { Text("Cancel walk") }, onClick = {
                                    showMenu = false
                                    canceling = true
                                })
                            }
                        }
                    }
                }
                Spacer(Modifier.height(gap))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(Modifier.size(7.dp).background(if (trip != null) Lime else Color(0xFFFF6050), CircleShape))
                    Text(
                        status.uppercase(),
                        color = Color(0xFFD2D6D8),
                        letterSpacing = 2.sp,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(if (compact) 10.dp else 20.dp))
                Box(
                    Modifier.width(shell).drawBehind {
                        drawCircle(
                            brush =
                                Brush.radialGradient(
                                    listOf(
                                        Color.Black.copy(alpha = .84f),
                                        Color.Black.copy(alpha = .58f),
                                        Color.Transparent,
                                    ),
                                    center = center.copy(y = size.height * .565f),
                                    radius = size.width * .58f,
                                ),
                            center = center.copy(y = size.height * .565f),
                            radius = size.width * .59f,
                        )
                    },
                ) {
                    WalkerShell(
                        portrait = sprite,
                        walking = active,
                        display = digits,
                        icon = page,
                        previous =
                            if (!canBrowse) {
                                ""
                            } else if (trip != null) {
                                "Previous display"
                            } else {
                                "Previous Pokémon"
                            },
                        action = button,
                        next =
                            if (!canBrowse) {
                                ""
                            } else if (trip != null) {
                                "Next display"
                            } else {
                                "Next Pokémon"
                            },
                        enabled = canPress,
                        move = change,
                        press = primary,
                    )
                }
                Spacer(Modifier.height(gap + 10.dp))
                Column(
                    Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            name ?: if (parsed == null) "Choose a save" else "Empty box",
                            fontSize = if (compact) 25.sp else 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-.6).sp,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (level != null) {
                            Text(
                                "Lv. $level",
                                color = Lime,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                modifier =
                                    Modifier.background(Color(0xFF353E35), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(detail, color = Color(0xFFDBDFE1), fontSize = 16.sp, textAlign = TextAlign.Center)
                    if (trip != null && !others) {
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(24) { i ->
                                val lit =
                                    progress != null &&
                                        (progress.span - progress.next) * 24 >= (i + 1) * progress.span
                                Box(
                                    Modifier.weight(1f).height(7.dp).background(
                                        if (lit) Lime else Color(0xFF42474A),
                                        RoundedCornerShape(1.dp),
                                    ),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(gap + 10.dp))
                    Button(
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        enabled = canPress,
                        onClick = primary,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF1F3EF),
                                contentColor = Color(0xFF171B1F),
                                disabledContainerColor = Color(0xFF3A3F44),
                                disabledContentColor = Color(0xFFA6ACB0),
                            ),
                    ) {
                        val glyph =
                            when {
                                trip != null -> Icons.Rounded.Check
                                mon == null -> Icons.Rounded.FileOpen
                                else -> Icons.AutoMirrored.Rounded.DirectionsWalk
                            }
                        Icon(glyph, null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(9.dp))
                        Text(button, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (trip != null && !others && !active && hasCounter) {
                        TextButton(
                            onClick = { requestWalk() },
                            enabled = !busy,
                        ) { Text("Resume counting", color = Lime) }
                    }
                    if (note != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            note,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            color = if (error != null) Color(0xFFFF9B8D) else Color(0xFFB4BBC1),
                        )
                    }
                }
            }
        }
    }

    if (reviewing && trip != null && !others && parsed != null && mon != null) {
        WalkReviewDialog(
            trip,
            parsed,
            count,
            sprites,
            busy,
            error,
            close = { reviewing = false },
            apply = { answers -> end(trip, false, answers) },
        )
    }

    val replacement = incoming
    if (replacement != null) {
        val preview = Gen1Save(replacement)
        AlertDialog(
            onDismissRequest = { if (!busy) incoming = null },
            title = { Text("Import this save?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Box ${preview.box} · ${preview.companions.size} stored")
                    Text(
                        if (original == null) {
                            "This copies the save into Walker. The source file stays untouched."
                        } else {
                            "Replace the save and resume point? The current save will be backed up."
                        },
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { incoming = null }) { Text("Cancel") } },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    perform {
                        withContext(Dispatchers.IO) { store.edit { importSave(original, replacement) } }
                        incoming = null
                        refresh()
                        message = "Save imported. Choose Continue in the game."
                    }
                }) { Text("Import copy") }
            },
        )
    }
    if (canceling && trip != null) {
        AlertDialog(
            onDismissRequest = { canceling = false },
            title = { Text("Cancel the walk?") },
            text = { Text("Discard the steps for ${trip.name}? The original save will stay unchanged.") },
            dismissButton = { TextButton(onClick = { canceling = false }) { Text("Keep walking") } },
            confirmButton = { TextButton(enabled = !busy, onClick = { end(trip, true) }) { Text("Discard XP") } },
        )
    }
}

internal val Lime = Color(0xFFC4E99C)

private fun Int.twoDigits() = toString().padStart(2, '0')
