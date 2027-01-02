// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiometricErrorTest {
    @Test
    fun missingOrUnusableSensorSkips() {
        for (code in listOf(1, 7, 9, 11, 12)) assertTrue(biometricErrorMeansUnavailable(code))
    }

    @Test
    fun aCancelStaysOnTheScreen() {
        // CANCELED, USER_CANCELED, NEGATIVE_BUTTON, TIMEOUT
        for (code in listOf(5, 10, 13, 3)) assertFalse(biometricErrorMeansUnavailable(code))
    }
}
