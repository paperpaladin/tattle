// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.model.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplaceSectionTest {
    private fun s(id: String, title: String) = Section(id, title, emptyList())

    @Test
    fun swapsInPlaceOrAppends() {
        val list = listOf(s("a", "old"), s("b", "B"))
        assertEquals(listOf(s("a", "new"), s("b", "B")), replaceSection(list, s("a", "new")))
        assertEquals(listOf(s("a", "old"), s("b", "B"), s("c", "C")), replaceSection(list, s("c", "C")))
    }
}
