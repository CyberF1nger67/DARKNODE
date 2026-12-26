package dev.vlad.pvecontrol.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.vlad.pvecontrol.data.model.ScheduledShutdown
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.shutdownDataStore by preferencesDataStore(name = "pve_shutdown")

/** Storage for scheduled node shutdowns (DataStore + JSON). */
class ShutdownStore(private val context: Context) {

    private val schedulesKey = stringPreferencesKey("schedules")

    val schedules: Flow<List<ScheduledShutdown>> = context.shutdownDataStore.data.map { prefs ->
        decode(prefs[schedulesKey])
    }

    /** Saves a schedule, replacing an existing one for the same server and node. */
    suspend fun upsert(schedule: ScheduledShutdown): ScheduledShutdown? {
        var replaced: ScheduledShutdown? = null
        context.shutdownDataStore.edit { prefs ->
            val current = decode(prefs[schedulesKey])
            replaced = current.firstOrNull {
                it.id == schedule.id ||
                    (it.profileId == schedule.profileId && it.node == schedule.node)
            }
            val updated = current.filterNot {
                it.id == schedule.id || it.id == replaced?.id
            } + schedule
            prefs[schedulesKey] = encode(updated)
        }
        return replaced
    }

    suspend fun remove(id: String): ScheduledShutdown? {
        var removed: ScheduledShutdown? = null
        context.shutdownDataStore.edit { prefs ->
            val current = decode(prefs[schedulesKey])
            removed = current.firstOrNull { it.id == id }
            if (removed != null) {
                prefs[schedulesKey] = encode(current.filterNot { it.id == id })
            }
        }
        return removed
    }

    /** Removes a cached timer for the given server and node. */
    suspend fun removeFor(profileId: String, node: String): ScheduledShutdown? {
        var removed: ScheduledShutdown? = null
        context.shutdownDataStore.edit { prefs ->
            val current = decode(prefs[schedulesKey])
            removed = current.firstOrNull { it.profileId == profileId && it.node == node }
            if (removed != null) {
                prefs[schedulesKey] = encode(
                    current.filterNot { it.profileId == profileId && it.node == node }
                )
            }
        }
        return removed
    }

    private fun encode(schedules: List<ScheduledShutdown>): String {
        val array = JSONArray()
        schedules.forEach { s ->
            array.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("profileId", s.profileId)
                    put("node", s.node)
                    put("plannedAt", s.plannedAt)
                    put("fireAt", s.fireAt)
                }
            )
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<ScheduledShutdown> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val profileId = o.optString("profileId").takeIf { it.isNotBlank() } ?: continue
                    val node = o.optString("node").takeIf { it.isNotBlank() } ?: continue
                    val plannedAt = o.optLong("plannedAt", 0L)
                    if (plannedAt <= 0L) continue
                    add(
                        ScheduledShutdown(
                            id = id,
                            profileId = profileId,
                            node = node,
                            plannedAt = plannedAt,
                            fireAt = o.optLong("fireAt", plannedAt).takeIf { it > 0L } ?: plannedAt
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
