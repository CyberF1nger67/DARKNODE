package dev.vlad.pvecontrol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.vlad.pvecontrol.data.ProfileStore
import dev.vlad.pvecontrol.data.SessionManager
import dev.vlad.pvecontrol.data.SettingsStore
import dev.vlad.pvecontrol.data.ShutdownStore
import dev.vlad.pvecontrol.data.WolStore
import dev.vlad.pvecontrol.ui.screens.AboutScreen
import dev.vlad.pvecontrol.ui.screens.ConsoleScreen
import dev.vlad.pvecontrol.ui.screens.CreateGuestScreen
import dev.vlad.pvecontrol.ui.screens.DashboardScreen
import dev.vlad.pvecontrol.ui.screens.GuestEditScreen
import dev.vlad.pvecontrol.ui.screens.GuestScreen
import dev.vlad.pvecontrol.ui.screens.LoginScreen
import dev.vlad.pvecontrol.ui.screens.NodeContentScreen
import dev.vlad.pvecontrol.ui.screens.NodeScreen
import dev.vlad.pvecontrol.ui.screens.NodeSettingsScreen
import dev.vlad.pvecontrol.ui.screens.NodeUpdatesScreen
import dev.vlad.pvecontrol.ui.screens.ProfilesScreen
import dev.vlad.pvecontrol.ui.screens.WolScreen
import java.net.URLDecoder
import java.net.URLEncoder

sealed interface Route {
    data object Profiles : Route
    data class Login(val profileId: String?, val autoConnect: Boolean = false) : Route
    data object Dashboard : Route
    data class Node(val name: String) : Route
    data class CreateGuest(val node: String, val type: String) : Route
    data class NodeSettings(val name: String) : Route
    data class NodeUpdates(val name: String) : Route
    data class NodeContent(val name: String, val tab: Int = 0) : Route
    data class Guest(val node: String, val type: String, val vmid: Int, val name: String) : Route
    data class GuestEdit(val node: String, val type: String, val vmid: Int, val name: String) : Route
    data class Console(val node: String, val type: String, val vmid: Int, val name: String) : Route
    data object About : Route
    data object Wol : Route
}

private fun Route.encode(): String = when (this) {
    Route.Profiles -> "profiles"
    Route.Dashboard -> "dashboard"
    Route.About -> "about"
    Route.Wol -> "wol"
    is Route.Login -> "login|${enc(profileId ?: "")}|$autoConnect"
    is Route.Node -> "node|${enc(name)}"
    is Route.CreateGuest -> "createguest|${enc(node)}|${enc(type)}"
    is Route.NodeSettings -> "nodesettings|${enc(name)}"
    is Route.NodeUpdates -> "nodeupdates|${enc(name)}"
    is Route.NodeContent -> "nodecontent|${enc(name)}|$tab"
    is Route.Guest -> "guest|${enc(node)}|${enc(type)}|$vmid|${enc(name)}"
    is Route.GuestEdit -> "edit|${enc(node)}|${enc(type)}|$vmid|${enc(name)}"
    is Route.Console -> "console|${enc(node)}|${enc(type)}|$vmid|${enc(name)}"
}

private fun decodeRoute(raw: String): Route? {
    val p = raw.split('|')
    return runCatching {
        when (p[0]) {
            "profiles" -> Route.Profiles
            "dashboard" -> Route.Dashboard
            "about" -> Route.About
            "wol" -> Route.Wol
            "login" -> Route.Login(
                profileId = dec(p.getOrElse(1) { "" }).ifBlank { null },
                autoConnect = p.getOrElse(2) { "false" } == "true"
            )
            "node" -> Route.Node(dec(p[1]))
            "createguest" -> Route.CreateGuest(dec(p[1]), dec(p[2]))
            "nodesettings" -> Route.NodeSettings(dec(p[1]))
            "nodeupdates" -> Route.NodeUpdates(dec(p[1]))
            "nodecontent" -> Route.NodeContent(dec(p[1]), p.getOrElse(2) { "0" }.toInt())
            "guest" -> Route.Guest(dec(p[1]), dec(p[2]), p[3].toInt(), dec(p[4]))
            "edit" -> Route.GuestEdit(dec(p[1]), dec(p[2]), p[3].toInt(), dec(p[4]))
            "console" -> Route.Console(dec(p[1]), dec(p[2]), p[3].toInt(), dec(p[4]))
            else -> null
        }
    }.getOrNull()
}

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun dec(value: String): String = URLDecoder.decode(value, "UTF-8")

private val RouteStackSaver: Saver<List<Route>, String> = Saver(
    save = { stack -> stack.joinToString("\n") { it.encode() } },
    restore = { raw ->
        raw.lineSequence()
            .mapNotNull { decodeRoute(it) }
            .toList()
            .ifEmpty { listOf(Route.Profiles) }
    }
)

@Composable
fun PveApp(
    profiles: ProfileStore,
    session: SessionManager,
    wol: WolStore,
    settings: SettingsStore,
    shutdowns: ShutdownStore
) {
    var stack by rememberSaveable(stateSaver = RouteStackSaver) {
        mutableStateOf<List<Route>>(listOf(Route.Profiles))
    }
    var nodeTab by rememberSaveable { mutableIntStateOf(0) }

    val current = stack.last()
    val pop: () -> Unit = {
        if (stack.size > 1) stack = stack.dropLast(1)
    }
    val push: (Route) -> Unit = { route -> stack = stack + route }

    BackHandler(enabled = stack.size > 1) { pop() }

    when (current) {
        is Route.Profiles -> ProfilesScreen(
            store = profiles,
            onAdd = { push(Route.Login(null)) },
            onOpen = { profile -> push(Route.Login(profile.id, autoConnect = true)) },
            onEdit = { profile -> push(Route.Login(profile.id, autoConnect = false)) },
            onOpenSettings = { push(Route.About) },
            onOpenWol = { push(Route.Wol) }
        )

        is Route.Login -> LoginScreen(
            store = profiles,
            session = session,
            profileId = current.profileId,
            autoConnect = current.autoConnect,
            onBack = pop,
            onConnected = { stack = listOf(Route.Profiles, Route.Dashboard) }
        )

        is Route.Dashboard -> DashboardScreen(
            session = session,
            shutdowns = shutdowns,
            onOpenNode = { node ->
                nodeTab = 0
                push(Route.Node(node))
            },
            onOpenUpdates = { node -> push(Route.NodeUpdates(node)) },
            onOpenSettings = { push(Route.About) },
            onLogout = { stack = listOf(Route.Profiles) }
        )

        is Route.Node -> NodeScreen(
            session = session,
            nodeName = current.name,
            shutdowns = shutdowns,
            tab = nodeTab,
            onTabChange = { nodeTab = it },
            onBack = pop,
            onOpenSettings = { push(Route.NodeSettings(current.name)) },
            onOpenUpdates = { push(Route.NodeUpdates(current.name)) },
            onOpenContent = { push(Route.NodeContent(current.name, 0)) },
            onCreateGuest = { type ->
                push(Route.CreateGuest(current.name, type))
            },
            onOpenGuest = { guest ->
                push(Route.Guest(guest.node, guest.type, guest.vmid, guest.name))
            }
        )

        is Route.CreateGuest -> CreateGuestScreen(
            session = session,
            node = current.node,
            initialType = current.type,
            onBack = pop,
            onCreated = pop
        )

        is Route.NodeSettings -> NodeSettingsScreen(
            session = session,
            nodeName = current.name,
            onBack = pop
        )

        is Route.NodeContent -> NodeContentScreen(
            session = session,
            nodeName = current.name,
            initialTab = current.tab,
            onBack = pop
        )

        is Route.NodeUpdates -> NodeUpdatesScreen(
            session = session,
            nodeName = current.name,
            onBack = pop
        )

        is Route.Guest -> GuestScreen(
            session = session,
            node = current.node,
            type = current.type,
            vmid = current.vmid,
            fallbackName = current.name,
            onBack = pop,
            onOpenConsole = {
                push(Route.Console(current.node, current.type, current.vmid, current.name))
            },
            onEdit = {
                push(Route.GuestEdit(current.node, current.type, current.vmid, current.name))
            }
        )

        is Route.GuestEdit -> GuestEditScreen(
            session = session,
            node = current.node,
            type = current.type,
            vmid = current.vmid,
            fallbackName = current.name,
            onBack = pop,
            onDeleted = {
                stack = if (stack.size > 2) stack.dropLast(2) else listOf(Route.Profiles)
            }
        )

        is Route.Console -> ConsoleScreen(
            session = session,
            node = current.node,
            type = current.type,
            vmid = current.vmid,
            guestName = current.name,
            onBack = pop
        )

        is Route.About -> AboutScreen(settings = settings, onBack = pop)

        is Route.Wol -> WolScreen(
            store = wol,
            profiles = profiles,
            onBack = pop
        )
    }
}
