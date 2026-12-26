package dev.vlad.pvecontrol.data.net

import dev.vlad.pvecontrol.data.model.AuthType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class ClientConfig(
    val host: String,
    val port: Int,
    val user: String,
    val realm: String,
    val authType: AuthType,
    val password: String?,
    val tokenId: String?,
    val tokenSecret: String?,
    val allowInsecure: Boolean
) {
    val scheme: String = if (host.startsWith("http://", ignoreCase = true)) "http" else "https"

    val cleanHost: String = host
        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        .trimEnd('/')
        .substringBefore('/')

    val origin: String get() = "$scheme://$cleanHost:$port"

    val baseUrl: String get() = "$origin/api2/json"

    val authUser: String get() = if (user.contains('@')) user else "$user@$realm"

    val tokenHeader: String?
        get() = if (authType == AuthType.TOKEN && !tokenId.isNullOrBlank()) {
            "PVEAPIToken=$authUser!$tokenId=${tokenSecret.orEmpty()}"
        } else {
            null
        }
}

/**
 * Low-level HTTP client for the Proxmox VE API.
 * Supports password login (ticket + CSRF) and API token authentication.
 */
class ProxmoxClient(
    val config: ClientConfig,
    callTimeoutSeconds: Long? = null
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val http: OkHttpClient = clientBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .apply {
            if (callTimeoutSeconds != null) {
                callTimeout(callTimeoutSeconds, TimeUnit.SECONDS)
            }
        }
        .build()

    /** Dedicated WebSocket console client: no read timeout and HTTP/1.1 only. */
    private val wsHttp: OkHttpClient = clientBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .protocols(listOf(Protocol.HTTP_1_1))
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private fun clientBuilder(): OkHttpClient.Builder = OkHttpClient.Builder().apply {
        if (config.allowInsecure) {
            sslSocketFactory(trustAllFactory(), trustAllManager())
            hostnameVerifier { _, _ -> true }
        }
    }

    private val loginLock = Mutex()

    @Volatile
    private var ticket: String? = null

    @Volatile
    private var csrfToken: String? = null

    val ticketValue: String? get() = ticket

    suspend fun login() {
        if (config.authType == AuthType.TOKEN) {
            if (config.tokenHeader == null) throw PveException("Не указан API-токен")
            return
        }
        withContext(Dispatchers.IO) {
            loginLock.withLock {
                if (ticket != null) return@withLock
                if (config.password.isNullOrEmpty()) throw PveException("Не указан пароль")
                val body = FormBody.Builder()
                    .add("username", config.authUser)
                    .add("password", config.password)
                    .build()
                val request = Request.Builder()
                    .url("${config.baseUrl}/access/ticket")
                    .post(body)
                    .header("Accept", "application/json")
                    .build()
                val (code, text) = execute(request)
                if (code == 401 || code == 403) throw PveException("Неверный пользователь или пароль", code)
                val data = parse(code, text).obj()
                val newTicket = data.str("ticket")
                    ?: throw PveException("Сервер не вернул авторизационный ticket", code)
                ticket = newTicket
                csrfToken = data.str("CSRFPreventionToken")
            }
        }
    }

    suspend fun get(path: String, query: Map<String, String> = emptyMap()): JsonElement =
        call("GET", path, query = query)

    suspend fun post(path: String, form: Map<String, String> = emptyMap()): JsonElement =
        call("POST", path, form = form)

    suspend fun put(path: String, form: Map<String, String> = emptyMap()): JsonElement =
        call("PUT", path, form = form)

    suspend fun delete(path: String, query: Map<String, String> = emptyMap()): JsonElement =
        call("DELETE", path, query = query)

    /**
     * Opens a WebSocket to the Proxmox API (used for hidden shell sessions).
     * Authentication is passed the same way as in regular requests: cookie or API token.
     */
    fun openWebSocket(
        path: String,
        query: Map<String, String> = emptyMap(),
        listener: WebSocketListener
    ): WebSocket {
        val httpUrl = buildUrl(
            "${config.baseUrl}${if (path.startsWith("/")) path else "/$path"}",
            query
        )
        // OkHttp only accepts ws/wss schemes in string WebSocket URLs.
        val wsUrl = httpUrl.toString().let { url ->
            if (url.startsWith("https://")) "wss://" + url.removePrefix("https://")
            else "ws://" + url.removePrefix("http://")
        }
        val builder = Request.Builder()
            .url(wsUrl)
            .header("Origin", config.origin)
            .header("Sec-WebSocket-Protocol", "binary")
        config.tokenHeader?.let { builder.header("Authorization", it) }
        ticket?.let { builder.header("Cookie", "PVEAuthCookie=$it") }
        return wsHttp.newWebSocket(builder.build(), listener)
    }

    private suspend fun call(
        method: String,
        path: String,
        form: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap()
    ): JsonElement = withContext(Dispatchers.IO) {
        if (config.authType == AuthType.PASSWORD && ticket == null) login()

        var (code, text) = execute(buildRequest(method, path, form, query))

        if (code == 401 && config.authType == AuthType.PASSWORD) {
            ticket = null
            csrfToken = null
            login()
            val retry = execute(buildRequest(method, path, form, query))
            code = retry.first
            text = retry.second
        }

        parse(code, text)
    }

    private fun buildRequest(
        method: String,
        path: String,
        form: Map<String, String>,
        query: Map<String, String>
    ): Request {
        val url: HttpUrl = buildUrl("${config.baseUrl}${if (path.startsWith("/")) path else "/$path"}", query)
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")

        config.tokenHeader?.let { builder.header("Authorization", it) }
        ticket?.let { builder.header("Cookie", "PVEAuthCookie=$it") }
        if (method != "GET") {
            csrfToken?.let { builder.header("CSRFPreventionToken", it) }
        }

        val body: RequestBody? = when (method) {
            "GET" -> null
            "DELETE" -> null
            else -> FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        }

        return when (method) {
            "GET" -> builder.get().build()
            "POST" -> builder.post(body!!).build()
            "PUT" -> builder.put(body!!).build()
            "DELETE" -> builder.delete().build()
            else -> builder.method(method, body).build()
        }
    }

    private fun buildUrl(raw: String, query: Map<String, String>): HttpUrl {
        val builder = raw.toHttpUrl().newBuilder()
        query.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build()
    }

    private fun execute(request: Request): Pair<Int, String> {
        val response = try {
            http.newCall(request).execute()
        } catch (e: UnknownHostException) {
            throw PveException("Сервер не найден. Проверьте адрес и сеть", 0)
        } catch (e: SocketTimeoutException) {
            throw PveException("Сервер не отвечает (таймаут)", 0)
        } catch (e: Exception) {
            throw PveException(e.readableMessage("Ошибка сети"), 0)
        }
        response.use {
            return it.code to (it.body?.string().orEmpty())
        }
    }

    private fun parse(code: Int, text: String): JsonElement {
        if (code !in 200..299) throw PveException(extractError(code, text), code)
        if (text.isBlank()) return JsonNull
        val root = runCatching { json.parseToJsonElement(text) }.getOrElse {
            throw PveException("Некорректный ответ сервера", code)
        }
        return (root as? JsonObject)?.get("data") ?: root
    }

    private fun extractError(code: Int, text: String): String {
        val fallback = when (code) {
            400 -> "Некорректный запрос"
            401 -> "Ошибка авторизации"
            403 -> "Недостаточно прав"
            404 -> "Объект не найден"
            500 -> "Внутренняя ошибка сервера"
            501 -> "Операция не поддерживается"
            595 -> "Сервис недоступен"
            else -> "Ошибка HTTP $code"
        }
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return fallback
        val message = root.str("message")
        val errors = (root["errors"] as? JsonObject)?.entries?.joinToString("; ") {
            "${it.key}: ${it.value.displayValue()}"
        }
        return listOfNotNull(message, errors)
            .filter { it.isNotBlank() }
            .joinToString(". ")
            .ifBlank { fallback }
    }

    fun close() {
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
        wsHttp.dispatcher.executorService.shutdown()
        wsHttp.connectionPool.evictAll()
    }

    private companion object {
        fun trustAllManager(): X509TrustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        fun trustAllFactory(): SSLSocketFactory {
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf<TrustManager>(trustAllManager()), SecureRandom())
            return context.socketFactory
        }
    }
}
