// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.paperpaladin.tattle.model.LabLevel
import io.github.paperpaladin.tattle.model.labHash
import io.github.paperpaladin.tattle.model.labInputs
import io.github.paperpaladin.tattle.providers.loadSections
import io.github.paperpaladin.tattle.ui.text
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Observed on the Android 16 emulator: Android exempts an instrumented process from the limit on
 * hidden Settings keys, so this test reads 16 keys that the installed app is refused. The app's
 * own view is the true one. For that, export from the running app, not from this test.
 *
 * Runs every provider on the device. None may throw, and every field has a value or a stated reason. */
@RunWith(AndroidJUnit4::class)
class ProvidersSmokeTest {
    @Test fun everyFieldHasAValueOrAReason() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sections = loadSections(context)
        assertTrue(sections.isNotEmpty())
        val ids = HashSet<String>()
        // Every problem is collected, so one run shows them all.
        val problems = ArrayList<String>()
        var count = 0
        // Logged in batches: Android throttles an app that writes thousands of single lines.
        val batch = StringBuilder()
        var batchBytes = 0
        for (section in sections) for (field in section.fields) {
            val text = field.value.text(context.resources)
            count++
            val line = field.id + '=' + text.take(300).replace('\n', ' ') + '\n'
            val lineBytes = line.toByteArray().size
            // One log entry holds about 4,000 bytes. A larger one is split, which breaks a line in two.
            if (batchBytes + lineBytes > 3500) {
                Log.i("TattleSmoke", batch.toString()) // read back by scripts/emulator-matrix.sh
                batch.setLength(0)
                batchBytes = 0
                // Android 10 drops lines from an app that logs this much at full speed.
                Thread.sleep(15)
            }
            batch.append(line)
            batchBytes += lineBytes
            if (text.isBlank()) problems += "blank value: ${field.id}"
            // A provider that fails outside a read leaves this one row in place of its whole section.
            if (field.id == "${section.id}.provider") problems += "section failed: ${field.id}: $text"
            if (field.label.isBlank()) problems += "blank label: ${field.id}"
            if (!ids.add(field.id)) problems += "duplicate id: ${field.id}"
        }
        Log.i("TattleSmoke", batch.toString())
        Log.i("TattleSmoke", "smoke.total=$count") // lets the script prove no line was lost
        // The fingerprint lab: its hashes, and the inputs of the reinstall level, for comparing runs.
        for (level in LabLevel.entries) {
            val inputs = labInputs(sections, level)
            Log.i("TattleLab", "hash.${level.name}=${labHash(inputs)} from ${inputs.size}")
        }
        val lab = StringBuilder()
        for (input in labInputs(sections, LabLevel.WITH_SETTINGS)) {
            lab.append("in.").append(input.stability).append('.').append(input.id).append('=')
                .append(input.value.text(context.resources).take(200).replace('\n', ' ')).append('\n')
            if (lab.length > 3000) {
                Log.i("TattleLab", lab.toString())
                lab.setLength(0)
                Thread.sleep(15)
            }
        }
        Log.i("TattleLab", lab.toString())
        for (chunk in problems.chunked(20)) Log.e("TattleSmokeProblem", chunk.joinToString("\n"))
        assertTrue("${problems.size} problems, first: ${problems.take(15)}", problems.isEmpty())
    }
}
