// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import io.github.paperpaladin.tattle.model.Absent
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue

/**
 * One dumpsys service: its command arguments, how many lines to read at most (null for all, within the size cap),
 * whether the output can hold personal data, and a parser for the few rows worth showing. The raw text is never
 * put in a row.
 */
private class Dump(
    val service: String,
    val lines: Int? = null,
    val sensitive: Boolean = false,
    val args: String = "",
    val parse: ((String) -> List<Pair<String, String>>)? = null,
)

private val dumps = listOf(
    Dump("battery", parse = { parseDumpsysBattery(it) }),
    Dump("batterystats", lines = 200, sensitive = true),
    Dump("cpuinfo", parse = { text ->
        val d = parseDumpsysCpuInfo(text, 5)
        listOfNotNull(d.load?.let { "load average" to it }) + d.top.mapIndexed { i, line -> "top ${i + 1}" to line }
    }),
    // Summary section only: `dumpsys meminfo -s`.
    Dump("meminfo", args = "-s", parse = { text -> parseMeminfoTotals(text).map { it.substringBefore(':') to it.substringAfter(':').trim() } }),
    Dump("thermalservice", parse = { text ->
        val d = parseDumpsysThermal(text)
        listOfNotNull(d.status?.let { "status" to it }) + d.temperatures.map { (name, c, status) -> name to "$c °C (status $status)" }
    }),
    Dump("wifi", lines = 200, sensitive = true),
    Dump("telephony.registry", sensitive = true),
    Dump("sensorservice", lines = 200),
    Dump("SurfaceFlinger", lines = 100),
    Dump("media.camera", lines = 200),
    Dump("audio", lines = 200),
    Dump("display", parse = { text -> listOfNotNull(parseDumpsysDisplayMode(text)?.let { "active mode" to it }) }),
    Dump("input", lines = 200),
    Dump("bluetooth_manager", lines = 200, sensitive = true, parse = { text -> listOfNotNull(parseBluetoothCodec(text)?.let { "active codec" to it }) }),
)

private fun idPart(text: String) = text.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').lowercase()

/**
 * For each service, a row with the size of what was read and whether it was cut, then the parsed rows. A limit of
 * N lines is applied by the shell (`| head -n N`), so the size is the size of those lines, and the row says so.
 */
private const val NO_SERVICE = "Can't find service"

internal fun dumpsysRows(run: ElevatedRun): List<Field> = dumps.flatMap { dumpRows(run, it) }

private fun dumpRows(run: ElevatedRun, dump: Dump): List<Field> {
    val context = run.context
    val key = idPart(dump.service)
    val command = "dumpsys ${dump.service}${if (dump.args.isEmpty()) "" else " ${dump.args}"}" + (dump.lines?.let { " | head -n $it" } ?: "")
    var result: ElevatedResult? = null
    val size = run.row(
        "elevated.dumpsys.$key.size", context.getString(R.string.elevated_dumpsys_size, dump.service), command,
        null, dump.sensitive,
    ) {
        val r = run.run(command, 6000).also { result = it }
        val text = r.stdoutOrThrow()
        // dumpsys exits 0 for a service this phone does not have, and says so on stdout.
        if (text.startsWith(NO_SERVICE)) throw Absent(context.getString(R.string.elevated_dumpsys_no_service))
        val lineCount = firstLines(text, Int.MAX_VALUE).second
        val note = buildString {
            if (dump.lines != null && lineCount >= dump.lines) append(' ').append(context.resources.getQuantityString(R.plurals.elevated_dumpsys_limited, dump.lines, dump.lines))
            if (r.truncated) append(' ').append(context.getString(R.string.elevated_dumpsys_cut))
        }
        context.getString(R.string.elevated_dumpsys_size_value, text.toByteArray().size, lineCount, note)
    }
    val parser = dump.parse ?: return listOf(size)
    val text = result?.takeIf { it.failure == null && it.exitCode == 0 }?.stdout?.takeUnless { it.startsWith(NO_SERVICE) } ?: return listOf(size)
    val parsed = try { parser(text) } catch (t: Throwable) { return listOf(size) + run.row("elevated.dumpsys.$key.parsed", dump.service, command, sensitive = dump.sensitive) { throw t } }
    if (parsed.isEmpty()) {
        return listOf(size, run.row("elevated.dumpsys.$key.parsed", context.getString(R.string.elevated_dumpsys_size, dump.service), command, sensitive = dump.sensitive) {
            FieldValue.Unavailable(context.getString(R.string.elevated_dumpsys_none))
        })
    }
    val seen = HashMap<String, Int>()
    return listOf(size) + parsed.map { (label, value) ->
        val id = "elevated.dumpsys.$key.${idPart(label).ifEmpty { "value" }}".let { base -> seen.merge(base, 1, Int::plus)!!.let { n -> if (n == 1) base else "$base.$n" } }
        run.row(id, context.getString(R.string.elevated_dumpsys_value, dump.service, label), command, sensitive = dump.sensitive) { value }
    }
}
