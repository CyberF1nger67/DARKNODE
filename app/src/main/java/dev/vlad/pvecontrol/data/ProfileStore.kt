package dev.vlad.pvecontrol.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.vlad.pvecontrol.data.model.AuthType
import dev.vlad.pvecontrol.data.model.ServerProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.profileDataStore by preferencesDataStore(name = "pve_profiles")

/** Storage for saved servers (DataStore + JSON). */
class ProfileStore(private val context: Context) {

    private val profilesKey = stringPreferencesKey("profiles")

    val profiles: Flow<List<ServerProfile>> = context.profileDataStore.data.map { prefs ->
        decode(prefs[profilesKey])
    }

    suspend fun get(id: String): ServerProfile? {
        var result: ServerProfile? = null
        context.profileDataStore.edit { prefs ->
            result = decode(prefs[profilesKey]).firstOrNull { it.id == id }
        }
        return result
    }

    suspend fun upsert(profile: ServerProfile) {
        context.profileDataStore.edit { prefs ->
            val current = decode(prefs[profilesKey])
            val updated = if (current.any { it.id == profile.id }) {
                current.map { if (it.id == profile.id) profile else it }
            } else {
                current + profile
            }
            prefs[profilesKey] = encode(updated)
        }
    }

    suspend fun delete(id: String) {
        context.profileDataStore.edit { prefs ->
            prefs[profilesKey] = encode(decode(prefs[profilesKey]).filterNot { it.id == id })
        }
    }

    suspend fun touch(id: String) {
        context.profileDataStore.edit { prefs ->
            val current = decode(prefs[profilesKey])
            if (current.none { it.id == id }) return@edit
            prefs[profilesKey] = encode(
                current.map { if (it.id == id) it.copy(lastUsed = System.currentTimeMillis()) else it }
            )
        }
    }

    private fun encode(profiles: List<ServerProfile>): String {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("host", p.host)
                    put("port", p.port)
                    put("username", p.username)
                    put("realm", p.realm)
                    put("authType", p.authType.name)
                    put("passwordEnc", p.passwordEnc)
                    put("tokenId", p.tokenId)
                    put("tokenSecretEnc", p.tokenSecretEnc)
                    put("allowInsecure", p.allowInsecure)
                    put("lastUsed", p.lastUsed)
                }
            )
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<ServerProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val host = o.optString("host").takeIf { it.isNotBlank() } ?: continue
                    add(
                        ServerProfile(
                            id = o.optString("id").ifBlank { host },
                            name = o.optString("name").ifBlank { host },
                            host = host,
                            port = o.optInt("port", 8006),
                            username = o.optString("username", "root"),
                            realm = o.optString("realm", "pam"),
                            authType = runCatching {
                                AuthType.valueOf(o.optString("authType", AuthType.PASSWORD.name))
                            }.getOrDefault(AuthType.PASSWORD),
                            passwordEnc = o.optString("passwordEnc").takeIf { it.isNotBlank() },
                            tokenId = o.optString("tokenId").takeIf { it.isNotBlank() },
                            tokenSecretEnc = o.optString("tokenSecretEnc").takeIf { it.isNotBlank() },
                            allowInsecure = o.optBoolean("allowInsecure", true),
                            lastUsed = o.optLong("lastUsed", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
