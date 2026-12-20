// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

/**
 * Bridge to app/src/main/cpp/vulkan_report_jni.c. The library is loaded on first use inside a
 * field() read, so a missing library shows as Blocked. Without Vulkan the report still comes
 * back, as `status=unavailable` and a message.
 */
internal object GpuVulkanNative {
    /** `key=value` lines; see the comment at the top of the C file for the keys. */
    private external fun nativeReport(): String

    fun report(): String {
        System.loadLibrary("tattle_gpu")
        return nativeReport()
    }
}
