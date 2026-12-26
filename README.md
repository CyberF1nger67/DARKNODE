# DARKNODE

**English** | [Русский](README.ru.md)

An unofficial Android client for **Proxmox VE** built with Kotlin and Jetpack Compose.
It lets you save server credentials, connect to your Proxmox servers, and manage nodes,
virtual machines, and LXC containers directly from your phone.

The app UI is currently in Russian.

## Features

- Multiple servers in the list; login details are remembered.
- Passwords and API token secrets are encrypted with a key stored in **Android Keystore** (AES/GCM).
- Sign in with a username/password (`root@pam`, PVE user) or an **API token**.
- Support for self-signed TLS certificates (toggle on connection).
- Cluster overview: nodes, CPU/memory/disk usage, uptime, VM and container counts.
- Node screen: lists of VMs, containers, tasks, and storages.
- Auto-refresh on open screens: node, guest, task, and cluster resource state
  is refreshed in the background without a manual "Refresh" button; after
  starting, stopping, or rebooting a guest, the screen waits for the state
  change and immediately updates the power buttons.
- **KSM** tab on the node screen: memory page merging state, RAM savings,
  threshold and activation time calculation, editable
  `/etc/ksmtuned.conf` parameters, and `ksmtuned` service control.
- Create LXC containers and virtual machines: VMID, resources, disk,
  OS template or ISO image, network, and start after creation.
- Download LXC templates from the Proxmox catalog, ISO images, and cloud VM
  disk images (qcow2/raw/vmdk/ova) by URL with checksum verification.
- Guest screen: state, CPU/memory/disk/network, and configuration.
- Guest power management: start, graceful shutdown, reboot, and forced stop.
- Shut down and reboot the Proxmox node itself with confirmation by server
  name (buttons on the dashboard and in the node menu).
- Scheduled node shutdown at a chosen date and time: the app installs a
  one-shot systemd timer on the Proxmox host over SSH; it fires even when the
  phone is switched off or offline.
- Wake on LAN: send a magic packet to power on a server from the main menu.
- Edit VM and container parameters: name/hostname, description, tags, cores,
  sockets (VM), memory, swap (CT), start on boot, deletion protection, and
  QEMU guest agent.
- Human-friendly parameter editing: search the catalog, categories,
  display names, format hints, and an appropriate input type (number,
  switch, options). A "Custom key" fallback is available for non-standard
  parameters.
- Dedicated network and IP wizard: bridge, DHCP or static address with
  netmask, gateway, VLAN, MAC, and firewall. For VMs, the address is written
  to `ipconfigN` (cloud-init).
- Full configuration editor: any LXC/VM parameter (network, mount points,
  DNS, features, unprivileged, lxc.*, etc.) can be edited, added, or removed
  and is applied via `PUT .../config`.
- Resize disks (grow only).
- Clone guests and migrate between cluster nodes.
- Back up guests (vzdump) to a storage that supports backups.
- Delete VMs/containers with confirmation by VMID.
- Snapshots: create (with RAM for VMs), roll back, and delete.
- Built-in noVNC (VMs) / xterm.js (containers) console inside a WebView.
- Node updates: list available packages, update repositories
  (`apt-get update`), and install updates automatically without a console
  or manual confirmations.
- Proxmox node settings: description, guest startup delay, ballooning target,
  DNS servers and search domain, and time zone.
- Node networking: create and edit Linux bridges, ports, VLAN aware, MTU,
  static address and gateway, delete interfaces, and apply configuration
  separately.
- System services: start, stop, and restart, with protection against stopping
  critical services.
- Proxmox subscription: status, expiry, level, and key — install and remove.
- Appearance: choose the theme (system, light, dark) and accent color
  (amber, blue, green, violet, red).
- Notifications for node or guest failures and high disk usage (from 90%):
  background checks of the last opened server about every 15 minutes,
  a separate enable switch, notification permission request, and a
  "Check now" button.
- Pull-to-refresh.

## Requirements

- Android 8.0 (API 26) or newer.
- Proxmox VE 7.x / 8.x / 9.x.
- Network access to the PVE web interface (usually port 8006).

## Building

The project is built and tested with JDK 17 and Android SDK 35 (app version 2.8,
versionCode 19).

```bash
# from the project root
export ANDROID_HOME=/path/to/Android/Sdk
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:assembleDebug
```

The APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

You can also open the project in Android Studio (Ladybug or newer) and press Run.

## Connecting to a server

1. Tap **"Add server"**.
2. Enter the address (IP or domain), port (default `8006`), user
   (for example `root`), and realm (`pam` or `pve`).
3. Enter the password **or** switch to an API token:
   - in PVE, open **Datacenter → Permissions → API Tokens**;
   - create a token and copy the secret (it is shown only once);
   - power management requires the `PVEVMAdmin`/`PVEAdmin` privileges
     (the `PVEAuditor` role is read-only).
4. If PVE uses a self-signed certificate, keep the
   **"Self-signed certificate"** toggle enabled.
5. Tap **"Connect"** — the server is saved automatically.

On the next launch, simply tap a server in the list and the app will connect
with the saved credentials. The pencil button opens server settings without
connecting automatically.

### Console

The Proxmox web console requires a session ticket, which is issued only for
password login. Therefore, when signed in with an API token, the console button
shows a hint while all other features work as usual. Use an account with a
password for the console (you can create a dedicated user).

The console is adapted for Android on-screen keyboards:

- the xterm.js/noVNC page is scaled to the device width, so the terminal fills
  the screen instead of staying blank;
- the xterm.js terminal font is reduced for phones (the size is stored in
  `localStorage` as `pve-xterm-fontSize`) so more console lines fit on screen;
- tapping the terminal opens the keyboard, and the console area shrinks instead
  of being covered;
- the keyboard button in the top bar forces input even if the keyboard was hidden;
- a special keys panel above the keyboard provides `Esc`, `Tab`, `Ctrl+C`,
  arrow keys, and `Enter`; it can be collapsed with the down arrow;
- in landscape orientation with the keyboard open, the top bar and special keys
  panel are hidden to give more space to the terminal.

### Creating a guest

On the node screen, the **"Create"** button on the **VM** or **CT** tab opens
the creation wizard (the type can be switched inside the wizard):

- **VMID** is pre-filled with the next free ID; also name, cores, memory, swap,
  and disk;
- disk storage and image: a container template (`vztmpl`) for CT or an
  ISO image for VM (ISO is optional);
- network: bridge; for containers, DHCP or a static IP with gateway;
- for containers: `root` password, `unprivileged` mode, and start after creation;
- for VMs: OS type (Linux/Windows), QEMU guest agent, and start after creation.

Container templates and ISO images can be downloaded directly from the app
(see below) or selected from files already stored in Proxmox storages.
After creation, the guest appears in the node list; advanced settings (EFI, TPM,
extra disks, network, boot order) can be changed in its parameters.
If an ISO is selected for a VM, detach the image or change the boot order after
installing the OS.

### Templates and images

On the node screen, open the **"Disks"** tab and tap the
**"Templates and images"** card:

- **LXC templates** — the node `aplinfo` catalog: common system templates
  (Debian, Ubuntu, Alpine, Fedora, Rocky, Arch, etc.) and the full list with
  search. Choose a storage with `vztmpl` content; already installed files are
  marked, and downloads run as Proxmox tasks.
- **ISOs and VM images** — download by URL into a storage with `iso` or
  `import` content. Ready-made links to official ISOs (Alpine, Debian, Ubuntu)
  and cloud images (Debian, Ubuntu, Rocky, Fedora) are provided, or you can
  enter a custom URL, file name, checksum (SHA-256/512/384/224, SHA-1, MD5),
  and disable SSL verification for self-signed sources.
- For `import`, Proxmox accepts file names ending in `.qcow2`, `.raw`, `.vmdk`,
  and `.ova`; the `.img` suffix of cloud images is automatically replaced with
  `.qcow2`.
- Download progress and the file list of the selected storage are shown on
  screen; new templates and ISOs become available for guest creation as soon as
  the download finishes.

The `PVEAdmin` role is sufficient for the template catalog. Downloading by URL
requires `Datastore.AllocateTemplate` and `Sys.Modify` (the `Administrator`
role) or `Sys.AccessNetwork` on the node.

### System updates

The **"Updates"** button on the dashboard power card and the icon on the node
screen open the package list:

- **"Check for updates"** runs `apt-get update` on the node and reloads the
  list of available packages;
- installed and new versions, package origin, and description are shown;
- **"Update system"** upgrades the server automatically: the app refreshes
  package lists and runs a non-interactive `apt-get dist-upgrade` without
  opening a terminal or asking for confirmations. The current stage, package,
  and recent log lines are shown on screen; the update list refreshes after
  completion, and a hint to reboot the node appears when a new kernel is installed.
- The command is available when signed in as `root@pam` with a password — with
  an API token, the package list is read-only. Proxmox has no dedicated API for
  upgrades, so the app uses a secure termproxy session hidden from the user.

Do not power off the server during an update. After a kernel update, a node
reboot may be required.

### KSM (Kernel Samepage Merging)

On the node screen, open the **KSM** tab:

- KSM status (`run`), `ksmtuned` service and autostart, shared page counts,
  and RAM savings (`(pages_sharing - pages_shared) × 4096`);
- activation threshold calculation from `/proc/meminfo`:
  `max(KSM_THRES_COEF% of RAM, KSM_THRES_CONST)`, current free memory and memory
  used by virtual machines, and estimated scanner sleep
  `max(10, KSM_SLEEP_MSEC × 16 GiB / RAM)`;
- all `/etc/ksmtuned.conf` parameters (`KSM_THRES_COEF`, `KSM_THRES_CONST`,
  `KSM_SLEEP_MSEC`, `KSM_MONITOR_INTERVAL`, `KSM_NPAGES_MIN/MAX/BOOST/DECAY`)
  with editing and value validation; saving updates the file while preserving
  comments and restarts the `ksmtuned` service;
- buttons to start, stop, and restart the `ksmtuned` service.

Proxmox does not expose this data through its API, so the tab reads and modifies
it through a hidden termproxy session. It is available when signed in as
`root@pam` with a password; with an API token or another account, the tab shows
an explanation.

### Guest parameters

The pencil button on the VM or container screen opens editing:

- name/hostname, description, tags;
- cores, sockets (VM), memory, swap (CT);
- start on boot, deletion protection, QEMU guest agent;
- disk resizing (grow only);
- disk and mount point wizard: storage, size, path inside the container,
  read-only mode, backup/quota/replicate, cache, discard, SSD, and iothread,
  plus attaching an ISO as CD/DVD;
- clone, migrate to another node, back up, delete;
- **"All parameters"** section — full configuration editor: network (`net0…`),
  mount points (`mp0…`), `rootfs`, DNS, `features`, `unprivileged`, `ostype`,
  `arch`, `cpulimit`, `startup`, raw `lxc.*`, and any other keys. Parameters can
  be changed, added, and removed; changes are applied with a single button, and
  removed keys are sent to Proxmox via `delete=…`.

Core and memory changes apply to a running VM only when hotplug is enabled;
otherwise they take effect after a reboot. Disks can only be grown. Container
parameters `rootfs`, `mp*`, `net*`, `features`, and `unprivileged` apply after a
container restart.

Bind-mounting node directories into a container ("Node directory" in the disk
wizard) is allowed by Proxmox only for `root@pam`; for other users it returns
`Only root can use bind mount points`.

Required PVE privileges: `VM.Config.*` for settings, `VM.PowerMgmt` for power,
`VM.Clone` for cloning, `VM.Migrate` for migration, `VM.Backup` and
`Datastore.AllocateSpace` for backups, and `VM.Allocate` for deletion.

### Server settings

The gear button on the node screen opens the Proxmox host settings:

- **System** — node description, guest startup delay, ballooning target;
- **DNS and search** — up to three DNS servers and a search domain;
- **Date and time** — time zone from the list or entered manually;
- **Network** — `vmbr*` interfaces and physical ports: address with netmask,
  gateway, bridge ports, VLAN aware, MTU, comment, autostart. New interfaces
  and edits are saved to the configuration but take effect only after pressing
  **"Apply"** — the server connection may briefly drop;
- **Services** — system service status and start/stop/restart commands.
  Stopping `pveproxy`, `pvedaemon`, and `pve-cluster` is blocked so you do not
  lose access to the web interface;
- **Subscription** — key status and expiry, installing a new key, and removing
  the current one.

### Appearance and notifications

The **"Appearance and notifications"** item in the main menu opens the app
settings screen:

- interface theme: system, light, or dark;
- accent color: amber, blue, green, violet, or red;
- problem notifications: node or guest failure (VM/CT), container stop, and
  disk usage from 90% (re-armed after it drops below 85%);
- background checks of the last opened server about every 15 minutes via
  `AlarmManager`; the first check only records a baseline and sends no
  notifications;
- notification switch, `POST_NOTIFICATIONS` permission request on Android 13+,
  and a **"Check now"** button for a manual check.

On Android 8.0+, the notification channel is created automatically. The app
reschedules background checks after device reboot.

### Scheduled server shutdown

A node can be shut down at a chosen date and time. The app connects to the
Proxmox host over SSH (port 22) with the saved `root@pam` password and creates
a one-shot systemd timer:

- `/etc/systemd/system/darknode-shutdown-<node>.timer` and `.service`;
- `/etc/darknode-shutdown-<node>.epoch`.

No packages, background services, or cron jobs are installed. The timer is
managed by the server's own systemd, so it fires even when the phone is
switched off, offline, or the app is closed.

- Requirements: a profile with `root@pam` password login and SSH access to the
  server on port 22. With an API token or another user the install button is
  disabled.
- Open the node screen → power button menu → **«Таймер выключения на сервере»**,
  or use **«Таймер выключения»** in the power card on the dashboard.
- Pick a date and time (phone local time) and tap **«Установить таймер»**.
- An active timer is shown on the node screen and on the dashboard; there it
  can be moved to a new time or cancelled. Opening the dialog re-checks the
  timer on the server.
- For a clustered node different from the SSH host, the timer sends the
  shutdown command through `pvesh` on the SSH host, so the SSH host must stay
  powered on until the timer fires.
- The phone only needs network access while creating, changing, cancelling,
  or refreshing the timer, not at the scheduled moment.

### Wake on LAN

The **Wake on LAN** button is in the main menu next to the server list.
Saved devices can be woken with a single tap:

- enter a name, MAC address, and network broadcast address;
- default port is `9`, default address is `255.255.255.255`;
- the button with a server name in the dialog fills in the broadcast address
  for its IP (`/24` mask) and the name;
- the packet is sent three times to the broadcast address and to `255.255.255.255`.

The phone and server must be on the same local network, and Wake on LAN must be
enabled in BIOS/UEFI and network adapter settings. Some access points block
broadcast — in that case, specify the subnet address, for example
`192.168.1.255`.

## Project structure

```
app/src/main/java/dev/vlad/pvecontrol/
├── MainActivity.kt              # entry point, Compose
├── PveApplication.kt            # profile store, settings, notifications
├── data/
│   ├── Crypto.kt                # AES/GCM + Android Keystore
│   ├── ProfileStore.kt          # DataStore, server list
│   ├── SettingsStore.kt         # DataStore, theme, accent, notifications
│   ├── WolStore.kt              # DataStore, Wake-on-LAN targets
│   ├── ShutdownStore.kt         # DataStore, cached shutdown timers
│   ├── SessionManager.kt        # active connection
│   ├── model/
│   │   ├── Models.kt            # data models
│   │   └── Ksm.kt               # KSM/ksmtuned models
│   ├── monitor/
│   │   └── AlertMonitor.kt      # background checks and notifications
│   ├── shutdown/
│   │   └── ShutdownScheduler.kt # SSH + systemd timer management
│   ├── upgrade/
│   │   └── NodeUpgradeManager.kt # automatic node upgrade without a console
│   ├── shell/
│   │   └── NodeShell.kt         # run commands on the node via termproxy
│   ├── ksm/
│   │   └── KsmRepository.kt     # read and write KSM/ksmtuned on the node
│   └── net/
│       ├── ProxmoxClient.kt     # OkHttp, ticket/CSRF, API token, TLS
│       ├── ProxmoxApi.kt        # Proxmox VE API methods
│       ├── WakeOnLan.kt         # magic packet, UDP broadcast
│       └── ...
└── ui/
    ├── PveApp.kt                # navigation
    ├── theme/Theme.kt           # light/dark palettes and accents
    ├── components/Common.kt     # shared components
    ├── components/Controls.kt   # buttons, fields, screen top bar
    └── screens/                 # screens and ViewModels
```

## Security

- Secrets are never stored in plain text: an AES-256 key is created in
  Android Keystore and never leaves the device.
- The app talks directly to your server over HTTPS; there are no third-party
  services or analytics.
- Certificate verification should be disabled (`allowInsecure`) only for
  self-signed certificates on a trusted network.
- App permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`
  (Android 13+), and `RECEIVE_BOOT_COMPLETED` (restore background checks after
  reboot).
- The scheduled shutdown connects over SSH using the saved root password; the
  SSH host key is not pinned.

## Current limitations

The app manages existing infrastructure. Not implemented yet:

- an advanced VM wizard with EFI/TPM and cloud-init (these parameters can be
  set after creation in the full configuration editor);
- automatic import of a downloaded cloud image when creating a VM (the image is
  saved to a storage with `import` content and is available for import);
- backup management (list/restore) and scheduling;
- scheduled shutdown of a cluster node when the SSH host itself is powered
  off at the trigger time;
- push notifications about tasks.

These features can be added on top of `ProxmoxApi` — the architecture is ready
for it.

## License

This project is licensed under the **GNU General Public License v3.0**.
See the [LICENSE](LICENSE) file for the full text.

---

Proxmox VE is a trademark of Proxmox Server Solutions GmbH. This project is not
affiliated with Proxmox and uses the official HTTP API.
