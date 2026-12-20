package com.studentattendance.app.ui.screens.mark

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Notice

@Composable
internal fun MarkStateDialog(
    dialog: StateDialogInfo?,
    stateError: String?,
    stateReason: String,
    onStateReasonChange: (String) -> Unit,
    stateBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    dialog ?: return

        AlertDialogStyled(
            title = dialog.title,
            onDismiss = onDismiss,
            description = dialog.description,
            content = {
                if (stateError != null) {
                    Notice(stateError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(
                    label = "Reason",
                    hint = "Required. Saved in the audit log.",
                ) {
                    AppInput(
                        value = stateReason,
                        onValueChange = onStateReasonChange,
                        placeholder = when (dialog.status) {
                            "held" -> "e.g. Class was held after all"
                            "holiday" -> "e.g. Public holiday declared by the college"
                            else -> "e.g. Faculty on duty leave"
                        },
                        singleLine = false,
                        minLines = 3,
                        maxLines = 4,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Never mind",
                    onClick = { onDismiss() },
                    variant = ButtonVariant.GHOST,
                    enabled = !stateBusy,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = dialog.confirmLabel,
                    onClick = { onSubmit() },
                    variant = if (dialog.status == "cancelled" || dialog.status == "holiday") ButtonVariant.DANGER else ButtonVariant.PRIMARY,
                    loading = stateBusy,
                )
            },
        )
}
