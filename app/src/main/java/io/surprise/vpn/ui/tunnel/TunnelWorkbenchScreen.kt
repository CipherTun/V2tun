package io.surprise.vpn.ui.tunnel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.surprise.vpn.MainViewModel
import io.surprise.vpn.core.LogEntry
import io.surprise.vpn.core.TunnelLogs
import io.surprise.vpn.core.TunnelSnapshot
import io.surprise.vpn.core.XrayConfigFactory
import io.surprise.vpn.data.ShareLinkParser
import io.surprise.vpn.data.model.ConnectionStatus
import io.surprise.vpn.data.model.VpnProfile
import io.surprise.vpn.data.model.VpnProtocol
import io.surprise.vpn.ui.components.ConfirmDialog
import io.surprise.vpn.ui.components.GradientButton
import io.surprise.vpn.ui.components.OutlineButton
import io.surprise.vpn.ui.theme.JsonTextStyle
import io.surprise.vpn.util.formatBytes
import io.surprise.vpn.util.formatDuration
import io.surprise.vpn.util.formatLatency
import kotlinx.coroutines.delay

/**
 * The Tunnel screen: edit the active profile, connect and watch the log without leaving the page.
 *
 * Every protocol shows only its own fields (see [ProfileForm]). Edits autosave quietly after a
 * short pause and are locked while a tunnel is running. The full editor and the raw JSON editor
 * stay available from the overflow menu.
 */
@Composable
fun TunnelWorkbenchScreen(
    viewModel: MainViewModel,
    onConnectRequested: () -> Unit,
    onDisconnectRequested: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenProfiles: () -> Unit,
    onAdvancedEditor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val tunnel by viewModel.tunnel.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    var draft by remember(selected?.id) { mutableStateOf(selected) }
    var dirty by remember(selected?.id) { mutableStateOf(false) }
    var errors by remember(selected?.id) { mutableStateOf<List<String>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickProtocol by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(tunnel.connectedAt) {
        while (tunnel.connectedAt != null) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val locked = tunnel.status == ConnectionStatus.CONNECTED ||
        tunnel.status == ConnectionStatus.CONNECTING ||
        tunnel.status == ConnectionStatus.DISCONNECTING

    // Quiet autosave: wait for a pause in typing, then store the draft without any toast.
    LaunchedEffect(draft, dirty, locked) {
        if (dirty && !locked) {
            delay(700)
            draft?.let { viewModel.autosaveProfile(it) }
            dirty = false
        }
    }
    // Leaving the screen (or the app moving on) must not lose the last few keystrokes.
    val latestDraft by rememberUpdatedState(draft)
    val latestDirty by rememberUpdatedState(dirty)
    DisposableEffect(Unit) {
        onDispose {
            val pending = latestDraft
            if (latestDirty && pending != null) viewModel.autosaveProfile(pending)
        }
    }

    fun edit(transform: (VpnProfile) -> VpnProfile) {
        val current = draft ?: return
        if (locked) return
        draft = transform(current)
        dirty = true
        if (errors.isNotEmpty()) errors = emptyList()
    }

    fun flush() {
        val pending = draft
        if (dirty && pending != null) {
            viewModel.autosaveProfile(pending)
            dirty = false
        }
    }

    fun createProfile(protocol: VpnProtocol) {
        flush()
        viewModel.saveProfile(newProfileFor(protocol))
    }

    fun shareLink(profile: VpnProfile) {
        val link = runCatching { ShareLinkParser.toShareLink(profile) }.getOrNull()
        if (link.isNullOrBlank()) {
            viewModel.notify("This profile cannot be turned into a link.", isError = true)
        } else {
            clipboard.setText(AnnotatedString(link))
            viewModel.notify("Share link copied. It includes this profile's credentials.")
        }
    }

    fun pasteFromClipboard() {
        val text = clipboard.getText()?.text.orEmpty()
        if (text.isBlank()) viewModel.notify("The clipboard is empty.", isError = true) else viewModel.importText(text)
    }

    fun connectOrDisconnect() {
        when {
            tunnel.isAlwaysOn -> Unit
            tunnel.status == ConnectionStatus.CONNECTED || tunnel.status == ConnectionStatus.CONNECTING ->
                onDisconnectRequested()
            tunnel.status == ConnectionStatus.DISCONNECTING -> Unit
            else -> {
                val current = draft ?: return
                val result = XrayConfigFactory.validate(current, settings)
                if (!result.isValid) {
                    errors = result.errors
                    return
                }
                errors = emptyList()
                flush()
                onConnectRequested()
            }
        }
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp
    val logHeight = maxOf(180f, screenHeight * 0.30f).dp

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        TopBar(
            profile = draft,
            profiles = profiles,
            status = tunnel.status,
            onSelect = { id ->
                flush()
                viewModel.selectProfile(id)
            },
            onNew = { pickProtocol = true },
            onManage = onOpenProfiles,
            onAdvanced = { draft?.let { flush(); onAdvancedEditor(it.id) } },
            onDuplicate = { draft?.let { flush(); viewModel.duplicateProfile(it.id) } },
            onShare = { draft?.let { flush(); shareLink(it) } },
            onPaste = { pasteFromClipboard() },
            onDelete = { confirmDelete = true }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val current = draft
            if (current == null) {
                EmptyState(onNew = { pickProtocol = true }, onPaste = { pasteFromClipboard() })
            } else {
                Text(
                    breadcrumb(current),
                    style = JsonTextStyle.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
                ProfileForm(
                    draft = current,
                    locked = locked,
                    errors = errors,
                    onEditJson = { onAdvancedEditor(current.id) }
                ) { change -> edit(change) }
                LogPanel(
                    logs = logs,
                    height = logHeight,
                    onCopy = {
                        clipboard.setText(AnnotatedString(logs.joinToString("\n") { "[${it.time}] ${it.message}" }))
                        viewModel.notify("Log copied")
                    },
                    onClear = { TunnelLogs.clear() },
                    onOpen = onOpenLogs
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        // Pinned footer: Connect stays reachable however long the form is.
        if (draft != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StatusLine(tunnel, now, errors)
                ConnectBar(
                    status = tunnel.status,
                    alwaysOn = tunnel.isAlwaysOn,
                    onClick = { connectOrDisconnect() }
                )
            }
        }
    }

    if (pickProtocol) {
        NewProfileDialog(
            onPick = { protocol ->
                pickProtocol = false
                createProfile(protocol)
            },
            onDismiss = { pickProtocol = false }
        )
    }

    val target = draft
    if (confirmDelete && target != null) {
        ConfirmDialog(
            title = "Delete profile?",
            text = "\"${target.name.ifBlank { "Untitled" }}\" will be removed from this device. This cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { viewModel.deleteProfile(target.id) },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun TopBar(
    profile: VpnProfile?,
    profiles: List<VpnProfile>,
    status: ConnectionStatus,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
    onManage: () -> Unit,
    onAdvanced: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var pickerOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val (statusText, statusColor) = when (status) {
        ConnectionStatus.CONNECTED -> "Connected" to scheme.primary
        ConnectionStatus.CONNECTING -> "Connecting" to scheme.tertiary
        ConnectionStatus.DISCONNECTING -> "Disconnecting" to scheme.tertiary
        ConnectionStatus.ERROR -> "Error" to scheme.error
        ConnectionStatus.STOPPED -> "Disconnected" to scheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(role = Role.Button) { pickerOpen = true }
                    .padding(horizontal = 2.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    profile?.name?.ifBlank { "Untitled" } ?: "No profile",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 200.dp)
                )
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = "Switch profile",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }) {
                profiles.forEach { item ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${item.name.ifBlank { "Untitled" }}  ${item.protocol.shortLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (item.id == profile?.id) scheme.primary else scheme.onSurface
                            )
                        },
                        onClick = {
                            pickerOpen = false
                            onSelect(item.id)
                        }
                    )
                }
                DropdownMenuItem(text = { Text("New profile") }, onClick = { pickerOpen = false; onNew() })
                DropdownMenuItem(text = { Text("Manage profiles") }, onClick = { pickerOpen = false; onManage() })
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
        Spacer(Modifier.width(6.dp))
        Text(statusText, style = MaterialTheme.typography.labelMedium, color = statusColor)
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "More actions",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (profile != null) {
                    DropdownMenuItem(text = { Text("Advanced editor") }, onClick = { menuOpen = false; onAdvanced() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuOpen = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Copy share link") }, onClick = { menuOpen = false; onShare() })
                }
                DropdownMenuItem(text = { Text("Paste from clipboard") }, onClick = { menuOpen = false; onPaste() })
                if (profile != null) {
                    DropdownMenuItem(
                        text = { Text("Delete", color = scheme.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
}

private data class BarStyle(
    val label: String,
    val container: Color,
    val content: Color,
    val border: Color,
    val enabled: Boolean
)

@Composable
private fun ConnectBar(status: ConnectionStatus, alwaysOn: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = when {
        alwaysOn -> BarStyle("Managed in Android VPN settings", scheme.surface, scheme.onSurfaceVariant, scheme.outline, false)
        status == ConnectionStatus.CONNECTED -> BarStyle("Disconnect", scheme.surface, scheme.error, scheme.error, true)
        status == ConnectionStatus.CONNECTING -> BarStyle("Connecting. Tap to cancel", scheme.surface, scheme.tertiary, scheme.tertiary, true)
        status == ConnectionStatus.DISCONNECTING -> BarStyle("Disconnecting", scheme.surface, scheme.onSurfaceVariant, scheme.outline, false)
        status == ConnectionStatus.ERROR -> BarStyle("Retry", scheme.primary, scheme.onPrimary, scheme.primary, true)
        else -> BarStyle("Connect", scheme.primary, scheme.onPrimary, scheme.primary, true)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(PanelShape)
            .background(style.container)
            .border(1.dp, style.border, PanelShape)
            .clickable(enabled = style.enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            style.label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = style.content
        )
    }
}

@Composable
private fun StatusLine(tunnel: TunnelSnapshot, now: Long, errors: List<String>) {
    val scheme = MaterialTheme.colorScheme
    val mono = JsonTextStyle.copy(fontSize = 11.sp, lineHeight = 14.sp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        errors.forEach { Text(it, style = mono, color = scheme.error) }
        if (tunnel.status == ConnectionStatus.CONNECTED) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(formatDuration(tunnel.connectedAt, now), style = mono, color = scheme.primary)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.ArrowDownward, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                Text(formatBytes(tunnel.downloadBytes), style = mono, color = scheme.onSurface)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.ArrowUpward, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                Text(formatBytes(tunnel.uploadBytes), style = mono, color = scheme.onSurface)
                Spacer(Modifier.width(6.dp))
                Text(formatLatency(tunnel.latencyMs), style = mono, color = scheme.onSurfaceVariant)
            }
        } else if (tunnel.status == ConnectionStatus.ERROR) {
            tunnel.error?.let { Text(it, style = mono, color = scheme.error) }
        }
    }
}

@Composable
private fun LogPanel(
    logs: List<LogEntry>,
    height: Dp,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onOpen: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val mono = JsonTextStyle.copy(fontSize = 11.sp, lineHeight = 15.sp)
    val shown = remember(logs) { logs.takeLast(200) }
    val listState = rememberLazyListState()
    LaunchedEffect(shown.size, shown.lastOrNull()?.timestamp) {
        if (shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Log",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            LogAction(Icons.Rounded.ContentCopy, "Copy log", onCopy)
            LogAction(Icons.Rounded.DeleteSweep, "Clear log", onClear)
            LogAction(Icons.Rounded.OpenInFull, "Open full log", onOpen)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(PanelShape)
                .background(scheme.surface)
                .border(1.dp, scheme.outline, PanelShape)
                .padding(8.dp)
        ) {
            if (shown.isEmpty()) {
                Text(
                    "No activity yet. Connect to see the handshake and traffic here.",
                    style = mono,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            } else {
                LazyColumn(state = listState) {
                    items(shown) { entry ->
                        val color = when (entry.level.uppercase()) {
                            "ERROR" -> scheme.error
                            "WARN" -> scheme.tertiary
                            else -> scheme.onSurfaceVariant
                        }
                        Text("[${entry.time}] ${entry.message}", style = mono, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogAction(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EmptyState(onNew: () -> Unit, onPaste: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("No profile yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Create a profile (SSH, VLESS, VMess, Trojan or Shadowsocks) and fill it in right on this screen, " +
                "or paste a share link.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GradientButton(text = "New profile", onClick = onNew, icon = Icons.Rounded.Add)
        OutlineButton(text = "Paste from clipboard", onClick = onPaste, fillWidth = true)
    }
}

@Composable
private fun NewProfileDialog(onPick: (VpnProtocol) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(8.dp),
        title = { Text("New profile", style = MaterialTheme.typography.titleMedium) },
        text = {
            ChipChoice(
                options = VpnProtocol.entries,
                selected = null,
                labelFor = { it?.label.orEmpty() },
                enabled = true,
                onSelect = { protocol -> if (protocol != null) onPick(protocol) }
            )
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
