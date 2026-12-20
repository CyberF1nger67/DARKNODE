package dev.vlad.pvecontrol.ui.screens

/** Parameter value type; determines how the input field is rendered. */
enum class ConfigValueKind { Text, Number, Switch, Choice, Network }

/** Human-friendly description of a Proxmox configuration parameter. */
data class ConfigParamSpec(
    val key: String,
    val title: String,
    val description: String,
    val group: String,
    val kind: ConfigValueKind = ConfigValueKind.Text,
    val choices: List<String> = emptyList(),
    val placeholder: String = "",
    val hint: String = "",
    val dangerous: Boolean = false
) {
    fun defaultValue(): String = when (kind) {
        ConfigValueKind.Switch -> "1"
        ConfigValueKind.Choice -> choices.firstOrNull().orEmpty()
        else -> ""
    }
}

internal val CONFIG_PARAM_KEY_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*$")

private val NET_KEY_REGEX = Regex("^net\\d+$")
private val LXC_DISK_KEY_REGEX = Regex("^(rootfs|mp\\d+|unused\\d+)$")
private val QEMU_DISK_KEY_REGEX = Regex("^(scsi|virtio|sata|ide)\\d+$")

/**
 * Catalog of human-friendly parameters: display name, explanation, and
 * format hint. The list is shared by the add and edit dialogs.
 */
fun configParamCatalog(isQemu: Boolean): List<ConfigParamSpec> = buildList {
    // ── Network ─────────────────────────────────────────────────────────────
    add(
        ConfigParamSpec(
            key = "net1",
            title = "Сетевая карта net1",
            description = "Дополнительный сетевой интерфейс гостя.",
            group = "Сеть",
            kind = ConfigValueKind.Network,
            placeholder = if (isQemu) "virtio,bridge=vmbr0,firewall=1"
            else "name=eth1,bridge=vmbr0,ip=dhcp",
            hint = if (isQemu) {
                "Для ВМ: модель=MAC,bridge=vmbr0,tag=10,firewall=1. " +
                    "Удобнее менять через карточку «Сеть и IP»."
            } else {
                "Для контейнера: name=eth1,bridge=vmbr0,ip=dhcp,gw=192.168.1.1,hwaddr=…"
            }
        )
    )
    if (isQemu) {
        add(
            ConfigParamSpec(
                key = "ipconfig1",
                title = "IP для net1 (cloud-init)",
                description = "Статический адрес или DHCP для второй сетевой карты ВМ.",
                group = "Сеть",
                kind = ConfigValueKind.Network,
                placeholder = "ip=192.168.1.51/24,gw=192.168.1.1",
                hint = "Для ВМ адрес задаётся отдельно от net1: ip=…/маска,gw=…"
            )
        )
    }
    add(
        ConfigParamSpec(
            key = "nameserver",
            title = "DNS-серверы",
            description = "Список DNS-серверов гостя через пробел.",
            group = "Сеть",
            placeholder = "1.1.1.1 8.8.8.8",
            hint = "IPv4-адреса через пробел, например 1.1.1.1 8.8.8.8"
        )
    )
    add(
        ConfigParamSpec(
            key = "searchdomain",
            title = "Домен поиска",
            description = "Домен, дописываемый к коротким именам хостов.",
            group = "Сеть",
            placeholder = "example.com",
            hint = "Например example.com или lan"
        )
    )

    // ── CPU and memory ──────────────────────────────────────────────────────
    add(
        ConfigParamSpec(
            key = "cpulimit",
            title = "Лимит CPU",
            description = "Максимальная доля ядер, доступная гостю.",
            group = "Процессор и память",
            kind = ConfigValueKind.Number,
            placeholder = "0",
            hint = "0 — без ограничения; 0.5 — половина ядра, 2 — два ядра"
        )
    )
    if (isQemu) {
        add(
            ConfigParamSpec(
                key = "vcpus",
                title = "Максимум vCPU",
                description = "Верхняя граница горячего добавления процессоров.",
                group = "Процессор и память",
                kind = ConfigValueKind.Number,
                placeholder = "4",
                hint = "Не меньше текущего количества ядер (cores)"
            )
        )
        add(
            ConfigParamSpec(
                key = "balloon",
                title = "Минимум памяти (balloon)",
                description = "Сколько памяти ВМ не отдаст обратно узлу.",
                group = "Процессор и память",
                kind = ConfigValueKind.Number,
                placeholder = "512",
                hint = "В мегабайтах; должно быть меньше или равно memory"
            )
        )
        add(
            ConfigParamSpec(
                key = "cpu",
                title = "Тип процессора",
                description = "Модель CPU, которую увидит гостевая ОС.",
                group = "Процессор и память",
                kind = ConfigValueKind.Choice,
                choices = listOf("host", "kvm64", "x86-64-v2-AES", "max"),
                placeholder = "host",
                hint = "host — максимальная производительность, kvm64 — совместимость при миграции"
            )
        )
        add(
            ConfigParamSpec(
                key = "numa",
                title = "NUMA",
                description = "Привязка памяти ВМ к NUMA-узлам хоста.",
                group = "Процессор и память",
                kind = ConfigValueKind.Switch,
                hint = "1 — включить NUMA, 0 — выключить"
            )
        )
    } else {
        add(
            ConfigParamSpec(
                key = "cpuunits",
                title = "Вес CPU",
                description = "Относительный приоритет контейнера при конкуренции за CPU.",
                group = "Процессор и память",
                kind = ConfigValueKind.Number,
                placeholder = "1024",
                hint = "1–500000, по умолчанию 1024"
            )
        )
        add(
            ConfigParamSpec(
                key = "swap",
                title = "Swap",
                description = "Объём подкачки контейнера.",
                group = "Процессор и память",
                kind = ConfigValueKind.Number,
                placeholder = "512",
                hint = "В мегабайтах; 0 — без swap"
            )
        )
    }
    add(
        ConfigParamSpec(
            key = "affinity",
            title = "Привязка к ядрам",
            description = "Список физических ядер узла для гостя.",
            group = "Процессор и память",
            placeholder = "0-3",
            hint = "Например 0-3 или 0,2,4"
        )
    )

    // ── Boot and hardware ───────────────────────────────────────────────────
    add(
        ConfigParamSpec(
            key = "boot",
            title = "Порядок загрузки",
            description = "С каких устройств и в каком порядке загружаться.",
            group = "Загрузка и оборудование",
            placeholder = if (isQemu) "order=scsi0;net0" else "order=rootfs",
            hint = "Например order=scsi0;net0 или order=net0;scsi0"
        )
    )
    add(
        ConfigParamSpec(
            key = "ostype",
            title = "Тип операционной системы",
            description = "Подсказка Proxmox для оптимальных драйверов.",
            group = "Загрузка и оборудование",
            kind = ConfigValueKind.Choice,
            choices = if (isQemu) {
                listOf("l26", "l24", "win11", "win10", "win8", "win7", "other")
            } else {
                listOf("debian", "ubuntu", "alpine", "centos", "fedora", "archlinux", "opensuse", "nixos")
            },
            placeholder = if (isQemu) "l26" else "debian",
            hint = if (isQemu) "l26 — современный Linux, win10/win11 — Windows"
            else "Тип ОС внутри контейнера"
        )
    )
    add(
        ConfigParamSpec(
            key = "arch",
            title = "Архитектура",
            description = "Архитектура процессора гостя.",
            group = "Загрузка и оборудование",
            kind = ConfigValueKind.Choice,
            choices = if (isQemu) listOf("x86_64", "aarch64")
            else listOf("amd64", "arm64", "armhf", "i386", "riscv64"),
            placeholder = if (isQemu) "x86_64" else "amd64",
            hint = "Должна поддерживаться узлом"
        )
    )
    if (isQemu) {
        add(
            ConfigParamSpec(
                key = "bios",
                title = "BIOS (прошивка)",
                description = "Прошивка виртуальной машины.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Choice,
                choices = listOf("seabios", "ovmf"),
                placeholder = "seabios",
                hint = "ovmf нужен для UEFI и Secure Boot"
            )
        )
        add(
            ConfigParamSpec(
                key = "machine",
                title = "Тип машины",
                description = "Чипсет и набор виртуальных устройств.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Choice,
                choices = listOf("pc", "q35", "virt"),
                placeholder = "pc",
                hint = "q35 — современный чипсет с PCIe"
            )
        )
        add(
            ConfigParamSpec(
                key = "vga",
                title = "Видеокарта",
                description = "Тип виртуального видеоадаптера.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Choice,
                choices = listOf("std", "virtio", "qxl", "cirrus", "serial0", "none"),
                placeholder = "std",
                hint = "virtio/qxl — для графических гостей, none — без видеовыхода"
            )
        )
        add(
            ConfigParamSpec(
                key = "scsihw",
                title = "Контроллер SCSI",
                description = "Модель контроллера для scsi-дисков.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Choice,
                choices = listOf("virtio-scsi-pci", "virtio-scsi-single", "lsi", "megasas"),
                placeholder = "virtio-scsi-pci",
                hint = "virtio-scsi-single включает iothread для дисков"
            )
        )
        add(
            ConfigParamSpec(
                key = "tablet",
                title = "USB-планшет",
                description = "Абсолютное позиционирование указателя мыши.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Switch,
                hint = "1 — включить (удобно для VNC), 0 — выключить"
            )
        )
        add(
            ConfigParamSpec(
                key = "localtime",
                title = "Локальное время",
                description = "Передавать гостю локальное время узла вместо UTC.",
                group = "Загрузка и оборудование",
                kind = ConfigValueKind.Switch,
                hint = "1 — локальное время (обычно для Windows), 0 — UTC"
            )
        )
    }
    add(
        ConfigParamSpec(
            key = "serial0",
            title = "Serial-порт",
            description = "Виртуальный последовательный порт.",
            group = "Загрузка и оборудование",
            placeholder = "socket",
            hint = "Например socket или /dev/ttyS0"
        )
    )
    add(
        ConfigParamSpec(
            key = "startup",
            title = "Параметры запуска",
            description = "Порядок и задержка старта вместе с узлом.",
            group = "Загрузка и оборудование",
            placeholder = "order=1,up=10",
            hint = "order — очередь запуска, up — задержка в секундах"
        )
    )
    add(
        ConfigParamSpec(
            key = "template",
            title = "Шаблон",
            description = "Превратить гостя в шаблон для клонирования.",
            group = "Загрузка и оборудование",
            kind = ConfigValueKind.Switch,
            hint = "1 — шаблон (не запускается), 0 — обычный гость"
        )
    )
    add(
        ConfigParamSpec(
            key = "hookscript",
            title = "Hook-скрипт",
            description = "Скрипт, вызываемый Proxmox на этапах жизненного цикла.",
            group = "Загрузка и оборудование",
            placeholder = "local:snippets/hook.sh",
            hint = "storage:snippets/файл, скрипт должен существовать"
        )
    )
    if (isQemu) {
        add(
            ConfigParamSpec(
                key = "rng0",
                title = "Источник энтропии",
                description = "Виртуальный генератор случайных чисел.",
                group = "Загрузка и оборудование",
                placeholder = "/dev/urandom,max_bytes=1024",
                hint = "Например /dev/urandom или /dev/hwrng"
            )
        )
        add(
            ConfigParamSpec(
                key = "efidisk0",
                title = "EFI-диск",
                description = "Служебный диск для UEFI-загрузки.",
                group = "Диски",
                placeholder = "local-lvm:1,efitype=4m,pre-enrolled-keys=1",
                hint = "Создаётся Proxmox автоматически при включении UEFI"
            )
        )
        add(
            ConfigParamSpec(
                key = "tpmstate0",
                title = "TPM-диск",
                description = "Эмуляция TPM для Windows 11 и BitLocker.",
                group = "Диски",
                placeholder = "local-lvm:4,version=v2.0",
                hint = "Нужен для Windows 11; версия v2.0"
            )
        )
        add(
            ConfigParamSpec(
                key = "scsi1",
                title = "Диск scsi1",
                description = "Дополнительный диск на SCSI-контроллере.",
                group = "Диски",
                kind = ConfigValueKind.Network,
                placeholder = "local-lvm:32",
                hint = "storage:размер, необязательно cache=none,discard=on,ssd=1"
            )
        )
        add(
            ConfigParamSpec(
                key = "sata1",
                title = "Диск sata1",
                description = "Диск на SATA-контроллере.",
                group = "Диски",
                kind = ConfigValueKind.Network,
                placeholder = "local-lvm:32",
                hint = "storage:размер; SATA медленнее, но совместимее"
            )
        )
    } else {
        add(
            ConfigParamSpec(
                key = "mp0",
                title = "Точка монтирования mp0",
                description = "Дополнительный диск или каталог контейнера.",
                group = "Диски",
                kind = ConfigValueKind.Network,
                placeholder = "local-lvm:32,mp=/data",
                hint = "storage:размер,mp=/путь; опции ro,backup,quota,replicate"
            )
        )
        add(
            ConfigParamSpec(
                key = "rootfs",
                title = "Корневой диск",
                description = "Основной диск контейнера.",
                group = "Диски",
                kind = ConfigValueKind.Network,
                placeholder = "local-lvm:8",
                hint = "storage:размер — менять с осторожностью",
                dangerous = true
            )
        )
    }
    add(
        ConfigParamSpec(
            key = "unused0",
            title = "Неиспользуемый диск",
            description = "Ссылка на отсоединённый том хранилища.",
            group = "Диски",
            placeholder = "local-lvm:vm-100-disk-0",
            hint = "Служебный параметр; обычно заполняется Proxmox"
        )
    )

    // ── LXC and other ───────────────────────────────────────────────────────
    if (!isQemu) {
        add(
            ConfigParamSpec(
                key = "features",
                title = "Возможности контейнера",
                description = "Разрешения для вложенных функций.",
                group = "LXC и прочее",
                kind = ConfigValueKind.Choice,
                choices = listOf(
                    "nesting=1",
                    "nesting=1,keyctl=1",
                    "nesting=1,keyctl=1,fuse=1",
                    "nesting=1,mknod=1"
                ),
                placeholder = "nesting=1,keyctl=1",
                hint = "nesting — Docker внутри CT, keyctl — ключи ядра, fuse — FUSE"
            )
        )
        add(
            ConfigParamSpec(
                key = "unprivileged",
                title = "Непривилегированный контейнер",
                description = "Изоляция UID/GID от узла (рекомендуется).",
                group = "LXC и прочее",
                kind = ConfigValueKind.Switch,
                hint = "1 — безопасный режим, 0 — привилегированный"
            )
        )
        add(
            ConfigParamSpec(
                key = "cmode",
                title = "Режим консоли",
                description = "Как подключать консоль контейнера.",
                group = "LXC и прочее",
                kind = ConfigValueKind.Choice,
                choices = listOf("tty", "console"),
                placeholder = "tty",
                hint = "tty — классический терминал, console — /dev/console"
            )
        )
        add(
            ConfigParamSpec(
                key = "console",
                title = "Консоль",
                description = "Включить консольный доступ к контейнеру.",
                group = "LXC и прочее",
                kind = ConfigValueKind.Switch,
                hint = "1 — включить, 0 — выключить"
            )
        )
        add(
            ConfigParamSpec(
                key = "tty",
                title = "Количество TTY",
                description = "Сколько виртуальных терминалов создать.",
                group = "LXC и прочее",
                kind = ConfigValueKind.Number,
                placeholder = "4",
                hint = "Обычно 2–4"
            )
        )
        add(
            ConfigParamSpec(
                key = "lxc.cgroup2.cpu.max",
                title = "Лимит CPU (cgroup2)",
                description = "Квота процессорного времени на уровне ядра.",
                group = "LXC и прочее",
                placeholder = "50000 100000",
                hint = "Квота и период в микросекундах: 50000 100000 = 50% ядра"
            )
        )
        add(
            ConfigParamSpec(
                key = "lxc.cgroup2.memory.high",
                title = "Лимит памяти (cgroup2)",
                description = "Мягкий предел памяти контейнера.",
                group = "LXC и прочее",
                placeholder = "1073741824",
                hint = "В байтах: 1073741824 = 1 ГБ"
            )
        )
        add(
            ConfigParamSpec(
                key = "lxc.cgroup2.io.max",
                title = "Лимит дискового ввода-вывода",
                description = "Ограничение скорости чтения и записи.",
                group = "LXC и прочее",
                placeholder = "8:0 rbps=104857600",
                hint = "Формат: major:minor rbps=… wbps=…"
            )
        )
    }
}

private val ALL_PARAM_TITLES: Map<String, String> by lazy {
    (configParamCatalog(true) + configParamCatalog(false))
        .associate { it.key to it.title }
}

/** Human-friendly parameter name from the catalog (if known). */
fun configParamTitle(key: String): String? = ALL_PARAM_TITLES[key]

/** Looks up a parameter description, including dynamic keys such as net2 or scsi3. */
fun configParamSpecForKey(key: String, isQemu: Boolean): ConfigParamSpec? {
    configParamCatalog(isQemu).firstOrNull { it.key == key }?.let { return it }
    return when {
        NET_KEY_REGEX.matches(key) -> ConfigParamSpec(
            key = key,
            title = "Сеть $key",
            description = if (isQemu) {
                "Сетевой интерфейс ВМ: модель, bridge, VLAN, firewall."
            } else {
                "Сетевой интерфейс контейнера: bridge, IP, шлюз, MAC."
            },
            group = "Сеть",
            kind = ConfigValueKind.Network,
            placeholder = if (isQemu) "virtio,bridge=vmbr0" else "name=eth0,bridge=vmbr0,ip=dhcp",
            hint = configParamHint(key, isQemu).orEmpty()
        )
        key.startsWith("ipconfig") && key.drop(8).toIntOrNull() != null -> ConfigParamSpec(
            key = key,
            title = "IP для net${key.removePrefix("ipconfig")} (cloud-init)",
            description = "Адрес, который cloud-init назначит сетевой карте при загрузке ВМ.",
            group = "Сеть",
            kind = ConfigValueKind.Network,
            placeholder = "ip=192.168.1.50/24,gw=192.168.1.1",
            hint = "ip=адрес/маска,gw=шлюз или ip=dhcp. Удобнее через «Мастер сети и IP»."
        )
        QEMU_DISK_KEY_REGEX.matches(key) && isQemu -> ConfigParamSpec(
            key = key,
            title = "Диск $key",
            description = "Диск виртуальной машины и его опции.",
            group = "Диски",
            kind = ConfigValueKind.Network,
            placeholder = "local-lvm:32",
            hint = configParamHint(key, isQemu).orEmpty()
        )
        LXC_DISK_KEY_REGEX.matches(key) && !isQemu -> ConfigParamSpec(
            key = key,
            title = if (key.startsWith("unused")) "Неиспользуемый диск" else "Диск $key",
            description = "Диск или точка монтирования контейнера.",
            group = "Диски",
            kind = ConfigValueKind.Network,
            placeholder = if (key.startsWith("unused")) "local-lvm:vm-100-disk-0"
            else "local-lvm:8,mp=/data",
            hint = configParamHint(key, isQemu).orEmpty(),
            dangerous = key == "rootfs"
        )
        else -> null
    }
}
