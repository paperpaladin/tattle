// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

private val settingsLine = Regex("^([A-Za-z0-9_.:@-]+)=(.*)$")

/**
 * Parses `settings list <table>`: one "key=value" per line. A line that does not start a new "key=" belongs to
 * the value before it, since a value can hold newlines. Keys are returned in the order printed.
 */
fun parseSettingsList(text: String): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    for (line in text.lineSequence()) {
        val m = settingsLine.matchEntire(line)
        if (m != null) out.add(m.groupValues[1] to m.groupValues[2])
        else if (out.isNotEmpty() && line.isNotEmpty()) out[out.lastIndex] = out.last().let { it.first to it.second + "\n" + line }
    }
    return out
}

/** The feature names in `pm list features` output, which prints "feature:name" or "feature:name=version". */
fun parseFeatureNames(text: String): List<String> = text.lineSequence()
    .map { it.trim() }.filter { it.startsWith("feature:") }
    .map { it.removePrefix("feature:").substringBefore('=') }
    .filter { it.isNotEmpty() }.distinct().sorted().toList()

/** "key: value" pairs of a dumpsys section, first occurrence of each key, keys lower-cased and trimmed. */
fun parseColonPairs(text: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in text.lineSequence()) {
        val i = line.indexOf(':')
        if (i <= 0) continue
        out.getOrPut(line.substring(0, i).trim().lowercase()) { line.substring(i + 1).trim() }
    }
    return out
}

/** The rows of `dumpsys battery` worth showing: level, health, charge counter and cycle count when present. */
fun parseDumpsysBattery(text: String): List<Pair<String, String>> {
    val pairs = parseColonPairs(text)
    val health = mapOf(
        1 to "unknown", 2 to "good", 3 to "overheat", 4 to "dead", 5 to "over voltage", 6 to "unspecified failure", 7 to "cold",
    )
    val out = ArrayList<Pair<String, String>>()
    pairs["level"]?.let { out.add("level" to "$it %") }
    pairs["health"]?.let { h -> out.add("health" to (h.toIntOrNull()?.let { code -> health[code]?.let { "$h ($it)" } } ?: h)) }
    pairs["charge counter"]?.let { out.add("charge counter" to "$it µAh") }
    pairs.entries.firstOrNull { it.key.replace(" ", "").replace("_", "") == "cyclecount" }?.let { out.add("cycle count" to it.value) }
    return out
}

/** The thermal status and each temperature from `dumpsys thermalservice`. */
data class ThermalDump(val status: String?, val temperatures: List<Triple<String, Double, Int>>)

// The value is a Java float as text: "36.5", "1.0E-5", or "NaN" for a sensor with no reading.
private val temperatureEntry = Regex("""Temperature\{mValue=(-?[\d.]+(?:E-?\d+)?|NaN), mType=(\d+), mName=([^,}]+), mStatus=(\d+)\}""")

/**
 * "Thermal Status: 0" and, under "Current temperatures from HAL:", one line per sensor. Sensors are returned as
 * (name, degrees Celsius, throttling status). Only the HAL section is read, so the cached copy is not counted twice.
 */
fun parseDumpsysThermal(text: String): ThermalDump {
    val status = Regex("""Thermal Status:\s*(\S+)""").find(text)?.groupValues?.get(1)
    val temps = ArrayList<Triple<String, Double, Int>>()
    var inHal = false
    for (line in text.lineSequence()) {
        if (line.contains("Current temperatures from HAL")) { inHal = true; continue }
        if (!inHal) continue
        val m = temperatureEntry.find(line)
        // A sensor with no reading is left out. Android indents the entries with a tab, so any indented line
        // belongs to the list; before, an unmatched one ended it and every sensor after it was lost.
        if (m != null) m.groupValues[1].toDoubleOrNull()?.takeUnless { it.isNaN() }?.let { temps.add(Triple(m.groupValues[3], it, m.groupValues[4].toInt())) }
        else if (line.isNotBlank() && !line[0].isWhitespace()) break
        else if (line.trim().endsWith(":") && temps.isNotEmpty()) break
    }
    return ThermalDump(status, temps)
}

/** The "Load: a / b / c" line and the first [count] process lines of `dumpsys cpuinfo`. */
data class CpuInfoDump(val load: String?, val top: List<String>)

// A process started since the last sample is marked "+"; one that has ended, "-", is left out.
private val cpuProcessLine = Regex("""^\s*\+?(\d+(?:\.\d+)?)%\s+(\d+)/(\S+?):\s+(.*)$""")

fun parseDumpsysCpuInfo(text: String, count: Int = 5): CpuInfoDump {
    val load = text.lineSequence().firstOrNull { it.startsWith("Load:") }?.removePrefix("Load:")?.trim()
    val top = text.lineSequence().mapNotNull { cpuProcessLine.matchEntire(it)?.let { m -> "${m.groupValues[3]} (pid ${m.groupValues[2]}): ${m.groupValues[1]} %, ${m.groupValues[4]}" } }
        .take(count).toList()
    return CpuInfoDump(load, top)
}

private val displayMode = Regex("""Mode\{(?:id|modeId)=(\d+), (?:width=(\d+), height=(\d+), )?(?:fps|refreshRate)=([\d.]+)""")

/**
 * The active display mode from `dumpsys display`: the "mActiveModeId=N" value, resolved to size and refresh rate
 * when a "Mode{id=N, width=..., fps=...}" entry for it is in the text. Otherwise the raw line is returned.
 */
fun parseDumpsysDisplayMode(text: String): String? {
    val line = text.lineSequence().firstOrNull { it.contains("mActiveModeId=") } ?: return null
    val id = Regex("""mActiveModeId=(\d+)""").find(line)?.groupValues?.get(1) ?: return line.trim()
    val mode = displayMode.findAll(text).firstOrNull { it.groupValues[1] == id }
        ?: return line.trim()
    val (_, w, h, fps) = mode.destructured
    return "mode $id" + (if (w.isNotEmpty()) ", ${w}x$h" else "") + ", $fps Hz"
}

/**
 * The first line of `dumpsys bluetooth_manager` that names an active or current codec. Where each Android
 * release prints the A2DP codec is not documented, so this looks for the word "codec" beside "active",
 * "current" or "selected" and returns null when nothing matches.
 */
fun parseBluetoothCodec(text: String): String? = text.lineSequence().firstOrNull {
    val l = it.lowercase()
    "codec" in l && (("active" in l) || ("current" in l) || ("selected" in l))
}?.trim()

/** The RAM total lines of `dumpsys meminfo -s`: "Total RAM", "Free RAM", "Used RAM" and "Lost RAM". */
fun parseMeminfoTotals(text: String): List<String> = text.lineSequence().map { it.trim() }
    .filter { l -> listOf("Total RAM:", "Free RAM:", "Used RAM:", "Lost RAM:").any { l.startsWith(it) } }.toList()
