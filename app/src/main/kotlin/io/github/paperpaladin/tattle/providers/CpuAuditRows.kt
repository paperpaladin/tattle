// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.health.SystemHealthManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

// Audit row 27 (docs/audit-status.md). One line adds this to cpuFields():
//     ... + cpuLoadFields(context) + cpuAuditRows(context)
//
// SystemHealthManager.getCpuHeadroom and getGpuHeadroom (API 36) are synchronous calls into the
// performance hint service. The reference states no permission. A device without the hint service may
// answer NaN or throw, and either is shown. The calls run on a helper thread with a 500 ms limit, so a
// slow service cannot hold the section.

private const val HEADROOM_WAIT_MS = 500L

internal fun cpuAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    fun manager() = context.getSystemService(SystemHealthManager::class.java)

    // The answer is the text, a refusal, or null when the helper thread did not finish in time.
    fun timed(read: () -> Any?): Any? =
        auditWithTimeout(HEADROOM_WAIT_MS, read) ?: FieldValue.Unavailable(s(R.string.audit_headroom_timeout))

    fun headroom(value: Float): Any = auditHeadroomText(value) ?: FieldValue.Unavailable(s(R.string.audit_headroom_nan))

    return listOf(
        field("cpu.headroom.cpu", s(R.string.audit_headroom_cpu), "SystemHealthManager.getCpuHeadroom(null), API 36", minSdk = 36) {
            timed { headroom(manager().getCpuHeadroom(null)) }
        },
        field(
            "cpu.headroom.cpu_window", s(R.string.audit_headroom_cpu_window),
            "SystemHealthManager.getCpuHeadroomCalculationWindowRange(), API 36", minSdk = 36,
        ) { timed { manager().cpuHeadroomCalculationWindowRange.let { "${it.first} to ${it.second} ms" } } },
        field(
            "cpu.headroom.cpu_interval", s(R.string.audit_headroom_cpu_interval),
            "SystemHealthManager.getCpuHeadroomMinIntervalMillis(), API 36", minSdk = 36,
        ) { timed { FieldValue.Ok(manager().cpuHeadroomMinIntervalMillis.toString(), "ms") } },
        field(
            "cpu.headroom.max_tids", s(R.string.audit_headroom_tids), "SystemHealthManager.getMaxCpuHeadroomTidsSize(), API 36", minSdk = 36,
        ) { timed { manager().maxCpuHeadroomTidsSize } },
        field("cpu.headroom.gpu", s(R.string.audit_headroom_gpu), "SystemHealthManager.getGpuHeadroom(null), API 36", minSdk = 36) {
            timed { headroom(manager().getGpuHeadroom(null)) }
        },
        field(
            "cpu.headroom.gpu_window", s(R.string.audit_headroom_gpu_window),
            "SystemHealthManager.getGpuHeadroomCalculationWindowRange(), API 36", minSdk = 36,
        ) { timed { manager().gpuHeadroomCalculationWindowRange.let { "${it.first} to ${it.second} ms" } } },
        field(
            "cpu.headroom.gpu_interval", s(R.string.audit_headroom_gpu_interval),
            "SystemHealthManager.getGpuHeadroomMinIntervalMillis(), API 36", minSdk = 36,
        ) { timed { FieldValue.Ok(manager().gpuHeadroomMinIntervalMillis.toString(), "ms") } },
    )
}
