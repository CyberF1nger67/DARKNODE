package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.vlad.pvecontrol.ui.components.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.Snapshot
import dev.vlad.pvecontrol.ui.components.ConfirmDialog
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LabeledValue
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.MetaChip
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.SectionHeader
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.components.UsageBar
import dev.vlad.pvecontrol.ui.formatBytes
import dev.vlad.pvecontrol.ui.formatDate
import dev.vlad.pvecontrol.ui.formatPercent
import dev.vlad.pvecontrol.ui.formatUptime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestScreen(
    session: SessionManager,
    node: String,
    type: String,
    vmid: Int,
    fallbackName: String,
    onBack: () -> Unit,
    onOpenConsole: () -> Unit,
    onEdit: () -> Unit
) {
    val vm: GuestViewModel = viewModel(
        key = "guest-${session.profile?.id}-$node-$type-$vmid",
        factory = vmFactory { GuestViewModel(session, node, type, vmid) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showCreateSnapshot by rememberSaveable { mutableStateOf(false) }
    var rollbackTarget by remember { mutableStateOf<Snapshot?>(null) }
    var deleteTarget by remember { mutableStateOf<Snapshot?>(null) }
    var stopConfirm by remember { mutableStateOf(false) }
    var rebootConfirm by remember { mutableStateOf(false) }
    var shutdownConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    // The screen refreshes its state automatically while it is open.
    LaunchedEffect(Unit) {
        vm.poll()
        while (true) {
            delay(4_000)
            vm.poll()
        }
    }

    val status = state.status
    val running = status?.running == true
    val isQemu = type == "qemu"
    val title = status?.name ?: fallbackName

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = title,
                subtitle = "${if (isQemu) "ВМ" else "Контейнер"} $vmid · $node",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Параметры")
                    }
                    IconButton(onClick = { vm.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && status == null -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.refresh() }
            )

            status != null -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(
                                if (isQemu) Icons.Default.Computer else Icons.Default.Storage,
                                size = 40.dp,
                                tint = if (isQemu) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(5.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(status.status)
                                    if (status.template) {
                                        Spacer(Modifier.size(6.dp))
                                        MetaChip("шаблон")
                                    }
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "uptime ${formatUptime(status.uptime)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                status.lock?.let {
                                    Text(
                                        "lock: $it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                status.haState?.let {
                                    Text(
                                        "HA: $it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        UsageBar(
                            label = "CPU",
                            used = (status.cpu * 1000).toLong(),
                            total = 1000,
                            detail = formatPercent(status.cpu)
                        )
                        Spacer(Modifier.height(12.dp))
                        UsageBar(
                            label = "Память",
                            used = status.mem,
                            total = status.maxMem,
                            detail = "${formatBytes(status.mem)} / ${formatBytes(status.maxMem)}"
                        )
                        Spacer(Modifier.height(12.dp))
                        UsageBar(
                            label = "Диск",
                            used = status.disk,
                            total = status.maxDisk,
                            detail = "${formatBytes(status.disk)} / ${formatBytes(status.maxDisk)}"
                        )
                        if (running) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NetPill("↓", formatBytes(status.netIn))
                                NetPill("↑", formatBytes(status.netOut))
                            }
                        }
                    }
                }

                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                "Управление",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(12.dp))

                        if (state.busyAction != null) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    "Выполняется команда…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        if (!running) {
                            Button(
                                onClick = { vm.action("start", "Запуск") },
                                enabled = state.busyAction == null && !status.template,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Запустить")
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { shutdownConfirm = true },
                                    enabled = state.busyAction == null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.size(6.dp))
                                    Text("Выключить")
                                }
                                FilledTonalButton(
                                    onClick = { rebootConfirm = true },
                                    enabled = state.busyAction == null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.size(6.dp))
                                    Text("Рестарт")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { stopConfirm = true },
                                enabled = state.busyAction == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Default.Stop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("Остановить принудительно", color = MaterialTheme.colorScheme.error)
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                if (vm.consoleAvailable) {
                                    onOpenConsole()
                                } else {
                                    scope.launch {
                                        snackbar.showSnackbar(
                                            "Консоль доступна только при входе по паролю (не по API-токену)"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Terminal, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Открыть консоль")
                        }
                    }
                }

                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                "Снимки",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.snapshotBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                TextButton(onClick = { showCreateSnapshot = true }) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    Text("Создать")
                                }
                            }
                        }

                        if (state.snapshots.isEmpty()) {
                            Text(
                                "Снимков нет",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            state.snapshots.forEach { snapshot ->
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            snapshot.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            buildString {
                                                append(formatDate(snapshot.snaptime))
                                                if (snapshot.description.isNotBlank()) {
                                                    append(" · ")
                                                    append(snapshot.description)
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { rollbackTarget = snapshot }) {
                                        Icon(
                                            Icons.Default.Restore,
                                            contentDescription = "Откатить",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { deleteTarget = snapshot }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Удалить",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "Конфигурация",
                        badge = state.config.size.toString(),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                item {
                    SectionCard {
                        if (state.config.isEmpty()) {
                            Text(
                                "Нет данных конфигурации",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            state.config.entries.forEachIndexed { index, entry ->
                                LabeledValue(entry.key, entry.value)
                                if (index != state.config.size - 1) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSnapshot) {
        CreateSnapshotDialog(
            isQemu = isQemu,
            busy = state.snapshotBusy,
            onDismiss = { showCreateSnapshot = false },
            onCreate = { name, description, withRam ->
                vm.createSnapshot(name, description, withRam)
                showCreateSnapshot = false
            }
        )
    }

    rollbackTarget?.let { snapshot ->
        ConfirmDialog(
            title = "Откатить к снимку?",
            text = "Состояние «$title» будет возвращено к «${snapshot.name}». Текущие данные будут потеряны.",
            confirmLabel = "Откатить",
            destructive = true,
            onConfirm = {
                vm.rollbackSnapshot(snapshot.name)
                rollbackTarget = null
            },
            onDismiss = { rollbackTarget = null }
        )
    }

    deleteTarget?.let { snapshot ->
        ConfirmDialog(
            title = "Удалить снимок?",
            text = "Снимок «${snapshot.name}» будет удалён.",
            confirmLabel = "Удалить",
            destructive = true,
            onConfirm = {
                vm.deleteSnapshot(snapshot.name)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }

    if (shutdownConfirm) {
        ConfirmDialog(
            title = "Выключить гостя?",
            text = "Будет отправлен корректный запрос на завершение работы «$title».",
            confirmLabel = "Выключить",
            onConfirm = {
                vm.action("shutdown", "Выключение")
                shutdownConfirm = false
            },
            onDismiss = { shutdownConfirm = false }
        )
    }

    if (rebootConfirm) {
        ConfirmDialog(
            title = "Перезагрузить гостя?",
            text = "«$title» будет перезагружен.",
            confirmLabel = "Перезагрузить",
            onConfirm = {
                vm.action("reboot", "Перезагрузка")
                rebootConfirm = false
            },
            onDismiss = { rebootConfirm = false }
        )
    }

    if (stopConfirm) {
        ConfirmDialog(
            title = "Принудительно остановить?",
            text = "Это аналог выдёргивания питания: несохранённые данные могут быть потеряны.",
            confirmLabel = "Остановить",
            destructive = true,
            onConfirm = {
                vm.action("stop", "Остановка")
                stopConfirm = false
            },
            onDismiss = { stopConfirm = false }
        )
    }
}

@Composable
private fun NetPill(arrow: String, value: String) {
    Row(
        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            arrow,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CreateSnapshotDialog(
    isQemu: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, withRam: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var withRam by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Новый снимок") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Имя снимка") },
                    placeholder = { Text("before-update") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = if (error != null) {
                        { Text(error!!) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Описание (необязательно)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isQemu) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Сохранить ОЗУ",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "Снимок будет включать состояние памяти",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = withRam, onCheckedChange = { withRam = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        name.isBlank() -> error = "Укажите имя"
                        !name.matches(Regex("^[A-Za-z0-9_-]+$")) ->
                            error = "Только латиница, цифры, дефис и подчёркивание"
                        else -> onCreate(name.trim(), description.trim(), withRam)
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Создать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}
