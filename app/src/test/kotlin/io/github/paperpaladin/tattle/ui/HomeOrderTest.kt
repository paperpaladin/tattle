// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import io.github.paperpaladin.tattle.model.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeOrderTest {
    private fun ids(vararg id: String) = id.map { Section(it, it, emptyList()) }

    @Test
    fun sensorsComeThird() {
        assertEquals(ids("cpu", "gpu", "sensor", "memory", "battery"), sensorsThird(ids("cpu", "gpu", "memory", "battery", "sensor")))
        // Still loading: fewer than two cards before it.
        assertEquals(ids("cpu", "sensor"), sensorsThird(ids("sensor", "cpu")))
        assertEquals(ids("cpu", "gpu"), sensorsThird(ids("cpu", "gpu")))
    }
}
