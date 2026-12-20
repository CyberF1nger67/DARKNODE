package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Proxmox node power action. */
enum class NodePowerAction(val command: String, val title: String) {
    Shutdown("shutdown", "Выключить сервер"),
    Reboot("reboot", "Перезагрузить сервер")
}

/**
 * Confirmation for a dangerous node action. Shutting down requires typing
 * the node name as protection against accidental taps.
 */
@Composable
fun NodePowerDialog(
    nodeName: String,
    action: NodePowerAction,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var confirm by remember { mutableStateOf("") }
    val shutdown = action == NodePowerAction.Shutdown
    val matches = !shutdown || confirm.trim() == nodeName

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Icon(
                if (shutdown) Icons.Default.PowerSettingsNew else Icons.Default.RestartAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp)
            )
        },
        title = { Text(if (shutdown) "Выключить сервер?" else "Перезагрузить сервер?") },
        text = {
            Column {
                Text(
                    "Узел «$nodeName» — это сам сервер Proxmox. " +
                        "Все виртуальные машины и контейнеры на нём будут остановлены, " +
                        "а соединение с приложением прервётся.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        if (shutdown) {
                            "После выключения сервер можно включить только физически " +
                                "или через Wake on LAN, если он настроен."
                        } else {
                            "Сервер вернётся в сеть после загрузки — обычно через 1–3 минуты."
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                if (shutdown) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Для подтверждения введите имя узла: $nodeName",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("Имя узла") },
                        placeholder = { Text(nodeName) },
                        singleLine = true,
                        isError = confirm.isNotBlank() && !matches,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (busy) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Отправляем команду…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            val enabled = !busy && matches
            val tint = if (enabled) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            }
            TextButton(
                enabled = enabled,
                onClick = onConfirm
            ) {
                Icon(
                    if (shutdown) Icons.Default.PowerSettingsNew else Icons.Default.RestartAlt,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    if (shutdown) "Выключить" else "Перезагрузить",
                    color = tint,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}
