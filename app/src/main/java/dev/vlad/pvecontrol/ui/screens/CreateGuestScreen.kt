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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.ui.components.Button
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.SectionCard

private val CREATE_GUEST_NAME_REGEX = Regex("^[A-Za-z0-9]([A-Za-z0-9._-]{0,61}[A-Za-z0-9])?$")
private val CREATE_IPV4_REGEX =
    Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
private val CREATE_CIDR_REGEX =
    Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)/(3[0-2]|[12]?\\d)$")

private val OSTYPE_OPTIONS = listOf(
    "l26" to "Linux 6.x / 5.x",
    "l24" to "Linux 2.6",
    "win10" to "Windows 10 / 2016 / 2019",
    "win7" to "Windows 7 / 2008",
    "other" to "Другое"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGuestScreen(
    session: SessionManager,
    node: String,
    initialType: String,
    onBack: () -> Unit,
    onCreated: () -> Unit
) {
    val vm: CreateGuestViewModel = viewModel(
        key = "create-guest-${session.profile?.id}-$node",
        factory = vmFactory { CreateGuestViewModel(session, node) }
    )
    val state by vm.state.collectAsStateWithLifecycle()

    var type by rememberSaveable { mutableStateOf(if (initialType == "qemu") "qemu" else "lxc") }
    val isQemu = type == "qemu"

    var initialized by rememberSaveable { mutableStateOf(false) }
    var vmid by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var cores by rememberSaveable { mutableStateOf("1") }
    var memory by rememberSaveable { mutableStateOf(if (initialType == "qemu") "2048" else "512") }
    var swap by rememberSaveable { mutableStateOf("512") }
    var diskGb by rememberSaveable { mutableStateOf(if (initialType == "qemu") "32" else "8") }
    var rootStorage by rememberSaveable { mutableStateOf("") }
    var diskStorage by rememberSaveable { mutableStateOf("") }
    var template by rememberSaveable { mutableStateOf("") }
    var iso by rememberSaveable { mutableStateOf("") }
    var bridge by rememberSaveable { mutableStateOf("") }
    var dhcp by rememberSaveable { mutableStateOf(true) }
    var ipCidr by rememberSaveable { mutableStateOf("") }
    var gateway by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var unprivileged by rememberSaveable { mutableStateOf(true) }
    var startAfter by rememberSaveable { mutableStateOf(initialType != "qemu") }
    var ostype by rememberSaveable { mutableStateOf("l26") }
    var agent by rememberSaveable { mutableStateOf(true) }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.load()
    }

    LaunchedEffect(state.createdVmid) {
        if (state.createdVmid != null) {
            vm.consumeCreated()
            onCreated()
        }
    }

    LaunchedEffect(state.loading, type) {
        if (state.loading) return@LaunchedEffect
        if (!initialized) {
            vmid = state.nextId?.toString().orEmpty()
            bridge = state.bridges.firstOrNull().orEmpty()
            initialized = true
        }
        if (type == "lxc") {
            val rootStorages = state.storages.filter { it.hasContent("rootdir") }
            if (rootStorages.none { it.storage == rootStorage }) {
                rootStorage = (
                    rootStorages.firstOrNull { it.storage == "local-lvm" }
                        ?: rootStorages.firstOrNull()
                    )?.storage.orEmpty()
            }
            if (state.templates.none { it.volid == template }) {
                template = state.templates.firstOrNull()?.volid.orEmpty()
            }
        } else {
            val diskStorages = state.storages.filter { it.hasContent("images") }
            if (diskStorages.none { it.storage == diskStorage }) {
                diskStorage = (
                    diskStorages.firstOrNull { it.storage == "local-lvm" }
                        ?: diskStorages.firstOrNull()
                    )?.storage.orEmpty()
            }
        }
    }

    val selectType: (String) -> Unit = { next ->
        if (type != next) {
            if (memory == "512" || memory == "2048") {
                memory = if (next == "qemu") "2048" else "512"
            }
            if (diskGb == "8" || diskGb == "32") {
                diskGb = if (next == "qemu") "32" else "8"
            }
            startAfter = next == "lxc"
            type = next
            formError = null
        }
    }

    Scaffold(
        topBar = {
            PveTopBar(
                title = "Создать гостя",
                subtitle = "Узел $node",
                onBack = { if (!state.busy) onBack() },
                actions = {
                    IconButton(onClick = { vm.load() }, enabled = !state.busy) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.load() }
            )

            else -> {
                val rootStorages = state.storages.filter { it.hasContent("rootdir") }
                val diskStorages = state.storages.filter { it.hasContent("images") }

                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    TabRow(
                        selectedTabIndex = if (isQemu) 1 else 0,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        Tab(
                            selected = !isQemu,
                            onClick = { selectType("lxc") },
                            text = { Text("Контейнер") }
                        )
                        Tab(
                            selected = isQemu,
                            onClick = { selectType("qemu") },
                            text = { Text("Виртуальная машина") }
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            SectionCard {
                                FormSectionTitle(
                                    if (isQemu) Icons.Default.Computer else Icons.Default.Storage,
                                    if (isQemu) "Виртуальная машина" else "LXC-контейнер"
                                )
                                Spacer(Modifier.height(14.dp))

                                OutlinedTextField(
                                    value = vmid,
                                    onValueChange = {
                                        vmid = it.filter(Char::isDigit).take(9)
                                        formError = null
                                    },
                                    label = { Text("VMID") },
                                    supportingText = {
                                        Text(
                                            state.nextId?.let { "Следующий свободный: $it" }
                                                ?: "Уникальный номер гостя (100–999999999)"
                                        )
                                    },
                                    singleLine = true,
                                    enabled = !state.busy,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = name,
                                    onValueChange = {
                                        name = it
                                        formError = null
                                    },
                                    label = { Text(if (isQemu) "Имя ВМ" else "Имя хоста") },
                                    placeholder = { Text(if (isQemu) "web-01" else "web-ct") },
                                    singleLine = true,
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedTextField(
                                        value = cores,
                                        onValueChange = {
                                            cores = it.filter(Char::isDigit).take(3)
                                            formError = null
                                        },
                                        label = { Text("Ядра") },
                                        singleLine = true,
                                        enabled = !state.busy,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = memory,
                                        onValueChange = {
                                            memory = it.filter(Char::isDigit).take(7)
                                            formError = null
                                        },
                                        label = { Text("Память, МБ") },
                                        singleLine = true,
                                        enabled = !state.busy,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (!isQemu) {
                                        OutlinedTextField(
                                            value = swap,
                                            onValueChange = {
                                                swap = it.filter(Char::isDigit).take(7)
                                                formError = null
                                            },
                                            label = { Text("Swap, МБ") },
                                            singleLine = true,
                                            enabled = !state.busy,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = diskGb,
                                        onValueChange = {
                                            diskGb = it.filter(Char::isDigit).take(4)
                                            formError = null
                                        },
                                        label = { Text("Диск, ГБ") },
                                        singleLine = true,
                                        enabled = !state.busy,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        item {
                            SectionCard {
                                FormSectionTitle(Icons.Default.Storage, "Хранилище и образ")
                                Spacer(Modifier.height(14.dp))

                                if (isQemu) {
                                    DropdownField(
                                        value = diskStorage,
                                        label = "Хранилище диска",
                                        options = diskStorages.map {
                                            it.storage to "${it.storage} · ${it.type}"
                                        },
                                        onSelect = {
                                            diskStorage = it
                                            formError = null
                                        },
                                        enabled = !state.busy && diskStorages.isNotEmpty(),
                                        placeholder = "Нет хранилищ с поддержкой дисков"
                                    )
                                    if (diskStorages.isEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "В PVE нет активного хранилища с содержимым «images».",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))

                                    DropdownField(
                                        value = iso,
                                        label = "ISO-образ для установки",
                                        options = listOf("" to "Без ISO-образа") +
                                            state.isos.map {
                                                it.volid to "${it.fileName} (${it.storage})"
                                            },
                                        onSelect = { iso = it },
                                        enabled = !state.busy,
                                        supportingText = when {
                                            state.isos.isEmpty() ->
                                                "ISO-образы не найдены — ВМ можно создать без установочного диска"
                                            iso.isNotBlank() ->
                                                "После установки ОС отсоедините ISO или измените порядок загрузки"
                                            else ->
                                                "Установочный образ можно подключить позже в параметрах ВМ"
                                        }
                                    )
                                    Spacer(Modifier.height(10.dp))

                                    DropdownField(
                                        value = ostype,
                                        label = "Тип ОС",
                                        options = OSTYPE_OPTIONS,
                                        onSelect = { ostype = it },
                                        enabled = !state.busy
                                    )
                                } else {
                                    DropdownField(
                                        value = rootStorage,
                                        label = "Хранилище диска",
                                        options = rootStorages.map {
                                            it.storage to "${it.storage} · ${it.type}"
                                        },
                                        onSelect = {
                                            rootStorage = it
                                            formError = null
                                        },
                                        enabled = !state.busy && rootStorages.isNotEmpty(),
                                        placeholder = "Нет хранилищ с поддержкой rootdir"
                                    )
                                    if (rootStorages.isEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "В PVE нет активного хранилища с содержимым «rootdir».",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))

                                    DropdownField(
                                        value = template,
                                        label = "Шаблон контейнера",
                                        options = state.templates.map {
                                            it.volid to "${it.fileName} (${it.storage})"
                                        },
                                        onSelect = {
                                            template = it
                                            formError = null
                                        },
                                        enabled = !state.busy && state.templates.isNotEmpty(),
                                        placeholder = "Шаблоны не найдены"
                                    )
                                    if (state.templates.isEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            "Шаблоны ОС не найдены. Загрузите шаблон в Proxmox: «local» → CT Templates → Templates.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = { vm.load() },
                                            enabled = !state.busy
                                        ) {
                                            Icon(
                                                Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.size(8.dp))
                                            Text("Обновить список")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SectionCard {
                                FormSectionTitle(Icons.Default.SettingsEthernet, "Сеть")
                                Spacer(Modifier.height(14.dp))

                                DropdownField(
                                    value = bridge,
                                    label = "Сетевой мост",
                                    options = listOf("" to "Без сети") +
                                        state.bridges.map { it to it },
                                    onSelect = {
                                        bridge = it
                                        formError = null
                                    },
                                    enabled = !state.busy,
                                    supportingText = if (state.bridges.isEmpty()) {
                                        "Мосты не найдены — сеть можно настроить позже"
                                    } else {
                                        null
                                    }
                                )

                                if (!isQemu && bridge.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    SwitchRow(
                                        title = "Получить адрес по DHCP",
                                        subtitle = "Автоматическая настройка сети в контейнере",
                                        checked = dhcp,
                                        enabled = !state.busy,
                                        onCheckedChange = {
                                            dhcp = it
                                            formError = null
                                        }
                                    )
                                    if (!dhcp) {
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = ipCidr,
                                            onValueChange = {
                                                ipCidr = it
                                                formError = null
                                            },
                                            label = { Text("IP-адрес с маской") },
                                            placeholder = { Text("10.0.0.50/24") },
                                            singleLine = true,
                                            enabled = !state.busy,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Uri
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        OutlinedTextField(
                                            value = gateway,
                                            onValueChange = {
                                                gateway = it
                                                formError = null
                                            },
                                            label = { Text("Шлюз") },
                                            placeholder = { Text("10.0.0.1") },
                                            singleLine = true,
                                            enabled = !state.busy,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Uri
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                } else if (isQemu && bridge.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "ВМ подключается к мосту с адаптером VirtIO. IP-адрес настраивается внутри гостевой ОС.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (!isQemu) {
                            item {
                                SectionCard {
                                    FormSectionTitle(Icons.Default.Lock, "Доступ и параметры")
                                    Spacer(Modifier.height(14.dp))

                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = {
                                            password = it
                                            formError = null
                                        },
                                        label = { Text("Пароль root") },
                                        supportingText = { Text("Минимум 5 символов") },
                                        singleLine = true,
                                        enabled = !state.busy,
                                        visualTransformation = if (passwordVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                                Icon(
                                                    if (passwordVisible) Icons.Default.VisibilityOff
                                                    else Icons.Default.Visibility,
                                                    contentDescription = if (passwordVisible) {
                                                        "Скрыть пароль"
                                                    } else {
                                                        "Показать пароль"
                                                    }
                                                )
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    SwitchRow(
                                        title = "Непривилегированный контейнер",
                                        subtitle = "Безопасный режим unprivileged (рекомендуется)",
                                        checked = unprivileged,
                                        enabled = !state.busy,
                                        onCheckedChange = { unprivileged = it }
                                    )
                                    SwitchRow(
                                        title = "Запустить после создания",
                                        subtitle = "Контейнер сразу начнёт работу",
                                        checked = startAfter,
                                        enabled = !state.busy,
                                        onCheckedChange = { startAfter = it }
                                    )
                                }
                            }
                        } else {
                            item {
                                SectionCard {
                                    FormSectionTitle(Icons.Default.Tune, "Параметры")
                                    Spacer(Modifier.height(6.dp))
                                    SwitchRow(
                                        title = "QEMU guest agent",
                                        subtitle = "Обмен данными с гостевыми службами",
                                        checked = agent,
                                        enabled = !state.busy,
                                        onCheckedChange = { agent = it }
                                    )
                                    SwitchRow(
                                        title = "Запустить после создания",
                                        subtitle = "Если выбран ISO, ВМ сразу начнёт загрузку с него",
                                        checked = startAfter,
                                        enabled = !state.busy,
                                        onCheckedChange = { startAfter = it }
                                    )
                                }
                            }
                        }

                        item {
                            val errorText = formError ?: state.error
                            if (errorText != null) {
                                Text(
                                    errorText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Button(
                                onClick = {
                                    val vmidValue = vmid.toIntOrNull()
                                    val coresValue = cores.toIntOrNull()
                                    val memoryValue = memory.toIntOrNull()
                                    val swapValue = swap.toIntOrNull()
                                    val diskValue = diskGb.toIntOrNull()
                                    val error = when {
                                        vmidValue == null || vmidValue !in 100..999999999 ->
                                            "VMID: целое число от 100 до 999999999"
                                        name.isBlank() -> "Укажите имя"
                                        !CREATE_GUEST_NAME_REGEX.matches(name.trim()) ->
                                            "Имя: латиница, цифры, точка, дефис и подчёркивание"
                                        coresValue == null || coresValue !in 1..128 ->
                                            "Ядра: целое число от 1 до 128"
                                        memoryValue == null || memoryValue !in 16..1048576 ->
                                            "Память: целое число от 16 МБ"
                                        diskValue == null || diskValue !in 1..1000 ->
                                            "Диск: целое число от 1 до 1000 ГБ"
                                        !isQemu && (swapValue == null || swapValue !in 0..1048576) ->
                                            "Swap: целое число от 0 МБ"
                                        !isQemu && rootStorage.isBlank() ->
                                            "Не выбрано хранилище для диска контейнера"
                                        !isQemu && template.isBlank() ->
                                            "Выберите шаблон контейнера"
                                        !isQemu && password.length < 5 ->
                                            "Пароль root: минимум 5 символов"
                                        !isQemu && bridge.isNotBlank() && !dhcp &&
                                            !CREATE_CIDR_REGEX.matches(ipCidr.trim()) ->
                                            "IP-адрес укажите в формате 10.0.0.50/24"
                                        !isQemu && bridge.isNotBlank() && !dhcp &&
                                            gateway.isNotBlank() &&
                                            !CREATE_IPV4_REGEX.matches(gateway.trim()) ->
                                            "Шлюз укажите в формате 10.0.0.1"
                                        isQemu && diskStorage.isBlank() ->
                                            "Не выбрано хранилище для диска ВМ"
                                        else -> null
                                    }
                                    if (error != null) {
                                        formError = error
                                    } else {
                                        formError = null
                                        vm.create(
                                            CreateGuestRequest(
                                                type = type,
                                                vmid = vmidValue!!,
                                                name = name.trim(),
                                                cores = coresValue!!,
                                                memory = memoryValue!!,
                                                swap = swapValue ?: 512,
                                                diskGb = diskValue!!,
                                                storage = if (isQemu) diskStorage else rootStorage,
                                                template = template,
                                                iso = iso,
                                                bridge = bridge,
                                                dhcp = dhcp,
                                                ipCidr = ipCidr.trim(),
                                                gateway = gateway.trim(),
                                                password = password,
                                                unprivileged = unprivileged,
                                                start = startAfter,
                                                ostype = ostype,
                                                agent = agent
                                            )
                                        )
                                    }
                                },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.size(10.dp))
                                    Text("Создание…")
                                } else {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    Text(
                                        if (isQemu) "Создать виртуальную машину"
                                        else "Создать контейнер"
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormSectionTitle(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, size = 32.dp)
        Spacer(Modifier.size(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownField(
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
            value = selectedLabel ?: "",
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
