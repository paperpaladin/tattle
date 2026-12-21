// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MenuTest {
    private fun section(id: String) = Section(id, id, emptyList())

    @Test
    fun everySectionIsFiledOnceAndAnUnknownOneIsKept() {
        val sections = listOf("device", "cpu", "network", "identifiers", "elevated", "something_new").map(::section)
        val groups = menuGroups(sections)
        assertEquals(sections.map { it.id }.sorted(), groups.values.flatten().map { it.id }.sorted())
        assertEquals(listOf("elevated", "something_new"), groups.getValue(Area.ADVANCED).map { it.id })
        assertEquals(Area.HARDWARE, areaOf("battery"))
        assertEquals(Area.PRIVACY, areaOf("apps"))
    }
}
