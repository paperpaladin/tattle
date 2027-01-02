// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.TreeMap

// Pure decoding for the settings, locale and time section. Nothing here touches the platform, so
// it is covered by plain JUnit tests. The numbers are the values of the public constants in
// android-37.2 (checked against the SDK jar); plain ints keep this file free of Android classes.

private val THRESHOLD = Regex("lower than or equal to:\\s*(\\d+)")

/**
 * The targetSdk limit named in a hidden-key refusal, such as "Settings key: x is only readable to
 * apps with targetSdkVersion lower than or equal to: 30", or null when the text names none.
 */
fun settingsThreshold(exceptionText: String): Int? = THRESHOLD.find(exceptionText)?.groupValues?.get(1)?.toIntOrNull()

private val KEY_NAME = Regex("[A-Z][A-Z0-9_]*")
private val KEY_VALUE = Regex("[A-Za-z0-9_.]+")
private val NOT_KEY_PREFIXES = listOf("ACTION_", "EXTRA_", "INTENT_", "CATEGORY_", "SYS_PROP_", "METADATA_", "NAMESPACE_")

/**
 * Whether a public String constant of a Settings class holds a setting key. Intent actions
 * ("android.settings.X"), extras, system property names and the provider authority are not keys.
 * A key is a plain identifier: no slash (content URIs) and no "android." prefix (actions).
 */
fun settingsIsKey(constantName: String, value: String?): Boolean {
    if (value == null || !KEY_NAME.matches(constantName) || !KEY_VALUE.matches(value)) return false
    if (NOT_KEY_PREFIXES.any { constantName.startsWith(it) }) return false
    if (constantName == "AUTHORITY" || value.startsWith("android.")) return false
    return true
}

private val SENSITIVE_TOKENS = listOf(
    "name", "address", "android_id", "input_method", "accessibility_service", "ringtone", "notification_sound",
    "alarm_alert", "location", "proxy", "ssid", "account", "number", "assistant", "autofill", "voice_interaction",
    "spell_checker", "tts_default", "wallpaper", "owner", "email", "listener", "policy_access", "default_application",
)

/** Whether a key is likely to hold something personal, by its name. A heuristic, not a list from the platform. */
fun settingsIsSensitive(key: String): Boolean = SENSITIVE_TOKENS.any { key.contains(it) }

enum class SettingsKind { READABLE, NULL, REFUSED, OTHER_ERROR }

/** How many keys of one table came back each way, and for the refused ones which targetSdk limit the text named. */
data class SettingsTally(
    val readable: Int,
    val nulls: Int,
    val refusedByThreshold: Map<Int?, Int>,
    val otherErrors: Int,
) {
    val refused: Int get() = refusedByThreshold.values.sum()
}

/** Classifies one read result from whether it was null and the exception text (null when nothing was thrown). */
fun settingsClassify(isNull: Boolean, exceptionText: String?): SettingsKind = when {
    exceptionText == null -> if (isNull) SettingsKind.NULL else SettingsKind.READABLE
    exceptionText.contains("SecurityException") -> SettingsKind.REFUSED
    else -> SettingsKind.OTHER_ERROR
}

/** Each result is its kind and, for an error, the exception text. */
fun settingsTally(results: List<Pair<SettingsKind, String?>>): SettingsTally {
    val refused = TreeMap<Int?, Int>(compareBy<Int?, Int?>(nullsLast()) { it })
    for ((kind, text) in results) if (kind == SettingsKind.REFUSED) refused.merge(text?.let(::settingsThreshold), 1, Int::plus)
    return SettingsTally(
        readable = results.count { it.first == SettingsKind.READABLE },
        nulls = results.count { it.first == SettingsKind.NULL },
        refusedByThreshold = refused,
        otherErrors = results.count { it.first == SettingsKind.OTHER_ERROR },
    )
}

/** "30: 8, 31: 3", where "none named" stands for a refusal whose text gives no limit. */
fun settingsThresholdList(t: SettingsTally): String =
    t.refusedByThreshold.entries.joinToString(", ") { (limit, n) -> "${limit ?: "none named"}: $n" }

// NotificationManager.INTERRUPTION_FILTER_*
fun settingsInterruptionFilter(filter: Int): String = when (filter) {
    0 -> "unknown"
    1 -> "all notifications allowed (Do Not Disturb off)"
    2 -> "priority only"
    3 -> "total silence"
    4 -> "alarms only"
    else -> "unrecognised ($filter)"
}

// NotificationManager.Policy.PRIORITY_CATEGORY_*, in bit order.
private val POLICY_CATEGORIES = listOf(
    1 to "reminders", 2 to "events", 4 to "messages", 8 to "calls", 16 to "repeat callers",
    32 to "alarms", 64 to "media", 128 to "system sounds", 256 to "conversations",
)

fun settingsPolicyCategories(mask: Int): String =
    POLICY_CATEGORIES.filter { mask and it.first != 0 }.joinToString(", ") { it.second }.ifEmpty { "none" }

// NotificationManager.Policy.SUPPRESSED_EFFECT_*, in bit order.
private val SUPPRESSED_EFFECTS = listOf(
    1 to "screen off", 2 to "screen on", 4 to "full-screen intent", 8 to "lights", 16 to "peek",
    32 to "status bar", 64 to "badge", 128 to "ambient", 256 to "notification list",
)

fun settingsSuppressedEffects(mask: Int): String =
    SUPPRESSED_EFFECTS.filter { mask and it.first != 0 }.joinToString(", ") { it.second }.ifEmpty { "none" }

// Policy.PRIORITY_SENDERS_*
fun settingsPrioritySenders(value: Int): String = when (value) {
    0 -> "anyone"
    1 -> "contacts"
    2 -> "starred contacts"
    else -> "unrecognised ($value)"
}

// Policy.CONVERSATION_SENDERS_*
fun settingsConversationSenders(value: Int): String = when (value) {
    -1, 0 -> "unspecified"
    1 -> "any conversation"
    2 -> "important conversations"
    3 -> "none"
    else -> "unrecognised ($value)"
}

// NotificationManager.IMPORTANCE_*
fun settingsImportance(value: Int): String = when (value) {
    -1000 -> "unspecified"
    0 -> "none (blocked)"
    1 -> "min"
    2 -> "low"
    3 -> "default"
    4 -> "high"
    5 -> "max"
    else -> "unrecognised ($value)"
}

// NotificationManager.BUBBLE_PREFERENCE_*
fun settingsBubblePreference(value: Int): String = when (value) {
    0 -> "none"
    1 -> "all"
    2 -> "selected"
    else -> "unrecognised ($value)"
}

// ClipDescription.CLASSIFICATION_*
fun settingsClassificationStatus(value: Int): String = when (value) {
    1 -> "not complete"
    2 -> "not performed"
    3 -> "complete"
    else -> "unrecognised ($value)"
}

// Configuration.GRAMMATICAL_GENDER_*
fun settingsGrammaticalGender(value: Int): String = when (value) {
    0 -> "not specified"
    1 -> "neuter"
    2 -> "feminine"
    3 -> "masculine"
    else -> "unrecognised ($value)"
}

/** One public RoleManager.ROLE_* constant: its name, its string value and the API level that added it (37 means 37.2). */
data class SettingsRole(val constant: String, val value: String, val since: Int, val sinceText: String)

// android-37.2 api-versions.xml has thirteen roles. Three arrived in the 37.2 minor release, so a 37.0 SDK
// lacks them; RoleManager.isRoleAvailable() simply answers false for a role the device does not know.
val SETTINGS_ROLES: List<SettingsRole> = listOf(
    SettingsRole("ROLE_ASSISTANT", "android.app.role.ASSISTANT", 29, "29"),
    SettingsRole("ROLE_BROWSER", "android.app.role.BROWSER", 29, "29"),
    SettingsRole("ROLE_CALL_REDIRECTION", "android.app.role.CALL_REDIRECTION", 29, "29"),
    SettingsRole("ROLE_CALL_SCREENING", "android.app.role.CALL_SCREENING", 29, "29"),
    SettingsRole("ROLE_CONTENT_SAFETY", "android.app.role.CONTENT_SAFETY", 37, "37.2"),
    SettingsRole("ROLE_DIALER", "android.app.role.DIALER", 29, "29"),
    SettingsRole("ROLE_EMERGENCY", "android.app.role.EMERGENCY", 29, "29"),
    SettingsRole("ROLE_HOME", "android.app.role.HOME", 29, "29"),
    SettingsRole("ROLE_NOTES", "android.app.role.NOTES", 34, "34"),
    SettingsRole("ROLE_REGISTERED_APP_STORE", "android.app.role.REGISTERED_APP_STORE", 37, "37.2"),
    SettingsRole("ROLE_SEARCH_ENGINE", "android.app.role.SEARCH_ENGINE", 37, "37.2"),
    SettingsRole("ROLE_SMS", "android.app.role.SMS", 29, "29"),
    SettingsRole("ROLE_WALLET", "android.app.role.WALLET", 35, "35"),
)

/**
 * The extension keys of the "-u-" section of a BCP 47 tag, such as "en-GB-u-fw-mon-mu-celsius" giving
 * fw=mon and mu=celsius. A key is two characters, its value the subtags after it up to the next key or
 * the next extension. A key with no value gets "true", as the standard says. No -u- section gives an empty map.
 */
fun settingsUnicodeExtensions(tag: String): Map<String, String> {
    val parts = tag.split('-')
    val start = parts.indexOf("u")
    if (start < 0) return emptyMap()
    val result = LinkedHashMap<String, String>()
    var key: String? = null
    val values = ArrayList<String>()
    fun flush() {
        key?.let { result[it] = values.joinToString("-").ifEmpty { "true" } }
        values.clear()
    }
    for (part in parts.drop(start + 1)) {
        when {
            part.length == 1 -> break // the next extension, such as "x" or "t"
            part.length == 2 -> { flush(); key = part }
            key != null -> values += part
        }
    }
    flush()
    return result
}

private fun offsetText(seconds: Int): String {
    val sign = if (seconds < 0) "-" else "+"
    val abs = kotlin.math.abs(seconds)
    return String.format(Locale.ROOT, "UTC%s%02d:%02d", sign, abs / 3600, abs % 3600 / 60)
}

/** The translated templates a zone transition is written with. Hours and minutes take a number, the others a duration. */
class DstWords(
    val forward: String, val back: String, val unchanged: String, val hours: String, val minutes: String,
)

private fun deltaText(seconds: Int, words: DstWords): String =
    if (seconds % 3600 == 0) String.format(Locale.ROOT, words.hours, seconds / 3600) else String.format(Locale.ROOT, words.minutes, seconds / 60)

/**
 * A zone transition as text: the local time on the old clock, the offsets and the direction, as in
 * "2027-03-14 02:00 (UTC-05:00), clocks forward 1 h to UTC-04:00".
 */
fun settingsDstTransition(epochSecond: Long, offsetBeforeSeconds: Int, offsetAfterSeconds: Int, words: DstWords): String {
    val local = LocalDateTime.ofEpochSecond(epochSecond, 0, ZoneOffset.ofTotalSeconds(offsetBeforeSeconds))
    val delta = offsetAfterSeconds - offsetBeforeSeconds
    val change = when {
        delta > 0 -> String.format(Locale.ROOT, words.forward, deltaText(delta, words))
        delta < 0 -> String.format(Locale.ROOT, words.back, deltaText(-delta, words))
        else -> words.unchanged
    }
    return String.format(
        Locale.ROOT, "%04d-%02d-%02d %02d:%02d (%s), %s to %s",
        local.year, local.monthValue, local.dayOfMonth, local.hour, local.minute,
        offsetText(offsetBeforeSeconds), change, offsetText(offsetAfterSeconds),
    )
}
