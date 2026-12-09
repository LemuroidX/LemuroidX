package com.swordfish.lemuroid.app.mobile.feature.plugins

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ink = Color(0xFF14181D)
private val panel = Color(0xFF222831)
private val mint = Color(0xFFAFE1BE)
private val quiet = Color(0xFFBBC4CE)
private val accent = Color(0xFFAACDF6)
private val shape = RoundedCornerShape(20.dp)
private data class Decision(val title: String, val body: String, val label: String, val action: () -> Unit)

private fun Plugin.summary() = buildList {
    add("Game details")
    if ("rom.read" in permissions) add("Read ROM")
    if ("save.write" in permissions) add("Read and write save")
    else if ("save.read" in permissions) add("Read save")
    if ("steps" in permissions) add("Count steps")
}.joinToString("  ·  ")

@Composable
internal fun PluginBrowser(game: Game, dismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var digest by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Plugin>()) }
    var sources by remember { mutableStateOf(Catalog.sources(context)) }
    var revision by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var prompt by remember { mutableStateOf<Decision?>(null) }
    var managing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Plugin?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { revision++ }

    fun runTask(message: String, action: suspend () -> Unit) {
        if (loading != null) return
        loading = message
        note = null
        scope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) { note = failure.message ?: "Could not complete that action." }
            finally { loading = null; revision++ }
        }
    }

    suspend fun load(refresh: Boolean) {
        if (digest.isBlank()) digest = withContext(Dispatchers.IO) {
            checkNotNull(context.contentResolver.openInputStream(Uri.parse(game.fileUri))) {
                "The game file is unavailable. Scan the game folder again."
            }.use { it.gameDigest() }
        }
        val list = withContext(Dispatchers.IO) { Catalog.read(context, refresh) }
        results = list.plugins.filter { it.matches(digest) }
        sources = Catalog.sources(context)
        note = list.warning
    }

    fun install(plugin: Plugin) {
        runTask("Checking " + plugin.name + "…") {
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                pending = plugin
                launcher.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
            } else {
                launcher.launch(withContext(Dispatchers.IO) { plugin.installer(context) })
            }
        }
    }

    fun open(plugin: Plugin, approve: Boolean) {
        runTask("Opening " + plugin.name + "…") {
            val intent = withContext(Dispatchers.IO) { PluginAccess.launch(context, game, digest, plugin, approve) }
            launcher.launch(intent)
        }
    }

    fun revoke(pkg: String, label: String, remove: Boolean) {
        val active = PluginAccess.owner(context, game) == pkg
        val verb = if (remove) "Uninstall" else "Disable"
        val action = if (remove) "This revokes access for all games. Android will ask before removing the plugin and its private data."
        else "This plugin will lose access to this game. You can enable it again later."
        prompt = Decision("$verb $label?", action + if (active) {
            "\n\nThis save is reserved. Finish your session first to keep pending progress. Continuing releases the save."
        } else "", verb) {
            runTask("Revoking access…") {
                withContext(Dispatchers.IO) {
                    if (remove) PluginAccess.revokeAll(context, "package", pkg)
                    else PluginAccess.disable(context, game, pkg)
                }
                if (remove) launcher.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
            }
        }
    }

    LaunchedEffect(game.id) { runTask("Checking your game…") { load(false) } }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(revision) {
        val plugin = pending
        if (plugin != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && loading == null) {
            pending = null
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                note = "Installation permission is off. Tap Install to try again."
            } else install(plugin)
        }
    }

    Dialog(
        onDismissRequest = { if (managing) managing = false else dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        MaterialTheme(colorScheme = darkColorScheme(primary = mint, onPrimary = ink, surface = panel, onSurface = Color.White)) {
            Column(Modifier.fillMaxSize().background(ink).safeDrawingPadding().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (managing) managing = false else dismiss() }) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = Color.White)
                    }
                    Text(if (managing) "Sources" else "Plugins", Modifier.weight(1f), color = Color.White, fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold)
                    if (!managing) {
                        IconButton(enabled = loading == null, onClick = { runTask("Refreshing catalogs…") { load(true) } }) {
                            Icon(Icons.Default.Refresh, "Refresh", tint = mint)
                        }
                        IconButton(onClick = { managing = true }) { Icon(Icons.Default.Tune, "Manage sources", tint = mint) }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    loading?.let {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(it, color = quiet)
                    }
                    note?.let { Text(it, color = Color(0xFFFFCF97)) }
                    if (managing) {
                        Text("Trusted catalogs", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text("Only add a source if you trust its publisher. Verify its signing key separately.", color = quiet)
                        sources.forEach { source ->
                            Column(Modifier.fillMaxWidth().background(panel, shape).padding(18.dp)) {
                                Text(if (source == Catalog.primary) context.getString(com.swordfish.lemuroid.R.string.lemuroid_name) else Uri.parse(source.url).host.orEmpty(),
                                    color = mint, fontWeight = FontWeight.SemiBold)
                                Text(source.url, color = Color.White, fontSize = 13.sp)
                                Text("SHA-256  " + source.pin.chunked(8).joinToString(" "), color = quiet, fontSize = 12.sp)
                                if (source != Catalog.primary) TextButton(onClick = {
                                    prompt = Decision("Remove source?", "This revokes its plugins’ access and releases their saves. Finish active sessions first.", "Remove") {
                                        runTask("Removing source…") {
                                            withContext(Dispatchers.IO) { Catalog.remove(context, source) }
                                            load(false)
                                        }
                                    }
                                }) { Text("Remove") }
                            }
                        }
                        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("HTTPS catalog URL") })
                        Button(enabled = loading == null && address.isNotBlank(), onClick = {
                            runTask("Checking signature…") {
                                val preview = withContext(Dispatchers.IO) { Catalog.preview(address.trim()) }
                                prompt = Decision("Trust this source?", preview.source.url + "\n\nCompare this key with the publisher’s copy.\n\n" +
                                    preview.source.pin.chunked(8).joinToString(" "), "Trust and add") {
                                    runTask("Adding source…") {
                                        Catalog.add(context, preview.source)
                                        address = ""
                                        load(false)
                                    }
                                }
                            }
                        }) { Text("Check source") }
                    } else {
                        Text(game.displayName(), color = Color.White, fontSize = 20.sp, lineHeight = 26.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (digest.isNotEmpty()) Text(game.systemId.uppercase() + "   /   " + results.size + " compatible   /   Matched on device",
                            color = quiet, fontSize = 13.sp)
                        val owner = remember(revision) { PluginAccess.owner(context, game) }
                        if (owner != null) {
                            Text("A plugin has reserved this save. Finish your session before playing.", color = accent)
                            if (results.none { it.pkg == owner && it.installed(context) == it.code }) {
                                OutlinedButton(onClick = { revoke(owner, owner, false) }) { Text("Release save") }
                            }
                        }
                        results.forEach { plugin ->
                            val installed = remember(plugin, revision) { plugin.installed(context) }
                            val enabled = remember(plugin, revision) { PluginAccess.enabled(context, game, digest, plugin) }
                            val compatible = installed == plugin.code
                            val status = when {
                                installed == null -> "Available"
                                installed < 0 -> "Signing conflict"
                                installed < plugin.code -> "Update available"
                                installed > plugin.code -> "Refresh catalog"
                                enabled -> "Enabled"
                                else -> "Installed"
                            }
                            Column(Modifier.fillMaxWidth().background(panel, shape).padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val icon = if ("steps" in plugin.permissions) Icons.Default.DirectionsWalk else Icons.Default.Extension
                                    Icon(icon, null, Modifier.size(42.dp).background(mint.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(9.dp), tint = mint)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(plugin.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                        Text("v" + plugin.version + "  ·  " + status, color = if (enabled) mint else quiet, fontSize = 13.sp)
                                    }
                                }
                                Text(plugin.description, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                                Text(plugin.summary(), color = accent, fontSize = 13.sp, lineHeight = 19.sp)
                                if (plugin.source != Catalog.primary.url) {
                                    Text(Uri.parse(plugin.source).host.orEmpty(), color = quiet, fontSize = 13.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (compatible) {
                                        Button(enabled = loading == null, onClick = {
                                            if (enabled) open(plugin, false)
                                            else prompt = Decision("Enable " + plugin.name + "?", "Access for " + game.displayName() +
                                                "\n\n" + plugin.summary() + "\n\nThis app will keep access until you disable it or its version changes. Android manages any additional permissions.", "Enable and open") {
                                                open(plugin, true)
                                            }
                                        }) { Text(if (enabled) "Open" else "Enable") }
                                    } else if (installed == null || installed in 1 until plugin.code) {
                                        val verb = if (installed == null) "Install" else "Update"
                                        Button(enabled = loading == null, onClick = {
                                            val where = "From " + Uri.parse(plugin.url).host + "."
                                            prompt = Decision(verb + " " + plugin.name + "?", where +
                                                " Android will ask you to confirm this separate app. Only install plugins you trust." +
                                                "\n\n" + plugin.summary() + "\n\nGame access stays off until you enable it.", verb) { install(plugin) }
                                        }) { Text(verb) }
                                    }
                                    if (enabled) TextButton(enabled = loading == null, onClick = { revoke(plugin.pkg, plugin.name, false) }) { Text("Disable") }
                                    Spacer(Modifier.weight(1f))
                                    if (installed != null && installed > 0) IconButton(enabled = loading == null,
                                        onClick = { revoke(plugin.pkg, plugin.name, true) }) {
                                        Icon(Icons.Default.DeleteOutline, "Uninstall " + plugin.name, tint = quiet)
                                    }
                                }
                            }
                        }
                        if (results.isEmpty() && loading == null) {
                            Text("No compatible plugins found. Refresh to check for new releases.", color = quiet)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VerifiedUser, null, Modifier.size(18.dp), tint = mint)
                            Spacer(Modifier.width(9.dp))
                            Text("Signed catalogs  ·  Tap refresh to check for updates", color = quiet, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            prompt?.let { decision ->
                AlertDialog(onDismissRequest = { prompt = null }, title = { Text(decision.title) },
                    text = { Text(decision.body, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = { Button(onClick = { prompt = null; decision.action() }) { Text(decision.label) } },
                    dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } })
            }
        }
    }
}
