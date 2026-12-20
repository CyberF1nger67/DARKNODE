package dev.vlad.pvecontrol.data.model

/** Parameters of /etc/ksmtuned.conf (Kernel Samepage Merging). */
data class KsmConfig(
    val monitorInterval: Int = 60,
    val sleepMsec: Int = 100,
    val npagesBoost: Int = 300,
    val npagesDecay: Int = -50,
    val npagesMin: Int = 64,
    val npagesMax: Int = 1250,
    val thresCoef: Int = 20,
    val thresConst: Int = 2048
)

/** KSM and ksmtuned state on a Proxmox node. */
data class KsmData(
    val installed: Boolean = false,
    val configExists: Boolean = false,
    val rawConfig: String = "",
    val config: KsmConfig = KsmConfig(),
    val serviceActive: Boolean = false,
    val serviceState: String = "",
    val serviceEnabled: Boolean = false,
    val serviceEnabledState: String = "",
    val runMode: Int = 0,
    val pagesShared: Long = 0L,
    val pagesSharing: Long = 0L,
    val pagesUnshared: Long = 0L,
    val pagesVolatile: Long = 0L,
    val fullScans: Long = 0L,
    val pagesToScan: Int = 0,
    val sleepMillisecs: Int = 0,
    val mergeAcrossNodes: Int = 0,
    val memTotalKb: Long = 0L,
    val freeKb: Long = 0L,
    val committedKb: Long = 0L,
    val thresKb: Long = 0L,
    val effectiveSleepMs: Int = 0,
    val psMetric: String = "",
    val shouldRun: Boolean = false
) {
    val running: Boolean get() = runMode != 0
    val savingsBytes: Long
        get() = ((pagesSharing - pagesShared).coerceAtLeast(0L)) * 4096L
    val thresPercent: Double
        get() = if (memTotalKb > 0) thresKb.toDouble() / memTotalKb.toDouble() else 0.0
    val freePercent: Double
        get() = if (memTotalKb > 0) freeKb.toDouble() / memTotalKb.toDouble() else 0.0
}
