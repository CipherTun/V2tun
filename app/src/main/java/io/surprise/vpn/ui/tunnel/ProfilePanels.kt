package io.surprise.vpn.ui.tunnel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.surprise.vpn.data.model.Security
import io.surprise.vpn.data.model.Transport
import io.surprise.vpn.data.model.VpnProfile
import io.surprise.vpn.data.model.VpnProtocol
import io.surprise.vpn.ui.components.OutlineButton
import io.surprise.vpn.ui.components.SmallActionChip

private val ShadowsocksMethods = listOf(
    "aes-256-gcm",
    "aes-128-gcm",
    "chacha20-ietf-poly1305",
    "xchacha20-ietf-poly1305",
    "2022-blake3-aes-128-gcm",
    "2022-blake3-aes-256-gcm",
    "2022-blake3-chacha20-poly1305"
)
private val Fingerprints = listOf(
    "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq", "random", "randomized"
)
private val FlowChoices = listOf("", "xtls-rprx-vision", "xtls-rprx-vision-udp443")

/**
 * Changes protocol while keeping the form coherent. Username/host and password/UUID mean
 * different things for SSH and Xray protocols, so they are cleared when crossing that line
 * instead of leaking an SSH password into a UUID field (or the reverse).
 */
internal fun VpnProfile.withProtocol(protocol: VpnProtocol): VpnProfile {
    if (protocol == this.protocol) return this
    var next = copy(protocol = protocol)
    val crossing = (protocol == VpnProtocol.SSH) != (this.protocol == VpnProtocol.SSH)
    if (crossing) {
        next = next.copy(secret = "", host = "", sshPrivateKey = "")
        val oldDefault = if (this.protocol == VpnProtocol.SSH) 22 else 443
        val newDefault = if (protocol == VpnProtocol.SSH) 22 else 443
        if (port == oldDefault) next = next.copy(port = newDefault)
    }
    if (protocol != VpnProtocol.SSH) {
        next = next.copy(
            security = when (protocol) {
                VpnProtocol.SHADOWSOCKS -> Security.NONE
                else -> if (next.security == Security.NONE) Security.TLS else next.security
            },
            transport = if (protocol == VpnProtocol.SHADOWSOCKS) Transport.TCP else next.transport,
            flow = if (protocol == VpnProtocol.VLESS) next.flow else ""
        )
    }
    return next
}

internal fun newProfileFor(protocol: VpnProtocol): VpnProfile =
    VpnProfile(name = "New ${protocol.label} profile").withProtocol(protocol)

/** One-line summary shown above the form, in the spirit of DarkTunnel's mode breadcrumb. */
internal fun breadcrumb(draft: VpnProfile): String {
    if (draft.isJsonBacked) return "${draft.protocol.label} · custom JSON"
    val payload = if (draft.sshPayloadEnabled) {
        if (draft.sshRemoteProxy.isNotBlank()) "payload via proxy" else "payload"
    } else null
    val parts = if (draft.protocol == VpnProtocol.SSH) {
        listOfNotNull(
            "SSH",
            payload,
            if (draft.sshTlsEnabled) "TLS" else null,
            if (payload == null && !draft.sshTlsEnabled) "direct" else null
        )
    } else {
        listOfNotNull(draft.protocol.label, draft.transport.label, draft.security.label, payload)
    }
    return parts.joinToString(" · ")
}

/**
 * The editable form for a profile. Each protocol shows only its own fields: SSH never shows
 * UUIDs or transports, and VLESS, VMess, Trojan or Shadowsocks never show SSH accounts.
 */
@Composable
internal fun ProfileForm(
    draft: VpnProfile,
    locked: Boolean,
    errors: List<String>,
    onEditJson: () -> Unit,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ProfileSection(draft, locked, onEdit)
        when {
            draft.isJsonBacked -> JsonBackedSection(draft, onEditJson)
            draft.protocol == VpnProtocol.SSH -> SshSections(draft, locked, errors, onEdit)
            else -> XraySections(draft, locked, errors, onEdit)
        }
    }
}

@Composable
private fun ProfileSection(
    draft: VpnProfile,
    locked: Boolean,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    WbSection(title = "Profile", icon = Icons.Rounded.ManageAccounts) {
        WbPanel {
            WbField(
                label = "Name",
                value = draft.name,
                onValueChange = { value -> onEdit { it.copy(name = value) } },
                enabled = !locked,
                placeholder = "Profile name",
                hint = "Only used to tell your profiles apart."
            )
            if (!draft.isJsonBacked) {
                Hairline()
                PickerRow(
                    label = "Protocol",
                    value = draft.protocol,
                    options = VpnProtocol.entries,
                    labelFor = { it.label },
                    enabled = !locked,
                    onSelect = { protocol -> onEdit { it.withProtocol(protocol) } },
                    descriptionFor = { protocolHelp(it) }
                )
            }
        }
    }
}

private fun protocolHelp(protocol: VpnProtocol): String = when (protocol) {
    VpnProtocol.SSH -> "Encrypted shell tunnel with optional payload and TLS."
    VpnProtocol.VLESS -> "Lightweight Xray protocol. Pairs with TLS or REALITY."
    VpnProtocol.VMESS -> "Original V2Ray protocol with account ID and alter ID."
    VpnProtocol.TROJAN -> "Password based, looks like normal HTTPS traffic."
    VpnProtocol.SHADOWSOCKS -> "Simple encrypted proxy with a password and cipher."
}

private fun flowHelp(flow: String): String? = when (flow) {
    "" -> "No flow control."
    "xtls-rprx-vision" -> "XTLS Vision. Needs TLS or REALITY and a matching server."
    "xtls-rprx-vision-udp443" -> "Vision, and UDP on port 443 is allowed through."
    else -> null
}

private fun transportHelp(transport: Transport): String = when (transport) {
    Transport.TCP -> "Plain TCP stream."
    Transport.WEBSOCKET -> "Works behind most CDNs and HTTP proxies."
    Transport.GRPC -> "HTTP/2 streams. Needs a service name."
    Transport.HTTP2 -> "Multiplexed HTTP/2 over TLS."
    Transport.HTTP_UPGRADE -> "Like WebSocket with less overhead."
    Transport.XHTTP -> "Newer split HTTP transport."
    Transport.MKCP -> "UDP based, tuned for lossy mobile links."
}

@Composable
private fun JsonBackedSection(draft: VpnProfile, onEditJson: () -> Unit) {
    WbSection(title = "Configuration", icon = Icons.Rounded.Dns) {
        WbPanel {
            ReadRow("Protocol", draft.protocol.label)
            Hairline()
            ReadRow("Server", draft.endpoint.ifBlank { "Not set" })
            Hairline()
            ReadRow("Transport", draft.securityLabel)
        }
        Text(
            "This profile runs a hand-written Xray configuration, so its fields are edited as JSON.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlineButton(text = "Edit JSON", onClick = onEditJson, fillWidth = true)
    }
}

// ---------------------------------------------------------------- SSH

@Composable
private fun SshSections(
    draft: VpnProfile,
    locked: Boolean,
    errors: List<String>,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var targetText by remember(draft.id) { mutableStateOf(formatTarget(draft)) }

    WbSection(title = "Method", icon = Icons.Rounded.Tune) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        AnimatedVisibility(visible = draft.sshTlsEnabled) {
            WbPanel {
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
    }

    AnimatedVisibility(visible = draft.sshPayloadEnabled) {
        WbSection(title = "Payload", icon = Icons.Rounded.Inventory2) {
            WbPanel {
                WbField(
                    label = "Custom payload ([crlf] for line breaks, [host] is filled in)",
                    value = draft.sshPayload,
                    onValueChange = { value -> onEdit { it.copy(sshPayload = value) } },
                    enabled = !locked,
                    placeholder = "GET / HTTP/1.1[crlf]Host: [host][crlf][crlf]",
                    mono = true,
                    singleLine = false,
                    minLines = 3,
                    isError = errors.has("payload cannot")
                )
                Hairline()
                WbField(
                    label = "Remote proxy (host:port, optional)",
                    value = draft.sshRemoteProxy,
                    onValueChange = { value -> onEdit { it.copy(sshRemoteProxy = value) } },
                    enabled = !locked,
                    placeholder = "proxy.example.net:8080",
                    keyboardOptions = PlainUri,
                    isError = errors.has("proxy credentials"),
                    hint = "Add user:pass@ before the host if the proxy needs a login."
                )
            }
        }
    }

    WbSection(title = "Account", icon = Icons.Rounded.ManageAccounts) {
        WbPanel {
            WbField(
                label = "SSH host:port",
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
                isError = errors.has("server address", "port"),
                hint = "Host and port, for example ssh.example.net:22 or [2001:db8::1]:22."
            )
            Hairline()
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                WbField(
                    label = "SSH username",
                    value = draft.host,
                    onValueChange = { value -> onEdit { it.copy(host = value) } },
                    modifier = Modifier.weight(1f),
                    enabled = !locked,
                    placeholder = "tunnel-user"
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant))
                WbField(
                    label = "SSH password",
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
            Hairline()
            WbField(
                label = "Private key (optional, used instead of a password)",
                value = draft.sshPrivateKey,
                onValueChange = { value -> onEdit { it.copy(sshPrivateKey = value) } },
                enabled = !locked,
                placeholder = "-----BEGIN OPENSSH PRIVATE KEY-----",
                mono = true,
                singleLine = false,
                minLines = 2,
                isError = errors.has("private key"),
                hint = "Paste the full key text. It is used instead of the password."
            )
            Hairline()
            WbNumberField(
                label = "UDPGW port",
                value = draft.sshUdpGwPort,
                range = 1..65535,
                onValueChange = { value -> onEdit { it.copy(sshUdpGwPort = value) } },
                enabled = !locked,
                hint = "Port of the UDP gateway on your SSH server, usually 7300."
            )
        }
    }
}

internal fun formatTarget(draft: VpnProfile): String = when {
    draft.server.isBlank() -> ""
    draft.server.contains(':') -> "[${draft.server}]:${draft.port}"
    else -> "${draft.server}:${draft.port}"
}

/** Splits "host:port" or "[v6]:port". A missing or unreadable port keeps [fallbackPort]. */
internal fun parseTarget(text: String, fallbackPort: Int): Pair<String, Int> {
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

// ---------------------------------------------------------------- VLESS / VMess / Trojan / Shadowsocks

@Composable
private fun XraySections(
    draft: VpnProfile,
    locked: Boolean,
    errors: List<String>,
    onEdit: ((VpnProfile) -> VpnProfile) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val protocol = draft.protocol
    val isUuid = protocol == VpnProtocol.VLESS || protocol == VpnProtocol.VMESS

    WbSection(title = "Server", icon = Icons.Rounded.Dns) {
        WbPanel {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                WbField(
                    label = "Host",
                    value = draft.server,
                    onValueChange = { value -> onEdit { it.copy(server = value.trim()) } },
                    modifier = Modifier.weight(1f),
                    enabled = !locked,
                    placeholder = "vpn.example.com",
                    keyboardOptions = PlainUri,
                    isError = errors.has("server address"),
                    hint = "IPv4, IPv6 or a domain name."
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant))
                WbNumberField(
                    label = "Port",
                    value = draft.port,
                    range = 1..65535,
                    onValueChange = { value -> onEdit { it.copy(port = value) } },
                    modifier = Modifier.width(150.dp),
                    enabled = !locked
                )
            }
            Hairline()
            WbField(
                label = when (protocol) {
                    VpnProtocol.VLESS -> "UUID"
                    VpnProtocol.VMESS -> "User ID"
                    else -> "Password"
                },
                value = draft.secret,
                onValueChange = { value -> onEdit { it.copy(secret = value) } },
                enabled = !locked,
                placeholder = if (isUuid) "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" else "Server password",
                keyboardOptions = if (isUuid) PlainText else SecretText,
                secret = !isUuid,
                isError = errors.has("uuid", "user id", "the password is required"),
                hint = if (isUuid) "Account ID in UUID form." else "The password set on the server."
            )
            if (protocol == VpnProtocol.VMESS) {
                Hairline()
                WbNumberField(
                    label = "Alter ID",
                    value = draft.alterId,
                    range = 0..65535,
                    onValueChange = { value -> onEdit { it.copy(alterId = value) } },
                    enabled = !locked,
                    hint = "Extra IDs for older servers. Keep 0 unless your provider says otherwise."
                )
            }
            if (protocol == VpnProtocol.SHADOWSOCKS) {
                Hairline()
                PickerRow(
                    label = "Encryption method",
                    value = draft.method,
                    options = (ShadowsocksMethods + draft.method).distinct(),
                    labelFor = { it },
                    enabled = !locked,
                    onSelect = { method -> onEdit { it.copy(method = method) } },
                    hint = "Must match the cipher configured on the server."
                )
            }
            if (protocol == VpnProtocol.VLESS) {
                Hairline()
                PickerRow(
                    label = "Flow",
                    value = draft.flow,
                    options = (FlowChoices + draft.flow).distinct(),
                    labelFor = { it.ifBlank { "None" } },
                    enabled = !locked,
                    onSelect = { flow -> onEdit { it.copy(flow = flow) } },
                    descriptionFor = { flowHelp(it) }
                )
            }
        }
    }

    WbSection(title = "Transport", icon = Icons.Rounded.SwapHoriz) {
        WbPanel {
            PickerRow(
                label = "Network type",
                value = draft.transport,
                options = Transport.entries,
                labelFor = { it.label },
                enabled = !locked,
                onSelect = { transport -> onEdit { it.copy(transport = transport) } },
                hint = transportHelp(draft.transport),
                descriptionFor = { transportHelp(it) }
            )
            when (draft.transport) {
                Transport.WEBSOCKET, Transport.HTTP2, Transport.HTTP_UPGRADE, Transport.XHTTP -> {
                    Hairline()
                    WbField(
                        label = "Path",
                        value = draft.path,
                        onValueChange = { value -> onEdit { it.copy(path = value) } },
                        enabled = !locked,
                        placeholder = "/",
                        keyboardOptions = PlainUri,
                        hint = "Request path the server listens on."
                    )
                    Hairline()
                    WbField(
                        label = "Host header (optional)",
                        value = draft.host,
                        onValueChange = { value -> onEdit { it.copy(host = value) } },
                        enabled = !locked,
                        placeholder = "cdn.example.com",
                        keyboardOptions = PlainUri,
                        hint = "Domain sent in the HTTP Host header, often a CDN name."
                    )
                }
                Transport.GRPC -> {
                    Hairline()
                    WbField(
                        label = "Service name",
                        value = draft.serviceName,
                        onValueChange = { value -> onEdit { it.copy(serviceName = value) } },
                        enabled = !locked,
                        placeholder = "grpc-service",
                        hint = "Must match the gRPC service name on the server."
                    )
                }
                Transport.MKCP, Transport.TCP -> Unit
            }
        }
    }

    WbSection(title = "Transport security", icon = Icons.Rounded.Lock) {
        ChipChoice(
            options = listOf(Security.TLS, Security.REALITY, Security.NONE),
            selected = draft.security,
            labelFor = { it.label },
            enabled = !locked,
            onSelect = { security -> onEdit { it.copy(security = security) } }
        )
        if (draft.security != Security.NONE) {
            WbPanel {
                WbField(
                    label = "Server name (SNI)",
                    value = draft.sni,
                    onValueChange = { value -> onEdit { it.copy(sni = value) } },
                    enabled = !locked,
                    placeholder = "example.com",
                    keyboardOptions = PlainUri,
                    hint = "Leave empty to use the host."
                )
                Hairline()
                PickerRow(
                    label = "uTLS fingerprint",
                    value = draft.fingerprint.ifBlank { "chrome" },
                    options = (Fingerprints + draft.fingerprint.ifBlank { "chrome" }).distinct(),
                    labelFor = { it },
                    enabled = !locked,
                    onSelect = { value -> onEdit { it.copy(fingerprint = value) } },
                    hint = "The browser handshake the connection imitates."
                )
                if (draft.security == Security.REALITY) {
                    Hairline()
                    WbField(
                        label = "REALITY public key",
                        value = draft.publicKey,
                        onValueChange = { value -> onEdit { it.copy(publicKey = value) } },
                        enabled = !locked,
                        placeholder = "Base64 public key",
                        isError = errors.has("public key"),
                        hint = "Provided by the server owner."
                    )
                    Hairline()
                    WbField(
                        label = "Short ID",
                        value = draft.shortId,
                        onValueChange = { value -> onEdit { it.copy(shortId = value) } },
                        enabled = !locked,
                        placeholder = "Short ID"
                    )
                    Hairline()
                    WbField(
                        label = "Spider path",
                        value = draft.spiderX,
                        onValueChange = { value -> onEdit { it.copy(spiderX = value) } },
                        enabled = !locked,
                        placeholder = "/",
                        keyboardOptions = PlainUri
                    )
                }
                if (draft.security == Security.TLS) {
                    Hairline()
                    ToggleRow(
                        title = "Allow insecure certificates",
                        description = "For self-signed test servers only.",
                        checked = draft.allowInsecure,
                        enabled = !locked,
                        onCheckedChange = { value -> onEdit { it.copy(allowInsecure = value) } }
                    )
                }
            }
        }
    }

    WbSection(
        title = "Payload injection",
        icon = Icons.Rounded.Inventory2,
        initiallyExpanded = draft.sshPayloadEnabled
    ) {
        WbPanel {
            ToggleRow(
                title = "Send a custom request through an HTTP proxy first",
                checked = draft.sshPayloadEnabled,
                enabled = !locked,
                onCheckedChange = { value -> onEdit { it.copy(sshPayloadEnabled = value) } }
            )
            AnimatedVisibility(visible = draft.sshPayloadEnabled) {
                Column {
                    Hairline()
                    WbField(
                        label = "Payload proxy (host:port)",
                        value = draft.sshRemoteProxy,
                        onValueChange = { value -> onEdit { it.copy(sshRemoteProxy = value) } },
                        enabled = !locked,
                        placeholder = "proxy.example.net:8080",
                        keyboardOptions = PlainUri,
                        isError = errors.has("proxy"),
                        hint = "Add user:pass@ before the host if the proxy needs a login."
                    )
                    Hairline()
                    WbField(
                        label = "Custom payload",
                        value = draft.sshPayload,
                        onValueChange = { value -> onEdit { it.copy(sshPayload = value) } },
                        enabled = !locked,
                        placeholder = "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf][crlf]",
                        mono = true,
                        singleLine = false,
                        minLines = 3,
                        isError = errors.has("payload cannot"),
                        hint = "Use [crlf] for line breaks. [host_port] is replaced with the server."
                    )
                    Hairline()
                    ToggleRow(
                        title = "TLS to the payload proxy",
                        description = "Only for proxies that require TLS. Separate from the transport security above.",
                        checked = draft.sshTlsEnabled,
                        enabled = !locked,
                        onCheckedChange = { value -> onEdit { it.copy(sshTlsEnabled = value) } }
                    )
                }
            }
        }
    }

    WbSection(title = "Multiplexing", icon = Icons.Rounded.Speed, initiallyExpanded = draft.muxEnabled) {
        WbPanel {
            ToggleRow(
                title = "Mux",
                description = "Carries several streams over one connection. It cuts handshake delay, " +
                    "but can be slower for large downloads or speed tests.",
                checked = draft.muxEnabled,
                enabled = !locked,
                onCheckedChange = { value -> onEdit { it.copy(muxEnabled = value) } }
            )
            AnimatedVisibility(visible = draft.muxEnabled) {
                Column {
                    Hairline()
                    WbNumberField(
                        label = "Concurrency",
                        value = draft.muxConcurrency,
                        range = 1..32,
                        onValueChange = { value -> onEdit { it.copy(muxConcurrency = value) } },
                        enabled = !locked,
                        hint = "How many streams share one connection."
                    )
                }
            }
        }
    }
}
