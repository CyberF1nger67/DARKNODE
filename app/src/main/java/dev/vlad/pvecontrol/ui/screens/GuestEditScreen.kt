package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import dev.vlad.pvecontrol.ui.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.GuestDisk
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.components.StatusBadge
import dev.vlad.pvecontrol.ui.formatBytes
import dev.vlad.pvecontrol.ui.formatUptime
import kotlinx.coroutines.launch

private val GUEST_NAME_REGEX = Regex("^[A-Za-z0-9]([A-Za-z0-9._-]{0,61}[A-Za-z0-9])?$")
private val DISK_SIZE_REGEX = Regex("^\\d+[KMGT]?$")
private val VMID_REGEX = Regex("^\\d{3,9}$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestEditScreen(
    session: SessionManager,
    node: String,
    type: String,
    vmid: Int,
    fallbackName: String,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    val vm: GuestEditViewModel = viewModel(
        key = "guest-edit-${session.profile?.id}-$node-$type-$vmid",
        factory = vmFactory { GuestEditViewModel(session, node, type, vmid) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val isQemu = type == "qemu"
    val typeTitle = if (isQemu) "ВМ" else "Контейнер"

    var initialized by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var cores by rememberSaveable { mutableStateOf("1") }
    var sockets by rememberSaveable { mutableStateOf("1") }
    var memory by rememberSaveable { mutableStateOf("512") }
    var swap by rememberSaveable { mutableStateOf("512") }
    var onboot by rememberSaveable { mutableStateOf(false) }
    var protection by rememberSaveable { mutableStateOf(false) }
    var agent by rememberSaveable { mutableStateOf(false) }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }

    var resizeDisk by remember { mutableStateOf<GuestDisk?>(null) }
    var showClone by rememberSaveable { mutableStateOf(false) }
    var showMigrate by rememberSaveable { mutableStateOf(false) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var showNetwork by rememberSaveable { mutableStateOf(false) }
    var showStorage by rememberSaveable { mutableStateOf(false) }
    var storageInitialKey by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onDeleted()
    }

    LaunchedEffect(state.status, state.config) {
        if (!initialized && state.status != null) {
            val draft = GuestConfigDraft.from(state.config, state.status?.name ?: fallbackName)
            name = draft.name
            description = draft.description
            tags = draft.tags
            cores = draft.cores
            sockets = draft.sockets
            memory = draft.memory
            swap = draft.swap
            onboot = draft.onboot
            protection = draft.protection
            agent = draft.agent
            initialized = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = "Параметры",
                subtitle = "$typeTitle $vmid · $node",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { vm.load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && state.status == null -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.load() }
            )

            else -> LazyColumn(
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
                                size = 44.dp,
                                tint = if (isQemu) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    state.status?.name ?: fallbackName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(5.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(state.status?.status ?: "unknown")
                                    Spacer(Modifier.size(8.dp))
                                    Text(
                                        "uptime ${formatUptime(state.status?.uptime ?: 0L)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    "$typeTitle $vmid",
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (state.status?.running == true) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Ядра и память применятся после перезагрузки, если в ВМ не включена горячая замена (hotplug).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(Icons.Default.Tune, size = 34.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(
                                "Основные параметры",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(14.dp))

                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                formError = null
                            },
                            label = { Text(if (isQemu) "Имя ВМ" else "Имя хоста") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Описание (заметки)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = tags,
                            onValueChange = { tags = it },
                            label = { Text("Метки (tags)") },
                            placeholder = { Text("prod, web") },
                            singleLine = true,
                            supportingText = { Text("Через запятую или точку с запятой") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = cores,
                                onValueChange = { cores = it.filter(Char::isDigit).take(3) },
                                label = { Text("Ядра") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = memory,
                                onValueChange = { memory = it.filter(Char::isDigit).take(7) },
                                label = { Text("Память, МБ") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(12.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (isQemu) {
                                OutlinedTextField(
                                    value = sockets,
                                    onValueChange = { sockets = it.filter(Char::isDigit).take(2) },
                                    label = { Text("Сокеты") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                OutlinedTextField(
                                    value = swap,
                                    onValueChange = { swap = it.filter(Char::isDigit).take(7) },
                                    label = { Text("Swap, МБ") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Запускать при старте узла",
                            subtitle = "Параметр onboot",
                            checked = onboot,
                            onCheckedChange = { onboot = it }
                        )
                        SwitchRow(
                            title = "Защита от удаления",
                            subtitle = "Запретить удаление гостя",
                            checked = protection,
                            onCheckedChange = { protection = it }
                        )
                        if (isQemu) {
                            SwitchRow(
                                title = "QEMU guest agent",
                                subtitle = "Обмен данными с гостевыми службами",
                                checked = agent,
                                onCheckedChange = { agent = it }
                            )
                        }

                        formError?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                val coresValue = cores.toIntOrNull()
                                val memoryValue = memory.toIntOrNull()
                                val socketsValue = sockets.toIntOrNull()
                                val swapValue = swap.toIntOrNull()
                                val error = when {
                                    name.isBlank() -> "Укажите имя"
                                    !GUEST_NAME_REGEX.matches(name.trim()) ->
                                        "Имя: латиница, цифры, точка, дефис и подчёркивание"
                                    coresValue == null || coresValue < 1 ->
                                        "Ядра: целое число от 1"
                                    isQemu && (socketsValue == null || socketsValue < 1) ->
                                        "Сокеты: целое число от 1"
                                    memoryValue == null || memoryValue < 16 ->
                                        "Память: целое число от 16 МБ"
                                    !isQemu && (swapValue == null || swapValue < 0) ->
                                        "Swap: целое число от 0 МБ"
                                    else -> null
                                }
                                if (error != null) {
                                    formError = error
                                } else {
                                    formError = null
                                    vm.save(
                                        GuestConfigDraft(
                                            name = name,
                                            description = description,
                                            tags = tags,
                                            cores = cores,
                                            sockets = sockets,
                                            memory = memory,
                                            swap = swap,
                                            onboot = onboot,
                                            protection = protection,
                                            agent = agent
                                        )
                                    )
                                }
                            },
                            enabled = state.busy == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            if (state.busy == "save") {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text("Сохранить параметры", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item {
                    GuestNetworkCard(
                        isQemu = isQemu,
                        config = state.draft,
                        enabled = state.busy == null,
                        onEdit = { showNetwork = true }
                    )
                }

                if (state.disks.isNotEmpty()) {
                    item {
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(Icons.Default.Storage, size = 34.dp)
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    "Диски",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            state.disks.forEachIndexed { index, disk ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = state.busy == null) {
                                            storageInitialKey = disk.key
                                            showStorage = true
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            disk.key,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            buildString {
                                                append("${disk.size}")
                                                disk.storage?.let { append(" · $it") }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { resizeDisk = disk },
                                        enabled = state.busy == null
                                    ) {
                                        Text("Размер")
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    storageInitialKey = null
                                    showStorage = true
                                },
                                enabled = state.busy == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (isQemu) "Мастер дисков и CD/DVD"
                                    else "Мастер дисков и точек монтирования"
                                )
                            }
                        }
                    }
                }

                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(Icons.Default.Build, size = 34.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(
                                "Обслуживание",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Операции выполняются как задачи Proxmox. Прогресс виден на вкладке «Задачи» узла.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))

                        if (state.busy != null && state.busy != "save") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    "Выполняется…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { showClone = true },
                            enabled = state.busy == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Клонировать")
                        }
                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { showMigrate = true },
                            enabled = state.busy == null && state.nodes.size > 1,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Мигрировать на другой узел")
                        }
                        if (state.nodes.size <= 1) {
                            Text(
                                "Для миграции в кластере должен быть второй узел.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { showBackup = true },
                            enabled = state.busy == null && state.backupStorages.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Резервная копия")
                        }
                        if (state.backupStorages.isEmpty()) {
                            Text(
                                "Нет активных хранилищ с содержимым «backup».",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { showDelete = true },
                            enabled = state.busy == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.DeleteForever,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Удалить гостя", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                item {
                    ConfigParamsSection(
                        isQemu = isQemu,
                        config = state.config,
                        draft = state.draft,
                        busy = state.busy != null,
                        onUpdate = vm::updateParam,
                        onDelete = vm::removeParam,
                        onReset = vm::resetDraft,
                        onApply = vm::saveConfig,
                        onEditNetwork = { showNetwork = true },
                        onOpenStorage = { key ->
                            storageInitialKey = key
                            showStorage = true
                        }
                    )
                }
            }
        }
    }

    resizeDisk?.let { disk ->
        ResizeDiskDialog(
            disk = disk,
            busy = state.busy == "resize-${disk.key}",
            onDismiss = { if (state.busy == null) resizeDisk = null },
            onResize = { size ->
                vm.resize(disk.key, size)
                resizeDisk = null
            }
        )
    }

    if (showStorage) {
        GuestStorageDialog(
            isQemu = isQemu,
            config = state.draft,
            storages = state.storages,
            isos = state.isos,
            initialKey = storageInitialKey,
            onDismiss = { showStorage = false },
            onSave = { key, value ->
                vm.updateParam(key, value)
                showStorage = false
                scope.launch {
                    snackbar.showSnackbar(
                        "Диск сохранён в черновике — нажмите «Применить» в разделе «Все параметры»"
                    )
                }
            }
        )
    }

    if (showNetwork) {
        GuestNetworkDialog(
            isQemu = isQemu,
            config = state.draft,
            onDismiss = { showNetwork = false },
            onSave = { updates ->
                updates.forEach { (key, value) -> vm.updateParam(key, value) }
                showNetwork = false
                scope.launch {
                    snackbar.showSnackbar(
                        "Сеть добавлена в черновик — нажмите «Применить» в разделе «Все параметры»"
                    )
                }
            }
        )
    }

    if (showClone) {
        CloneGuestDialog(
            isQemu = isQemu,
            defaultId = state.nextId,
            defaultName = "${name.ifBlank { fallbackName }}-clone",
            busy = state.busy == "clone",
            onDismiss = { if (state.busy == null) showClone = false },
            onClone = { newId, newName, full ->
                vm.clone(newId, newName, full)
                showClone = false
            }
        )
    }

    if (showMigrate) {
        MigrateGuestDialog(
            targets = state.nodes.filter { it != node },
            running = state.status?.running == true,
            isQemu = isQemu,
            busy = state.busy == "migrate",
            onDismiss = { if (state.busy == null) showMigrate = false },
            onMigrate = { target ->
                vm.migrate(target)
                showMigrate = false
            }
        )
    }

    if (showBackup) {
        BackupGuestDialog(
            storages = state.backupStorages,
            busy = state.busy == "backup",
            onDismiss = { if (state.busy == null) showBackup = false },
            onBackup = { storage, mode, compress ->
                vm.backup(storage, mode, compress)
                showBackup = false
            }
        )
    }

    if (showDelete) {
        DeleteGuestDialog(
            name = state.status?.name ?: fallbackName,
            typeTitle = typeTitle,
            vmid = vmid,
            busy = state.busy == "delete",
            onDismiss = { if (state.busy == null) showDelete = false },
            onDelete = {
                vm.delete()
                showDelete = false
            }
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ResizeDiskDialog(
    disk: GuestDisk,
    busy: Boolean,
    onDismiss: () -> Unit,
    onResize: (String) -> Unit
) {
    var size by remember { mutableStateOf(disk.size) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Размер ${disk.key}") },
        text = {
            Column {
                Text(
                    "Текущий размер: ${disk.size}. Уменьшать диск нельзя, только увеличивать.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = size,
                    onValueChange = { input ->
                        size = input.uppercase().filter { c -> c.isDigit() || c in "KMGT" }.take(8)
                        error = null
                    },
                    label = { Text("Новый размер") },
                    placeholder = { Text("40G") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: "Число с суффиксом K/M/G/T, например 40G")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (!DISK_SIZE_REGEX.matches(size)) {
                        error = "Формат: 40G"
                    } else {
                        onResize(size)
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Изменить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}

@Composable
private fun CloneGuestDialog(
    isQemu: Boolean,
    defaultId: Int?,
    defaultName: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onClone: (Int, String, Boolean) -> Unit
) {
    var id by remember { mutableStateOf(defaultId?.toString().orEmpty()) }
    var name by remember { mutableStateOf(defaultName) }
    var full by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Клонировать гостя") },
        text = {
            Column {
                OutlinedTextField(
                    value = id,
                    onValueChange = { input ->
                        id = input.filter(Char::isDigit).take(9)
                        error = null
                    },
                    label = { Text("Новый VMID") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text(if (isQemu) "Имя копии" else "Имя хоста копии") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SwitchRow(
                    title = "Полная копия",
                    subtitle = "Скопировать все диски (иначе — связанный клон)",
                    checked = full,
                    onCheckedChange = { full = it }
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val idValue = id.toIntOrNull()
                    val errorText = when {
                        idValue == null || idValue < 100 || !VMID_REGEX.matches(id) ->
                            "VMID: число от 100"
                        name.isBlank() -> "Укажите имя"
                        !GUEST_NAME_REGEX.matches(name.trim()) ->
                            "Имя: латиница, цифры, точка, дефис и подчёркивание"
                        else -> null
                    }
                    if (errorText != null) error = errorText else onClone(idValue!!, name.trim(), full)
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Клонировать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}

@Composable
private fun MigrateGuestDialog(
    targets: List<String>,
    running: Boolean,
    isQemu: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onMigrate: (String) -> Unit
) {
    var target by remember { mutableStateOf(targets.firstOrNull().orEmpty()) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Мигрировать гостя") },
        text = {
            Column {
                Text(
                    "Узел назначения:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    targets.forEach { node ->
                        FilterChip(
                            selected = target == node,
                            onClick = { target = node },
                            label = { Text(node) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (!running) {
                        "Гость остановлен — миграция пройдёт без простоя."
                    } else if (isQemu) {
                        "ВМ работает: будет выполнена живая миграция."
                    } else {
                        "Контейнер работает: он будет кратко перезапущен на новом узле."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && target.isNotBlank(),
                onClick = { onMigrate(target) }
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Мигрировать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}

@Composable
private fun BackupGuestDialog(
    storages: List<Storage>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onBackup: (String, String, Boolean) -> Unit
) {
    var storage by remember { mutableStateOf(storages.firstOrNull()?.storage.orEmpty()) }
    var mode by remember { mutableStateOf("snapshot") }
    var compress by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Резервная копия") },
        text = {
            Column {
                Text("Хранилище:", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    storages.forEach { item ->
                        FilterChip(
                            selected = storage == item.storage,
                            onClick = { storage = item.storage },
                            label = {
                                Text(
                                    "${item.storage} · ${formatBytes(item.avail)} свободно"
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Режим:", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == "snapshot",
                        onClick = { mode = "snapshot" },
                        label = { Text("Снимок") }
                    )
                    FilterChip(
                        selected = mode == "suspend",
                        onClick = { mode = "suspend" },
                        label = { Text("Пауза") }
                    )
                    FilterChip(
                        selected = mode == "stop",
                        onClick = { mode = "stop" },
                        label = { Text("Стоп") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                SwitchRow(
                    title = "Сжатие zstd",
                    subtitle = if (mode == "stop") "Режим «Стоп» кратко остановит гостя" else "Режим «Снимок» требует поддержки снимков хранилищем",
                    checked = compress,
                    onCheckedChange = { compress = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && storage.isNotBlank(),
                onClick = { onBackup(storage, mode, compress) }
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Запустить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}

@Composable
private fun DeleteGuestDialog(
    name: String,
    typeTitle: String,
    vmid: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    var confirm by remember { mutableStateOf("") }
    val matches = confirm.trim() == vmid.toString()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Удалить гостя?") },
        text = {
            Column {
                Text(
                    "$typeTitle «$name» (VMID $vmid) будет удалён вместе с дисками и записями в заданиях. " +
                        "Действие необратимо.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it.filter(Char::isDigit).take(9) },
                    label = { Text("Введите VMID для подтверждения") },
                    placeholder = { Text(vmid.toString()) },
                    singleLine = true,
                    isError = confirm.isNotBlank() && !matches,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && matches,
                onClick = onDelete
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        "Удалить",
                        color = if (matches) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
        }
    )
}
