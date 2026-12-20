package dev.vlad.pvecontrol.data.net

/** Proxmox API or network error. */
class PveException(
    message: String,
    val code: Int = 0
) : Exception(message)
