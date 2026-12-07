package com.mobileproxy.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.Locale

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        }
    }
}

private fun openShizuku(ctx: Context): String {
    try {
        if (Shizuku.pingBinder()) {
            return if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(100)
                "Approve the Shizuku permission dialog"
            } else "Shizuku is ready"
        }
    } catch (e: Throwable) { }
    val launch = ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
    return try {
        if (launch != null) {
            ctx.startActivity(launch)
            "Start Shizuku (wireless debugging), then come back"
        } else {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "Shizuku is not installed"
        }
    } catch (e: Exception) {
        "Could not open Shizuku"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dashboard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by ProxyState.snapshot.collectAsState()
    val ip by ProxyState.publicIp.collectAsState()
    val err by ProxyState.error.collectAsState()

    var rotating by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<Pair<String?, String?>>(null to null) }
    var netLabel by remember { mutableStateOf("…") }
    var shizukuOk by remember { mutableStateOf(false) }
    var accOk by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ClientView?>(null) }
    var pairMsg by remember { mutableStateOf("") }
    var codeKey by remember { mutableStateOf(0) }
    var showQr by remember { mutableStateOf(false) }

    var method by remember { mutableStateOf(Prefs.method) }
    var port by remember { mutableStateOf(Prefs.proxyPort.toString()) }
    var cport by remember { mutableStateOf(Prefs.controlPort.toString()) }
    var user by remember { mutableStateOf(Prefs.username) }
    var pass by remember { mutableStateOf(Prefs.password) }

    LaunchedEffect(Unit) {
        val v = withContext(Dispatchers.IO) { NetUtil.publicIp() }
        if (v != null) ProxyState.publicIp.value = v
    }
    LaunchedEffect(Unit) {
        while (true) {
            local = withContext(Dispatchers.IO) { NetUtil.localIps() }
            netLabel = NetUtil.networkLabel(ctx)
            shizukuOk = ShizukuRotator.isAvailable()
            accOk = AirplaneAccessibilityService.instance != null
            delay(3000)
        }
    }

    fun savePrefs() {
        Prefs.proxyPort = port.toIntOrNull()?.coerceIn(1024, 65535) ?: 8080
        Prefs.controlPort = cport.toIntOrNull()?.coerceIn(1024, 65535) ?: 8081
        Prefs.username = user.trim()
        Prefs.password = pass
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- IP and network ----
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Public IP", style = MaterialTheme.typography.labelMedium)
                    Text(ip, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
                    Text("Network: $netLabel", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Tailscale: ${local.first ?: "not connected"}  ·  LAN: ${local.second ?: "-"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    rotating = true
                                    msg = "Rotating IP…"
                                    val r = withContext(Dispatchers.IO) { RotationManager.rotate() }
                                    msg = if (r.ok) {
                                        "Old ${r.oldIp} → New ${r.newIp} (${String.format(Locale.US, "%.1f", r.durationMs / 1000.0)}s via ${r.method})"
                                    } else "Failed: ${r.error}"
                                    rotating = false
                                }
                            },
                            enabled = !rotating,
                            modifier = Modifier.weight(1f)
                        ) { Text(if (rotating) "Rotating…" else "Rotate IP") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    testing = true
                                    msg = "Testing speed…"
                                    val r = withContext(Dispatchers.IO) { NetUtil.speedTest() }
                                    msg = if (r == null) "Speed test failed" else
                                        "Ping ${r.pingMs} ms · Download ${String.format(Locale.US, "%.1f", r.mbps)} Mbps"
                                    testing = false
                                }
                            },
                            enabled = !testing,
                            modifier = Modifier.weight(1f)
                        ) { Text(if (testing) "Testing…" else "Test speed") }
                    }
                    Text("Rotation method (auto-falls back if unavailable)", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("shizuku" to "Shizuku", "accessibility" to "Accessibility", "root" to "Root").forEach { (id, label) ->
                            FilterChip(
                                selected = method == id,
                                onClick = { method = id; Prefs.method = id },
                                label = { Text(label) }
                            )
                        }
                    }
                    if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // ---- Pairing ----
        item {
            val code = remember(local, codeKey, snap.running) { Pairing.code(local.first, local.second) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pair with the browser extension", style = MaterialTheme.typography.titleSmall)
                    Text("Device ID", style = MaterialTheme.typography.labelSmall)
                    Text(Prefs.deviceId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(code, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            savePrefs()
                            val fresh = Pairing.code(local.first, local.second)
                            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                .setPrimaryClip(ClipData.newPlainText("Bang Bang IP code", fresh))
                            pairMsg = if (local.first == null)
                                "Copied, but Tailscale is not connected so the code only has the LAN address."
                            else "Pairing code copied. Paste it in the extension."
                        }, modifier = Modifier.weight(1f)) { Text("Copy code") }
                        OutlinedButton(onClick = {
                            savePrefs()
                            val fresh = Pairing.code(local.first, local.second)
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fresh),
                                    "Share pairing code"
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }, modifier = Modifier.weight(1f)) { Text("Share") }
                    }
                    OutlinedButton(
                        onClick = { savePrefs(); codeKey += 1; showQr = !showQr },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (showQr) "Hide QR" else "Show QR") }
                    if (showQr) {
                        val qr = remember(code) { QrUtil.bitmap(Pairing.code(local.first, local.second)).asImageBitmap() }
                        Image(
                            bitmap = qr,
                            contentDescription = "Pairing QR code",
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                        )
                        Text(
                            "Open Bang Bang IP in your browser extension, press Scan QR and point the camera here. Raise the screen brightness.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = {
                        Prefs.regenerateSecret()
                        codeKey += 1
                        pairMsg = "New secret key created. Pair your extensions again."
                    }) { Text("New secret key") }
                    if (pairMsg.isNotEmpty()) Text(pairMsg, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // ---- Live metrics ----
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Live metrics", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { ProxyState.reset() }) { Text("Reset stats") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("↓ Download", Fmt.speed(snap.downBps), Modifier.weight(1f))
                        Stat("↑ Upload", Fmt.speed(snap.upBps), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("Total RX / TX", "${Fmt.bytes(snap.rx)} / ${Fmt.bytes(snap.tx)}", Modifier.weight(1f))
                        Stat("Active connections", snap.activeConns.toString(), Modifier.weight(1f))
                    }
                }
            }
        }

        // ---- Devices ----
        item {
            Text("Connected devices (${snap.clients.size})", style = MaterialTheme.typography.titleSmall)
        }
        if (snap.clients.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        "No devices yet. Point a browser or app at this phone's proxy address and it will show up here.",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        items(snap.clients, key = { it.ip }) { c ->
            Card(Modifier.fillMaxWidth().clickable { editing = c }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.alias?.takeIf { it.isNotBlank() } ?: c.ip,
                            fontWeight = FontWeight.Medium
                        )
                        Text("${c.ip} · ${c.active} conn", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "↓ ${Fmt.bytes(c.rx)} · ↑ ${Fmt.bytes(c.tx)} · " +
                                (if (c.active > 0) "active now" else Fmt.ago(c.lastActive)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Switch(checked = c.blocked, onCheckedChange = { ProxyState.setBlocked(c.ip, it) })
                        Text("Block", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // ---- Controls ----
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Proxy server", fontWeight = FontWeight.Medium)
                            Text(
                                if (snap.running) "Listening on 0.0.0.0:${Prefs.proxyPort}" else "Stopped",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(checked = snap.running, onCheckedChange = { on ->
                            if (on) {
                                savePrefs()
                                ProxyService.start(ctx)
                            } else ProxyService.stop(ctx)
                        })
                    }
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = port, onValueChange = { port = it.filter(Char::isDigit) },
                            label = { Text("Proxy port") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cport, onValueChange = { cport = it.filter(Char::isDigit) },
                            label = { Text("Control port") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = user, onValueChange = { user = it },
                            label = { Text("Username") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = pass, onValueChange = { pass = it },
                            label = { Text("Password") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        "Leave username empty to use the Device ID and secret key from the pairing code. Restart the proxy after changing settings.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { msg = openShizuku(ctx) }, modifier = Modifier.weight(1f)) {
                            Text("Shizuku")
                        }
                        OutlinedButton(onClick = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }, modifier = Modifier.weight(1f)) { Text("Accessibility") }
                    }
                    Text(
                        "Shizuku: ${if (shizukuOk) "ready" else "not ready"}  ·  Accessibility: ${if (accOk) "enabled" else "off"}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }

    editing?.let { c ->
        var text by remember(c.ip) { mutableStateOf(c.alias ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Label for ${c.ip}") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text("Home laptop") }
                )
            },
            confirmButton = {
                TextButton(onClick = { ProxyState.setAlias(c.ip, text); editing = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}
