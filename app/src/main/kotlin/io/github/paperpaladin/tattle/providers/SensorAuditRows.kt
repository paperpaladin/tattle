// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field

// Audit row 74 (docs/audit-status.md): Health Connect. The app does not ask for the health read permissions,
// of which the framework lists more than a hundred, and reads no health record. These rows show whether
// Health Connect is present and how much data it could hold. HealthConnectManager (API 34) has no
// availability call, so presence is the system service, the two packages that provide it, and the
// feature flags the device declares. The permission names are read from HealthPermissions.

private val healthPackages = listOf("com.google.android.apps.healthdata", "com.google.android.healthconnect.controller")

private fun healthReadPermissions(): List<String> =
    Class.forName("android.health.connect.HealthPermissions").fields
        .filter { it.name.startsWith("READ_") && it.type == String::class.java }
        .map { it.get(null) as String }

internal fun sensorAuditRows(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val pm = context.packageManager
    return listOf(
        field("health.connect.service", s(R.string.audit_hc_service), "Context.getSystemService(\"healthconnect\"), API 34", minSdk = 34) {
            if (context.getSystemService("healthconnect") != null) s(R.string.audit_hc_present) else s(R.string.audit_hc_absent)
        },
        field("health.connect.packages", s(R.string.audit_hc_packages), "PackageManager.getPackageInfo(), needs QUERY_ALL_PACKAGES") {
            healthPackages.joinToString(", ") { name ->
                val version = try {
                    pm.getPackageInfo(name, 0).versionName ?: "no version name"
                } catch (e: PackageManager.NameNotFoundException) {
                    "not installed"
                }
                "$name: $version"
            }
        },
        field("health.connect.features", s(R.string.audit_hc_features), "PackageManager.getSystemAvailableFeatures(), names that contain \"health\"") {
            pm.systemAvailableFeatures.mapNotNull { it.name }.filter { it.contains("health", ignoreCase = true) }
                .ifEmpty { io.github.paperpaladin.tattle.model.FieldValue.Unavailable(s(R.string.audit_hc_no_features)) }
        },
        field("health.connect.read_permissions", s(R.string.audit_hc_permissions), "android.health.connect.HealthPermissions, READ_* constants, API 34", minSdk = 34) {
            val all = healthReadPermissions()
            val granted = all.count { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
            s(R.string.audit_hc_permissions_value, all.size, granted)
        },
        field("health.connect.explanation", s(R.string.audit_hc_explanation_label), "docs/android-docs-audit.md, part 1 row 74") {
            s(R.string.explain_health_connect_text)
        },
    )
}
