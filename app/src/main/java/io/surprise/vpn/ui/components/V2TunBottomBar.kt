package io.surprise.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class V2TunNavItem(val route: String, val label: String, val icon: ImageVector)

val v2TunNavItems = listOf(
    V2TunNavItem("dashboard", "Tunnel", Icons.Rounded.Terminal),
    V2TunNavItem("configs", "Profiles", Icons.Rounded.Dns),
    V2TunNavItem("tools", "Tools", Icons.Rounded.Build),
    V2TunNavItem("settings", "Settings", Icons.Rounded.Settings)
)

@Composable
fun V2TunBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.background)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline))
        Row(modifier = Modifier.fillMaxWidth().height(52.dp)) {
            v2TunNavItems.forEach { item ->
                // The full log screen is reached from the Tunnel tab, so it keeps that tab highlighted.
                val selected = currentRoute == item.route ||
                    (item.route == "dashboard" && currentRoute == "logs")
                val tint by animateColorAsState(
                    if (selected) scheme.primary else scheme.onSurfaceVariant,
                    tween(160), label = "navTint"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // Tab role + selected state so screen readers announce the active tab.
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onNavigate(item.route) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.34f)
                            .height(2.dp)
                            .background(if (selected) scheme.primary else Color.Transparent)
                    )
                    Spacer(Modifier.weight(1f))
                    // Decorative: the visible label already names the tab.
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(item.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = tint)
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
