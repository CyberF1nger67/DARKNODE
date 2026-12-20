package dev.vlad.pvecontrol.data.net

/** Extracts a readable message from an exception chain. */
fun Throwable.readableMessage(fallback: String): String {
    var current: Throwable? = this
    while (current != null) {
        val message = current.message
        if (!message.isNullOrBlank()) {
            return when {
                message.contains("Trust anchor", ignoreCase = true) ||
                    message.contains("certification path", ignoreCase = true) ||
                    message.contains("CertificateException", ignoreCase = true) ->
                    "Сертификат сервера не доверен. Включите «Самоподписанный сертификат» при подключении."

                message.contains("CLEARTEXT", ignoreCase = true) ->
                    "Android блокирует HTTP-соединение. Используйте HTTPS."

                else -> message
            }
        }
        current = current.cause
    }
    return fallback
}
