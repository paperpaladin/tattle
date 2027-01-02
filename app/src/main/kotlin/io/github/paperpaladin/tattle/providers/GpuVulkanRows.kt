// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val NATIVE = "libtattle_gpu.so (JNI), Vulkan loader from libvulkan.so"

private fun unavailable(r: GpuVkReport) = FieldValue.Unavailable(r.message ?: r.deviceError ?: "Vulkan gave no answer")

/**
 * Rows for the Vulkan report. Every row comes from the one native call, so a failure to load the
 * library or a missing loader shows on each top-level row, and the per-device rows are left out
 * because there is no device to list.
 *
 * Header comparison for the notes in the section: the NDK headers used here are Vulkan 1.3.275.
 * vkEnumerateInstanceVersion is looked up at run time because libvulkan only exports it from
 * Vulkan 1.1 loaders (Android 10 and later); an older loader is treated as Vulkan 1.0.
 */
internal fun gpuVulkanFields(context: Context, result: Result<GpuVkReport>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val out = ArrayList<Field>()
    // Runs a read against the report, or shows why there is none.
    fun <T> need(block: (GpuVkReport) -> T): Any? {
        val r = result.getOrThrow()
        return if (r.available) block(r) else unavailable(r)
    }

    out += field("gpu.vk.status", s(R.string.gpu_vk_status), "dlopen(\"libvulkan.so\"), vkGetInstanceProcAddr, $NATIVE") {
        val r = result.getOrThrow()
        if (r.available) "libvulkan.so loaded, vkCreateInstance reachable" else unavailable(r)
    }
    out += field("gpu.vk.instance.version", s(R.string.gpu_vk_instance_version), "vkEnumerateInstanceVersion, $NATIVE") {
        need { r ->
            val raw = r.values["instance.version"]?.toLongOrNull() ?: error("the report has no instance.version")
            "${GpuLogic.versionText(raw)} (raw ${GpuLogic.hex(raw)}; ${r.values["instance.version.source"]})"
        }
    }
    val r = result.getOrNull()
    if (r != null && r.available) {
        out += listRows(context, 
            "gpu.vk.instance.extensions", s(R.string.gpu_vk_instance_ext), "vkEnumerateInstanceExtensionProperties, $NATIVE",
            stability = Stability.PERMANENT_HARDWARE,
        ) { r.instanceExtensions.map { it.name to "spec version ${it.specVersion}" } }
        out += listRows(context, 
            "gpu.vk.instance.layers", s(R.string.gpu_vk_instance_layers), "vkEnumerateInstanceLayerProperties, $NATIVE",
        ) {
            r.layers.map { it.name to "spec ${GpuLogic.versionText(it.specVersion)}, implementation ${it.extra.getOrNull(0)}, ${it.extra.getOrNull(1).orEmpty()}" }
        }
    } else {
        out += field("gpu.vk.instance.extensions", s(R.string.gpu_vk_instance_ext), "vkEnumerateInstanceExtensionProperties, $NATIVE") { need { } }
        out += field("gpu.vk.instance.layers", s(R.string.gpu_vk_instance_layers), "vkEnumerateInstanceLayerProperties, $NATIVE") { need { } }
    }
    out += field("gpu.vk.devices", s(R.string.gpu_vk_devices), "vkEnumeratePhysicalDevices, $NATIVE") {
        need { rep -> rep.deviceError?.let { FieldValue.Unavailable(it) } ?: entryCount(context, rep.devices.size) }
    }
    if (r != null && r.available) r.devices.forEach { out += gpuVulkanDeviceFields(context, it) }
    return out
}

private fun gpuVulkanDeviceFields(context: Context, d: GpuVkDevice): List<Field> {
    fun label(id: Int) = context.getString(id, d.index)
    val id = "gpu.vk.dev${d.index}"
    val props = "vkGetPhysicalDeviceProperties, $NATIVE"
    val v = d.values
    fun long(key: String) = v[key]?.toLongOrNull() ?: error("the report has no $key")
    val out = ArrayList<Field>()

    out += field("$id.name", label(R.string.gpu_vk_dev_name), "$props (deviceName)", stability = Stability.PERMANENT_HARDWARE) { v["deviceName"] }
    out += field("$id.type", label(R.string.gpu_vk_dev_type), "$props (deviceType)", stability = Stability.PERMANENT_HARDWARE) {
        GpuLogic.deviceTypeName(long("deviceType").toInt())
    }
    out += field("$id.vendor_id", label(R.string.gpu_vk_dev_vendor), "$props (vendorID)", stability = Stability.PERMANENT_HARDWARE) {
        GpuLogic.vendorText(long("vendorID"))
    }
    out += field("$id.device_id", label(R.string.gpu_vk_dev_device_id), "$props (deviceID)", stability = Stability.PERMANENT_HARDWARE) {
        GpuLogic.hex(long("deviceID"))
    }
    out += field("$id.api_version", label(R.string.gpu_vk_dev_api), "$props (apiVersion)") {
        "${GpuLogic.versionText(long("apiVersion"))} (raw ${GpuLogic.hex(long("apiVersion"))})"
    }
    // The driver version changes with every driver update, so it carries no stability tag.
    out += field("$id.driver_version", label(R.string.gpu_vk_dev_driver_version), "$props (driverVersion)") {
        val raw = long("driverVersion")
        val (text, convention) = GpuLogic.driverVersion(long("vendorID"), raw)
        "$text (raw ${GpuLogic.hex(raw)}; convention: $convention)"
    }
    // Identifies one build of the driver on one GPU, so it is as good as a fingerprint for that driver.
    out += field("$id.pipeline_cache_uuid", label(R.string.gpu_vk_dev_uuid), "$props (pipelineCacheUUID)", sensitive = true) {
        v["pipelineCacheUUID"]
    }

    val drv = "vkGetPhysicalDeviceProperties2 with VkPhysicalDeviceDriverProperties (Vulkan 1.2 or VK_KHR_driver_properties), $NATIVE"
    fun driver(key: String, text: (String) -> String = { it }) = v["driver.status"]?.let { FieldValue.Unavailable(it) }
        ?: text(v["driver.$key"] ?: error("the report has no driver.$key"))
    out += field("$id.driver.id", label(R.string.gpu_vk_dev_driver_id), "$drv (driverID)") {
        driver("id") { GpuLogic.driverIdText(it.toInt()) }
    }
    out += field("$id.driver.name", label(R.string.gpu_vk_dev_driver_name), "$drv (driverName)") { driver("name") }
    out += field("$id.driver.info", label(R.string.gpu_vk_dev_driver_info), "$drv (driverInfo)") { driver("info") }
    out += field("$id.driver.conformance", label(R.string.gpu_vk_dev_conformance), "$drv (conformanceVersion)") {
        driver("conformance")
    }

    val feat = "vkGetPhysicalDeviceFeatures, $NATIVE"
    for ((name, value) in d.prefixed("feature.")) {
        out += field("$id.feature.$name", context.getString(R.string.gpu_vk_dev_feature_n, d.index, name), "$feat ($name)",
            stability = Stability.PERMANENT_HARDWARE) {
            if (value == "1") "supported" else "not supported"
        }
    }
    for ((name, value) in d.prefixed("limit.")) {
        out += field("$id.limit.$name", context.getString(R.string.gpu_vk_dev_limit_n, d.index, name),
            "vkGetPhysicalDeviceProperties, $NATIVE (limits.$name)", stability = Stability.PERMANENT_HARDWARE) {
            val text = GpuLogic.limitText(name, value)
            GpuLogic.limitUnit(name)?.let { FieldValue.Ok(text, it) } ?: text
        }
    }

    out += listRows(context, 
        "$id.extensions", label(R.string.gpu_vk_dev_ext), "vkEnumerateDeviceExtensionProperties, $NATIVE",
        stability = Stability.PERMANENT_HARDWARE,
    ) { d.extensions.map { it.name to "spec version ${it.specVersion}" } }

    val mem = "vkGetPhysicalDeviceMemoryProperties, $NATIVE"
    for (i in 0 until (v["heap.count"]?.toIntOrNull() ?: 0)) {
        out += field("$id.memory_heap.$i", context.getString(R.string.gpu_vk_dev_heap_n, d.index, i), mem, stability = Stability.PERMANENT_HARDWARE) {
            val (size, flags) = v["heap.$i"]!!.split('\t')
            "${GpuLogic.bytesText(size.toLong())} (${size} bytes), ${GpuLogic.heapFlags(flags.toLong())}"
        }
    }
    for (i in 0 until (v["type.count"]?.toIntOrNull() ?: 0)) {
        out += field("$id.memory_type.$i", context.getString(R.string.gpu_vk_dev_type_n, d.index, i), mem, stability = Stability.PERMANENT_HARDWARE) {
            val (heap, flags) = v["type.$i"]!!.split('\t')
            "heap $heap, ${GpuLogic.memoryTypeFlags(flags.toLong())}"
        }
    }
    for (i in 0 until (v["queue.count"]?.toIntOrNull() ?: 0)) {
        out += field("$id.queue.$i", context.getString(R.string.gpu_vk_dev_queue_n, d.index, i),
            "vkGetPhysicalDeviceQueueFamilyProperties, $NATIVE", stability = Stability.PERMANENT_HARDWARE) {
            val (flags, count, bits, granularity) = v["queue.$i"]!!.split('\t')
            "${GpuLogic.queueFlags(flags.toLong())}; $count queues; $bits timestamp bits; transfer granularity $granularity"
        }
    }
    return out
}
