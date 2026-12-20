// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

/**
 * Decodes the "CPU implementer" and "CPU part" values of /proc/cpuinfo (the MIDR_EL1 fields)
 * to a vendor and a core name.
 *
 * Source and licence. The implementer and part numbers are facts about hardware, assigned by
 * Arm and by the licensees. This table was written by hand and checked entry by entry against
 * two public listings, in December 2026:
 *  - the Linux kernel, arch/arm64/include/asm/cputype.h (GPL-2.0-only), and
 *  - util-linux, sys-utils/lscpu-arm.c (GPL-2.0-or-later).
 * GPL-2.0-only code cannot be copied into a GPL-3.0-or-later work, so no text or layout from
 * either file was copied: only the numbers and the public product names, which are facts.
 * Where the two listings disagree this table follows the kernel's wording and says so below.
 * The table is a snapshot. A part number it does not know shows as the raw hex.
 *
 * Only cores that ship in phones, tablets, TV boxes and similar Android hardware are listed,
 * plus the server and laptop Arm cores a few Android-capable boards use. Apple, Cavium,
 * Fujitsu, Ampere, Microsoft and the pre-Armv8 Intel and Marvell parts are left out on purpose.
 */
internal object CpuCoreNames {
    private val VENDORS = mapOf(
        0x41 to "Arm",
        0x42 to "Broadcom",
        0x48 to "HiSilicon",
        0x4e to "NVIDIA",
        0x51 to "Qualcomm",
        0x53 to "Samsung",
    )

    private val ARM = mapOf(
        0xc05 to "Cortex-A5", 0xc07 to "Cortex-A7", 0xc08 to "Cortex-A8", 0xc09 to "Cortex-A9",
        0xc0d to "Cortex-A12 or A17", 0xc0e to "Cortex-A17", 0xc0f to "Cortex-A15",
        0xd01 to "Cortex-A32", 0xd02 to "Cortex-A34", 0xd03 to "Cortex-A53", 0xd04 to "Cortex-A35",
        0xd05 to "Cortex-A55", 0xd06 to "Cortex-A65", 0xd07 to "Cortex-A57", 0xd08 to "Cortex-A72",
        0xd09 to "Cortex-A73", 0xd0a to "Cortex-A75", 0xd0b to "Cortex-A76", 0xd0c to "Neoverse N1",
        0xd0d to "Cortex-A77", 0xd0e to "Cortex-A76AE", 0xd40 to "Neoverse V1", 0xd41 to "Cortex-A78",
        0xd42 to "Cortex-A78AE", 0xd43 to "Cortex-A65AE", 0xd44 to "Cortex-X1", 0xd46 to "Cortex-A510",
        0xd47 to "Cortex-A710", 0xd48 to "Cortex-X2", 0xd49 to "Neoverse N2", 0xd4a to "Neoverse E1",
        0xd4b to "Cortex-A78C", 0xd4c to "Cortex-X1C", 0xd4d to "Cortex-A715", 0xd4e to "Cortex-X3",
        0xd4f to "Neoverse V2", 0xd80 to "Cortex-A520", 0xd81 to "Cortex-A720", 0xd82 to "Cortex-X4",
        0xd83 to "Neoverse V3AE", 0xd84 to "Neoverse V3", 0xd85 to "Cortex-X925", 0xd87 to "Cortex-A725",
        0xd88 to "Cortex-A520AE", 0xd89 to "Cortex-A720AE", 0xd8a to "C1-Nano", 0xd8b to "C1-Pro",
        0xd8c to "C1-Ultra", 0xd8e to "Neoverse N3", 0xd8f to "Cortex-A320", 0xd90 to "C1-Premium",
    )

    // 0x800 to 0x805 are Kryo cores that Qualcomm built from Arm designs and relabelled.
    // The kernel names them by generation and role; the Arm core they are based on is added
    // here from Qualcomm's public descriptions (Kryo 2xx Gold is Cortex-A73 based, Silver
    // A53; 3xx Gold A75, Silver A55; 4xx Gold A76, Silver A55). Not verified on hardware.
    // lscpu labels 0x800 "Falkor-V1/Kryo", because Falkor V1 used the same number in servers.
    private val QUALCOMM = mapOf(
        0x001 to "Oryon", 0x00f to "Scorpion", 0x02d to "Scorpion", 0x04d to "Krait", 0x06f to "Krait",
        0x200 to "Kryo", 0x201 to "Kryo", 0x205 to "Kryo", 0x211 to "Kryo",
        0x800 to "Kryo 2xx Gold (Cortex-A73 based)", 0x801 to "Kryo 2xx Silver (Cortex-A53 based)",
        0x802 to "Kryo 3xx Gold (Cortex-A75 based)", 0x803 to "Kryo 3xx Silver (Cortex-A55 based)",
        0x804 to "Kryo 4xx Gold (Cortex-A76 based)", 0x805 to "Kryo 4xx Silver (Cortex-A55 based)",
        0xc00 to "Falkor", 0xc01 to "Saphira",
    )

    // Samsung's own Exynos M cores, implementer 0x53. Listed by lscpu; the kernel has no entry.
    private val SAMSUNG = mapOf(
        0x001 to "Exynos M1", 0x002 to "Exynos M3", 0x003 to "Exynos M4", 0x004 to "Exynos M5",
    )

    // HiSilicon's 0xd40 and 0xd41 are what Kirin chips report for cores sold as Cortex-A76 and
    // A77 (lscpu says so; the kernel uses the same numbers for Neoverse V1 and Cortex-A78 under
    // implementer 0x41, a different implementer, so there is no clash). 0xd01 and later are the
    // Kunpeng server cores, which the kernel names TSV110 and similar.
    private val HISILICON = mapOf(
        0xd01 to "Kunpeng 920 (TSV110)", 0xd02 to "Kunpeng 920", 0xd03 to "Kunpeng 920",
        0xd06 to "Kunpeng 950", 0xd22 to "Kunpeng 920",
        0xd40 to "Cortex-A76", 0xd41 to "Cortex-A77",
    )

    private val NVIDIA = mapOf(
        0x000 to "Denver", 0x003 to "Denver 2", 0x004 to "Carmel", 0x010 to "Olympus", 0x011 to "Rigel",
    )

    private val BROADCOM = mapOf(0x00f to "Brahma-B15", 0x100 to "Brahma-B53", 0x516 to "Vulcan (ThunderX2)")

    private val BY_VENDOR = mapOf(
        0x41 to ARM, 0x42 to BROADCOM, 0x48 to HISILICON, 0x4e to NVIDIA, 0x51 to QUALCOMM, 0x53 to SAMSUNG,
    )

    fun vendor(implementer: Int): String? = VENDORS[implementer]

    /** The core name, or null when this table does not know the pair. */
    fun core(implementer: Int, part: Int): String? = BY_VENDOR[implementer]?.get(part)

    /** For display: "Arm Cortex-X1", or the raw codes when the pair is not in the table. */
    fun describe(implementer: Int, part: Int): String {
        val raw = "implementer 0x%02x, part 0x%03x".format(implementer, part)
        val name = core(implementer, part) ?: return raw
        val vendor = vendor(implementer)
        // Names such as "Cortex-X1" already say who made them; "Kryo" and "Exynos M" do not need it either.
        return if (vendor == "Arm" || vendor == null) name else "$vendor $name"
    }
}
