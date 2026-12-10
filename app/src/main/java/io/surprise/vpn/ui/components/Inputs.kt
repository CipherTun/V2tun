package io.surprise.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.surprise.vpn.ui.theme.Aqua
import io.surprise.vpn.ui.theme.Coral
import io.surprise.vpn.ui.theme.JsonTextStyle
import io.surprise.vpn.ui.theme.Violet

@Composable
fun V2TextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingText: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        placeholder = placeholder?.let { { Text(it, color = scheme.onSurfaceVariant.copy(alpha = 0.55f)) } },
        leadingIcon = leadingIcon ?: leadingText?.let {
            { Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.primary) }
        },
        trailingIcon = trailing,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = if (singleLine) 1 else 8,
        isError = isError,
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(6.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = scheme.primary,
            unfocusedBorderColor = scheme.outline,
            focusedContainerColor = scheme.surface,
            unfocusedContainerColor = scheme.surface,
            errorContainerColor = scheme.error.copy(alpha = 0.07f),
            cursorColor = scheme.primary
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> V2Dropdown(
    selected: T,
    options: List<T>,
    label: String,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = labelFor(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            textStyle = MaterialTheme.typography.bodyMedium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = scheme.primary,
                unfocusedBorderColor = scheme.outline,
                focusedContainerColor = scheme.surface,
                unfocusedContainerColor = scheme.surface
            )
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(labelFor(option), style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun V2SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.surface)
            .border(1.dp, scheme.outline, RoundedCornerShape(6.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (selected) SolidColor(scheme.primary.copy(alpha = 0.16f))
                        else SolidColor(Color.Transparent)
                    )
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(index) }
                    )
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun V2SwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/**
 * Numeric setting entered by typing (no slider). The name and signature are kept so existing
 * callers still compile. Only whole numbers inside [valueRange] are committed; an out-of-range
 * entry is outlined in the error colour and reverts to the last valid value when focus leaves.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun V2SliderRow(
    title: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val low = valueRange.start.toInt()
    val high = valueRange.endInclusive.toInt()
    val current = value.toInt()
    var text by remember(current) { mutableStateOf(current.toString()) }
    var hadFocus by remember { mutableStateOf(false) }
    val typed = text.toIntOrNull()
    val valid = typed != null && typed in low..high
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                "Allowed: $low to $high",
                style = MaterialTheme.typography.bodySmall,
                color = if (valid) scheme.onSurfaceVariant else scheme.error
            )
        }
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter(Char::isDigit).take(6)
                text = digits
                digits.toIntOrNull()?.takeIf { it in low..high }?.let { onValueChange(it.toFloat()) }
            },
            enabled = enabled,
            singleLine = true,
            textStyle = JsonTextStyle.copy(color = scheme.onSurface, textAlign = TextAlign.End),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier
                .width(96.dp)
                .onFocusChanged { state ->
                    if (hadFocus && !state.isFocused && !valid) text = current.toString()
                    hadFocus = state.isFocused
                },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(scheme.surface)
                        .border(1.dp, if (valid) scheme.outline else scheme.error, RoundedCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    contentAlignment = Alignment.CenterEnd
                ) { inner() }
            }
        )
    }
}

@Composable
fun JsonEditor(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Int = 360
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.red + scheme.background.green + scheme.background.blue < 1.2f
    val transformation = remember(scheme) {
        JsonHighlightTransformation(
            keyColor = if (dark) Aqua else Color(0xFF007A61),
            stringColor = if (dark) Color(0xFFB8F5D8) else Color(0xFF176B4D),
            numberColor = if (dark) Color(0xFFFFC66B) else Color(0xFF8A5300),
            punctuationColor = scheme.onSurfaceVariant.copy(alpha = 0.65f),
            plainColor = scheme.onSurface
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.surface.copy(alpha = 0.9f))
            .border(1.dp, scheme.outline.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .padding(10.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                "Paste a complete Xray JSON configuration or a single outbound object here…",
                style = JsonTextStyle,
                color = scheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    // The screen itself is vertically scrollable. Keep this
                    // nested editor bounded so Compose never measures a
                    // vertically scrollable child with infinite height.
                    .heightIn(min = minHeight.dp, max = 560.dp)
                    .verticalScroll(rememberScrollState()),
            textStyle = JsonTextStyle.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = transformation,
            maxLines = Int.MAX_VALUE
        )
    }
}

private class JsonHighlightTransformation(
    private val keyColor: Color,
    private val stringColor: Color,
    private val numberColor: Color,
    private val punctuationColor: Color,
    private val plainColor: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val source = text.text
        val out = buildAnnotatedString {
            var i = 0
            while (i < source.length) {
                val c = source[i]
                when {
                    c == '"' -> {
                        val start = i
                        i++
                        while (i < source.length) {
                            if (source[i] == '\\') i += 2 else if (source[i] == '"') {
                                i++
                                break
                            } else i++
                        }
                        var next = i
                        while (next < source.length && source[next].isWhitespace()) next++
                        val isKey = next < source.length && source[next] == ':'
                        withStyle(SpanStyle(color = if (isKey) keyColor else stringColor)) {
                            append(source.substring(start, i.coerceAtMost(source.length)))
                        }
                    }
                    c.isDigit() || (c == '-' && i + 1 < source.length && source[i + 1].isDigit()) -> {
                        val start = i
                        i++
                        while (i < source.length && (source[i].isDigit() || source[i] == '.' || source[i] == 'e' || source[i] == 'E' || source[i] == '+' || source[i] == '-')) i++
                        withStyle(SpanStyle(color = numberColor)) { append(source.substring(start, i)) }
                    }
                    c == '{' || c == '}' || c == '[' || c == ']' || c == ':' || c == ',' -> {
                        withStyle(SpanStyle(color = punctuationColor)) { append(c) }
                        i++
                    }
                    c.isWhitespace() -> {
                        append(c)
                        i++
                    }
                    else -> {
                        val start = i
                        while (i < source.length && !source[i].isWhitespace() && source[i] !in "{}[],:\"") i++
                        withStyle(SpanStyle(color = plainColor, fontWeight = FontWeight.Medium)) {
                            append(source.substring(start, i))
                        }
                    }
                }
            }
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}
