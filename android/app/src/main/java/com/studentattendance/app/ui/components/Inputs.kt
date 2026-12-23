package com.studentattendance.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont

/** Lets inputs rendered inside [Field] announce the field's label to accessibility services. */
internal val LocalFieldLabel = compositionLocalOf<String?> { null }

@Composable
fun Field(
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: String? = null,
    content: @Composable () -> Unit,
) {
    val c = AppTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.ink2, modifier = Modifier.padding(bottom = 6.dp))
        CompositionLocalProvider(LocalFieldLabel provides label) {
            content()
        }
        if (error != null) {
            Text(error, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = c.danger, modifier = Modifier.padding(top = 6.dp))
        } else if (hint != null) {
            Text(hint, fontFamily = BodyFont, fontSize = 13.sp, color = c.muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun appFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = AppTheme.colors.ink,
    unfocusedTextColor = AppTheme.colors.ink,
    disabledTextColor = AppTheme.colors.muted,
    focusedContainerColor = AppTheme.colors.surface,
    unfocusedContainerColor = AppTheme.colors.surface,
    disabledContainerColor = AppTheme.colors.surface2,
    errorContainerColor = AppTheme.colors.surface,
    cursorColor = AppTheme.colors.accent,
    focusedBorderColor = AppTheme.colors.accent,
    unfocusedBorderColor = AppTheme.colors.line,
    disabledBorderColor = AppTheme.colors.line,
    errorBorderColor = AppTheme.colors.danger,
    focusedLabelColor = AppTheme.colors.accent,
    unfocusedLabelColor = AppTheme.colors.muted,
    focusedPlaceholderColor = AppTheme.colors.muted.copy(alpha = 0.82f),
    unfocusedPlaceholderColor = AppTheme.colors.muted.copy(alpha = 0.82f),
)

@Composable
fun AppInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 5,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
) {
    val fieldLabel = LocalFieldLabel.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (fieldLabel != null) {
                    Modifier.semantics { contentDescription = fieldLabel }
                } else {
                    Modifier
                },
            ),
        enabled = enabled,
        placeholder = placeholder?.let { { Text(it, fontFamily = BodyFont) } },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = AppTheme.colors.ink),
        shape = RoundedCornerShape(12.dp),
        colors = appFieldColors(),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        isError = isError,
    )
}

@Composable
fun AppPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isError: Boolean = false,
) {
    var visible by remember { mutableStateOf(false) }
    AppInput(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = keyboardOptions.copy(keyboardType = KeyboardType.Password),
        keyboardActions = keyboardActions,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        isError = isError,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                    tint = AppTheme.colors.muted,
                )
            }
        },
    )
}

@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = AppTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onChange,
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, color = c.ink)
            if (description != null) {
                Text(description, fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (c.isDark) c.ink else Color.White,
                checkedTrackColor = c.accent,
                checkedBorderColor = c.accent,
                uncheckedThumbColor = if (c.isDark) c.ink else Color.White,
                uncheckedTrackColor = c.surface2,
                uncheckedBorderColor = c.lineStrong,
            ),
        )
    }
}
