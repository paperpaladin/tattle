// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.io.IOException

// Files an ordinary app may or may not read. Every path is its own attempted read: the row
// shows the content, cut to 4000 characters with the full length stated, or the exact
// exception. Which paths fail differs by Android version, OEM and SELinux policy, so the
// result on this device is the finding. None of these reads is tied to a permission.

private val PLAIN_FILES = listOf(
    "/proc/cpuinfo",
    "/proc/meminfo",
    "/proc/version",
    "/proc/filesystems",
    "/proc/self/mounts",
    "/proc/self/mountinfo",
    "/proc/self/status",
    "/proc/self/cgroup",
    "/proc/stat", // The inventory says blocked since Android 8. Not confirmed in the reference.
)

// "Apps cannot access /proc/net" on Android 10 or later, for all apps (Android 10 privacy changes).
private val PROC_NET_FILES = listOf("arp", "dev", "route", "if_inet6", "tcp", "udp")

// Mount points hold the serial of a card, and the address tables hold MAC and IP addresses. Android 9 and
// earlier let an app read them.
private val PERSONAL_FILES = setOf("/proc/self/mounts", "/proc/self/mountinfo") +
    listOf("arp", "route", "if_inet6", "tcp", "udp").map { "/proc/net/$it" }

// ponytail: readText() loads the whole file before the cut. Every path here is a small
// config or /proc file. Read through a capped buffer if a large file is ever added.
private fun fileRow(path: String, stability: Stability? = null, sensitive: Boolean = false): Field =
    field(SystemParsers.fileFieldId(path), path, path, stability = stability, sensitive = sensitive || path in PERSONAL_FILES) {
        // A file that does not exist (soc0 is Qualcomm's) is not present, not blocked. The message tells the two apart.
        try {
            SystemParsers.truncate(File(path).readText().trim())
        } catch (e: java.io.FileNotFoundException) {
            if (e.message?.contains("No such file") == true) FieldValue.Unavailable("not present on this device") else throw e
        }
    }

// The listing row, then one file row for each name that passes the filter.
private fun directoryRows(context: Context, path: String, keep: (String) -> Boolean = { false }): List<Field> {
    var names = emptyList<String>()
    val listing = field(SystemParsers.fileFieldId(path), "$path/", "File(\"$path\").list()") {
        names = File(path).list()?.sorted() ?: throw IOException("list() returned null: not a directory, or not readable")
        SystemParsers.truncate("${entryCount(context, names.size)}: ${names.joinToString(", ")}")
    }
    return listOf(listing) + names.filter(keep).map { fileRow("$path/$it") }
}

internal fun systemFileFields(context: Context): List<Field> {
    return PLAIN_FILES.map { fileRow(it) } +
        // The kernel command line usually carries androidboot.serialno, the hardware serial.
        fileRow("/proc/cmdline", Stability.PERMANENT_HARDWARE, sensitive = true) +
        directoryRows(context, "/proc/net") +
        PROC_NET_FILES.map { fileRow("/proc/net/$it") } +
        directoryRows(context, "/sys/devices/soc0") +
        listOf("soc_id", "family", "revision").map { fileRow("/sys/devices/soc0/$it") } +
        fileRow("/sys/devices/soc0/serial_number", Stability.PERMANENT_HARDWARE, sensitive = true) +
        fileRow("/system/etc/hosts") +
        // The stock hosts file maps only localhost. More entries usually mean a hosts-based ad blocker.
        field("file.system.etc.hosts.custom", context.getString(R.string.sys_hosts_custom), "/system/etc/hosts") {
            val extra = SystemParsers.hostsCustomEntries(File("/system/etc/hosts").readText())
            if (extra.isEmpty()) "none" else SystemParsers.truncate("${entryCount(context, extra.size)}: ${extra.joinToString("; ")}", 500)
        } +
        directoryRows(context, "/system/etc/permissions") { it.endsWith(".xml") } +
        directoryRows(context, "/vendor/etc") { it.startsWith("media_codecs") && it.endsWith(".xml") } +
        fileRow("/vendor/etc/audio_policy_configuration.xml") +
        directoryRows(context, "/system/fonts") +
        directoryRows(context, "/system/app") +
        directoryRows(context, "/apex")
}
