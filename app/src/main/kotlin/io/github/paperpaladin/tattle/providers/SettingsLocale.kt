// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.GrammaticalInflectionManager
import android.app.LocaleManager
import android.content.Context
import android.icu.text.DateTimePatternGenerator
import android.icu.text.DecimalFormatSymbols
import android.icu.text.NumberFormat
import android.icu.util.Calendar
import android.icu.util.Currency
import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.text.TextUtils
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.util.Locale

// Locale and regional preferences beyond fp.locale.*. Already covered there and not repeated:
// the default locale and the language list (fp.locale.default, fp.locale.list), the currency code
// (fp.locale.currency, so only the symbol and fraction digits are added here), the 12/24-hour choice
// (fp.time.hour_format reads DateFormat.is24HourFormat and fp.settings.system.time_12_24 the setting).
//
// Differences from the inventory: the spec names androidx LocalePreferences for the regional
// preferences; no new dependency is allowed, so the -u- extension of the default locale's tag is parsed
// instead (that is what LocalePreferences reads). LocaleData.getMeasurementSystem is API 28 as stated.
// android.icu.util.Calendar and DateTimePatternGenerator are API 24. Everything here is local and needs no
// permission, except the system-wide grammatical gender, which is a signature-or-privileged permission.
// Nothing here depends on targetSdk.

private val PATTERN_SKELETONS = listOf(
    "short_date" to "yMd", "medium_date" to "yMMMd", "long_date_with_weekday" to "yMMMMEEEEd",
    "hour_and_minute" to "jm", "hour_only" to "j", "date_and_time" to "yMMMdjm",
)

fun settingsLocaleFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val locale = Locale.getDefault()
    val tag = locale.toLanguageTag()
    val ext = settingsUnicodeExtensions(tag)
    val calendar = { Calendar.getInstance() }
    val rows = mutableListOf<Field>()

    rows += field(
        "locale.app.application_locales", s(R.string.settings_locale_app), "LocaleManager.getApplicationLocales()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33,
    ) {
        val list = context.getSystemService(LocaleManager::class.java).applicationLocales
        if (list.isEmpty) FieldValue.Unavailable(s(R.string.settings_locale_app_none)) else list.toLanguageTags()
    }
    rows += field(
        "locale.app.system_locales", s(R.string.settings_locale_system), "LocaleManager.getSystemLocales()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33,
    ) { context.getSystemService(LocaleManager::class.java).systemLocales.toLanguageTags() }
    rows += field(
        "locale.app.override_config", s(R.string.settings_locale_override), "LocaleManager.getOverrideLocaleConfig()",
        stability = Stability.USER_CHANGEABLE, minSdk = 34,
    ) {
        val config = context.getSystemService(LocaleManager::class.java).overrideLocaleConfig
            ?: return@field FieldValue.Unavailable(s(R.string.settings_locale_override_none))
        "status ${config.status}, supported ${config.supportedLocales?.toLanguageTags() ?: "none listed"}"
    }

    // Android 14 regional preferences are stored as unicode extension keys on the default locale's tag.
    // When the user has not set one the key is absent and the locale's own default applies.
    for ((key, label) in listOf(
        "mu" to R.string.settings_regional_mu, "fw" to R.string.settings_regional_fw, "ca" to R.string.settings_regional_ca,
        "nu" to R.string.settings_regional_nu, "hc" to R.string.settings_regional_hc,
    )) {
        rows += field(
            "locale.regional.$key", s(label), "Locale.getDefault().toLanguageTag(), -u-$key extension",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { ext[key] ?: FieldValue.Unavailable(s(R.string.settings_regional_not_set)) }
    }

    rows += field(
        "locale.measurement_system", s(R.string.settings_measurement), "LocaleData.getMeasurementSystem(ULocale.forLocale(Locale.getDefault()))",
        stability = Stability.USER_CHANGEABLE, minSdk = 28,
    ) {
        when (LocaleData.getMeasurementSystem(ULocale.forLocale(locale))) {
            LocaleData.MeasurementSystem.SI -> "metric (SI)"
            LocaleData.MeasurementSystem.US -> "US customary"
            LocaleData.MeasurementSystem.UK -> "UK (metric with imperial road units)"
            else -> "unrecognised"
        }
    }
    rows += field(
        "locale.calendar.first_day", s(R.string.settings_first_day), "android.icu.util.Calendar.getInstance().getFirstDayOfWeek()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { dayName(calendar().firstDayOfWeek) }
    // The platform exposes no weekend-type getter, only isWeekend() for the calendar's current moment, so
    // each day is tested at noon. A weekend that starts or ends part-way through a day shows as a weekday.
    rows += field(
        "locale.calendar.weekend", s(R.string.settings_weekend), "android.icu.util.Calendar.isWeekend() for each day of the week",
        stability = Stability.USER_CHANGEABLE,
    ) {
        val c = calendar()
        val days = (Calendar.SUNDAY..Calendar.SATURDAY).filter { d ->
            c.set(Calendar.DAY_OF_WEEK, d)
            c.set(Calendar.HOUR_OF_DAY, 12)
            c.isWeekend
        }
        days.joinToString(", ") { dayName(it) }.ifEmpty { "none" }
    }
    rows += field(
        "locale.calendar.type", s(R.string.settings_calendar_type), "android.icu.util.Calendar.getInstance().getType()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { calendar().type }
    rows += field(
        "locale.currency.details", s(R.string.settings_currency_details), "android.icu.util.Currency.getInstance(ULocale), getSymbol(), getName(), getDefaultFractionDigits()",
        stability = Stability.USER_CHANGEABLE,
    ) {
        // Null for a region with no currency of its own, such as 419 (Latin America).
        val currency = Currency.getInstance(ULocale.forLocale(locale)) ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_currency_for_this_region))
        "${currency.currencyCode}, symbol ${currency.getSymbol(locale)}, ${currency.getName(locale, Currency.LONG_NAME, null)}, ${currency.defaultFractionDigits} fraction digits"
    }

    // Best patterns from the locale data, as an app would use to format a date or time for this user.
    val generator = lazy { DateTimePatternGenerator.getInstance(locale) }
    for ((name, skeleton) in PATTERN_SKELETONS) {
        rows += field(
            "locale.pattern.$name", context.getString(R.string.settings_pattern, skeleton),
            "android.icu.text.DateTimePatternGenerator.getBestPattern(\"$skeleton\")", stability = Stability.USER_CHANGEABLE,
        ) { generator.value.getBestPattern(skeleton) }
    }

    // The same numbers formatted by the locale: the separators and digits it uses are a regional signal.
    rows += field(
        "locale.number.decimal", s(R.string.settings_number_decimal), "android.icu.text.NumberFormat.getInstance().format(1234567.891)",
        stability = Stability.USER_CHANGEABLE,
    ) { NumberFormat.getInstance(locale).format(1234567.891) }
    rows += field(
        "locale.number.percent", s(R.string.settings_number_percent), "android.icu.text.NumberFormat.getPercentInstance().format(0.256)",
        stability = Stability.USER_CHANGEABLE,
    ) { NumberFormat.getPercentInstance(locale).format(0.256) }
    rows += field(
        "locale.number.currency", s(R.string.settings_number_currency), "android.icu.text.NumberFormat.getCurrencyInstance().format(1234.5)",
        stability = Stability.USER_CHANGEABLE,
    ) { NumberFormat.getCurrencyInstance(locale).format(1234.5) }
    rows += field(
        "locale.number.symbols", s(R.string.settings_number_symbols), "android.icu.text.DecimalFormatSymbols: getDecimalSeparator, getGroupingSeparator, getMinusSign, getZeroDigit",
        stability = Stability.USER_CHANGEABLE,
    ) {
        val sym = DecimalFormatSymbols.getInstance(locale)
        "decimal '${sym.decimalSeparator}', grouping '${sym.groupingSeparator}', minus '${sym.minusSign}', zero digit '${sym.zeroDigit}'"
    }

    // Grammatical gender (the user's stated gender, used to inflect UI text in some languages).
    rows += field(
        "locale.grammatical.application", s(R.string.settings_grammatical_app), "GrammaticalInflectionManager.getApplicationGrammaticalGender()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 34,
    ) { settingsGrammaticalGender(context.getSystemService(GrammaticalInflectionManager::class.java).applicationGrammaticalGender) }
    rows += field(
        "locale.grammatical.configuration", s(R.string.settings_grammatical_config), "Configuration.getGrammaticalGender()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 34,
    ) { settingsGrammaticalGender(context.resources.configuration.grammaticalGender) }
    // The docs audit (row 33): the system-wide value needs READ_SYSTEM_GRAMMATICAL_GENDER, signature or
    // privileged, so an ordinary app is refused. Shown as an attempt.
    rows += field(
        "locale.grammatical.system", s(R.string.settings_grammatical_system), "GrammaticalInflectionManager.getSystemGrammaticalGender()",
        access = Access.SpecialAccess("android.permission.READ_SYSTEM_GRAMMATICAL_GENDER"),
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 35,
    ) { settingsGrammaticalGender(context.getSystemService(GrammaticalInflectionManager::class.java).systemGrammaticalGender) }

    rows += field(
        "locale.text_direction", s(R.string.settings_text_direction), "TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()), Configuration.getLayoutDirection()",
        stability = Stability.USER_CHANGEABLE,
    ) {
        fun dir(d: Int) = if (d == android.view.View.LAYOUT_DIRECTION_RTL) "right to left" else "left to right"
        "default locale ${dir(TextUtils.getLayoutDirectionFromLocale(locale))}, this app's configuration ${dir(context.resources.configuration.layoutDirection)}"
    }
    return rows
}

// Calendar.SUNDAY is 1 and SATURDAY 7.
private fun dayName(day: Int): String =
    listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday").getOrNull(day - 1) ?: "day $day"
