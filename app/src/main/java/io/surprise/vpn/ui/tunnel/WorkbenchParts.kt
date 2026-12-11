package io.surprise.vpn.ui.tunnel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.surprise.vpn.ui.components.SmallActionChip
import io.surprise.vpn.ui.theme.JsonTextStyle

/*
 * Shared building blocks for the Tunnel screen and the Tools screen. Everything is flat:
 * hairline-bordered panels, label-over-value rows and chip groups, like the DarkTunnel and
 * HTTP Injector reference screens.
 */

internal val PanelShape = RoundedCornerShape(6.dp)

internal val PlainText = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Text
)
internal val PlainUri = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Uri
)
internal val SecretText = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Password
)
internal val NumberOnly = KeyboardOptions(keyboardType = KeyboardType.Number)

internal fun List<String>.has(vararg words: String): Boolean =
    any { error -> words.any { error.contains(it, ignoreCase = true) } }

@Composable
internal fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/** Bordered flat container for a group of rows. */
@Composable
internal fun WbPanel(content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(scheme.surface)
            .border(1.dp, scheme.outline, PanelShape),
        content = content
    )
}

/** Collapsible section: icon, title, hairline and a chevron, as in the HTTP Injector style editor. */
@Composable
internal fun WbSection(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(1.dp).background(scheme.outlineVariant))
            Spacer(Modifier.width(8.dp))
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Single-choice chip group that wraps onto more lines when it has to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipChoice(
    options: List<T>,
    selected: T,
    labelFor: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    FlowRow(
        modifier = Modifier.alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { option ->
            SmallActionChip(
                text = labelFor(option),
                active = option == selected,
                onClick = { if (enabled) onSelect(option) }
            )
        }
    }
}

/** Label-over-value row: the building block of every panel. */
@Composable
internal fun WbField(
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
    isError: Boolean = false,
    hint: String? = null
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
            color = if (isError) scheme.error else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
                            Text(placeholder, style = textStyle, color = scheme.onSurfaceVariant.copy(alpha = 0.45f))
                        }
                        inner()
                    }
                }
            )
            if (secret) {
                IconButton(onClick = { shown = !shown }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (shown) "Hide value" else "Show value",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/**
 * Whole-number field typed with the number keyboard (no sliders). A value outside [range] is
 * flagged in the error colour and is not committed, so the saved profile always stays valid.
 */
@Composable
internal fun WbNumberField(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String? = null
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val typed = text.toIntOrNull()
    WbField(
        label = "$label (${range.first} to ${range.last})",
        value = text,
        onValueChange = { raw ->
            val digits = raw.filter(Char::isDigit).take(6)
            text = digits
            digits.toIntOrNull()?.takeIf { it in range }?.let(onValueChange)
        },
        modifier = modifier,
        enabled = enabled,
        keyboardOptions = NumberOnly,
        isError = typed == null || typed !in range,
        hint = hint
    )
}

@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun ReadRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Text(value, style = JsonTextStyle, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Tap-to-pick row for longer lists: the current value sits under the label and a radio picker
 * opens on tap, optionally with a one-line explanation per option.
 */
@Composable
internal fun <T> PickerRow(
    label: String,
    value: T,
    options: List<T>,
    labelFor: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    descriptionFor: (T) -> String? = { null }
) {
    val scheme = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .clickable(enabled = enabled, role = Role.Button) { open = true }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(
                labelFor(value),
                style = JsonTextStyle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Icon(
            Icons.Rounded.UnfoldMore,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(8.dp),
            title = { Text(label, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        val chosen = option == value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = chosen, role = Role.RadioButton) {
                                    open = false
                                    onSelect(option)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            RadioButton(selected = chosen, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(labelFor(option), style = MaterialTheme.typography.bodyMedium)
                                descriptionFor(option)?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        )
    }
}
