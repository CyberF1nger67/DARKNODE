package dev.vlad.pvecontrol

import android.app.Application
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.SettingsStore
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.WolStore
import dev.vlad.pvecontrol.data.monitor.AlertMonitor
import dev.vlad.pvecontrol.data.monitor.AlertMonitorScheduler
import dev.vlad.pvecontrol.data.shutdown.ShutdownScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PveApplication : Application() {

    lateinit var profiles: ProfileStore
        private set

    lateinit var session: SessionManager
        private set

    lateinit var wol: WolStore
        private set

    lateinit var settings: SettingsStore
        private set

    lateinit var shutdowns: ShutdownStore
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        profiles = ProfileStore(this)
        session = SessionManager(profiles)
        wol = WolStore(this)
        settings = SettingsStore(this)
        shutdowns = ShutdownStore(this)
        AlertMonitor.ensureChannel(this)
        if (settings.settings.value.notificationsEnabled) {
            AlertMonitorScheduler.schedule(this)
        }
        appScope.launch {
            runCatching { ShutdownScheduler.restore(this@PveApplication, shutdowns) }
        }
    }
}
