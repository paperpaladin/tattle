// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.paperpaladin.tattle.providers.loadSections
import io.github.paperpaladin.tattle.ui.text
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs every provider on the device. None may throw, and every field has a value or a stated reason. */
@RunWith(AndroidJUnit4::class)
class ProvidersSmokeTest {
    @Test fun everyFieldHasAValueOrAReason() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sections = loadSections(context)
        assertTrue(sections.isNotEmpty())
        val ids = HashSet<String>()
        for (section in sections) for (field in section.fields) {
            val text = field.value.text(context.resources)
            Log.i("TattleSmoke", "${field.id}=$text") // read back by scripts/emulator-matrix.sh
            assertTrue("blank value: ${field.id}", text.isNotBlank())
            assertTrue("blank label: ${field.id}", field.label.isNotBlank())
            assertTrue("duplicate id: ${field.id}", ids.add(field.id))
        }
    }
}
