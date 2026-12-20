package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.model.StorageContent
import dev.vlad.pvecontrol.ui.components.TextButton

private val STORAGE_QEMU_DISK_REGEX = Regex("^(scsi|virtio|sata|ide)\\d+$")
private val STORAGE_LXC_MP_REGEX = Regex("^mp\\d+$")
private val STORAGE_SIZE_REGEX = Regex("^\\d+$")

private val QEMU_CACHE_OPTIONS = listOf(
    "" to "По умолчанию",
    "none" to "none — без кэша",
    "writeback" to "writeback — быстрый",
    "writethrough" to "writethrough — надёжный",
    "unsafe" to "unsafe — опасный режим",
    "directsync" to "directsync — синхронный"
)

/** Parameter key handled by the disk and mount point wizard. */
fun isStorageConfigKey(key: String, isQemu: Boolean): Boolean =
    if (isQemu) {
        STORAGE_QEMU_DISK_REGEX.matches(key)
    } else {
        key == "rootfs" || STORAGE_LXC_MP_REGEX.matches(key)
    }

private data class ParsedDisk(
    val base: String,
    val options: LinkedHashMap<String, String>
) {
    val storage: String get() = base.substringBefore(':')
    val isBindMount: Boolean get() = base.startsWith("/")
    val isCdRom: Boolean get() = options["media"] == "cdrom"
    val sizeText: String
        get() = options["size"] ?: base.substringAfter(':', "").ifBlank { "—" }
}

private fun parseDiskValue(raw: String): ParsedDisk {
    val parts = raw.split(',')
    val base = parts.firstOrNull().orEmpty().trim()
    val options = LinkedHashMap<String, String>()
    parts.drop(1).forEach { part ->
        val idx = part.indexOf('=')
        if (idx > 0) {
            options[part.substring(0, idx).trim().lowercase()] = part.substring(idx + 1).trim()
        }
    }
    return ParsedDisk(base, options)
}

private fun buildDiskValue(base: String, options: Map<String, String>): String {
    if (options.isEmpty()) return base
    return base + "," + options.entries.joinToString(",") { "${it.key}=${it.value}" }
}

private fun diskKeys(config: Map<String, String>, isQemu: Boolean): List<String> =
    config.keys
        .filter { isStorageConfigKey(it, isQemu) }
        .sortedWith(
            compareBy<String> { key ->
                when {
                    isQemu && key.startsWith("scsi") -> 0
                    isQemu && key.startsWith("virtio") -> 1
                    isQemu && key.startsWith("sata") -> 2
                    isQemu && key.startsWith("ide") -> 3
                    key == "rootfs" -> 0
                    else -> 1
                }
            }.thenBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        )

private fun MutableMap<String, String>.applyFlag(
    key: String,
    enabled: Boolean,
    defaultValue: Boolean
) {
    if (enabled == defaultValue) remove(key) else put(key, if (enabled) "1" else "0")
}

private fun storageKindFor(isQemu: Boolean): String = if (isQemu) "images" else "rootdir"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageDropdownField(
    value: String,
    label: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supportingText: String? = null,
    placeholder: String = "Нет доступных вариантов"
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == value }?.second
    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedLabel ?: value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            placeholder = { if (options.isEmpty()) Text(placeholder) },
            supportingText = if (supportingText != null) {
                { Text(supportingText) }
            } else {
                null
            },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (optionValue, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = {
                        onSelect(optionValue)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun isIsoValue(parsed: ParsedDisk): Boolean {
    val base = parsed.base
    return parsed.isCdRom ||
        base.contains(":iso/") ||
        base.endsWith(".iso", ignoreCase = true)
}

/**
 * Human-friendly disk and mount point wizard: choose storage, size,
 * path, ISO, and common options without manually editing a Proxmox configuration string.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestStorageDialog(
    isQemu: Boolean,
    config: Map<String, String>,
    storages: List<Storage>,
    isos: List<StorageContent>,
    initialKey: String? = null,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    val existingKeys = remember(config, isQemu) { diskKeys(config, isQemu) }
    val usedKeys = remember(config) { config.keys.toSet() }

    val freeKeys = remember(usedKeys, isQemu) {
        if (isQemu) {
            listOf("scsi", "virtio", "sata", "ide").flatMap { bus ->
                (0..15).map { "$bus$it" }
            }.filter { it !in usedKeys }
        } else {
            (0..15).map { "mp$it" }.filter { it !in usedKeys }
        }
    }

    val startWithNew = existingKeys.isEmpty() ||
        (initialKey != null && initialKey !in existingKeys && initialKey in freeKeys)

    var isNew by remember { mutableStateOf(startWithNew) }
    var selectedKey by remember {
        mutableStateOf(
            when {
                startWithNew -> ""
                initialKey != null && initialKey in existingKeys -> initialKey
                else -> existingKeys.firstOrNull().orEmpty()
            }
        )
    }
    var newKey by remember {
        mutableStateOf(
            when {
                initialKey != null && initialKey in freeKeys -> initialKey
                else -> freeKeys.firstOrNull().orEmpty()
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    val rawValue = if (isNew) "" else config[selectedKey].orEmpty()
    val parsed = remember(selectedKey, rawValue) { parseDiskValue(rawValue) }
    val isRootfs = !isNew && selectedKey == "rootfs"
    val existingCdRom = !isNew && isIsoValue(parsed)

    val volumeStorages = remember(storages, isQemu) {
        storages.filter { it.active && it.hasContent(storageKindFor(isQemu)) }
    }

    // ── New disk fields ─────────────────────────────────────────────────
    var newStorage by remember {
        mutableStateOf(
            (volumeStorages.firstOrNull { it.storage == "local-lvm" }
                ?: volumeStorages.firstOrNull())?.storage.orEmpty()
        )
    }
    var newSize by remember { mutableStateOf(if (isQemu) "32" else "8") }
    var newBindMount by remember { mutableStateOf(false) }
    var newHostPath by remember { mutableStateOf("") }
    var newMpPath by remember(newKey, isNew) {
        mutableStateOf(if (newKey.isNotBlank()) "/mnt/$newKey" else "/mnt/data")
    }
    var newCdRom by remember { mutableStateOf(false) }
    var newIso by remember { mutableStateOf(isos.firstOrNull()?.volid.orEmpty()) }
    var newCache by remember { mutableStateOf("") }
    var newDiscard by remember { mutableStateOf(false) }
    var newSsd by remember { mutableStateOf(false) }
    var newIothread by remember { mutableStateOf(false) }
    var newReadOnly by remember { mutableStateOf(false) }
    var newBackup by remember { mutableStateOf(true) }
    var newQuota by remember { mutableStateOf(true) }
    var newReplicate by remember { mutableStateOf(true) }
    var newShared by remember { mutableStateOf(false) }

    // ── Existing disk fields ────────────────────────────────────────────
    var existingIso by remember(selectedKey, rawValue) {
        mutableStateOf(if (existingCdRom) parsed.base else "")
    }
    var existingCache by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["cache"].orEmpty())
    }
    var existingDiscard by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["discard"] == "on")
    }
    var existingSsd by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["ssd"] == "1")
    }
    var existingIothread by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["iothread"] == "1")
    }
    var existingReadOnly by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["ro"] == "1")
    }
    var existingMpPath by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["mp"].orEmpty())
    }
    var existingBackup by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["backup"] != "0")
    }
    var existingQuota by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["quota"] != "0")
    }
    var existingReplicate by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["replicate"] != "0")
    }
    var existingShared by remember(selectedKey, rawValue) {
        mutableStateOf(parsed.options["shared"] == "1")
    }

    val isoOptions = remember(isos) {
        isos.map { it.volid to "${it.fileName} (${it.storage})" }
    }

    fun selectExisting(key: String) {
        isNew = false
        selectedKey = key
        error = null
    }

    fun selectNew() {
        isNew = true
        selectedKey = ""
        error = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isQemu) "Диски ВМ" else "Диски и точки монтирования") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Выберите хранилище, размер и параметры — строка конфигурации соберётся сама.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                if (existingKeys.isNotEmpty() || freeKeys.isNotEmpty()) {
                    Text(
                        "Диск или точка",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        existingKeys.forEach { key ->
                            FilterChip(
                                selected = !isNew && selectedKey == key,
                                onClick = { selectExisting(key) },
                                label = { Text(key) }
                            )
                        }
                        if (freeKeys.isNotEmpty()) {
                            FilterChip(
                                selected = isNew,
                                onClick = { selectNew() },
                                label = {
                                    Text(if (isQemu) "+ Добавить диск" else "+ Добавить mp")
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                if (isNew) {
                    if (isQemu) {
                        Text(
                            "Размещение",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !newCdRom,
                                onClick = {
                                    newCdRom = false
                                    error = null
                                    if (newKey.isBlank() || newKey.startsWith("ide")) {
                                        newKey = freeKeys.firstOrNull { it.startsWith("scsi") }
                                            ?: freeKeys.firstOrNull { !it.startsWith("ide") }
                                            ?: newKey
                                    }
                                },
                                label = { Text("Диск") }
                            )
                            FilterChip(
                                selected = newCdRom,
                                onClick = {
                                    newCdRom = true
                                    error = null
                                    if (!newKey.startsWith("ide")) {
                                        newKey = if ("ide2" in freeKeys) {
                                            "ide2"
                                        } else {
                                            freeKeys.firstOrNull { it.startsWith("ide") } ?: newKey
                                        }
                                    }
                                },
                                enabled = isos.isNotEmpty(),
                                label = { Text("CD/DVD (ISO)") }
                            )
                        }
                        if (isos.isEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "ISO-образы не найдены в хранилищах узла.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))

                        if (newCdRom) {
                            StorageDropdownField(
                                value = newIso,
                                label = "ISO-образ",
                                options = isoOptions,
                                onSelect = { newIso = it; error = null },
                                placeholder = "ISO-образы не найдены"
                            )
                        } else {
                            Text(
                                "Шина и слот",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            StorageDropdownField(
                                value = newKey,
                                label = "Шина и слот",
                                options = freeKeys.map { key ->
                                    val bus = key.takeWhile(Char::isLetter)
                                    key to "$key · ${bus.uppercase()}"
                                },
                                onSelect = { newKey = it; error = null }
                            )
                            Spacer(Modifier.height(10.dp))
                            StorageDropdownField(
                                value = newStorage,
                                label = "Хранилище",
                                options = volumeStorages.map {
                                    it.storage to "${it.storage} · ${it.type}"
                                },
                                onSelect = { newStorage = it; error = null },
                                placeholder = "Нет хранилищ с поддержкой дисков"
                            )
                            if (volumeStorages.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Нет активного хранилища с содержимым «images».",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = newSize,
                                onValueChange = {
                                    newSize = it.filter(Char::isDigit).take(6)
                                    error = null
                                },
                                label = { Text("Размер, ГБ") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            StorageDropdownField(
                                value = newCache,
                                label = "Кэш",
                                options = QEMU_CACHE_OPTIONS,
                                onSelect = { newCache = it; error = null }
                            )
                        }
                    } else {
                        Text(
                            "Тип",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !newBindMount,
                                onClick = { newBindMount = false; error = null },
                                label = { Text("Том хранилища") }
                            )
                            FilterChip(
                                selected = newBindMount,
                                onClick = { newBindMount = true; error = null },
                                label = { Text("Каталог узла") }
                            )
                        }
                        Spacer(Modifier.height(10.dp))

                        Text(
                            "Слот",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        StorageDropdownField(
                            value = newKey,
                            label = "Слот",
                            options = freeKeys.map { it to it },
                            onSelect = { newKey = it; error = null }
                        )
                        Spacer(Modifier.height(10.dp))

                        if (newBindMount) {
                            OutlinedTextField(
                                value = newHostPath,
                                onValueChange = { newHostPath = it; error = null },
                                label = { Text("Каталог на узле") },
                                placeholder = { Text("/mnt/data") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Bind-монтирование в Proxmox разрешено только пользователю root@pam.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                        } else {
                            StorageDropdownField(
                                value = newStorage,
                                label = "Хранилище",
                                options = volumeStorages.map {
                                    it.storage to "${it.storage} · ${it.type}"
                                },
                                onSelect = { newStorage = it; error = null },
                                placeholder = "Нет хранилищ с поддержкой rootdir"
                            )
                            if (volumeStorages.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Нет активного хранилища с содержимым «rootdir».",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = newSize,
                                onValueChange = {
                                    newSize = it.filter(Char::isDigit).take(6)
                                    error = null
                                },
                                label = { Text("Размер, ГБ") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                        }

                        OutlinedTextField(
                            value = newMpPath,
                            onValueChange = { newMpPath = it; error = null },
                            label = { Text("Путь в контейнере") },
                            placeholder = { Text("/mnt/data") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    // Existing disk or mount point
                    if (isRootfs) {
                        Text(
                            "Корневой диск создаётся вместе с контейнером. Его размер меняется кнопкой «Размер» в карточке «Диски».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = parsed.storage.ifBlank { "—" },
                                onValueChange = {},
                                enabled = false,
                                label = { Text("Хранилище") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = parsed.sizeText,
                                onValueChange = {},
                                enabled = false,
                                label = { Text("Размер") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else if (existingCdRom) {
                        OutlinedTextField(
                            value = parsed.base,
                            onValueChange = {},
                            enabled = false,
                            label = { Text("Текущий образ") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        val cdOptions = buildList {
                            if (parsed.base.isNotBlank() && isoOptions.none { it.first == parsed.base }) {
                                add(parsed.base to "${parsed.base.substringAfterLast('/')} (текущий)")
                            }
                            addAll(isoOptions)
                        }
                        StorageDropdownField(
                            value = existingIso,
                            label = "ISO-образ",
                            options = cdOptions,
                            onSelect = { existingIso = it; error = null },
                            enabled = isos.isNotEmpty() || cdOptions.isNotEmpty(),
                            supportingText = "Можно заменить установочный образ или оставить текущий."
                        )
                    } else {
                        val typeLabel = when {
                            parsed.isBindMount -> "Каталог на узле"
                            else -> parsed.storage
                        }
                        OutlinedTextField(
                            value = typeLabel.ifBlank { "—" },
                            onValueChange = {},
                            enabled = false,
                            label = {
                                Text(
                                    when {
                                        parsed.isBindMount -> "Источник"
                                        else -> "Хранилище"
                                    }
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!parsed.isBindMount) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = parsed.sizeText,
                                onValueChange = {},
                                enabled = false,
                                label = { Text("Размер") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!isQemu) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = existingMpPath,
                                onValueChange = { existingMpPath = it; error = null },
                                label = { Text("Путь в контейнере") },
                                placeholder = { Text("/mnt/data") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Spacer(Modifier.height(10.dp))
                            StorageDropdownField(
                                value = existingCache,
                                label = "Кэш",
                                options = QEMU_CACHE_OPTIONS,
                                onSelect = { existingCache = it; error = null }
                            )
                        }
                    }
                }

                // ── Disk options ────────────────────────────────────────
                if (!isRootfs && !(isNew && isQemu && newCdRom) && !existingCdRom) {
                    Spacer(Modifier.height(8.dp))
                    if (isQemu) {
                        if (!isNew) {
                            // Cache is already shown above for an existing disk
                        }
                        SwitchRow(
                            title = "Discard (TRIM)",
                            subtitle = "Передавать удалённые блоки хранилищу",
                            checked = if (isNew) newDiscard else existingDiscard,
                            onCheckedChange = {
                                if (isNew) newDiscard = it else existingDiscard = it
                            }
                        )
                        SwitchRow(
                            title = "SSD-эмуляция",
                            subtitle = "Сообщать гостю, что диск — SSD",
                            checked = if (isNew) newSsd else existingSsd,
                            onCheckedChange = {
                                if (isNew) newSsd = it else existingSsd = it
                            }
                        )
                        SwitchRow(
                            title = "I/O thread",
                            subtitle = "Отдельный поток ввода-вывода (нужен virtio-scsi-single)",
                            checked = if (isNew) newIothread else existingIothread,
                            onCheckedChange = {
                                if (isNew) newIothread = it else existingIothread = it
                            }
                        )
                        SwitchRow(
                            title = "Только чтение",
                            subtitle = "Запретить запись на диск",
                            checked = if (isNew) newReadOnly else existingReadOnly,
                            onCheckedChange = {
                                if (isNew) newReadOnly = it else existingReadOnly = it
                            }
                        )
                    } else {
                        SwitchRow(
                            title = "Резервное копирование",
                            subtitle = "Включать том в резервные копии гостя",
                            checked = if (isNew) newBackup else existingBackup,
                            onCheckedChange = {
                                if (isNew) newBackup = it else existingBackup = it
                            }
                        )
                        SwitchRow(
                            title = "Квота",
                            subtitle = "Учитывать том в квоте контейнера",
                            checked = if (isNew) newQuota else existingQuota,
                            onCheckedChange = {
                                if (isNew) newQuota = it else existingQuota = it
                            }
                        )
                        SwitchRow(
                            title = "Репликация",
                            subtitle = "Учитывать том при репликации",
                            checked = if (isNew) newReplicate else existingReplicate,
                            onCheckedChange = {
                                if (isNew) newReplicate = it else existingReplicate = it
                            }
                        )
                        SwitchRow(
                            title = "Общий том",
                            subtitle = "Том на общем хранилище",
                            checked = if (isNew) newShared else existingShared,
                            onCheckedChange = {
                                if (isNew) newShared = it else existingShared = it
                            }
                        )
                        SwitchRow(
                            title = "Только чтение",
                            subtitle = "Запретить запись в точку монтирования",
                            checked = if (isNew) newReadOnly else existingReadOnly,
                            onCheckedChange = {
                                if (isNew) newReadOnly = it else existingReadOnly = it
                            }
                        )
                    }
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Text(
                        if (isRootfs) {
                            "Размер существующего диска меняется отдельной операцией Proxmox."
                        } else {
                            "Изменения попадут в черновик и применятся кнопкой «Применить» на экране параметров. " +
                                "Некоторые опции вступают в силу после перезапуска гостя."
                        },
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            if (isRootfs) {
                TextButton(onClick = onDismiss) { Text("Закрыть") }
            } else {
                TextButton(
                    onClick = {
                        val key: String
                        val base: String
                        val options: LinkedHashMap<String, String>

                        if (isNew) {
                            key = newKey
                            base = ""
                            if (key.isBlank()) {
                                error = "Не осталось свободных слотов"
                                return@TextButton
                            }
                            options = LinkedHashMap()
                            if (isQemu) {
                                if (newCdRom) {
                                    if (newIso.isBlank()) {
                                        error = "Выберите ISO-образ"
                                        return@TextButton
                                    }
                                    onSave(key, "$newIso,media=cdrom")
                                    return@TextButton
                                }
                                if (newStorage.isBlank()) {
                                    error = "Выберите хранилище"
                                    return@TextButton
                                }
                                if (!STORAGE_SIZE_REGEX.matches(newSize) ||
                                    (newSize.toIntOrNull() ?: 0) !in 1..100000
                                ) {
                                    error = "Размер: целое число от 1 до 100000 ГБ"
                                    return@TextButton
                                }
                                val diskBase = "$newStorage:${newSize.toInt()}"
                                if (newCache.isNotBlank()) options["cache"] = newCache
                                if (newDiscard) options["discard"] = "on"
                                options.applyFlag("ssd", newSsd, false)
                                options.applyFlag("iothread", newIothread, false)
                                options.applyFlag("ro", newReadOnly, false)
                                onSave(key, buildDiskValue(diskBase, options))
                                return@TextButton
                            } else {
                                val mpPath = newMpPath.trim()
                                if (mpPath.isBlank() || !mpPath.startsWith("/") || mpPath.contains(',')) {
                                    error = "Путь в контейнере: должен начинаться с / и не содержать запятую"
                                    return@TextButton
                                }
                                val diskBase = if (newBindMount) {
                                    val hostPath = newHostPath.trim()
                                    if (hostPath.isBlank() || !hostPath.startsWith("/") || hostPath.contains(',')) {
                                        error = "Каталог на узле: должен начинаться с / и не содержать запятую"
                                        return@TextButton
                                    }
                                    hostPath
                                } else {
                                    if (newStorage.isBlank()) {
                                        error = "Выберите хранилище"
                                        return@TextButton
                                    }
                                    if (!STORAGE_SIZE_REGEX.matches(newSize) ||
                                        (newSize.toIntOrNull() ?: 0) !in 1..100000
                                    ) {
                                        error = "Размер: целое число от 1 до 100000 ГБ"
                                        return@TextButton
                                    }
                                    "$newStorage:${newSize.toInt()}"
                                }
                                options["mp"] = mpPath
                                options.applyFlag("backup", newBackup, true)
                                options.applyFlag("quota", newQuota, true)
                                options.applyFlag("replicate", newReplicate, true)
                                options.applyFlag("shared", newShared, false)
                                options.applyFlag("ro", newReadOnly, false)
                                onSave(key, buildDiskValue(diskBase, options))
                                return@TextButton
                            }
                        } else {
                            key = selectedKey
                            options = LinkedHashMap(parsed.options)
                            if (isQemu && existingCdRom) {
                                base = existingIso.ifBlank { parsed.base }
                                if (base.isBlank()) {
                                    error = "Выберите ISO-образ"
                                    return@TextButton
                                }
                                options["media"] = "cdrom"
                                onSave(key, buildDiskValue(base, options))
                                return@TextButton
                            }
                            base = parsed.base
                            if (isQemu) {
                                if (existingCache.isBlank()) options.remove("cache")
                                else options["cache"] = existingCache
                                if (existingDiscard) options["discard"] = "on"
                                else options.remove("discard")
                                options.applyFlag("ssd", existingSsd, false)
                                options.applyFlag("iothread", existingIothread, false)
                                options.applyFlag("ro", existingReadOnly, false)
                            } else {
                                val mpPath = existingMpPath.trim()
                                if (parsed.options.containsKey("mp") || !parsed.isBindMount) {
                                    if (mpPath.isBlank() || !mpPath.startsWith("/") || mpPath.contains(',')) {
                                        error = "Путь в контейнере: должен начинаться с / и не содержать запятую"
                                        return@TextButton
                                    }
                                    options["mp"] = mpPath
                                }
                                options.applyFlag("backup", existingBackup, true)
                                options.applyFlag("quota", existingQuota, true)
                                options.applyFlag("replicate", existingReplicate, true)
                                options.applyFlag("shared", existingShared, false)
                                options.applyFlag("ro", existingReadOnly, false)
                            }
                            onSave(key, buildDiskValue(base, options))
                        }
                    }
                ) {
                    Text("Сохранить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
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
