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

    @Test
    fun groupHeadingsAreNamedAndAnUnknownPrefixStaysReadable() {
        assertEquals("GPU · Vulkan", groupTitle("gpu.vk"))
        assertEquals("Thermal", groupTitle("thermal"))
        assertEquals("Display 0", groupTitle("display.0", dropHead = true))
        assertEquals("Camera 1", groupTitle("camera.1", dropHead = true))
        val name = Field("codec.14.name", "Name", FieldValue.Ok("c2.android.aac.decoder"), "MediaCodecInfo.getName()")
        assertEquals("c2.android.aac.decoder", groupHeading("codec.14", listOf(name), dropHead = true))
        assertEquals("Codec 14", groupHeading("codec.14", emptyList(), dropHead = true))
        assertEquals("Camera · 0", groupTitle("camera.0"))
        assertEquals("GPU · Vulkan · dev0", groupTitle("gpu.vk.dev0"))
        assertEquals("Vulkan · dev0", groupTitle("gpu.vk.dev0", dropHead = true))
        assertEquals("Freq", groupTitle("gpu.freq", dropHead = true))
        assertEquals("Thermal", groupTitle("thermal", dropHead = true))
        assertEquals("com.example.mail", groupTitle("app.com.example.mail"))
        assertEquals("New thing · some part", groupTitle("new_thing.some_part"))
    }
}
