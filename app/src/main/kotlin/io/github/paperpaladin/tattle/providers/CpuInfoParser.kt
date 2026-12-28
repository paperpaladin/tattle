// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

/** One "processor" block of /proc/cpuinfo. Keys are kept as the kernel prints them. */
internal data class CpuInfoProcessor(val index: Int, val fields: Map<String, String>) {
    /** Case-insensitive lookup; the first key that exists wins. */
    fun get(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { k -> fields.entries.firstOrNull { it.key.equals(k, true) }?.value }

    /** The feature flags: "Features" on ARM, "flags" on x86. */
    val features: Set<String>
        get() = get("Features", "flags")?.split(' ', '\t')?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    /** "CPU implementer" and "CPU part" are printed as hex such as 0x41. */
    val implementer: Int? get() = CpuInfoParser.hex(get("CPU implementer"))
    val part: Int? get() = CpuInfoParser.hex(get("CPU part"))
}

/** The parsed file: the processor blocks, and the lines that sit outside them ("Hardware", "Revision", "Serial"). */
internal data class CpuInfo(val processors: List<CpuInfoProcessor>, val global: Map<String, String>) {
    /** The "Hardware" line: the SoC name an ARM kernel prints, when it prints one. */
    val hardware: String? get() = global.entries.firstOrNull { it.key.equals("Hardware", true) }?.value

    /** Every flag any processor lists. Flags rarely differ between cores. */
    val allFeatures: Set<String> get() = processors.flatMapTo(sortedSetOf()) { it.features }
}

/** Pure parser for /proc/cpuinfo, for plain JUnit. */
internal object CpuInfoParser {
    private val GLOBAL_KEYS = setOf("hardware", "revision", "serial")

    fun parse(text: String): CpuInfo {
        val processors = mutableListOf<CpuInfoProcessor>()
        val global = linkedMapOf<String, String>()
        // Blocks are separated by blank lines. The ARM "Hardware" line comes after the last one.
        for (block in text.replace("\r", "").split(Regex("\n\\s*\n"))) {
            val fields = linkedMapOf<String, String>()
            for (line in block.lines()) {
                val colon = line.indexOf(':')
                if (colon < 0) continue
                fields[line.substring(0, colon).trim()] = line.substring(colon + 1).trim()
            }
            if (fields.isEmpty()) continue
            // Kernels 3.x put "Processor : AArch64 Processor rev 4" (the model) above "processor : 0" in the first
            // block, so the number is the processor line whose value is a number, and the model line is global.
            val number = fields.entries.firstOrNull { it.key.equals("processor", true) && it.value.toIntOrNull() != null }?.value?.toInt()
            if (number == null) {
                global.putAll(fields)
                continue
            }
            // Some kernels print "Hardware" inside the last block. Move it out, with the model line.
            val own = LinkedHashMap(fields)
            for (k in fields.keys.filter { it.lowercase() in GLOBAL_KEYS || (it.equals("processor", true) && fields[it]?.toIntOrNull() == null) }) {
                global[k] = own.remove(k)!!
            }
            processors += CpuInfoProcessor(number, own)
        }
        return CpuInfo(processors, global)
    }

    /** "0x41" or "41" read as hex. Null when it is not a number. */
    fun hex(text: String?): Int? =
        text?.trim()?.removePrefix("0x")?.removePrefix("0X")?.toIntOrNull(16)
}
