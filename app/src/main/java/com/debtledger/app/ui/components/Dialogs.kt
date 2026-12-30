package com.debtledger.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.debtledger.app.ui.theme.AppShapes
import com.debtledger.app.ui.theme.Dimens
import com.debtledger.app.ui.theme.Spacing

/** compact=true: نافذة أصغر (ارتفاع أقصى 392dp، عرض 84%، مسافات وخطوط أصغر). */
@Composable
fun CenterDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = (if (compact) {
                modifier.widthIn(max = Dimens.dialogMaxWidth).fillMaxWidth(0.84f).heightIn(max = 392.dp)
            } else {
                modifier.fillMaxWidth().padding(horizontal = Spacing.lg).widthIn(max = Dimens.dialogMaxWidth).heightIn(max = 560.dp)
            }),
            shape = AppShapes.Dialog,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = Dimens.elevation,
        ) {
            Column(Modifier.padding(if (compact) Spacing.md else Spacing.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = if (compact) Modifier.size(36.dp) else Modifier) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                    Text(
                        title,
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    )
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(top = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(if (compact) Spacing.sm else Spacing.md),
                ) { content() }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    CenterDialog(title = title, onDismiss = onDismiss) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            AppButton(
                confirmText, onConfirm, Modifier.weight(1f),
                kind = if (destructive) ButtonKind.Debt else ButtonKind.Primary,
            )
            AppButton(cancelText, onDismiss, Modifier.weight(1f), kind = ButtonKind.Outline)
        }
    }
}
