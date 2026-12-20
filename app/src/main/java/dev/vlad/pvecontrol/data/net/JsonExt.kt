package dev.vlad.pvecontrol.data.net

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())

fun JsonElement?.arr(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

fun JsonObject.long(key: String): Long? = num(key)?.toLong()

fun JsonObject.int(key: String): Int? = num(key)?.toInt()

fun JsonObject.bool(key: String): Boolean? {
    val raw = (this[key] as? JsonPrimitive)?.contentOrNull ?: return null
    return raw == "1" || raw.equals("true", ignoreCase = true)
}

fun JsonElement.displayValue(): String = when (this) {
    is JsonPrimitive -> contentOrNull ?: toString()
    is JsonArray -> joinToString(", ") { it.displayValue() }
    else -> toString()
}
