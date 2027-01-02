// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.elevated.elevatedFields
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import java.util.concurrent.Executors
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit

/** Every tab, in display order. Each provider is one file that returns List<Field>. */
private val providers: List<Triple<String, Int, (Context) -> List<Field>>> = listOf(
    Triple("device", R.string.section_device, ::deviceFields),
    Triple("system", R.string.section_system, ::systemFields),
    Triple("cpu", R.string.section_cpu, ::cpuFields),
    Triple("gpu", R.string.section_gpu, ::gpuFields),
    Triple("memory", R.string.section_memory, ::memoryFields),
    Triple("battery", R.string.section_battery, ::batteryFields),
    Triple("display", R.string.section_display, ::displayFields),
    Triple("camera", R.string.section_camera, ::cameraFields),
    Triple("audio", R.string.section_audio, ::audioFields),
    Triple("codec", R.string.section_codec, ::codecFields),
    Triple("sensor", R.string.section_sensor, ::sensorFields),
    Triple("network", R.string.section_network, ::networkFields),
    Triple("cellular", R.string.section_cellular, ::cellularFields),
    Triple("radio", R.string.section_radio, ::radioFields),
    Triple("input", R.string.section_input, ::inputTabFields),
    Triple("settings", R.string.section_settings, ::settingsTabFields),
    Triple("security", R.string.section_security, ::userSecurityFields),
    Triple("apps", R.string.section_apps, ::appsTabFields),
    Triple("identifiers", R.string.section_identifiers, ::identifierFields),
    Triple("fingerprint", R.string.section_fingerprint, ::fingerprintFields),
    Triple("web", R.string.section_web, ::webFingerprintFields),
    Triple("elevated", R.string.section_elevated, ::elevatedFields),
)

/**
 * Runs the providers four at a time, since they are independent and some wait on the system.
 * onSection is still called in display order, as soon as a section and all those before it are ready.
 */
fun loadSections(context: Context, first: Set<String> = emptySet(), onSection: (Section) -> Unit = {}): List<Section> {
    val pool = Executors.newFixedThreadPool(4)
    // After a grant, the sections waiting on it are read first, so the revealed value shows without waiting for all.
    val order = providers.sortedBy { if (it.first in first) 0 else 1 }
    try {
        // The long sections start first, so they do not begin last and leave three threads idle. Delivery stays in order.
        // Sections waiting on a grant still start before the long ones.
        val started = order.sortedBy { if (it.first in first) 0 else if (it.first in SLOW_FIRST) 1 else 2 }
            .associate { (id, title, provider) -> id to pool.submit<Section> { section(context, id, title, provider) } }
        val pending = order.map { started.getValue(it.first) }
        val delivered = pending.mapIndexed { i, future ->
            // A provider stuck in a system call would otherwise hold back every section after it, and loading,
            // and with it Export, would never finish. The stuck thread is left; the other three carry on.
            val (id, title, _) = order[i]
            try {
                future.get(SECTION_LIMIT_SECONDS, TimeUnit.SECONDS)
            } catch (e: TimeoutException) {
                future.cancel(true)
                stuck(context, id, title, "no answer within $SECTION_LIMIT_SECONDS s; a system call may be stuck")
            } catch (e: ExecutionException) {
                stuck(context, id, title, (e.cause ?: e).toString())
            }.also(onSection)
        }
        // Sections waiting on a grant were delivered first; the list that is returned keeps the display order.
        return inDisplayOrder(providers.map { it.first }, delivered)
    } finally {
        // Not shutdown(): when the caller is interrupted or onSection throws, the sections still queued must not start.
        pool.shutdownNow()
    }
}

/** Pure, for tests: [done] put back in the order of [displayIds], whatever order they were delivered in. */
internal fun inDisplayOrder(displayIds: List<String>, done: List<Section>): List<Section> {
    val byId = done.associateBy { it.id }
    return displayIds.mapNotNull { byId[it] }
}

/** Pure, for tests: [list] with the section of the same id swapped for [s], or [s] added at the end. */
fun replaceSection(list: List<Section>, s: Section): List<Section> =
    if (list.any { it.id == s.id }) list.map { if (it.id == s.id) s else it } else list + s

private val SLOW_FIRST = setOf("apps", "settings", "system")

// The slowest section seen, Apps, takes about nine seconds on an emulator.
private const val SECTION_LIMIT_SECONDS = 60L

private fun stuck(context: Context, id: String, title: Int, reason: String) = Section(
    id, context.getString(title),
    listOf(Field("$id.provider", context.getString(R.string.provider_failed), FieldValue.Blocked(reason), id)),
)

// Each read already catches its own failure. This catches a provider that fails outside a read.
private fun section(context: Context, id: String, title: Int, provider: (Context) -> List<Field>): Section {
    val started = SystemClock.elapsedRealtime()
    val fields = try {
        provider(context)
    } catch (t: Throwable) {
        listOf(Field("$id.provider", context.getString(R.string.provider_failed), FieldValue.Blocked(t.toString()), id))
    }
    // How long each section takes, for finding slow ones. No field values are logged.
    Log.d("TattleTiming", "$id ${SystemClock.elapsedRealtime() - started} ms, ${fields.size} fields")
    return Section(id, context.getString(title), uniqueFieldIds(fields))
}

/**
 * The list uses field ids as keys, and a repeated key crashes it, so a repeated id is renamed rather than
 * trusted to never happen on a phone nobody tested. Each rename is logged under the smoke test's tag (the
 * id only, never a value), so the emulator matrix still reports it.
 */
internal fun uniqueFieldIds(fields: List<Field>): List<Field> {
    val seen = HashMap<String, Int>()
    // A renamed id must not collide with an id the provider wrote itself, so those are taken first.
    val taken = fields.mapTo(HashSet()) { it.id }
    return fields.map { f ->
        val n = seen.merge(f.id, 1, Int::plus)!!
        if (n == 1) return@map f
        var k = n
        while ("${f.id}.dup$k" in taken) k++
        val id = "${f.id}.dup$k".also { taken += it }
        f.copy(id = id).also {
            runCatching { Log.e("TattleSmokeProblem", "duplicate id renamed: ${f.id}") }
        }
    }
}
