// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

/** The subject areas the sections are filed under in the menus. */
enum class Area { DEVICE, HARDWARE, CONNECTIVITY, PRIVACY, ADVANCED }

/** Where a section is filed. A section this does not know goes under [Area.ADVANCED], so a new one is never lost. */
fun areaOf(sectionId: String): Area = when (sectionId) {
    "device", "system", "settings", "input" -> Area.DEVICE
    "cpu", "gpu", "memory", "battery", "display", "camera", "audio", "codec", "sensor" -> Area.HARDWARE
    "network", "cellular", "radio" -> Area.CONNECTIVITY
    "security", "apps", "identifiers", "fingerprint", "web" -> Area.PRIVACY
    else -> Area.ADVANCED
}

/** The sections of each area, in the order given. An area with no section is absent. */
fun menuGroups(sections: List<Section>): Map<Area, List<Section>> = sections.groupBy { areaOf(it.id) }

// Plain names for the first segment of a field id. They sit here, not in resources, so the naming stays unit-testable.
private val GROUP_NAMES = mapOf(
    "a11y" to "Accessibility", "account" to "Accounts", "alarm" to "Alarms", "apex" to "APEX modules", "apps" to "App summary",
    "audio" to "Audio", "battery" to "Battery", "biometric" to "Biometrics", "bt" to "Bluetooth", "build" to "Build",
    "ca" to "Certificate authorities", "camera" to "Camera", "cell" to "Cellular", "clipboard" to "Clipboard", "codec" to "Codec",
    "cpu" to "Processor", "credential" to "Credentials", "device" to "Device", "display" to "Display", "elevated" to "Elevated access",
    "ethernet" to "Ethernet", "features" to "System features", "file" to "Files", "fp" to "Fingerprint signals", "gnss" to "Satellite positioning",
    "gpu" to "GPU", "haptic" to "Haptics", "health" to "Health", "id" to "Identifiers", "ime" to "Keyboards", "input" to "Input",
    "ir" to "Infrared", "kernel" to "Kernel", "keyguard" to "Lock screen", "libraries" to "Shared libraries", "locale" to "Locale",
    "media" to "Media", "memory" to "Memory", "modules" to "System modules", "net" to "Network", "nfc" to "NFC",
    "notify" to "Notifications", "partitions" to "Partitions", "permission_groups" to "Permission groups", "permissions" to "Permissions",
    "policy" to "Device policy", "power" to "Power", "prop" to "System properties", "props" to "Properties", "role" to "Roles",
    "root" to "Root signals", "runtime" to "Runtime", "security" to "Security", "sensor" to "Sensor", "settings" to "Settings",
    "soc" to "System on chip", "sticky" to "Sticky broadcasts", "storage" to "Storage", "sync" to "Sync", "system" to "System",
    "thermal" to "Thermal", "thread" to "Thread", "time" to "Time", "tls" to "TLS", "uptime" to "Uptime", "usb" to "USB",
    "user" to "Users", "uwb" to "Ultra-wideband", "viewconfig" to "Touch and view settings", "web" to "Browser", "webview" to "WebView",
    "wifi" to "Wi-Fi",
)
private val GROUP_PARTS = mapOf("vk" to "Vulkan", "gl" to "OpenGL ES", "egl" to "EGL", "mediadrm" to "MediaDrm", "meminfo" to "meminfo")

/**
 * A heading for a group of fields from the id prefix [groupFields] gives it: "gpu.vk.dev0" is
 * "GPU · Vulkan · dev0" and "thermal" is "Thermal". With [dropHead] the first part is left out,
 * for a section whose groups all start the same way. An installed app's group is headed by its
 * package name alone. A prefix this does not know is shown with its underscores as spaces, so
 * nothing is hidden.
 */
/** Groups numbered by the system, whose number alone says nothing to a reader. */
private val NUMBERED_GROUPS = mapOf("display" to "Display", "camera" to "Camera", "codec" to "Codec")

/** The heading for a group: its name row's value when it has one (a codec's name), otherwise [groupTitle]. */
fun groupHeading(prefix: String, fields: List<Field>, dropHead: Boolean = false): String =
    (fields.firstOrNull { it.id == "$prefix.name" }?.value as? FieldValue.Ok)?.text?.takeIf { it.isNotBlank() }
        ?: groupTitle(prefix, dropHead)

fun groupTitle(prefix: String, dropHead: Boolean = false): String {
    val first = prefix.substringBefore('.')
    val rest = prefix.substringAfter('.', "")
    val head = GROUP_NAMES[first] ?: first.replace('_', ' ').replaceFirstChar(Char::uppercase)
    if (rest.isEmpty()) return head
    if (first == "app") return rest
    val parts = rest.split('.').map {
        // A display's fields are grouped by its number, which alone says nothing to a reader.
        val numbered = NUMBERED_GROUPS[first]?.takeIf { dropHead }
        if (numbered != null && it.all(Char::isDigit)) "$numbered $it" else GROUP_PARTS[it] ?: it.replace('_', ' ')
    }
    return (if (dropHead) parts.mapIndexed { i, p -> if (i == 0) p.replaceFirstChar(Char::uppercase) else p } else listOf(head) + parts)
        .joinToString(" · ")
}
