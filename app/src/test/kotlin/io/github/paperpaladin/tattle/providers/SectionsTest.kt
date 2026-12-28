// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class SectionsTest {
    @Test fun repeatedIdsAreRenamedSoTheListKeysStayUnique() {
        fun f(id: String) = Field(id, id, FieldValue.Ok("v"), "s")
        assertEquals(
            listOf("camera.0.physical_ids", "camera.1", "camera.0.physical_ids.dup2"),
            uniqueFieldIds(listOf(f("camera.0.physical_ids"), f("camera.1"), f("camera.0.physical_ids"))).map { it.id },
        )
    }
}
