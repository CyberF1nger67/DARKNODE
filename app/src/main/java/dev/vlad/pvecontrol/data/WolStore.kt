package dev.vlad.pvecontrol.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.vlad.pvecontrol.data.model.WolTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.wolDataStore by preferencesDataStore(name = "pve_wol")

/** Storage for Wake-on-LAN targets (DataStore + JSON). */
class WolStore(private val context: Context) {

    private val targetsKey = stringPreferencesKey("targets")

    val targets: Flow<List<WolTarget>> = context.wolDataStore.data.map { prefs ->
        decode(prefs[targetsKey])
    }

    suspend fun upsert(target: WolTarget) {
        context.wolDataStore.edit { prefs ->
            val current = decode(prefs[targetsKey])
            val updated = if (current.any { it.id == target.id }) {
                current.map { if (it.id == target.id) target else it }
            } else {
                current + target
            }
            prefs[targetsKey] = encode(updated)
        }
    }

    suspend fun delete(id: String) {
        context.wolDataStore.edit { prefs ->
            prefs[targetsKey] = encode(decode(prefs[targetsKey]).filterNot { it.id == id })
        }
    }

    private fun encode(targets: List<WolTarget>): String {
        val array = JSONArray()
        targets.forEach { t ->
            array.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("mac", t.mac)
                    put("broadcast", t.broadcast)
                    put("port", t.port)
                }
            )
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<WolTarget> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val mac = o.optString("mac").takeIf { it.isNotBlank() } ?: continue
                    add(
                        WolTarget(
                            id = o.optString("id").ifBlank { mac },
                            name = o.optString("name").ifBlank { mac },
                            mac = mac,
                            broadcast = o.optString("broadcast").ifBlank { "255.255.255.255" },
                            port = o.optInt("port", 9)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
