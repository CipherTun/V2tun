package io.surprise.vpn.ui.tunnel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import io.surprise.vpn.data.model.ConnectionStatus
import io.surprise.vpn.data.model.VpnProfile
import io.surprise.vpn.data.model.VpnProtocol
import io.surprise.vpn.ui.components.ConfirmDialog
import io.surprise.vpn.ui.components.GradientButton
import io.surprise.vpn.ui.components.OutlineButton
import io.surprise.vpn.ui.components.SmallActionChip
import io.surprise.vpn.ui.theme.JsonTextStyle
import io.surprise.vpn.util.formatBytes
import io.surprise.vpn.util.formatDuration
import io.surprise.vpn.util.formatLatency
import kotlinx.coroutines.delay

private val PanelShape = RoundedCornerShape(6.dp)

private val PlainText = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Text
)
private val PlainUri = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Uri
)
private val SecretText = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Password
)

private fun List<String>.has(vararg words: String): Boolean =
    any { error -> words.any { error.contains(it, ignoreCase = true) } }

/**
 * The Tunnel screen: edit the active profile, connect and watch the log without leaving the page.
 *
 * Edits autosave quietly after a short pause and are locked while a tunnel is running, so there
 * is no separate editor to open for everyday changes. Rarely used options (UDPGW port, private
 * key, raw JSON) stay in the advanced editor.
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

    fun newSshProfile() {
        flush()
        viewModel.saveProfile(VpnProfile(name = "New SSH profile", protocol = VpnProtocol.SSH, port = 22))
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
                if (current.protocol == VpnProtocol.SSH && !current.isJsonBacked) {
                    val result = XrayConfigFactory.validate(current, settings)
                    if (!result.isValid) {
                        errors = result.errors
                        return
                    }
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
            onNew = { newSshProfile() },
            onManage = onOpenProfiles,
            onAdvanced = { draft?.let { flush(); onAdvancedEditor(it.id) } },
            onDuplicate = { draft?.let { flush(); viewModel.duplicateProfile(it.id) } },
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
                EmptyState(onNew = { newSshProfile() }, onPaste = { pasteFromClipboard() })
            } else {
                ModeStrip(current, locked) { change -> edit(change) }
                if (current.protocol == VpnProtocol.SSH && !current.isJsonBacked) {
                    SshPanel(current, locked, errors) { change -> edit(change) }
                } else {
                    SummaryPanel(current, onAdvanced = { onAdvancedEditor(current.id) })
                }
                ConnectBar(
                    status = tunnel.status,
                    alwaysOn = tunnel.isAlwaysOn,
                    onClick = { connectOrDisconnect() }
                )
                StatusLine(tunnel, now, errors)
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
                DropdownMenuItem(text = { Text("New SSH profile") }, onClick = { pickerOpen = false; onNew() })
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

@Composable
private fun ModeStrip(
    draft: VpnProfile,
    locked: Boolean,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    val ssh = draft.protocol == VpnProtocol.SSH && !draft.isJsonBacked
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            breadcrumb(draft),
            style = JsonTextStyle.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (ssh) {
            Row(
                modifier = Modifier.alpha(if (locked) 0.5f else 1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallActionChip(
                    text = "Payload",
                    active = draft.sshPayloadEnabled,
                    onClick = { if (!locked) onEdit { it.copy(sshPayloadEnabled = !it.sshPayloadEnabled) } }
                )
                SmallActionChip(
                    text = "TLS",
                    active = draft.sshTlsEnabled,
                    onClick = { if (!locked) onEdit { it.copy(sshTlsEnabled = !it.sshTlsEnabled) } }
                )
                SmallActionChip(
                    text = "Fast open",
                    active = draft.sshTcpFastOpen,
                    onClick = { if (!locked) onEdit { it.copy(sshTcpFastOpen = !it.sshTcpFastOpen) } }
                )
            }
        }
    }
}

private fun breadcrumb(draft: VpnProfile): String {
    if (draft.protocol != VpnProtocol.SSH || draft.isJsonBacked) {
        return "${draft.protocol.label} · ${draft.securityLabel}"
    }
    val mode = buildString {
        append(if (draft.sshPayloadEnabled) "Payload" else "Direct")
        if (draft.sshTlsEnabled) append(" + TLS")
    }
    val route = if (draft.sshPayloadEnabled && draft.sshRemoteProxy.isNotBlank()) "via proxy" else "direct to target"
    return "SSH · $mode · $route"
}

@Composable
private fun SshPanel(
    draft: VpnProfile,
    locked: Boolean,
    errors: List<String>,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var targetText by remember(draft.id) { mutableStateOf(formatTarget(draft)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(scheme.surface)
            .border(1.dp, scheme.outline, PanelShape)
    ) {
        WbField(
            label = "Name",
            value = draft.name,
            onValueChange = { value -> onEdit { it.copy(name = value) } },
            enabled = !locked,
            placeholder = "Profile name"
        )
        Hairline()
        WbField(
            label = "Target (host:port)",
            value = targetText,
            onValueChange = { value ->
                targetText = value
                onEdit { current ->
                    val (host, port) = parseTarget(value, current.port)
                    current.copy(server = host, port = port)
                }
            },
            enabled = !locked,
            placeholder = "ssh.example.net:22",
            keyboardOptions = PlainUri,
            isError = errors.has("server address", "port")
        )
        Hairline()
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            WbField(
                label = "Username",
                value = draft.host,
                onValueChange = { value -> onEdit { it.copy(host = value) } },
                modifier = Modifier.weight(1f),
                enabled = !locked,
                placeholder = "tunnel-user"
            )
            Box(Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant))
            WbField(
                label = "Password",
                value = draft.secret,
                onValueChange = { value -> onEdit { it.copy(secret = value) } },
                modifier = Modifier.weight(1f),
                enabled = !locked,
                placeholder = "password",
                keyboardOptions = SecretText,
                secret = true,
                isError = errors.has("password or private key")
            )
        }
        AnimatedVisibility(visible = draft.sshPayloadEnabled) {
            Column {
                Hairline()
                WbField(
                    label = "Proxy (host:port, optional)",
                    value = draft.sshRemoteProxy,
                    onValueChange = { value -> onEdit { it.copy(sshRemoteProxy = value) } },
                    enabled = !locked,
                    placeholder = "proxy.example.net:8080",
                    keyboardOptions = PlainUri,
                    isError = errors.has("proxy credentials")
                )
            }
        }
        AnimatedVisibility(visible = draft.sshTlsEnabled) {
            Column {
                Hairline()
                WbField(
                    label = "SNI (blank uses the target host)",
                    value = draft.sni,
                    onValueChange = { value -> onEdit { it.copy(sni = value) } },
                    enabled = !locked,
                    placeholder = "cdn.example.com",
                    keyboardOptions = PlainUri
                )
            }
        }
        AnimatedVisibility(visible = draft.sshPayloadEnabled) {
            Column {
                Hairline()
                WbField(
                    label = "Payload ([crlf] for line breaks, [host] is filled in)",
                    value = draft.sshPayload,
                    onValueChange = { value -> onEdit { it.copy(sshPayload = value) } },
                    enabled = !locked,
                    placeholder = "GET / HTTP/1.1[crlf]Host: [host][crlf][crlf]",
                    mono = true,
                    singleLine = false,
                    minLines = 3,
                    isError = errors.has("payload cannot")
                )
            }
        }
    }
}

private fun formatTarget(draft: VpnProfile): String = when {
    draft.server.isBlank() -> ""
    draft.server.contains(':') -> "[${draft.server}]:${draft.port}"
    else -> "${draft.server}:${draft.port}"
}

/** Splits "host:port" or "[v6]:port". A missing or unreadable port keeps [fallbackPort]. */
private fun parseTarget(text: String, fallbackPort: Int): Pair<String, Int> {
    val value = text.trim()
    if (value.startsWith("[")) {
        val end = value.indexOf(']')
        if (end > 0) {
            val host = value.substring(1, end)
            val port = value.substring(end + 1).removePrefix(":").toIntOrNull()
            return host to (port ?: fallbackPort)
        }
    }
    val colon = value.lastIndexOf(':')
    if (colon > 0 && value.indexOf(':') == colon) {
        val tail = value.substring(colon + 1)
        val port = tail.toIntOrNull()
        if (port != null) return value.substring(0, colon) to port
        if (tail.isEmpty()) return value.substring(0, colon) to fallbackPort
    }
    return value to fallbackPort
}

@Composable
private fun SummaryPanel(draft: VpnProfile, onAdvanced: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PanelShape)
                .background(scheme.surface)
                .border(1.dp, scheme.outline, PanelShape)
        ) {
            ReadRow("Protocol", draft.protocol.label)
            Hairline()
            ReadRow("Server", draft.endpoint.ifBlank { "Not set" })
            Hairline()
            ReadRow("Transport", draft.securityLabel)
        }
        OutlineButton(text = "Edit configuration", onClick = onAdvanced, fillWidth = true)
    }
}

@Composable
private fun ReadRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Text(value, style = JsonTextStyle, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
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
            "Create an SSH profile and fill in the target, account and payload right on this screen, " +
                "or paste a vless://, vmess://, trojan:// or ss:// link.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GradientButton(text = "New SSH profile", onClick = onNew, icon = Icons.Rounded.Add)
        OutlineButton(text = "Paste from clipboard", onClick = onPaste, fillWidth = true)
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/** Label-over-value row: the building block of the workbench panel. */
@Composable
private fun WbField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
    mono: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = PlainText,
    secret: Boolean = false,
    isError: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    val textStyle = (if (mono) JsonTextStyle else MaterialTheme.typography.bodyMedium).copy(color = scheme.onSurface)
    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.55f)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) scheme.error else scheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                minLines = minLines,
                textStyle = textStyle,
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = keyboardOptions,
                visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.weight(1f).padding(top = 2.dp),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = textStyle,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                        inner()
                    }
                }
            )
            if (secret) {
                IconButton(onClick = { shown = !shown }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (shown) "Hide password" else "Show password",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
