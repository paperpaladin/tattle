// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuInfoParserTest {
    // Invented sample in the layout an arm64 kernel prints: blank line between blocks, the
    // Hardware line after the last block.
    private val arm = """
        processor	: 0
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x1
        CPU part	: 0xd05
        CPU revision	: 0

        processor	: 1
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics asimddp
        CPU implementer	: 0x41
        CPU architecture: 8
        CPU variant	: 0x1
        CPU part	: 0xd44
        CPU revision	: 0

        Hardware	: Qualcomm Technologies, Inc SM8350
    """.trimIndent() + "\n"

    private val x86 = """
        processor	: 0
        vendor_id	: GenuineIntel
        cpu family	: 6
        model		: 140
        model name	: 11th Gen Intel(R) Core(TM) i7-1165G7 @ 2.80GHz
        stepping	: 1
        cpu MHz		: 2800.000
        cache size	: 12288 KB
        flags		: fpu vme sse sse2 avx2 aes

        processor	: 1
        vendor_id	: GenuineIntel
        model		: 140
        flags		: fpu sse avx512f
    """.trimIndent() + "\n"

    @Test fun armBlocksAndHardware() {
        val info = CpuInfoParser.parse(arm)
        assertEquals(2, info.processors.size)
        assertEquals("Qualcomm Technologies, Inc SM8350", info.hardware)
        assertEquals(0x41, info.processors[0].implementer)
        assertEquals(0xd05, info.processors[0].part)
        assertEquals(0xd44, info.processors[1].part)
        assertEquals("38.40", info.processors[0].get("bogomips"))
        assertEquals("0x1", info.processors[1].get("CPU variant"))
        assertTrue("asimddp" in info.allFeatures)
        assertTrue("asimddp" !in info.processors[0].features)
    }

    @Test fun x86HasModelAsAnOrdinaryField() {
        val info = CpuInfoParser.parse(x86)
        assertEquals(2, info.processors.size)
        assertNull(info.hardware)
        assertEquals("140", info.processors[0].get("model"))
        assertEquals("GenuineIntel", info.processors[0].get("vendor_id"))
        assertNull(info.processors[0].implementer)
        assertEquals(setOf("fpu", "vme", "sse", "sse2", "avx2", "aes"), info.processors[0].features)
        assertTrue("avx512f" in info.allFeatures)
    }

    @Test fun hardwareInsideLastBlockIsMovedOut() {
        val info = CpuInfoParser.parse("processor : 0\nFeatures : half\nHardware : Foo\n")
        assertEquals("Foo", info.hardware)
        assertNull(info.processors[0].get("hardware"))
    }

    @Test fun emptyAndGarbage() {
        assertTrue(CpuInfoParser.parse("").processors.isEmpty())
        assertTrue(CpuInfoParser.parse("no colons here\n\n\n").processors.isEmpty())
        assertNull(CpuInfoParser.hex("zz"))
        assertEquals(0xd44, CpuInfoParser.hex(" 0xd44 "))
    }

    // The layout of 3.x kernels: the model line comes before the first processor number.
    @Test fun oldKernelModelLineDoesNotSwallowTheFirstCore() {
        val text = "Processor\t: AArch64 Processor rev 4 (aarch64)\nprocessor\t: 0\nCPU part\t: 0xd03\n\nprocessor\t: 1\nCPU part\t: 0xd03\n\nHardware\t: MT6750\n"
        val info = CpuInfoParser.parse(text)
        assertEquals(listOf(0, 1), info.processors.map { it.index })
        assertEquals("AArch64 Processor rev 4 (aarch64)", info.global["Processor"])
        assertEquals("MT6750", info.global["Hardware"])
    }
}
