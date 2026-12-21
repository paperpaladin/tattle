// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

/** The subject areas the sections are filed under in the menus. */
enum class Area { DEVICE, HARDWARE, CONNECTIVITY, PRIVACY, ADVANCED }

/** Where a section is filed. A section this does not know goes under [Area.ADVANCED], so a new one is never lost. */
fun areaOf(sectionId: String): Area = when (sectionId) {
    "device", "system", "settings", "input" -> Area.DEVICE
    "cpu", "gpu", "memory", "battery", "display", "camera", "audio", "codec", "sensor" -> Area.HARDWARE
    "network", "cellular", "radio" -> Area.CONNECTIVITY
    "security", "apps", "identifiers", "fingerprint", "web" -> Area.PRIVACY
    else -> Area.ADVANCED
}

/** The sections of each area, in the order given. An area with no section is absent. */
fun menuGroups(sections: List<Section>): Map<Area, List<Section>> = sections.groupBy { areaOf(it.id) }
