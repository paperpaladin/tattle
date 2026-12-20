// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

/**
 * Bridge to google/cpu_features (Apache-2.0, vendored under app/src/main/cpp). The library is
 * loaded on first use inside a field() read, so a missing library shows as Blocked.
 */
internal object CpuNative {
    /** `key=value` lines: `arch`, info values, and `feature.<name>=0|1`. */
    private external fun nativeFeatures(): String

    fun detect(): String {
        System.loadLibrary("tattle_cpu")
        return nativeFeatures()
    }
}
