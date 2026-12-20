// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Seed rows that exercise every FieldValue state. Milestone 1 replaces this with the full tab.
fun deviceFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("build.manufacturer", s(R.string.f_manufacturer), "Build.MANUFACTURER") { Build.MANUFACTURER },
        field("build.brand", s(R.string.f_brand), "Build.BRAND") { Build.BRAND },
        field("build.model", s(R.string.f_model), "Build.MODEL") { Build.MODEL },
        field("build.device", s(R.string.f_device), "Build.DEVICE") { Build.DEVICE },
        field("build.fingerprint", s(R.string.f_fingerprint), "Build.FINGERPRINT") { Build.FINGERPRINT },
        field("build.version.release", s(R.string.f_android_version), "Build.VERSION.RELEASE") { Build.VERSION.RELEASE },
        field("build.version.sdk", s(R.string.f_api_level), "Build.VERSION.SDK_INT") { Build.VERSION.SDK_INT },
        field("build.version.security_patch", s(R.string.f_security_patch), "Build.VERSION.SECURITY_PATCH") {
            Build.VERSION.SECURITY_PATCH
        },
        field("build.abis", s(R.string.f_abis), "Build.SUPPORTED_ABIS") { Build.SUPPORTED_ABIS },
        field("build.soc_model", s(R.string.f_soc_model), "Build.SOC_MODEL", minSdk = 31) { Build.SOC_MODEL },
        // The access tier is provisional until it is checked against the reference in milestone 1.
        field(
            "build.serial", s(R.string.f_serial), "Build.getSerial()",
            access = Access.Shizuku, stability = Stability.PERMANENT_HARDWARE, sensitive = true,
        ) { Build.getSerial() },
    )
}
