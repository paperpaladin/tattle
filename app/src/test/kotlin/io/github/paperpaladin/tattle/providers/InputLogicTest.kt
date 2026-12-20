// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class InputLogicTest {
    @Test fun slugKeepsOnlySafeCharacters() {
        assertEquals("pixel_touch", inputTabSlug("Pixel Touch"))
        assertEquals("a_b", inputTabSlug("a.b"))
        assertEquals("unnamed", inputTabSlug("..."))
        assertFalse(inputTabSlug("x.y/z").contains('.'))
    }

    @Test fun keysOfDistinctNamesNeverCollide() {
        // Different names that reduce to the same slug, at different numbers.
        val keys = listOf("a.b", "a_b", "A B", "a/b").mapIndexed { i, n -> inputTabKey(i, n) }
        assertEquals(keys.size, keys.toSet().size)
        assertNotEquals(inputTabKey(1, "x"), inputTabKey(2, "x"))
        // A number cannot run into the slug: "1" + "2.x" and "12" + "x" differ.
        assertNotEquals(inputTabKey(1, "2.x"), inputTabKey(12, "x"))
        assertNotEquals(inputTabKey(1, "1_x"), inputTabKey(11, "x"))
    }

    @Test fun sourcesAreNamed() {
        assertEquals(listOf("touchscreen"), inputTabSourceNames(InputDevice.SOURCE_TOUCHSCREEN))
        assertEquals(listOf("keyboard", "D-pad"), inputTabSourceNames(InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD))
        assertEquals(listOf("Bluetooth stylus"), inputTabSourceNames(InputDevice.SOURCE_BLUETOOTH_STYLUS))
        assertEquals(listOf("stylus"), inputTabSourceNames(InputDevice.SOURCE_STYLUS))
        assertEquals(listOf("stylus", "touchscreen"), inputTabSourceNames(InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN))
        assertEquals(listOf("none"), inputTabSourceNames(0))
        assertEquals(listOf("keyboard", "other 0x40000000"), inputTabSourceNames(InputDevice.SOURCE_KEYBOARD or 0x40000000))
    }

    @Test fun keyboardTypes() {
        assertEquals("alphabetic", inputTabKeyboardTypeName(2))
        assertEquals("none", inputTabKeyboardTypeName(0))
        assertEquals("unknown (9)", inputTabKeyboardTypeName(9))
    }

    @Test fun keyMaps() {
        assertEquals("full", inputTabKeyMapName(4))
        assertEquals("virtual keyboard", inputTabKeyMapName(-1))
        assertEquals("unknown (0)", inputTabKeyMapName(0))
    }

    @Test fun axes() {
        assertEquals("pressure", inputTabAxisName(2))
        assertEquals("touch major", inputTabAxisName(4))
        assertEquals("generic 1", inputTabAxisName(32))
        assertEquals("axis 99", inputTabAxisName(99))
        assertEquals(listOf(0, 1, 2, 4, 17, 40), inputTabAxisOrder(listOf(40, 17, 4, 2, 1, 0)))
    }

    @Test fun ranges() {
        assertEquals("min 0, max 1079, flat 0, fuzz 0, resolution 1", inputTabRangeText(0f, 1079f, 0f, 0f, 1f))
        assertEquals("min -1, max 1, flat 0.15, fuzz 0.05, resolution 0.5", inputTabRangeText(-1f, 1f, 0.15f, 0.05f, 0.5f))
    }

    @Test fun keyList() {
        val names = listOf("Back", "Home", "Menu")
        assertEquals("2 of 3: Back, Menu", inputTabKeyListText(names, listOf(true, false, true)))
        assertEquals("none of 3", inputTabKeyListText(names, listOf(false, false, false)))
        assertEquals("none of 3", inputTabKeyListText(names, emptyList()))
        assertEquals(inputTabKeys.size, inputTabKeys.map { it.first }.toSet().size)
    }

    @Test fun hapticNames() {
        assertEquals("supported", hapticSupportName(1))
        assertEquals("not supported", hapticSupportName(2))
        assertEquals("unknown to the system", hapticSupportName(0))
        assertEquals(4, hapticEffects.size)
        assertEquals(8, hapticPrimitives.size)
        // The names become id segments, so no two may reduce to the same slug.
        assertEquals(hapticEffects.size, hapticEffects.map { inputTabSlug(it.second) }.toSet().size)
        assertEquals(hapticPrimitives.size, hapticPrimitives.map { inputTabSlug(it.second) }.toSet().size)
    }

    @Test fun batteryAndLights() {
        assertEquals("charging", inputTabBatteryStatusName(2))
        assertEquals("player ID", inputTabLightTypeName(10002))
        assertEquals("type 7", inputTabLightTypeName(7))
    }
}
