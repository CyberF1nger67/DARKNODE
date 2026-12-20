package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import dev.vlad.pvecontrol.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vlad.pvecontrol.ui.components.IconTile

private val NET_KEY_PATTERN = Regex("^net\\d+$")
private val IPV4_PATTERN = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

private fun specIcon(group: String): ImageVector = when (group) {
    "Сеть" -> Icons.Default.Lan
    "Процессор и память" -> Icons.Default.Memory
    "Диски" -> Icons.Default.Storage
    "Загрузка и оборудование" -> Icons.Default.Dns
    else -> Icons.Default.Settings
}

private fun isIpv4Token(token: String): Boolean =
    IPV4_PATTERN.matches(token) && token.split('.').all { it.toIntOrNull() in 0..255 }

private fun validateParamValue(spec: ConfigParamSpec?, value: String): String? {
    if (value.isBlank()) return "Укажите значение"
    if (spec?.kind == ConfigValueKind.Number) {
        val number = value.replace(',', '.').toDoubleOrNull()
            ?: return "Введите число, например 1 или 0.5"
        if (number < 0) return "Число не может быть отрицательным"
        if (spec.key == "cpulimit" && number > 128) return "Лимит CPU: от 0 до 128"
        if (spec.key == "cpuunits" && number !in 1.0..500000.0) {
            return "Вес CPU: от 1 до 500000"
        }
    }
    if (spec?.key == "nameserver") {
        val tokens = value.split(' ', ',').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return "Укажите хотя бы один DNS-сервер"
        if (tokens.any { !isIpv4Token(it) && !it.contains(':') }) {
            return "DNS: IPv4-адреса через пробел, например 1.1.1.1 8.8.8.8"
        }
    }
    if (spec?.key == "searchdomain" && value.any { it.isWhitespace() }) {
        return "Домен не должен содержать пробелов"
    }
    if (spec?.key == "affinity" && !Regex("^[0-9,\\- ]+$").matches(value)) {
        return "Формат: 0-3 или 0,2,4"
    }
    return null
}

/** Value input field that adapts to the parameter type. */
@Composable
private fun SpecValueEditor(
    spec: ConfigParamSpec,
    value: String,
    onValueChange: (String) -> Unit
) {
    when (spec.kind) {
        ConfigValueKind.Switch -> {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (value == "1") "Включено" else "Выключено",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Нажмите, чтобы переключить",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = value == "1",
                        onCheckedChange = { onValueChange(if (it) "1" else "0") }
                    )
                }
            }
        }

        else -> {
            OutlinedTextField(
                value = value,
                onValueChange = { input ->
                    onValueChange(
                        if (spec.kind == ConfigValueKind.Number) {
                            input.filter { it.isDigit() || it == '.' || it == ',' }
                        } else {
                            input
                        }
                    )
                },
                label = { Text("Значение") },
                placeholder = if (spec.placeholder.isNotBlank()) {
                    { Text(spec.placeholder) }
                } else null,
                singleLine = spec.kind != ConfigValueKind.Network,
                minLines = if (spec.kind == ConfigValueKind.Network) 2 else 1,
                maxLines = if (spec.kind == ConfigValueKind.Network) 5 else 1,
                keyboardOptions = if (spec.kind == ConfigValueKind.Number) {
                    KeyboardOptions(keyboardType = KeyboardType.Number)
                } else {
                    KeyboardOptions.Default
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (spec.choices.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    spec.choices.forEach { choice ->
                        FilterChip(
                            selected = value == choice,
                            onClick = { onValueChange(choice) },
                            label = { Text(choice) }
                        )
                    }
                }
            }

            if (spec.hint.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    spec.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Selected parameter header: name, key, and explanation. */
@Composable
private fun SpecHeader(spec: ConfigParamSpec, isQemu: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconTile(specIcon(spec.group), size = 38.dp)
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                spec.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                ) {
                    Text(
                        spec.key,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (spec.group.isNotBlank()) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        spec.group,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        spec.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (spec.dangerous) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Осторожно: неверное значение может нарушить загрузку гостя.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

/**
 * Human-friendly add-parameter dialog: catalog search, categories,
 * display names, and a suitable input field. "Custom key" is the
 * fallback option for non-standard parameters.
 */
@Composable
fun AddConfigParamDialog(
    isQemu: Boolean,
    existing: Set<String>,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
    onPickStorage: ((String) -> Unit)? = null
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<ConfigParamSpec?>(null) }
    var custom by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val basicKeys = remember(isQemu) { basicConfigKeys(isQemu) }
    val catalog = remember(isQemu, existing) {
        configParamCatalog(isQemu).filterNot { it.key in existing || it.key in basicKeys }
    }
    val filtered = remember(catalog, query) {
        if (query.isBlank()) {
            catalog
        } else {
            catalog.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.description.contains(query, ignoreCase = true) ||
                    it.key.contains(query, ignoreCase = true) ||
                    it.group.contains(query, ignoreCase = true)
            }
        }
    }

    fun select(spec: ConfigParamSpec) {
        if (onPickStorage != null && isStorageConfigKey(spec.key, isQemu)) {
            onPickStorage(spec.key)
            return
        }
        selected = spec
        custom = false
        key = spec.key
        value = spec.defaultValue()
        error = null
    }

    fun backToList() {
        selected = null
        custom = false
        key = ""
        value = ""
        error = null
    }

    val editing = selected != null || custom

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (editing) "Новый параметр" else "Добавить параметр")
                Text(
                    if (editing) {
                        "Проверьте значение и нажмите «Добавить»"
                    } else {
                        "Выберите, что нужно настроить — или найдите по названию"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (!editing) {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Поиск параметра") },
                        placeholder = { Text("сеть, память, BIOS…") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))

                    if (filtered.isEmpty()) {
                        Text(
                            "Ничего не найдено. Можно добавить параметр вручную.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 400.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            filtered.groupBy { it.group }.forEach { (group, items) ->
                                Text(
                                    group.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                )
                                items.forEachIndexed { index, spec ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { select(spec) }
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconTile(specIcon(spec.group), size = 32.dp)
                                        Spacer(Modifier.size(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                spec.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                spec.description,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.size(6.dp))
                                        Text(
                                            spec.key,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (index != items.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                custom = true
                                selected = null
                                key = ""
                                value = ""
                                error = null
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTile(Icons.Default.Edit, size = 32.dp)
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Свой ключ",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "Для нестандартных параметров Proxmox",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { backToList() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("К списку")
                    }

                    if (custom) {
                        Text(
                            "Свой параметр",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Ключ и значение попадут в конфигурацию Proxmox без преобразований.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = key,
                            onValueChange = {
                                key = it.trim()
                                error = null
                            },
                            label = { Text("Ключ") },
                            placeholder = { Text("например, lxc.cgroup2.cpu.max") },
                            singleLine = true,
                            isError = error != null,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Подсказки: " + if (isQemu) {
                                "net1, scsi1, sata1, boot, vga, serial0"
                            } else {
                                "net1, mp0, nameserver, features, lxc.cgroup2.*"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = value,
                            onValueChange = {
                                value = it
                                error = null
                            },
                            label = { Text("Значение") },
                            minLines = 2,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Например для net1: " + if (isQemu) {
                                "virtio,bridge=vmbr0"
                            } else {
                                "name=eth1,bridge=vmbr0,ip=dhcp"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        selected?.let { spec ->
                            SpecHeader(spec, isQemu)
                            Spacer(Modifier.height(12.dp))
                            SpecValueEditor(
                                spec = spec,
                                value = value,
                                onValueChange = {
                                    value = it
                                    error = null
                                }
                            )
                            if (spec.kind != ConfigValueKind.Switch) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "После добавления нажмите «Применить» в разделе «Все параметры».",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                }
            }
        },
        confirmButton = {
            if (editing) {
                TextButton(
                    onClick = {
                        val errorText = when {
                            !CONFIG_PARAM_KEY_REGEX.matches(key.trim()) ->
                                "Ключ: латиница, цифры, точка, дефис и подчёркивание"
                            key.trim() in basicKeys ->
                                "Этот параметр редактируется в основной форме"
                            key.trim() in existing ->
                                "Такой параметр уже есть в конфигурации"
                            else -> validateParamValue(
                                if (custom) null else selected,
                                value.trim()
                            )
                        }
                        if (errorText != null) {
                            error = errorText
                        } else {
                            onAdd(key.trim(), value.trim())
                        }
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Добавить")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Закрыть") }
            }
        },
        dismissButton = if (editing) {
            { TextButton(onClick = { backToList() }) { Text("Назад") } }
        } else {
            null
        }
    )
}

/** Human-friendly dialog for editing an existing parameter. */
@Composable
fun ConfigParamEditDialog(
    key: String,
    initialValue: String,
    isQemu: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val spec = remember(key, isQemu) { configParamSpecForKey(key, isQemu) }
    var value by remember(key) { mutableStateOf(initialValue) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(spec?.title ?: configParamLabel(key))
                Text(
                    key,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (spec != null) {
                    Text(
                        spec.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (spec.dangerous) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Осторожно: неверное значение может нарушить работу гостя.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    SpecValueEditor(
                        spec = spec,
                        value = value,
                        onValueChange = {
                            value = it
                            error = null
                        }
                    )
                } else {
                    OutlinedTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            error = null
                        },
                        label = { Text("Значение") },
                        minLines = 2,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    configParamHint(key, isQemu)?.let { hint ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (configParamChoices(key, isQemu).isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            configParamChoices(key, isQemu).forEach { choice ->
                                FilterChip(
                                    selected = value == choice,
                                    onClick = { value = choice },
                                    label = { Text(choice) }
                                )
                            }
                        }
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
                Text(
                    if (value.isBlank()) {
                        "Пустое значение удалит параметр после нажатия «Применить»."
                    } else if (key.matches(NET_KEY_PATTERN) ||
                        key.startsWith("ipconfig") && key.drop(8).toIntOrNull() != null
                    ) {
                        "Для сети и IP удобнее использовать «Мастер сети и IP» на экране параметров."
                    } else if (isStorageConfigKey(key, isQemu)) {
                        "Для дисков и точек монтирования удобнее «Мастер дисков» на экране параметров."
                    } else {
                        "Изменения попадут в черновик и применятся кнопкой «Применить»."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val errorText = if (spec == null) {
                        null
                    } else {
                        validateParamValue(spec, value.trim())
                    }
                    if (errorText != null && value.isNotBlank()) {
                        error = errorText
                    } else {
                        onSave(value.trim())
                    }
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
