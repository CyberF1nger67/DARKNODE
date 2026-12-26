package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.vlad.pvecontrol.data.model.ScheduledShutdown
import dev.vlad.pvecontrol.ui.components.Button
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import dev.vlad.pvecontrol.ui.components.TextButton
import dev.vlad.pvecontrol.ui.formatDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun LocalDate.toUtcDateMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun utcDateMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

private fun defaultScheduleTime(): Pair<LocalDate, Int> {
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val today = now.atZone(zone).toLocalDate()
    val todayAt23 = today.atTime(23, 0).atZone(zone).toInstant()
    return if (todayAt23.isAfter(now.plusSeconds(60))) {
        today to 23
    } else {
        today.plusDays(1) to 23
    }
}

/**
 * Creates a shutdown timer directly on the Proxmox node via SSH (systemd).
 * The timer then lives on the server and fires even if the phone is off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeShutdownDialog(
    nodeName: String,
    active: ScheduledShutdown?,
    busy: Boolean,
    sshReady: Boolean,
    onDismiss: () -> Unit,
    onSchedule: (Long) -> Unit,
    onCancelSchedule: (ScheduledShutdown) -> Unit,
    onRefresh: () -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val initial = remember { defaultScheduleTime() }
    var selectedDate by remember { mutableStateOf(initial.first) }
    var selectedHour by remember { mutableIntStateOf(initial.second) }
    var selectedMinute by remember { mutableIntStateOf(0) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(nodeName) { onRefresh() }

    val triggerAt = remember(selectedDate, selectedHour, selectedMinute, zone) {
        selectedDate
            .atTime(selectedHour, selectedMinute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }
    val inFuture = triggerAt > System.currentTimeMillis() + 1_000L

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Icon(
                Icons.Default.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = { Text("Таймер выключения") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Узел «$nodeName» выключится в заданное время. Таймер создаётся " +
                        "на сервере Proxmox и сработает, даже если телефон выключен " +
                        "или недоступен.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        "В назначенное время узел остановит все виртуальные машины " +
                            "и контейнеры и выключится. Включить его после этого можно " +
                            "физически или через Wake on LAN.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }

                if (!sshReady) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Text(
                            "Для создания таймера на сервере нужен профиль с входом " +
                                "root@pam по паролю и доступный SSH (порт 22).",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (active != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                "Таймер уже установлен на сервере",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                formatDate(active.plannedAt),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = { onCancelSchedule(active) },
                                enabled = !busy
                            ) {
                                Text("Отменить таймер")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    if (active != null) "Новое время выключения" else "Выберите дату и время",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(selectedDate.format(DATE_FORMAT))
                    }
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            String.format(
                                Locale.getDefault(),
                                "%02d:%02d",
                                selectedHour,
                                selectedMinute
                            )
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Сервер выключится: ${formatDate(triggerAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inFuture) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                if (!inFuture) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Выберите время в будущем.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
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
                            "Связываемся с сервером по SSH…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSchedule(triggerAt) },
                enabled = !busy && inFuture && sshReady
            ) {
                Icon(
                    Icons.Default.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(6.dp))
                Text(if (active != null) "Перенести" else "Установить таймер")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Закрыть") }
        }
    )

    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate.toUtcDateMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let {
                            selectedDate = utcDateMillisToLocalDate(it)
                        }
                        showDatePicker = false
                    }
                ) { Text("ОК") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Отмена") }
            }
        ) {
            DatePicker(state = dateState, showModeToggle = false)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = selectedHour,
            initialMinute = selectedMinute,
            is24Hour = true
        )
        Dialog(
            onDismissRequest = { showTimePicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Время выключения",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(12.dp))
                    TimePicker(state = timeState)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showTimePicker = false }) {
                            Text("Отмена")
                        }
                        Spacer(Modifier.size(4.dp))
                        TextButton(
                            onClick = {
                                selectedHour = timeState.hour
                                selectedMinute = timeState.minute
                                showTimePicker = false
                            }
                        ) {
                            Text("ОК")
                        }
                    }
                }
            }
        }
    }
}
