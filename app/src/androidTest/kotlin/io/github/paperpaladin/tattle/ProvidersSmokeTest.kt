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
        // Logged in batches: Android throttles an app that writes thousands of single lines.
        val batch = StringBuilder()
        for (section in sections) for (field in section.fields) {
            val text = field.value.text(context.resources)
            batch.append(field.id).append('=').append(text.take(300).replace('\n', ' ')).append('\n')
            if (batch.length > 3000) {
                Log.i("TattleSmoke", batch.toString()) // read back by scripts/emulator-matrix.sh
                batch.setLength(0)
            }
            assertTrue("blank value: ${field.id}", text.isNotBlank())
            assertTrue("blank label: ${field.id}", field.label.isNotBlank())
            assertTrue("duplicate id: ${field.id}", ids.add(field.id))
        }
        Log.i("TattleSmoke", batch.toString())
        Log.i("TattleSmoke", "smoke.total=${ids.size}") // lets the script prove no line was lost
    }
}
