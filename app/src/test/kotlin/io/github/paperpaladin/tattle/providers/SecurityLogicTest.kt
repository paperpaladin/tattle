// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityLogicTest {
    @Test fun passwordComplexity() {
        assertTrue(policyPasswordComplexityName(0).startsWith("none"))
        assertTrue(policyPasswordComplexityName(0x10000).startsWith("low"))
        assertTrue(policyPasswordComplexityName(0x30000).startsWith("medium"))
        assertTrue(policyPasswordComplexityName(0x50000).startsWith("high"))
        assertEquals("unknown (0x7)", policyPasswordComplexityName(7))
    }

    @Test fun biometricResults() {
        assertTrue(securityBiometricResultName(0).startsWith("can authenticate"))
        assertTrue(securityBiometricResultName(11).startsWith("nothing enrolled"))
        assertTrue(securityBiometricResultName(12).startsWith("no hardware"))
        assertEquals("unknown result (99)", securityBiometricResultName(99))
    }

    @Test fun lockTask() {
        assertTrue(userLockTaskName(0).startsWith("not locked"))
        assertTrue(userLockTaskName(2).contains("pinned"))
        assertEquals("unknown (5)", userLockTaskName(5))
    }

    @Test fun captioning() {
        assertEquals("outline", a11yCaptionEdgeName(1))
        assertEquals("unspecified, the app decides", a11yCaptionEdgeName(-1))
        assertEquals("not set", a11yCaptionColourName(0x00FFFFFE))
        assertEquals("#ff000000", a11yCaptionColourName(0xFF000000.toInt()))
    }

    @Test fun contrast() {
        assertEquals("standard (0.0)", a11yContrastName(0f))
        assertEquals("medium (0.5)", a11yContrastName(0.5f))
        assertEquals("high (1.0)", a11yContrastName(1f))
        assertEquals("reduced (-1.0)", a11yContrastName(-1f))
    }

    @Test fun colourCorrection() {
        assertEquals("-1, off", a11yDaltonizerName("-1"))
        assertEquals("12, green-weak (deuteranomaly)", a11yDaltonizerName("12"))
        assertEquals("5, unknown mode", a11yDaltonizerName("5"))
    }

    @Test fun feedbackTypes() {
        assertEquals("spoken", a11yFeedbackNames(1))
        assertEquals("spoken + visual", a11yFeedbackNames(9))
        assertEquals("none", a11yFeedbackNames(0))
        assertEquals("spoken + 0x40", a11yFeedbackNames(0x41))
    }

    @Test fun restrictions() {
        val map = mapOf("no_install_apps" to true, "no_fun" to false, "no_add_user" to true, "other" to "text")
        assertEquals(listOf("no_add_user", "no_install_apps"), userRestrictionList(map))
        assertEquals("2 set: no_add_user, no_install_apps", userRestrictionText(map))
        assertEquals("none set", userRestrictionText(emptyMap()))
    }

    @Test fun elapsed() {
        assertEquals("under a second", securityDuration(400))
        assertEquals("42 s", securityDuration(42_000))
        assertEquals("3 h 5 min", securityDuration(3 * 3_600_000L + 5 * 60_000L + 30_000))
        assertEquals("2 d 1 h", securityDuration(2 * 86_400_000L + 3_600_000L))
        assertEquals("in the future", securityDuration(-1))
    }

    @Test fun lastAuthentication() {
        assertEquals("no successful authentication since boot", securityLastAuthText(-1, 5000))
        assertEquals("2 min ago (60000 ms after boot)", securityLastAuthText(60_000, 180_000))
    }
}
