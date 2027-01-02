// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.model.Field

/**
 * Tab 4, CPU and SoC. Nothing here needs a permission an ordinary app can hold. The kernel
 * files are attempted one by one and show their refusal; the system-wide load needs Shizuku
 * or root and is a later milestone. The API levels were checked against the SDK's
 * api-versions.xml in December 2026. The raw /proc/cpuinfo text is already a row in the
 * system tab, so this tab only shows it parsed.
 */
fun cpuFields(context: Context): List<Field> {
    val cpuinfo = cpuReadInfo()
    val indexes = cpuCoreIndexes()
    return cpuSocFields(context) +
        cpuCountFields(context) +
        cpuInfoFields(context, cpuinfo) +
        cpuNativeFields(context, cpuinfo) +
        cpuClusterField(context, cpuReadCores(indexes)) +
        cpuGlobalListFields() +
        indexes.flatMap { cpuCoreFields(context, it) } +
        cpuLoadFields(context) + cpuAuditRows(context)
}
