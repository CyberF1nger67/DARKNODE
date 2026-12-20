package dev.vlad.pvecontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import dev.vlad.pvecontrol.data.model.ApplianceTemplate
import dev.vlad.pvecontrol.data.model.StorageContent
import dev.vlad.pvecontrol.ui.components.Button
import dev.vlad.pvecontrol.ui.components.ErrorState
import dev.vlad.pvecontrol.ui.components.IconTile
import dev.vlad.pvecontrol.ui.components.LoadingState
import dev.vlad.pvecontrol.ui.components.OutlinedButton
import dev.vlad.pvecontrol.ui.components.PveTopBar
import dev.vlad.pvecontrol.ui.components.RunningColor
import dev.vlad.pvecontrol.ui.components.SectionCard
import dev.vlad.pvecontrol.ui.formatBytes
import java.net.URLDecoder

private val CHECKSUM_ALGORITHMS = listOf(
    "sha256" to "SHA-256",
    "sha512" to "SHA-512",
    "sha384" to "SHA-384",
    "sha224" to "SHA-224",
    "sha1" to "SHA-1",
    "md5" to "MD5"
)

private val IMPORT_EXTENSIONS = listOf(".qcow2", ".raw", ".vmdk", ".ova")

private data class UrlPreset(
    val id: String,
    val title: String,
    val contentType: String,
    val url: String,
    val filename: String
)

private val URL_PRESETS = listOf(
    UrlPreset(
        id = "alpine-iso",
        title = "Alpine Linux 3.24 (virt, x86_64)",
        contentType = "iso",
        url = "https://dl-cdn.alpinelinux.org/alpine/v3.24/releases/x86_64/alpine-virt-3.24.4-x86_64.iso",
        filename = "alpine-virt-3.24.4-x86_64.iso"
    ),
    UrlPreset(
        id = "debian-iso",
        title = "Debian 13 Trixie (netinst, amd64)",
        contentType = "iso",
        url = "https://cdimage.debian.org/debian-cd/current/amd64/iso-cd/debian-13.8.0-amd64-netinst.iso",
        filename = "debian-13.8.0-amd64-netinst.iso"
    ),
    UrlPreset(
        id = "ubuntu-2404-iso",
        title = "Ubuntu Server 24.04 LTS (amd64)",
        contentType = "iso",
        url = "https://releases.ubuntu.com/24.04/ubuntu-24.04.5-live-server-amd64.iso",
        filename = "ubuntu-24.04.5-live-server-amd64.iso"
    ),
    UrlPreset(
        id = "ubuntu-2604-iso",
        title = "Ubuntu Server 26.04 LTS (amd64)",
        contentType = "iso",
        url = "https://releases.ubuntu.com/26.04/ubuntu-26.04.1-live-server-amd64.iso",
        filename = "ubuntu-26.04.1-live-server-amd64.iso"
    ),
    UrlPreset(
        id = "debian-12-cloud",
        title = "Debian 12 Bookworm GenericCloud (qcow2)",
        contentType = "import",
        url = "https://cloud.debian.org/images/cloud/bookworm/latest/debian-12-genericcloud-amd64.qcow2",
        filename = "debian-12-genericcloud-amd64.qcow2"
    ),
    UrlPreset(
        id = "debian-13-cloud",
        title = "Debian 13 Trixie GenericCloud (qcow2)",
        contentType = "import",
        url = "https://cloud.debian.org/images/cloud/trixie/latest/debian-13-genericcloud-amd64.qcow2",
        filename = "debian-13-genericcloud-amd64.qcow2"
    ),
    UrlPreset(
        id = "ubuntu-2404-cloud",
        title = "Ubuntu 24.04 Noble Cloud (img)",
        contentType = "import",
        url = "https://cloud-images.ubuntu.com/noble/current/noble-server-cloudimg-amd64.img",
        filename = "noble-server-cloudimg-amd64.qcow2"
    ),
    UrlPreset(
        id = "ubuntu-2204-cloud",
        title = "Ubuntu 22.04 Jammy Cloud (img)",
        contentType = "import",
        url = "https://cloud-images.ubuntu.com/jammy/current/jammy-server-cloudimg-amd64.img",
        filename = "jammy-server-cloudimg-amd64.qcow2"
    ),
    UrlPreset(
        id = "rocky-9-cloud",
        title = "Rocky Linux 9 GenericCloud (qcow2)",
        contentType = "import",
        url = "https://dl.rockylinux.org/pub/rocky/9/images/x86_64/Rocky-9-GenericCloud-Base.latest.x86_64.qcow2",
        filename = "Rocky-9-GenericCloud-Base.latest.x86_64.qcow2"
    ),
    UrlPreset(
        id = "fedora-44-cloud",
        title = "Fedora 44 Cloud Base Generic (qcow2)",
        contentType = "import",
        url = "https://download.fedoraproject.org/pub/fedora/linux/releases/44/Cloud/x86_64/images/Fedora-Cloud-Base-Generic-44-1.7.x86_64.qcow2",
        filename = "Fedora-Cloud-Base-Generic-44-1.7.x86_64.qcow2"
    )
)

private fun fileNameFromUrl(raw: String, contentType: String): String {
    val path = raw.trim().substringBefore('?').substringBefore('#')
    val segment = path.substringAfterLast('/')
    if (segment.isBlank()) return ""
    val name = runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
    // Proxmox accepts only .qcow2/.raw/.vmdk/.ova for import, while cloud images are often served as .img.
    if (contentType == "import" && name.endsWith(".img", ignoreCase = true)) {
        return name.dropLast(4) + ".qcow2"
    }
    return name
}

/** Screen for uploading LXC templates, ISOs, and VM disk images to node storage. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeContentScreen(
    session: SessionManager,
    nodeName: String,
    initialTab: Int = 0,
    onBack: () -> Unit
) {
    val vm: NodeContentViewModel = viewModel(
        key = "node-content-${session.profile?.id}-$nodeName",
        factory = vmFactory { NodeContentViewModel(session, nodeName) }
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    LaunchedEffect(Unit) {
        vm.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            PveTopBar(
                title = "Шаблоны и образы",
                subtitle = "Узел $nodeName",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { vm.refresh() },
                        enabled = !state.loading && !state.refreshing
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))

            state.error != null && state.storages.isEmpty() -> ErrorState(
                message = state.error!!,
                modifier = Modifier.padding(padding),
                onRetry = { vm.refresh() }
            )

            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text("Шаблоны LXC") }
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text("ISO и образы ВМ") }
                    )
                }
                if (state.refreshing) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                state.error?.let { message ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            message,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                if (tab == 0) {
                    TemplatesTab(state = state, vm = vm)
                } else {
                    MediaTab(state = state, vm = vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplatesTab(state: NodeContentUiState, vm: NodeContentViewModel) {
    val storages = state.storages.filter { it.hasContent("vztmpl") }
    var selectedStorage by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyMain by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(state.storages) {
        val avail = state.storages.filter { it.hasContent("vztmpl") }
        if (avail.none { it.storage == selectedStorage }) {
            selectedStorage = (
                avail.firstOrNull { it.storage == "local" } ?: avail.firstOrNull()
                )?.storage.orEmpty()
        }
    }

    val installed = state.contents[storageContentKey(selectedStorage, "vztmpl")].orEmpty()
    val installedNames = remember(installed) { installed.map { it.fileName }.toSet() }
    val filtered = remember(state.appliances, query, onlyMain) {
        val q = query.trim().lowercase()
        state.appliances.filter { item ->
            (!onlyMain || item.section == "system") &&
                (
                    q.isBlank() || listOfNotNull(
                        item.headline,
                        item.description,
                        item.os,
                        item.template,
                        item.packageName,
                        item.version
                    ).any { it.lowercase().contains(q) }
                    )
        }.sortedWith(compareBy({ it.os ?: "" }, { it.template }))
    }

    Column(Modifier.fillMaxSize()) {
        if (state.running.isNotEmpty()) {
            ActiveDownloadsCard(
                running = state.running,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionCard {
                    ContentDropdownField(
                        value = selectedStorage,
                        label = "Хранилище шаблонов",
                        options = storages.map { it.storage to "${it.storage} · ${it.type}" },
                        onSelect = {
                            selectedStorage = it
                        },
                        enabled = storages.isNotEmpty(),
                        placeholder = "Нет хранилища с vztmpl",
                        supportingText = if (storages.isEmpty()) {
                            "Нет активного хранилища с содержимым «vztmpl»."
                        } else {
                            "Шаблоны сохраняются в $selectedStorage:vztmpl/"
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Поиск шаблона") },
                        placeholder = { Text("Debian, Ubuntu, Alpine…") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (query.isNotBlank()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Очистить")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = onlyMain,
                            onClick = { onlyMain = true },
                            label = { Text("Основные") }
                        )
                        FilterChip(
                            selected = !onlyMain,
                            onClick = { onlyMain = false },
                            label = { Text("Все (${state.appliances.size})") }
                        )
                    }
                    if (storages.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Нет активного хранилища с содержимым «vztmpl». Включите поддержку шаблонов контейнеров в настройках хранилища Proxmox.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            state.catalogError?.let { message ->
                item {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            message,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Доступные шаблоны",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${filtered.size} из ${state.appliances.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedStorage.isNotBlank()) {
                    Text(
                        "Уже в хранилище: ${installed.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Text(
                        if (state.appliances.isEmpty() && state.catalogError == null) {
                            "Каталог шаблонов пуст"
                        } else {
                            "Ничего не найдено — измените запрос или фильтр"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            } else {
                items(filtered, key = { it.template }) { item ->
                    val runningKey = "template|$selectedStorage|${item.template}"
                    val isRunning = state.running.any { it.key == runningKey }
                    val isInstalled = item.template in installedNames
                    TemplateRow(
                        item = item,
                        installed = isInstalled,
                        running = isRunning,
                        canDownload = selectedStorage.isNotBlank(),
                        onDownload = { vm.downloadTemplate(selectedStorage, item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateRow(
    item: ApplianceTemplate,
    installed: Boolean,
    running: Boolean,
    canDownload: Boolean,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            val meta = buildString {
                item.os?.takeIf { it.isNotBlank() }?.let { append(it) }
                item.version?.takeIf { it.isNotBlank() }?.let {
                    if (isNotEmpty()) append(" · ")
                    append("v$it")
                }
                item.architecture?.takeIf { it.isNotBlank() }?.let {
                    if (isNotEmpty()) append(" · ")
                    append(it)
                }
                if (item.section != "system" && item.section != null) {
                    if (isNotEmpty()) append(" · ")
                    append(item.sectionTitle)
                }
            }
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val description = item.description?.trim().orEmpty()
            if (description.isNotBlank() && !description.equals(item.title, ignoreCase = true)) {
                Spacer(Modifier.height(4.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    item.template,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.size(8.dp))
                when {
                    running -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Загрузка…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    installed -> {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = RunningColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            "Установлен",
                            style = MaterialTheme.typography.labelSmall,
                            color = RunningColor
                        )
                    }

                    else -> {
                        OutlinedButton(
                            onClick = onDownload,
                            enabled = canDownload,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("Скачать")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaTab(state: NodeContentUiState, vm: NodeContentViewModel) {
    var contentType by rememberSaveable { mutableStateOf("iso") }
    var selectedStorage by rememberSaveable { mutableStateOf("") }
    var presetId by rememberSaveable { mutableStateOf("custom") }
    var url by rememberSaveable { mutableStateOf("") }
    var filename by rememberSaveable { mutableStateOf("") }
    var autoFilename by rememberSaveable { mutableStateOf("") }
    var checksumEnabled by rememberSaveable { mutableStateOf(false) }
    var checksumAlgo by rememberSaveable { mutableStateOf("sha256") }
    var checksumValue by rememberSaveable { mutableStateOf("") }
    var verifyCerts by rememberSaveable { mutableStateOf(true) }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }

    val storages = state.storages.filter { it.hasContent(contentType) }
    val presets = URL_PRESETS.filter { it.contentType == contentType }
    val urlDownloadRunning = state.running.any { it.kind == "url" }

    LaunchedEffect(state.storages, contentType) {
        val avail = state.storages.filter { it.hasContent(contentType) }
        if (avail.none { it.storage == selectedStorage }) {
            selectedStorage = (
                avail.firstOrNull { it.storage == "local" } ?: avail.firstOrNull()
                )?.storage.orEmpty()
        }
    }

    val installed = state.contents[storageContentKey(selectedStorage, contentType)]
        .orEmpty()
        .sortedBy { it.fileName }

    fun clearUrlFields() {
        presetId = "custom"
        url = ""
        filename = ""
        autoFilename = ""
        formError = null
    }

    Column(Modifier.fillMaxSize()) {
        if (state.running.isNotEmpty()) {
            ActiveDownloadsCard(
                running = state.running,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = contentType == "iso",
                            onClick = {
                                if (contentType != "iso") {
                                    contentType = "iso"
                                    clearUrlFields()
                                }
                            },
                            label = { Text("ISO-образ") }
                        )
                        FilterChip(
                            selected = contentType == "import",
                            onClick = {
                                if (contentType != "import") {
                                    contentType = "import"
                                    clearUrlFields()
                                }
                            },
                            label = { Text("Образ диска ВМ") }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (contentType == "iso") {
                            "Установочный диск для виртуальной машины. Хранилище должно поддерживать содержимое «iso»."
                        } else {
                            "Облачный образ диска для импорта в ВМ: .qcow2, .raw, .vmdk или .ova. Хранилище должно поддерживать содержимое «import»."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    if (storages.isEmpty()) {
                        Text(
                            "Нет активного хранилища с содержимым «$contentType».",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    ContentDropdownField(
                        value = selectedStorage,
                        label = "Хранилище",
                        options = storages.map { it.storage to "${it.storage} · ${it.type}" },
                        onSelect = {
                            selectedStorage = it
                            formError = null
                        },
                        enabled = storages.isNotEmpty() && !urlDownloadRunning,
                        placeholder = "Нет подходящего хранилища",
                        supportingText = if (selectedStorage.isNotBlank()) {
                            "Файлы сохраняются в $selectedStorage:$contentType/"
                        } else {
                            null
                        }
                    )
                    Spacer(Modifier.height(10.dp))

                    ContentDropdownField(
                        value = presetId,
                        label = "Готовый образ",
                        options = listOf("custom" to "Своя ссылка (URL)") +
                            presets.map { it.id to it.title },
                        onSelect = { id ->
                            presetId = id
                            formError = null
                            if (id != "custom") {
                                val preset = URL_PRESETS.firstOrNull { it.id == id }
                                if (preset != null) {
                                    url = preset.url
                                    filename = preset.filename
                                    autoFilename = preset.filename
                                }
                            }
                        },
                        enabled = !urlDownloadRunning,
                        supportingText = "Ссылки ведут на официальные сайты; если версия устарела, укажите свой URL."
                    )
                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = url,
                        onValueChange = { next ->
                            url = next
                            formError = null
                            if (presetId != "custom") presetId = "custom"
                            val suggested = fileNameFromUrl(next, contentType)
                            if (filename.isBlank() || filename == autoFilename) {
                                filename = suggested
                                autoFilename = suggested
                            }
                        },
                        label = { Text("URL файла") },
                        placeholder = {
                            Text(
                                if (contentType == "iso") "https://example.org/image.iso"
                                else "https://example.org/image.qcow2"
                            )
                        },
                        singleLine = true,
                        enabled = !urlDownloadRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))

                    val previewVolid = if (selectedStorage.isNotBlank() && filename.isNotBlank()) {
                        "$selectedStorage:$contentType/${filename.trim()}"
                    } else {
                        null
                    }
                    OutlinedTextField(
                        value = filename,
                        onValueChange = { value ->
                            filename = value.filterNot { it == '\n' || it == '\r' }
                            formError = null
                        },
                        label = { Text("Имя файла в хранилище") },
                        singleLine = true,
                        enabled = !urlDownloadRunning,
                        supportingText = previewVolid?.let { preview ->
                            { Text(preview) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))

                    ContentSwitchRow(
                        title = "Проверить контрольную сумму",
                        subtitle = "Сверять SHA/MD5 после загрузки",
                        checked = checksumEnabled,
                        enabled = !urlDownloadRunning,
                        onCheckedChange = {
                            checksumEnabled = it
                            formError = null
                        }
                    )
                    if (checksumEnabled) {
                        Spacer(Modifier.height(6.dp))
                        ContentDropdownField(
                            value = checksumAlgo,
                            label = "Алгоритм",
                            options = CHECKSUM_ALGORITHMS,
                            onSelect = { checksumAlgo = it },
                            enabled = !urlDownloadRunning
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = checksumValue,
                            onValueChange = { value ->
                                checksumValue = value.trim().filterNot(Char::isWhitespace)
                                formError = null
                            },
                            label = { Text("Контрольная сумма (hex)") },
                            singleLine = true,
                            enabled = !urlDownloadRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(4.dp))

                    ContentSwitchRow(
                        title = "Проверять SSL-сертификат",
                        subtitle = "Отключите для самоподписанных HTTPS-источников",
                        checked = verifyCerts,
                        enabled = !urlDownloadRunning,
                        onCheckedChange = { verifyCerts = it }
                    )
                    Text(
                        "Загрузка по URL требует роли Administrator или прав Datastore.AllocateTemplate и Sys.Modify (либо Sys.AccessNetwork на узле).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    formError?.let { message ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val cleanUrl = url.trim()
                            val cleanFile = filename.trim()
                            val error = when {
                                selectedStorage.isBlank() ->
                                    "Выберите хранилище"
                                !(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) ->
                                    "URL должен начинаться с http:// или https://"
                                cleanUrl.any(Char::isWhitespace) ->
                                    "URL не должен содержать пробелы"
                                cleanFile.isBlank() ->
                                    "Укажите имя файла"
                                cleanFile.contains('/') || cleanFile.contains('\\') ||
                                    cleanFile.contains("..") ->
                                    "Имя файла не должно содержать путь"
                                contentType == "iso" &&
                                    !cleanFile.endsWith(".iso", ignoreCase = true) ->
                                    "Для ISO-образа имя файла должно оканчиваться на .iso"
                                contentType == "import" &&
                                    IMPORT_EXTENSIONS.none {
                                        cleanFile.endsWith(it, ignoreCase = true)
                                    } ->
                                    "Для образа ВМ имя файла должно оканчиваться на .qcow2, .raw, .vmdk или .ova"
                                checksumEnabled && checksumValue.isBlank() ->
                                    "Укажите контрольную сумму или отключите проверку"
                                else -> null
                            }
                            if (error != null) {
                                formError = error
                            } else {
                                formError = null
                                vm.downloadByUrl(
                                    storage = selectedStorage,
                                    contentType = contentType,
                                    url = cleanUrl,
                                    filename = cleanFile,
                                    checksum = if (checksumEnabled) checksumValue.trim() else null,
                                    checksumAlgorithm = if (checksumEnabled) checksumAlgo else null,
                                    verifyCertificates = verifyCerts
                                )
                            }
                        },
                        enabled = !urlDownloadRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (urlDownloadRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Загрузка…")
                        } else {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                if (contentType == "iso") "Скачать ISO-образ"
                                else "Скачать образ ВМ"
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (selectedStorage.isNotBlank()) {
                            "В хранилище «$selectedStorage»"
                        } else {
                            "В хранилище"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${installed.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    contentLabel(contentType),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (installed.isEmpty()) {
                item {
                    Text(
                        if (selectedStorage.isBlank()) {
                            "Хранилище не выбрано"
                        } else {
                            "Файлов этого типа в хранилище пока нет"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            } else {
                items(installed, key = { it.volid }) { file ->
                    ContentFileRow(file)
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadsCard(
    running: List<ContentDownloadItem>,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Загрузки",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            running.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${item.kindLabel} → ${item.storage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentFileRow(file: StorageContent) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(
                icon = Icons.Default.Description,
                size = 36.dp,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    file.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val details = buildString {
                    append(contentLabel(file.content))
                    if (file.size > 0) append(" · ${formatBytes(file.size)}")
                    file.format?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                }
                Text(
                    details,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ContentSwitchRow(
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
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContentDropdownField(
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
