// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.model.Field
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The GPU tab: OpenGL ES and EGL, Vulkan, system features, clock and load from sysfs, and ANGLE. */
fun gpuFields(context: Context): List<Field> {
    // OpenGL ES and Vulkan are read at the same time on two worker threads, with one shared
    // limit, so a hung driver costs the section no more than GPU_LIMIT_SECONDS. A thread that
    // does not come back is abandoned.
    val pool = Executors.newFixedThreadPool(2)
    try {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(GPU_LIMIT_SECONDS)
        val graphics = pool.submit(Callable { gpuReadGraphics() })
        val vulkan = pool.submit(Callable { GpuLogic.parseVulkan(GpuVulkanNative.report()) })
        val glResult = gpuAwait(graphics, deadline)
        val vkResult = gpuAwait(vulkan, deadline)
        return gpuGlFields(context, glResult) + gpuVulkanFields(context, vkResult) + gpuFeatureFields(context) +
            gpuSysfsFields(context) + gpuAngleFields(context, glResult)
    } finally {
        pool.shutdownNow()
    }
}

// Eight seconds: two was too short on a slow emulator just after boot, and the GL rows were lost.
private const val GPU_LIMIT_SECONDS = 8L

private fun <T> gpuAwait(future: Future<T>, deadlineNanos: Long): Result<T> = try {
    Result.success(future.get(maxOf(0L, deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS))
} catch (e: ExecutionException) {
    Result.failure(e.cause ?: e)
} catch (e: TimeoutException) {
    Result.failure(TimeoutException("no answer within $GPU_LIMIT_SECONDS s; the driver may be stuck"))
}
