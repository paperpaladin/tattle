// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuLogicTest {
    @Test fun packedVersions() {
        assertEquals("1.3.275", GpuLogic.versionText((1L shl 22) or (3L shl 12) or 275))
        assertEquals("1.0.0", GpuLogic.versionText(0x400000))
        assertEquals("1.1.0 (variant 1)", GpuLogic.versionText((1L shl 29) or (1L shl 22) or (1L shl 12)))
        assertEquals("1.3.0", GpuLogic.vulkanFeatureVersion(0x403000))
    }

    @Test fun vendors() {
        assertEquals("Qualcomm", GpuLogic.vendorName(0x5143))
        assertEquals("Arm", GpuLogic.vendorName(0x13B5))
        assertEquals("Mesa", GpuLogic.vendorName(0x10005))
        assertEquals("unknown vendor", GpuLogic.vendorName(0x1234))
        assertEquals("0x5143 (Qualcomm)", GpuLogic.vendorText(0x5143))
        assertEquals("0x10005 (Mesa)", GpuLogic.vendorText(0x10005))
    }

    @Test fun deviceTypes() {
        assertEquals("integrated GPU", GpuLogic.deviceTypeName(1))
        assertEquals("CPU", GpuLogic.deviceTypeName(4))
        assertEquals("unknown (9)", GpuLogic.deviceTypeName(9))
    }

    @Test fun driverVersionConventions() {
        // NVIDIA 535.129.03 packs as 535 << 22 | 129 << 14 | 0 << 6 | 3.
        val nv = (535L shl 22) or (129L shl 14) or 3
        assertEquals("535.129.0.3", GpuLogic.driverVersion(0x10DE, nv).first)
        assertTrue(GpuLogic.driverVersion(0x10DE, nv).second.startsWith("NVIDIA"))
        val std = (512L shl 22) or (615L shl 12) or 42
        assertEquals("512.615.42", GpuLogic.driverVersion(0x5143, std).first)
        assertTrue(GpuLogic.driverVersion(0x5143, std).second.contains("convention"))
    }

    @Test fun driverIds() {
        assertEquals("8 (Qualcomm proprietary)", GpuLogic.driverIdText(8))
        assertEquals("99 (not known to this app)", GpuLogic.driverIdText(99))
    }

    @Test fun flagsAndCounts() {
        assertEquals("1, 4, 8", GpuLogic.sampleCounts(0b1101))
        assertEquals("none", GpuLogic.sampleCounts(0))
        assertEquals("device local, host visible", GpuLogic.memoryTypeFlags(3))
        assertEquals("graphics, compute, transfer, other bits 0x100", GpuLogic.queueFlags(0x107))
        assertEquals("device local", GpuLogic.heapFlags(1))
        assertEquals("none", GpuLogic.heapFlags(0))
        assertEquals("ES2+ES3", GpuLogic.renderableTypes(0x44))
        assertEquals("512.0 MiB", GpuLogic.bytesText(512L shl 20))
        assertEquals("2.00 GiB", GpuLogic.bytesText(2L shl 30))
    }

    @Test fun eglConfigs() {
        val a = mapOf(
            "RED_SIZE" to 8, "GREEN_SIZE" to 8, "BLUE_SIZE" to 8, "ALPHA_SIZE" to 8, "DEPTH_SIZE" to 24,
            "STENCIL_SIZE" to 8, "SAMPLES" to 4, "SAMPLE_BUFFERS" to 1, "RENDERABLE_TYPE" to 0x44, "SURFACE_TYPE" to 5,
        )
        assertEquals(
            "RGBA 8-8-8-8, depth 24, stencil 8, samples 4 (1 buffers), renderable ES2+ES3, surfaces window+pbuffer",
            GpuLogic.eglConfigText(a),
        )
        assertEquals("none", GpuLogic.surfaceTypes(0))
    }

    @Test fun limits() {
        assertEquals("bytes", GpuLogic.limitUnit("maxUniformBufferRange"))
        assertEquals("px", GpuLogic.limitUnit("maxImageDimension2D"))
        assertEquals(null, GpuLogic.limitUnit("maxBoundDescriptorSets"))
        assertEquals("1, 2, 4", GpuLogic.limitText("framebufferColorSampleCounts", "7"))
        assertEquals("1 to 8", GpuLogic.limitText("lineWidthRange", "1,8"))
        assertEquals("65535 x 65535 x 65535", GpuLogic.limitText("maxComputeWorkGroupCount", "65535,65535,65535"))
    }

    @Test fun androidFeatureLevels() {
        assertEquals("3.2", GpuLogic.glEsVersionText(0x30002))
        assertEquals("2020-03-01", GpuLogic.deqpLevelText(0x07E40301, "not a date: %s"))
        assertEquals("not a date: 0x1", GpuLogic.deqpLevelText(1, "not a date: %s"))
    }

    @Test fun glStrings() {
        assertEquals("3.2", GpuLogic.glVersionNumber("OpenGL ES 3.2 V@0502.0 (GIT@abc)"))
        assertEquals("1.1", GpuLogic.glVersionNumber("OpenGL ES-CM 1.1"))
        assertNull(GpuLogic.glVersionNumber("Mesa"))
        assertTrue(GpuLogic.isAngleRenderer("ANGLE (Google, Vulkan 1.3.0 (SwiftShader), SwiftShader driver)"))
        assertFalse(GpuLogic.isAngleRenderer("Adreno (TM) 730"))
        assertEquals(listOf("A", "B"), GpuLogic.splitExtensions("A B  A\n"))
    }

    @Test fun parsesNativeReport() {
        val text = """
            status=ok
            instance.version=4202496
            instance.version.source=vkEnumerateInstanceVersion
            instance.ext.count=2
            instance.ext.0=VK_KHR_surface	25
            instance.ext.1=VK_KHR_android_surface	6
            instance.layer.count=0
            device.count=1
            device.0.apiVersion=4202496
            device.0.deviceName=Adreno (TM) 730 = test
            device.0.ext.count=1
            device.0.ext.0=VK_KHR_swapchain	70
            device.0.queue.0=7	3	64	1x1x1
            junk line
        """.trimIndent()
        val r = GpuLogic.parseVulkan(text)
        assertTrue(r.available)
        assertEquals(listOf("VK_KHR_surface", "VK_KHR_android_surface"), r.instanceExtensions.map { it.name })
        assertEquals(6L, r.instanceExtensions[1].specVersion)
        assertEquals(1, r.devices.size)
        val d = r.devices[0]
        assertEquals("Adreno (TM) 730 = test", d.values["deviceName"])
        assertEquals("VK_KHR_swapchain", d.extensions.single().name)
        assertEquals(listOf("7", "3", "64", "1x1x1"), d.values["queue.0"]!!.split('\t'))
    }

    @Test fun parsesUnavailableReport() {
        val r = GpuLogic.parseVulkan("status=unavailable\nmessage=dlopen of libvulkan.so failed: not found\n")
        assertFalse(r.available)
        assertEquals("dlopen of libvulkan.so failed: not found", r.message)
        assertTrue(r.devices.isEmpty())
        assertFalse(GpuLogic.parseVulkan("").available)
    }

    @Test fun devfreqDirectoriesThatAreNotTheGpuClock() {
        // Pixel (Mali), Exynos (Xclipse/Mali), MediaTek (Mali), Snapdragon (Adreno) and a PowerVR board.
        for (name in listOf("1c500000.mali", "17000000.mali", "13000000.mali", "3d00000.qcom,kgsl-3d0", "ff9a0000.gpu", "rgx")) {
            assertTrue(name, GpuLogic.isGpuClockDevfreq(name))
        }
        // Qualcomm's bandwidth votes for the GPU are not a clock in hertz.
        for (name in listOf("soc:qcom,gpubw", "soc:qcom,kgsl-busmon", "1d84000.ufshc", "soc:qcom,cpubw")) {
            assertFalse(name, GpuLogic.isGpuClockDevfreq(name))
        }
    }
}
