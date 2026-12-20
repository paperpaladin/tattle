// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellLogicTest {
    @Test fun simAndPhoneTypes() {
        assertEquals("ready", cellSimStateName(5))
        assertEquals("absent", cellSimStateName(1))
        assertEquals("unknown (99)", cellSimStateName(99))
        assertEquals("GSM", cellPhoneTypeName(1))
        assertEquals("unknown (9)", cellPhoneTypeName(9))
    }

    @Test fun networkTypes() {
        assertEquals("LTE", cellNetworkTypeName(13))
        assertEquals("NR (5G)", cellNetworkTypeName(20))
        assertEquals("LTE-CA", cellNetworkTypeName(19))
        assertEquals("unknown (77)", cellNetworkTypeName(77))
        assertEquals("NR NSA", cellOverrideTypeName(3))
        assertEquals("NR Advanced", cellOverrideTypeName(5))
    }

    @Test fun fiveGMode() {
        assertEquals("5G standalone (SA)", cellFiveGMode(20, 0))
        assertEquals("5G non-standalone (NSA), sub-6 GHz", cellFiveGMode(13, 3))
        assertEquals("5G non-standalone (NSA), mmWave", cellFiveGMode(13, 4))
        assertEquals("LTE carrier aggregation", cellFiveGMode(13, 1))
        assertEquals("LTE", cellFiveGMode(13, 0))
        assertEquals("not 5G", cellFiveGMode(3, 0))
    }

    @Test fun dataAndService() {
        assertEquals("connected", cellDataStateName(2))
        assertEquals("unknown", cellDataStateName(-1))
        assertEquals("sending and receiving", cellDataActivityName(3))
        assertEquals("emergency calls only", cellServiceStateName(2))
        assertEquals("TDD", cellDuplexName(2))
        assertEquals("manual", cellSelectionModeName(2))
        assertEquals("international roaming", cellRoamingTypeName(3))
    }

    @Test fun ratNames() {
        assertEquals("LTE", cellRatName("CellInfoLte"))
        assertEquals("NR", cellRatName("CellSignalStrengthNr"))
        assertEquals("TD-SCDMA", cellRatName("CellIdentityTdscdma"))
        assertEquals("Foo", cellRatName("CellInfoFoo"))
    }

    @Test fun plmn() {
        assertEquals("302" to "220", cellSplitPlmn("302220"))
        assertEquals("234" to "10", cellSplitPlmn("23410"))
        assertNull(cellSplitPlmn("2341"))
        assertNull(cellSplitPlmn("23a10"))
        assertNull(cellSplitPlmn(null))
        assertEquals("MCC 302, MNC 220", cellPlmnText("302220"))
    }

    @Test fun numbers() {
        assertNull(cellNum(Int.MAX_VALUE))
        assertEquals("-95", cellNum(-95))
        assertNull(cellNum(Long.MAX_VALUE))
        assertEquals("1842.5", cellKhzToMhz(1842500))
        assertNull(cellKhzToMhz(Int.MAX_VALUE))
        assertEquals("3 of 4", cellLevelText(3))
        assertEquals("1, 3, 20", cellBandsText(intArrayOf(1, 3, 20)))
        assertNull(cellBandsText(intArrayOf()))
    }

    @Test fun emergency() {
        assertEquals("police, ambulance", cellEmergencyCategories(3))
        assertEquals("unspecified", cellEmergencyCategories(0))
        assertEquals("SIM, default", cellEmergencySources(18))
    }

    @Test fun networkTypeMask() {
        // GPRS (1) | LTE (4096) | NR (524288)
        assertEquals("GPRS, LTE, NR (5G)", cellNetworkTypeMask(1L or 4096L or 524288L))
        assertEquals("none (0)", cellNetworkTypeMask(0))
    }

    @Test fun ims() {
        assertEquals("subscription inactive", cellImsReasonName(5))
        assertEquals("registered", cellImsRegistrationName(2))
        assertEquals("Wi-Fi preferred", cellWifiCallingModeName(2))
        assertEquals("not supported by the carrier", cellMultiSimName(2))
    }
}
