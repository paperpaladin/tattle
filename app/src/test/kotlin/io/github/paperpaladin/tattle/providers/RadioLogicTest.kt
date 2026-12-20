// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothProfile
import android.location.GnssStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioLogicTest {
    private val none = BtFeatures(false, false, false, false, false, false, false)

    @Test fun bluetoothNames() {
        assertEquals("on", btStateName(12))
        assertEquals("connectable and discoverable", btScanModeName(23))
        assertEquals("bonded", btBondStateName(12))
        assertEquals("dual mode", btDeviceTypeName(3))
        assertEquals("connected", btProfileStateName(BluetoothProfile.STATE_CONNECTED))
        assertEquals("supported", btStatusCodeName(10))
        assertEquals("not supported", btStatusCodeName(11))
        assertEquals("unknown (999)", btStateName(999))
    }

    @Test fun classDecoding() {
        assertEquals("audio and video", btMajorClassName(BluetoothClass.Device.Major.AUDIO_VIDEO))
        assertEquals("headphones", btMinorClassName(BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES))
        assertEquals("smartphone", btMinorClassName(BluetoothClass.Device.PHONE_SMART))
        assertEquals("unnamed minor class (0x0ffc)", btMinorClassName(0x0ffc))
        assertEquals(
            listOf("audio", "telephony"),
            btServiceNames { it == BluetoothClass.Service.AUDIO || it == BluetoothClass.Service.TELEPHONY },
        )
    }

    @Test fun inferredVersion() {
        assertEquals("classic only, the version cannot be told", btInferredVersion(none))
        assertEquals("at least 4.0", btInferredVersion(none.copy(le = true)))
        assertEquals("at least 5.0", btInferredVersion(none.copy(le = true, phy2m = true)))
        assertEquals("at least 5.0", btInferredVersion(none.copy(le = true, periodicAdvertising = true)))
        assertEquals("at least 5.2", btInferredVersion(none.copy(le = true, phy2m = true, leAudio = true)))
        assertEquals("at least 6.0", btInferredVersion(none.copy(le = true, leAudio = true, channelSounding = true)))
    }

    @Test fun constellations() {
        assertEquals("GPS", gnssConstellationName(GnssStatus.CONSTELLATION_GPS))
        assertEquals("NavIC", gnssConstellationName(GnssStatus.CONSTELLATION_IRNSS))
        assertEquals("unknown (42)", gnssConstellationName(42))
        assertEquals(7, gnssConstellations.size)
    }

    @Test fun dualFrequency() {
        val l1 = 1_575_420_000f
        val l5 = 1_176_450_000f
        assertEquals("L1, E1, B1C", gnssBandName(l1))
        assertEquals("L5, E5a, B2a", gnssBandName(l5))
        assertNull(gnssBandName(900_000_000f))
        assertTrue(gnssSeesL5E5(listOf(l5)))
        assertFalse(gnssSeesL5E5(listOf(l1)))
        assertTrue(gnssIsDualFrequency(listOf(l1, l5)))
        assertFalse(gnssIsDualFrequency(listOf(l1)))
        assertFalse(gnssIsDualFrequency(listOf(l5)))
        assertFalse(gnssIsDualFrequency(emptyList()))
    }

    @Test fun formatting() {
        assertNull(gnssCn0Range(emptyList()))
        assertEquals("12.0 to 41.5", gnssCn0Range(listOf(30f, 12f, 41.5f)))
        assertEquals("5 s", radioAgeText(5_400))
        assertEquals("3 min 20 s", radioAgeText(200_000))
        assertEquals("2 h 5 min", radioAgeText(7_500_000))
        assertEquals("1 d 3 h", radioAgeText(97_200_000))
        assertEquals("0 s", radioAgeText(-5))
        assertEquals("0x0408", radioHex4(0x408))
    }

    @Test fun usb() {
        assertEquals("mass storage", usbClassName(8))
        assertEquals("vendor specific", usbClassName(255))
        assertEquals("05ac:12a8", usbIdPair(0x05ac, 0x12a8))
        val extras = mapOf("connected" to true, "configured" to true, "mtp" to true, "adb" to true, "rndis" to false, "unlocked" to true)
        assertEquals(listOf("adb", "mtp"), usbFunctionsOn(extras))
        assertEquals(emptyList<String>(), usbFunctionsOn(emptyMap()))
    }

    @Test fun rangingAndProfiles() {
        assertEquals("ultra-wideband", radioRangingTechName(0))
        assertEquals("enabled", radioRangingAvailabilityName(3))
        assertEquals("not supported", radioRangingAvailabilityName(0))
        assertEquals(33, btProfiles.first { it.id == BluetoothProfile.LE_AUDIO }.minSdk)
    }

    @Test fun dockAndExtras() {
        assertEquals("car dock", radioDockStateName(2))
        assertEquals("a=1; b=[1,2]", radioDumpExtras(mapOf("b" to intArrayOf(1, 2), "a" to 1)))
        assertEquals("fine", gnssProviderAccuracyName(1))
        assertEquals("not supported", gnssCapabilityName(2))
        assertEquals("supported", gnssCapabilityName(1))
        assertEquals("high accuracy", gnssLocationModeName(3))
    }
}
