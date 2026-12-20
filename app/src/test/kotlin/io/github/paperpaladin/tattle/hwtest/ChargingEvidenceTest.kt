// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingEvidenceTest {
    @Test
    fun needsBothReadings() {
        assertFalse(chargingEvidence(1500.0, null))
        assertFalse(chargingEvidence(null, -300.0))
    }

    @Test
    fun oppositeSignsAreEnoughEvenWhenSmall() {
        assertTrue(chargingEvidence(30.0, -20.0))
    }

    @Test
    fun sameSignNeedsAClearGap() {
        assertTrue(chargingEvidence(-100.0, -450.0))
        assertFalse(chargingEvidence(-300.0, -340.0))
    }
}
