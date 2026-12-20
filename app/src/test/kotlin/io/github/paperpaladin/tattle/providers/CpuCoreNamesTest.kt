// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CpuCoreNamesTest {
    @Test fun armCores() {
        assertEquals("Cortex-X1", CpuCoreNames.core(0x41, 0xd44))
        assertEquals("Cortex-A55", CpuCoreNames.core(0x41, 0xd05))
        assertEquals("Cortex-A510", CpuCoreNames.core(0x41, 0xd46))
        assertEquals("Arm", CpuCoreNames.vendor(0x41))
        assertEquals("Cortex-X1", CpuCoreNames.describe(0x41, 0xd44))
    }

    @Test fun sameNumberUnderDifferentImplementers() {
        assertEquals("Cortex-A78", CpuCoreNames.core(0x41, 0xd41))
        assertEquals("Cortex-A77", CpuCoreNames.core(0x48, 0xd41))
        assertEquals("HiSilicon Cortex-A76", CpuCoreNames.describe(0x48, 0xd40))
    }

    @Test fun qualcommAndSamsung() {
        assertEquals("Qualcomm Kryo 4xx Silver (Cortex-A55 based)", CpuCoreNames.describe(0x51, 0x805))
        assertEquals("Samsung Exynos M4", CpuCoreNames.describe(0x53, 0x003))
    }

    @Test fun unknownShowsRawCodes() {
        assertNull(CpuCoreNames.core(0x41, 0xfff))
        assertNull(CpuCoreNames.core(0x99, 0xd44))
        assertEquals("implementer 0x99, part 0x0ab", CpuCoreNames.describe(0x99, 0x0ab))
    }
}
