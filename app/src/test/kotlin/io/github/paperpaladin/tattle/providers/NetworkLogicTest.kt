// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.net.NetworkCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkLogicTest {
    private fun addr(vararg b: Int) = ByteArray(16) { b.getOrElse(it) { 0 }.toByte() }

    @Test fun capabilities() {
        assertEquals("validated (API 23)", netCapabilityName(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertEquals("capability 22 (not public)", netCapabilityName(22))
        val has = { id: Int -> id == NetworkCapabilities.NET_CAPABILITY_INTERNET || id == NetworkCapabilities.NET_CAPABILITY_ENTERPRISE }
        // Enterprise is API 31, so an Android 30 device lists it as neither present nor absent.
        assertEquals(listOf("internet (API 21)"), netPresentCapabilities(has, 30))
        assertTrue(netPresentCapabilities(has, 31).contains("enterprise (API 31)"))
        assertFalse(netAbsentCapabilities(has, 30).any { it.startsWith("enterprise") })
        assertTrue(netAbsentCapabilities(has, 30).contains("not metered (API 21)"))
    }

    @Test fun transports() {
        val vpnAndWifi = { id: Int -> id == NetworkCapabilities.TRANSPORT_VPN || id == NetworkCapabilities.TRANSPORT_WIFI }
        assertEquals(listOf("Wi-Fi", "VPN"), netTransportNames(vpnAndWifi, 26))
        assertEquals("vpn", netSlug(listOf("Wi-Fi", "VPN")))
        assertEquals("wi_fi", netSlug(listOf("Wi-Fi")))
        assertEquals("unknown", netSlug(emptyList()))
    }

    @Test fun dataSaverAndMultipath() {
        assertEquals("data saver off", netRestrictBackgroundName(1))
        assertEquals("data saver on, this app is allowed", netRestrictBackgroundName(2))
        assertEquals("data saver on, this app is restricted", netRestrictBackgroundName(3))
        assertEquals("none", netMultipathName(0))
        assertEquals("handover, performance", netMultipathName(1 or 4))
    }

    @Test fun redactions() {
        assertEquals("none", netRedactionNames(0))
        assertEquals("fine location, network settings", netRedactionNames(5))
    }

    @Test fun dhcpAddresses() {
        // 192.168.1.1 read on a little-endian device is 0x0101a8c0.
        assertEquals("192.168.1.1", netIpv4(0x0101a8c0))
        assertEquals("255.255.255.0", netIpv4(0x00ffffff))
        assertEquals("10.0.0.2", netIpv4(0x0200000a))
        assertEquals("0.0.0.0", netIpv4(0))
        assertEquals("fe80::1/64", netPrefix("fe80::1", 64))
    }

    @Test fun eui64() {
        // fe80::0211:22ff:fe33:4455 is the MAC 00:11:22:33:44:55 with the universal/local bit flipped.
        val eui = addr(0xfe, 0x80, 0, 0, 0, 0, 0, 0, 0x02, 0x11, 0x22, 0xff, 0xfe, 0x33, 0x44, 0x55)
        assertTrue(netIsEui64(eui))
        assertEquals("00:11:22:33:44:55", netEui64Mac(eui))
        val stable = addr(0xfe, 0x80, 0, 0, 0, 0, 0, 0, 0x12, 0x34, 0x56, 0x78, 0x9a, 0xbc, 0xde, 0xf0)
        assertTrue(netIsLinkLocal6(stable))
        assertFalse(netIsEui64(stable))
        assertNull(netEui64Mac(stable))
        // A global address with ff:fe is not tested: it may be a privacy address.
        assertFalse(netIsEui64(addr(0x20, 0x01, 0, 0, 0, 0, 0, 0, 0x02, 0x11, 0x22, 0xff, 0xfe, 0x33, 0x44, 0x55)))
        assertFalse(netIsEui64(ByteArray(4)))
    }

    @Test fun frequencies() {
        assertEquals("2.4 GHz", wifiBandName(2437))
        assertEquals("5 GHz", wifiBandName(5180))
        assertEquals("6 GHz", wifiBandName(5955))
        assertEquals("60 GHz", wifiBandName(60480))
        assertEquals("unknown", wifiBandName(0))
        assertEquals(6, wifiChannel(2437))
        assertEquals(14, wifiChannel(2484))
        assertEquals(36, wifiChannel(5180))
        assertEquals(149, wifiChannel(5745))
        assertEquals(1, wifiChannel(5955))
        assertEquals(2, wifiChannel(5935))
        assertEquals(2, wifiChannel(60480))
        assertNull(wifiChannel(2413))
        assertNull(wifiChannel(0))
    }

    @Test fun wifiNames() {
        assertEquals("802.11ax (Wi-Fi 6)", wifiStandardName(6))
        assertEquals("802.11be (Wi-Fi 7)", wifiStandardName(8))
        assertEquals("unknown (99)", wifiStandardName(99))
        assertEquals("WPA3 personal (SAE)", wifiSecurityName(4))
        assertEquals("unknown", wifiSecurityName(-1))
        assertEquals("80+80 MHz", wifiChannelWidthName(4))
        assertEquals("enabled", wifiStateName(3))
        assertEquals("dual band simultaneous", wifiMultiInternetModeName(1))
    }

    @Test fun redactionDetection() {
        assertTrue(wifiIsRedacted("<unknown ssid>", "02:00:00:00:00:00"))
        assertTrue(wifiIsRedacted("\"home\"", "02:00:00:00:00:00"))
        assertFalse(wifiIsRedacted("\"home\"", "aa:bb:cc:dd:ee:ff"))
        assertNull(wifiSpeedOrNull(-1))
        assertEquals(433, wifiSpeedOrNull(433))
    }

    @Test fun japanFourPointNineGhzChannels() {
        assertEquals(184, wifiChannel(4920))
        assertEquals(36, wifiChannel(5180))
    }
}
