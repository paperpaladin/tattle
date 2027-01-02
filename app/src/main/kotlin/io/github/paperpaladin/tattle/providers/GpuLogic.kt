// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale

/** One extension or layer entry from the native Vulkan report. */
internal class GpuVkEntry(val name: String, val specVersion: Long, val extra: List<String> = emptyList())

/** One physical device. `values` holds the report keys with the `device.N.` prefix removed. */
internal class GpuVkDevice(val index: Int, val values: Map<String, String>) {
    val extensions: List<GpuVkEntry> = gpuEntries(values, "ext.")
    fun prefixed(prefix: String): List<Pair<String, String>> =
        values.filterKeys { it.startsWith(prefix) }.map { (k, v) -> k.removePrefix(prefix) to v }
}

/** The parsed native report. `available` is false when the library or the loader is missing. */
internal class GpuVkReport(
    val available: Boolean,
    val message: String?,
    val values: Map<String, String>,
    val instanceExtensions: List<GpuVkEntry>,
    val layers: List<GpuVkEntry>,
    val devices: List<GpuVkDevice>,
    val deviceError: String?,
)

private fun gpuEntries(values: Map<String, String>, prefix: String): List<GpuVkEntry> =
    values.filterKeys { it.startsWith(prefix) && it.removePrefix(prefix).toIntOrNull() != null }
        .toSortedMap(compareBy { it.removePrefix(prefix).toInt() })
        .values.map { line ->
            val parts = line.split('\t')
            GpuVkEntry(parts[0], parts.getOrNull(1)?.toLongOrNull() ?: 0L, parts.drop(2))
        }

/** Pure decoders and parsers for the GPU tab. Nothing here touches Android. */
internal object GpuLogic {
    private val gpuDevfreqName = Regex("mali|gpu|kgsl|g3d|pvr|sgpu|adreno|img|rgx", RegexOption.IGNORE_CASE)
    private val busDevfreqName = Regex("bw|busmon", RegexOption.IGNORE_CASE)

    /**
     * Whether a /sys/class/devfreq directory is the GPU clock. Qualcomm also lists the GPU's memory-bandwidth votes
     * ("soc:qcom,gpubw", "soc:qcom,kgsl-busmon") there: their cur_freq is not a frequency in hertz.
     */
    fun isGpuClockDevfreq(name: String): Boolean = gpuDevfreqName.containsMatchIn(name) && !busDevfreqName.containsMatchIn(name)

    /** `key=value` lines, split at the first `=`. Lines without one are dropped; a repeated key keeps the last value. */
    fun parseLines(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            val i = line.indexOf('=')
            if (i > 0) out[line.substring(0, i)] = line.substring(i + 1)
        }
        return out
    }

    fun parseVulkan(text: String): GpuVkReport {
        val v = parseLines(text)
        val available = v["status"] == "ok"
        val count = v["device.count"]?.toIntOrNull() ?: 0
        val devices = (0 until count).map { d ->
            val prefix = "device.$d."
            GpuVkDevice(d, v.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) })
        }
        return GpuVkReport(available, v["message"], v, gpuEntries(v, "instance.ext."), gpuEntries(v, "instance.layer."), devices, v["device.error"])
    }

    /** A packed Vulkan version (VK_MAKE_API_VERSION): variant 3 bits, major 7, minor 10, patch 12. */
    fun versionText(packed: Long): String {
        val variant = (packed ushr 29) and 0x7
        val major = (packed ushr 22) and 0x7F
        val minor = (packed ushr 12) and 0x3FF
        val patch = packed and 0xFFF
        val base = "$major.$minor.$patch"
        return if (variant == 0L) base else "$base (variant $variant)"
    }

    private val vendors = mapOf(
        0x1002L to "AMD", 0x1010L to "Imagination Technologies", 0x10DEL to "NVIDIA", 0x13B5L to "Arm",
        0x5143L to "Qualcomm", 0x8086L to "Intel", 0x106BL to "Apple", 0x1AE0L to "Google", 0x144DL to "Samsung",
        0x14E4L to "Broadcom", 0x1414L to "Microsoft", 0x10001L to "Vivante", 0x10002L to "VeriSilicon",
        0x10003L to "Kazan Software Renderer", 0x10004L to "Codeplay Software", 0x10005L to "Mesa", 0x10006L to "PoCL",
        0x10007L to "Mobileye",
    )

    /** PCI vendor ids, plus the Khronos-assigned ids above 0xFFFF (VkVendorId). */
    fun vendorName(id: Long): String = vendors[id] ?: "unknown vendor"

    fun vendorText(id: Long): String = "0x${id.toString(16).uppercase(Locale.ROOT).padStart(4, '0')} (${vendorName(id)})"

    fun deviceTypeName(type: Int): String = when (type) {
        0 -> "other"
        1 -> "integrated GPU"
        2 -> "discrete GPU"
        3 -> "virtual GPU"
        4 -> "CPU"
        else -> "unknown ($type)"
    }

    /**
     * driverVersion is an opaque number whose layout each vendor chooses. This applies the
     * convention in use for the vendor and returns the text with the name of the convention.
     * NVIDIA's documented layout is 10.8.8.6 bits. Every other vendor here is decoded with
     * the layout Vulkan itself defines for versions (7.10.12 bits), which is what Mesa, Arm
     * and Qualcomm drivers on Android are generally read with; none of them documents its
     * own. Both are conventions used by tools, not guarantees, so the raw value is also shown.
     */
    fun driverVersion(vendorId: Long, raw: Long): Pair<String, String> =
        if (vendorId == 0x10DEL) {
            val text = "${(raw ushr 22) and 0x3FF}.${(raw ushr 14) and 0xFF}.${(raw ushr 6) and 0xFF}.${raw and 0x3F}"
            text to "NVIDIA layout: 10, 8, 8 and 6 bits"
        } else {
            val major = (raw ushr 22) and 0x3FF
            val minor = (raw ushr 12) and 0x3FF
            val patch = raw and 0xFFF
            "$major.$minor.$patch" to "Vulkan version layout: 10, 10 and 12 bits (a convention, not documented by the vendor)"
        }

    fun hex(v: Long): String = "0x" + v.toString(16).uppercase(Locale.ROOT)

    private val driverIds = mapOf(
        1 to "AMD proprietary", 2 to "AMD open source", 3 to "Mesa RADV", 4 to "NVIDIA proprietary",
        5 to "Intel proprietary Windows", 6 to "Intel open source Mesa", 7 to "Imagination proprietary",
        8 to "Qualcomm proprietary", 9 to "Arm proprietary", 10 to "Google SwiftShader", 11 to "GGP proprietary",
        12 to "Broadcom proprietary", 13 to "Mesa llvmpipe", 14 to "MoltenVK", 15 to "Coreavi proprietary",
        16 to "Juice proprietary", 17 to "VeriSilicon proprietary", 18 to "Mesa Turnip", 19 to "Mesa V3DV",
        20 to "Mesa PanVK", 21 to "Samsung proprietary", 22 to "Mesa Venus", 23 to "Mesa Dozen", 24 to "Mesa NVK",
        25 to "Imagination open source Mesa", 26 to "Mesa Honeykrisp",
    )

    fun driverIdText(id: Int): String = "$id (${driverIds[id] ?: "not known to this app"})"

    /** VkSampleCountFlags as the counts it holds, for example "1, 2, 4, 8". */
    fun sampleCounts(mask: Long): String =
        (0..6).filter { mask and (1L shl it) != 0L }.joinToString(", ") { (1 shl it).toString() }.ifEmpty { "none" }

    private fun flagNames(mask: Long, names: List<Pair<Long, String>>): String {
        val known = names.filter { mask and it.first != 0L }.map { it.second }
        val rest = mask and names.fold(0L) { acc, n -> acc or n.first }.inv()
        return (known + if (rest != 0L) listOf("other bits ${hex(rest)}") else emptyList()).joinToString(", ").ifEmpty { "none" }
    }

    fun heapFlags(mask: Long): String =
        flagNames(mask, listOf(1L to "device local", 2L to "multi instance"))

    fun memoryTypeFlags(mask: Long): String = flagNames(
        mask,
        listOf(
            1L to "device local", 2L to "host visible", 4L to "host coherent", 8L to "host cached",
            0x10L to "lazily allocated", 0x20L to "protected",
        ),
    )

    fun queueFlags(mask: Long): String = flagNames(
        mask,
        listOf(1L to "graphics", 2L to "compute", 4L to "transfer", 8L to "sparse binding", 0x10L to "protected"),
    )

    fun bytesText(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.2f GiB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format(Locale.ROOT, "%.1f MiB", bytes / (1L shl 20).toDouble())
        else -> "$bytes bytes"
    }

    /** ConfigurationInfo.reqGlEsVersion: major in the high 16 bits, minor in the low 16. */
    fun glEsVersionText(req: Int): String = "${req ushr 16}.${req and 0xFFFF}"

    /**
     * The version of android.hardware.vulkan.version: the same packing as VK_MAKE_VERSION, so
     * 0x403000 is 1.3.0. Absent features give a version of 0 and are handled by the caller.
     */
    fun vulkanFeatureVersion(v: Int): String = versionText(v.toLong() and 0xFFFFFFFFL)

    /**
     * The version of android.software.vulkan.deqp.level and android.software.opengles.deqp.level
     * is a date: year in the high 16 bits, month in the next 8, day in the low 8 (0x07E40301 is
     * 2020-03-01). It is the date of the dEQP tests the device passed.
     */
    fun deqpLevelText(v: Int, notADate: String): String {
        val year = v ushr 16
        val month = (v ushr 8) and 0xFF
        val day = v and 0xFF
        return if (year in 2000..2100 && month in 1..12 && day in 1..31) {
            String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
        } else {
            String.format(Locale.ROOT, notADate, hex(v.toLong() and 0xFFFFFFFFL))
        }
    }

    /** The one-line shape of an EGL config: sizes, depth, stencil, samples and the API bits. */
    fun renderableTypes(mask: Int): String {
        val names = listOf(0x1 to "ES1", 0x2 to "OpenVG", 0x4 to "ES2", 0x8 to "OpenGL", 0x40 to "ES3")
        val known = names.filter { mask and it.first != 0 }.map { it.second }
        return known.joinToString("+").ifEmpty { "none" }
    }

    /** An OpenGL ES version string such as "OpenGL ES 3.2 V@0502.0" as major.minor, or null. */
    fun glVersionNumber(version: String?): String? =
        Regex("""OpenGL ES(?:-CM|-CL)? (\d+)\.(\d+)""").find(version.orEmpty())?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }

    /** Whether the renderer string names ANGLE, for example "ANGLE (Google, Vulkan 1.3.0 (SwiftShader ...))". */
    fun isAngleRenderer(renderer: String?): Boolean = renderer.orEmpty().contains("ANGLE", ignoreCase = true)

    /** Splits a space-separated extension string and drops empty entries and duplicates, keeping order. */
    fun splitExtensions(text: String?): List<String> =
        text.orEmpty().split(' ', '\n').filter { it.isNotEmpty() }.distinct()

    fun surfaceTypes(mask: Int): String {
        val names = listOf(0x4 to "window", 0x1 to "pbuffer", 0x2 to "pixmap")
        return names.filter { mask and it.first != 0 }.joinToString("+") { it.second }.ifEmpty { "none" }
    }

    /** The one-line shape of an EGL config from the attribute map the reader builds. */
    fun eglConfigText(a: Map<String, Int>): String {
        fun n(key: String) = a[key] ?: 0
        return "RGBA ${n("RED_SIZE")}-${n("GREEN_SIZE")}-${n("BLUE_SIZE")}-${n("ALPHA_SIZE")}, depth ${n("DEPTH_SIZE")}, " +
            "stencil ${n("STENCIL_SIZE")}, samples ${n("SAMPLES")} (${n("SAMPLE_BUFFERS")} buffers), " +
            "renderable ${renderableTypes(n("RENDERABLE_TYPE"))}, surfaces ${surfaceTypes(n("SURFACE_TYPE"))}"
    }

    private val byteLimits = setOf(
        "maxUniformBufferRange", "maxStorageBufferRange", "maxPushConstantsSize", "maxComputeSharedMemorySize",
        "bufferImageGranularity", "minUniformBufferOffsetAlignment", "minStorageBufferOffsetAlignment",
        "minMemoryMapAlignment", "nonCoherentAtomSize", "maxVertexInputAttributeOffset", "maxVertexInputBindingStride",
    )
    private val pixelLimits = setOf(
        "maxImageDimension1D", "maxImageDimension2D", "maxImageDimension3D", "maxImageDimensionCube",
        "maxFramebufferWidth", "maxFramebufferHeight", "maxViewportDimensions", "pointSizeRange", "lineWidthRange",
        "viewportBoundsRange", "pointSizeGranularity", "lineWidthGranularity",
    )

    /** The unit of a VkPhysicalDeviceLimits member, or null for a plain count or a flag mask. */
    fun limitUnit(name: String): String? = when (name) {
        in byteLimits -> "bytes"
        in pixelLimits -> "px"
        "timestampPeriod" -> "ns per tick"
        else -> null
    }

    /** A limit as the native report prints it: sample count masks are decoded, arrays are joined, ranges read "a to b". */
    fun limitText(name: String, raw: String): String = when {
        name.endsWith("SampleCounts") -> raw.toLongOrNull()?.let { sampleCounts(it) } ?: raw
        name.endsWith("Range") -> raw.replace(",", " to ")
        else -> raw.replace(",", " x ")
    }
}
