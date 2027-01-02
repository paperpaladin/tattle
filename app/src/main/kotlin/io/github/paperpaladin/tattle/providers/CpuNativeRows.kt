// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val NATIVE = "google/cpu_features v0.11.0 through libtattle_cpu.so (JNI)"
private const val FEATURE_PREFIX = "feature."
private const val LISTED_SOURCE = "/proc/cpuinfo"

/**
 * One row per flag cpu_features reports for the architecture this process runs as, each next to
 * whether /proc/cpuinfo lists the same name. The names are the ones cpu_features uses, which
 * mostly equal the kernel's; a flag one source spells differently shows as a disagreement.
 * A 32-bit app on a 64-bit device runs as 32-bit and sees that ABI's flags.
 */
internal fun cpuNativeFields(context: Context, cpuinfo: Result<CpuInfo>): List<Field> {
    // One call, then every row reads from it. The library is loaded inside runCatching, and a
    // failure shows as Blocked on the first row, with the other rows saying nothing was detected.
    val detected = runCatching { CpuLogic.parseNative(CpuNative.detect()) }
    val listed = cpuinfo.getOrNull()?.allFeatures ?: emptySet()
    val archRow = field("cpu.native.arch", context.getString(R.string.cpu_native_info, "architecture"), NATIVE) {
        detected.getOrThrow()["arch"] ?: FieldValue.Unavailable(context.getString(R.string.na_the_library_returned_no_arch))
    }
    val map = detected.getOrNull() ?: emptyMap()
    val info = map.filterKeys { it != "arch" && !it.startsWith(FEATURE_PREFIX) }.map { (key, value) ->
        // Vendor, brand, family and the Arm codes identify the chip, so they count as hardware.
        field("cpu.native.$key", context.getString(R.string.cpu_native_info, key), NATIVE, stability = Stability.PERMANENT_HARDWARE) {
            value
        }
    }
    val names = map.keys.filter { it.startsWith(FEATURE_PREFIX) }.map { it.removePrefix(FEATURE_PREFIX) }
    val flags = names.map { name ->
        field("cpu.feature.$name", context.getString(R.string.cpu_feature_n, name), "$NATIVE; $LISTED_SOURCE",
            stability = Stability.PERMANENT_HARDWARE) {
            CpuLogic.flagComparison(map["$FEATURE_PREFIX$name"] == "1", name in listed)
        }
    }
    val only = field("cpu.feature.cpuinfo_only", context.getString(R.string.cpu_feature_cpuinfo_only), LISTED_SOURCE,
        stability = Stability.PERMANENT_HARDWARE) {
        // With no native result every listed flag counts as unmatched.
        cpuinfo.getOrThrow().allFeatures.filter { it !in names }.sorted().ifEmpty { "none" }
    }
    return listOf(archRow) + info + flags + only
}
