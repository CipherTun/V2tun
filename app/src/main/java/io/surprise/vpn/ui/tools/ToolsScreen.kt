package io.surprise.vpn.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.surprise.vpn.MainViewModel
import io.surprise.vpn.ui.components.ConfirmDialog
import io.surprise.vpn.ui.components.SmallActionChip
import io.surprise.vpn.ui.tunnel.ChipChoice
import io.surprise.vpn.ui.tunnel.Hairline
import io.surprise.vpn.ui.tunnel.PlainUri
import io.surprise.vpn.ui.tunnel.ReadRow
import io.surprise.vpn.ui.tunnel.WbField
import io.surprise.vpn.ui.tunnel.WbPanel
import io.surprise.vpn.ui.tunnel.WbSection

/**
 * Network checks and backup/restore, in the same flat style as the Tunnel screen. The exit-IP
 * check goes through the tunnel when one is connected.
 */
@Composable
fun ToolsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val exit by viewModel.exitInfo.collectAsStateWithLifecycle()
    val testing by viewModel.isTesting.collectAsStateWithLifecycle()
    val dns by viewModel.dnsResult.collectAsStateWithLifecycle()
    val ping by viewModel.pingResult.collectAsStateWithLifecycle()
    val selected by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var dnsHost by rememberSaveable { mutableStateOf("") }
    var replaceOnRestore by rememberSaveable { mutableStateOf(false) }
    var pendingReplace by remember { mutableStateOf<String?>(null) }

    fun restore(text: String) {
        if (replaceOnRestore) pendingReplace = text else viewModel.restoreBackup(text, false)
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.backupJson().toByteArray()) } != null
            }.getOrDefault(false)
            viewModel.notify(if (saved) "Backup saved" else "Could not save the backup", isError = !saved)
        }
    }
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) viewModel.notify("Could not read that file", isError = true) else restore(text)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "Tools",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        WbSection(title = "Exit IP", icon = Icons.Rounded.Public) {
            Note("Shows the address websites see. It goes through the tunnel while connected.")
            Row {
                SmallActionChip(
                    text = if (testing) "Checking" else "Check exit IP",
                    onClick = { if (!testing) viewModel.testExitInfo() }
                )
            }
            exit?.let { info ->
                WbPanel {
                    ReadRow("IP address", info.ip.ifBlank { "Unknown" })
                    Hairline()
                    ReadRow(
                        "Location",
                        listOf(info.city, info.country).filter { it.isNotBlank() }.joinToString(", ").ifBlank { "Unknown" }
                    )
                    Hairline()
                    ReadRow("Network", info.organization.ifBlank { "Unknown" })
                    Hairline()
                    ReadRow("Path", if (info.viaTunnel) "Through the tunnel" else "Direct connection")
                    Hairline()
                    ReadRow("Response time", "${info.latencyMs} ms")
                }
            }
        }

        WbSection(title = "DNS lookup", icon = Icons.Rounded.Dns) {
            WbPanel {
                WbField(
                    label = "Host name",
                    value = dnsHost,
                    onValueChange = { dnsHost = it },
                    placeholder = "example.com",
                    keyboardOptions = PlainUri
                )
            }
            Row {
                SmallActionChip(
                    text = "Look up",
                    onClick = { if (dnsHost.isNotBlank()) viewModel.lookupDns(dnsHost) }
                )
            }
            dns?.let { result ->
                WbPanel {
                    ReadRow(result.host, result.addresses.joinToString("\n").ifBlank { "No addresses found" })
                    Hairline()
                    ReadRow("Response time", "${result.latencyMs} ms")
                }
            }
        }

        WbSection(title = "Server reachability", icon = Icons.Rounded.NetworkCheck) {
            Note(
                selected?.let { "Opens a TCP connection to ${it.endpoint} and times it." }
                    ?: "Select a profile on the Tunnel screen first."
            )
            Row {
                SmallActionChip(text = "Test selected profile", onClick = { viewModel.pingServer() })
            }
            ping?.let { result ->
                WbPanel { ReadRow("${result.host}:${result.port}", "${result.latencyMs} ms") }
            }
        }

        WbSection(title = "Backup and restore", icon = Icons.Rounded.Backup, initiallyExpanded = false) {
            Note("Backups are plain JSON and include server credentials. Keep them somewhere you trust.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallActionChip(text = "Save to file", onClick = { saveLauncher.launch("v2tun-backup.json") })
                SmallActionChip(
                    text = "Copy",
                    onClick = {
                        clipboard.setText(AnnotatedString(viewModel.backupJson()))
                        viewModel.notify("Backup copied")
                    }
                )
            }
            Note("Restore")
            ChipChoice(
                options = listOf(false, true),
                selected = replaceOnRestore,
                labelFor = { replace -> if (replace) "Replace all profiles" else "Merge" },
                enabled = true,
                onSelect = { replaceOnRestore = it }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallActionChip(
                    text = "From file",
                    onClick = { openLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                )
                SmallActionChip(
                    text = "From clipboard",
                    onClick = {
                        val text = clipboard.getText()?.text.orEmpty()
                        if (text.isBlank()) viewModel.notify("The clipboard is empty.", isError = true) else restore(text)
                    }
                )
            }
        }
    }

    val replacement = pendingReplace
    if (replacement != null) {
        ConfirmDialog(
            title = "Replace all profiles?",
            text = "Every profile on this device is removed first, then the backup is restored.",
            confirmLabel = "Replace",
            destructive = true,
            onConfirm = { viewModel.restoreBackup(replacement, true) },
            onDismiss = { pendingReplace = null }
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
