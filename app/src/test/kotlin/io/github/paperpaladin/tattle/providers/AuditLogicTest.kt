// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuditLogicTest {
    @Test fun extensionNames() {
        assertEquals("R extensions", auditExtensionName(30))
        assertEquals("Ad services", auditExtensionName(1_000_000))
        assertEquals("extension 99", auditExtensionName(99))
    }

    @Test fun extensionListIsInKeyOrder() {
        assertEquals("R extensions 5, T extensions 7, Ad services 4", auditExtensionList(mapOf(33 to 7, 1_000_000 to 4, 30 to 5)))
    }

    @Test fun appOpModes() {
        assertEquals("allowed (0)", auditAppOpModeName(0))
        assertEquals("foreground only (4)", auditAppOpModeName(4))
        assertEquals("unknown (9)", auditAppOpModeName(9))
    }

    @Test fun energyAndHeadroom() {
        assertEquals("1200 uWs", auditEnergyText(1200))
        assertNull(auditEnergyText(-1))
        assertEquals("42.5 (percent of the limit)", auditHeadroomText(42.5f))
        assertNull(auditHeadroomText(Float.NaN))
    }

    @Test fun counts() {
        assertEquals("1 route", auditCount(1, "route"))
        assertEquals("0 routes", auditCount(0, "route"))
    }

    @Test fun timeoutReturnsNullWhenTheBlockIsSlow() {
        assertEquals(7, auditWithTimeout(1000) { 7 })
        assertNull(auditWithTimeout(50) { Thread.sleep(2000); 1 })
    }

    @Test(expected = IllegalStateException::class) fun timeoutRethrowsTheBlocksException() {
        auditWithTimeout<Int>(1000) { throw IllegalStateException("refused") }
    }
}
