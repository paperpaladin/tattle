// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleInvarianceTest {
    private fun <T> under(locale: Locale, block: () -> T): T {
        val saved = Locale.getDefault()
        Locale.setDefault(locale)
        try { return block() } finally { Locale.setDefault(saved) }
    }

    private val locales = listOf(Locale("tr"), Locale("ar"), Locale("fa"), Locale("de"), Locale("hi"))

    private fun same(expected: String, block: () -> String) = locales.forEach { assertEquals(it.toString(), expected, under(it, block)) }

    @Test fun trimNumberKeepsAsciiDigitsAndPoint() = same("1234.57") { trimNumber(1234.5678) }
    @Test fun trimNumberTrimsZeros() = same("60") { trimNumber(60.0) }
    @Test fun audioNumIsAscii() = same("1.5") { audioNum(1.5f) }
    @Test fun appsSizeIsAscii() = same("1.5 MB") { appsSize(1_500_000) }
    @Test fun gpuBytesTextIsAscii() = same("2.00 GiB") { GpuLogic.bytesText(2L shl 30) }
    @Test fun cellKhzToMhzIsAscii() = same("1800.0") { cellKhzToMhz(1_800_000)!! }
}
