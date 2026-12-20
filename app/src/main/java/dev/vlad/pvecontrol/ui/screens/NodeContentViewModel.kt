package dev.vlad.pvecontrol.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.model.ApplianceTemplate
import dev.vlad.pvecontrol.data.model.Storage
import dev.vlad.pvecontrol.data.model.StorageContent
import dev.vlad.pvecontrol.data.net.PveException
import dev.vlad.pvecontrol.data.net.readableMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun storageContentKey(storage: String, content: String): String = "$content|$storage"

/** Active file upload to storage. */
data class ContentDownloadItem(
    val key: String,
    val kind: String,
    val title: String,
    val storage: String,
    val contentType: String
) {
    val kindLabel: String
        get() = when (kind) {
            "template" -> "Шаблон LXC"
            else -> contentLabel(contentType)
        }
}

internal fun contentLabel(contentType: String): String = when (contentType) {
    "vztmpl" -> "Шаблон LXC"
    "iso" -> "ISO-образ"
    "import" -> "Образ диска ВМ"
    else -> contentType
}

data class NodeContentUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val storages: List<Storage> = emptyList(),
    val appliances: List<ApplianceTemplate> = emptyList(),
    val catalogError: String? = null,
    val contents: Map<String, List<StorageContent>> = emptyMap(),
    val running: List<ContentDownloadItem> = emptyList()
)

/** Uploads LXC templates, ISOs, and VM disk images to node storage. */
class NodeContentViewModel(
    private val session: SessionManager,
    private val node: String
) : ViewModel() {

    private val _state = MutableStateFlow(NodeContentUiState())
    val state: StateFlow<NodeContentUiState> = _state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    private fun load(initial: Boolean) {
        viewModelScope.launch {
            val current = _state.value
            _state.update {
                it.copy(
                    loading = initial && it.storages.isEmpty(),
                    refreshing = !initial,
                    error = null
                )
            }
            try {
                val api = session.api
                val storages = api.storages(node).filter { it.active }
                val catalog = runCatching { api.aplinfo(node) }
                val contents = coroutineScope {
                    val jobs = storages.flatMap { storage ->
                        listOf("vztmpl", "iso", "import")
                            .filter { storage.hasContent(it) }
                            .map { type ->
                                async {
                                    val list = runCatching {
                                        api.storageContent(node, storage.storage, type)
                                    }.getOrDefault(emptyList())
                                    storageContentKey(storage.storage, type) to list
                                }
                            }
                    }
                    jobs.awaitAll().toMap()
                }
                _state.update { state ->
                    state.copy(
                        loading = false,
                        refreshing = false,
                        error = null,
                        storages = storages,
                        appliances = catalog.getOrElse { current.appliances },
                        catalogError = catalog.exceptionOrNull()?.readableMessage(
                            "Не удалось получить каталог шаблонов Proxmox"
                        ),
                        contents = contents
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = e.readableMessage("Не удалось загрузить хранилища узла")
                    )
                }
            }
        }
    }

    /** Downloads an LXC template from the Proxmox catalog to the selected storage. */
    fun downloadTemplate(storage: String, item: ApplianceTemplate) {
        val key = "template|$storage|${item.template}"
        if (_state.value.running.any { it.key == key }) return
        val title = item.title
        viewModelScope.launch {
            _state.update {
                it.copy(
                    running = it.running + ContentDownloadItem(
                        key = key,
                        kind = "template",
                        title = title,
                        storage = storage,
                        contentType = "vztmpl"
                    )
                )
            }
            try {
                val upid = session.api.downloadAppliance(node, storage, item.template)
                    ?: throw PveException("Proxmox не вернул задачу загрузки")
                session.api.awaitTask(
                    node = node,
                    upid = upid,
                    timeoutMs = 6 * 60 * 60 * 1000L,
                    intervalMs = 2_000L
                )
                _events.emit("Шаблон «$title» загружен в «$storage»")
                load(initial = false)
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось скачать шаблон «$title»"))
            } finally {
                _state.update { state ->
                    state.copy(running = state.running.filterNot { it.key == key })
                }
            }
        }
    }

    /** Downloads an ISO, template, or VM disk image from a URL. */
    fun downloadByUrl(
        storage: String,
        contentType: String,
        url: String,
        filename: String,
        checksum: String?,
        checksumAlgorithm: String?,
        verifyCertificates: Boolean
    ) {
        if (_state.value.running.any { it.kind == "url" }) return
        val key = "url|$storage|$contentType|$filename|${System.currentTimeMillis()}"
        viewModelScope.launch {
            _state.update {
                it.copy(
                    running = it.running + ContentDownloadItem(
                        key = key,
                        kind = "url",
                        title = filename,
                        storage = storage,
                        contentType = contentType
                    )
                )
            }
            try {
                val upid = session.api.downloadUrl(
                    node = node,
                    storage = storage,
                    content = contentType,
                    url = url,
                    filename = filename,
                    checksum = checksum,
                    checksumAlgorithm = checksumAlgorithm,
                    verifyCertificates = verifyCertificates
                ) ?: throw PveException("Proxmox не вернул задачу загрузки")
                session.api.awaitTask(
                    node = node,
                    upid = upid,
                    timeoutMs = 12 * 60 * 60 * 1000L,
                    intervalMs = 2_000L
                )
                _events.emit("Файл «$filename» загружен в «$storage»")
                load(initial = false)
            } catch (e: Exception) {
                _events.emit(e.readableMessage("Не удалось скачать «$filename»"))
            } finally {
                _state.update { state ->
                    state.copy(running = state.running.filterNot { it.key == key })
                }
            }
        }
    }
}
