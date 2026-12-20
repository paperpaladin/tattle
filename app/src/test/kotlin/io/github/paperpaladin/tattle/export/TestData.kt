// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.Stability

val testLabels = ExportLabels(
    title = "Tattle device report", exportedAt = "Exported", app = "Tattle version", device = "Device", android = "Android",
    redaction = "Redaction", levelFull = "Everything as shown", levelIdentifiers = "Identifiers redacted", levelSpec = "Spec sheet only",
    label = "Label", value = "Value", access = "Access", source = "Source", stability = "Stability", sensitive = "Sensitive",
    searchHint = "Search this report", marker = "[redacted]",
    accessNone = "No permission", accessNormal = "Normal permission", accessRuntime = "Runtime permission",
    accessSpecial = "Special access", accessShizuku = "via Shizuku", accessRoot = "via root",
    unavailable = "Unavailable: %1\$s", blocked = "Blocked: %1\$s", needsPermission = "Needs permission: %1\$s",
    unsupported = "Needs Android API %1\$d or later",
)

val testMeta = ExportMeta("0.1.0", 1, "2026-12-20T10:00:00Z", RedactionLevel.IDENTIFIERS_REDACTED, "Pixel 9", "16", 36)

/** One field of every value state and access tier. */
fun sampleSections(): List<Section> = listOf(
    Section(
        "device", "Device",
        listOf(
            Field("device.model", "Model", FieldValue.Ok("Pixel 9"), "Build.MODEL", stability = Stability.PERMANENT_HARDWARE),
            Field("device.mem", "Memory", FieldValue.Ok("11.2", "GiB"), "ActivityManager"),
            Field("device.x", "Nothing", FieldValue.Unavailable("null"), "Build.X"),
            Field("device.y", "Refused", FieldValue.Blocked("java.lang.SecurityException: no"), "Build.Y", Access.NormalPermission("android.permission.FOO")),
            Field("device.z", "Locked", FieldValue.NeedsPermission("android.permission.READ_PHONE_STATE"), "Tm.z", Access.RuntimePermission("android.permission.READ_PHONE_STATE")),
            Field("device.w", "Newer", FieldValue.Unsupported(33), "Api.w", Access.SpecialAccess("Usage access")),
        ),
    ),
    Section("identifiers", "Identifiers", listOf(Field("id.android_id", "Android ID", FieldValue.Ok("[redacted]"), "Settings.Secure", Access.Root, Stability.UNTIL_FACTORY_RESET, sensitive = true))),
)
