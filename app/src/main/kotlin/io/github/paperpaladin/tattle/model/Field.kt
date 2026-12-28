// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

/** The outcome of one read. A failed read is shown to the user, never hidden. */
sealed interface FieldValue {
    data class Ok(val text: String, val unit: String? = null) : FieldValue
    data class Unavailable(val reason: String) : FieldValue
    data class Blocked(val exceptionText: String) : FieldValue
    data class NeedsPermission(val permission: String) : FieldValue
    data class Unsupported(val minSdk: Int) : FieldValue
}

/** What an ordinary installed app needs in order to read a value. */
sealed interface Access {
    data object None : Access
    data class NormalPermission(val name: String) : Access
    data class RuntimePermission(val name: String) : Access
    data class SpecialAccess(val name: String) : Access
    data object Shizuku : Access
    data object Root : Access
}

/** How long an identifier or fingerprintable value stays the same. */
enum class Stability {
    PER_BOOT,
    PER_INSTALL,
    PER_APP_SIGNING_KEY,
    UNTIL_FACTORY_RESET,
    PERMANENT_HARDWARE,
    USER_CHANGEABLE,
}

data class Field(
    val id: String,
    val label: String,
    val value: FieldValue,
    val source: String,
    val access: Access = Access.None,
    val stability: Stability? = null,
    val sensitive: Boolean = false,
)

data class Section(val id: String, val title: String, val fields: List<Field>)

/**
 * Builds one Field from one read. Anything the read throws, including Errors such as
 * NoSuchMethodError, becomes Blocked with the exact exception text, so one failed value
 * can never crash the app. A read may also return a FieldValue directly.
 */
// Tells lint that the read only runs when the device is at minSdk or later.
@ChecksSdkIntAtLeast(parameter = 6, lambda = 8)
inline fun field(
    id: String,
    label: String,
    source: String,
    access: Access = Access.None,
    stability: Stability? = null,
    sensitive: Boolean = false,
    minSdk: Int = 0,
    sdkInt: Int = Build.VERSION.SDK_INT,
    read: () -> Any?,
): Field {
    val value = if (sdkInt < minSdk) {
        FieldValue.Unsupported(minSdk)
    } else {
        try {
            toFieldValue(read())
        } catch (a: Absent) {
            FieldValue.Unavailable(a.message.orEmpty())
        } catch (t: Throwable) {
            FieldValue.Blocked(t.toString())
        }
    }
    return Field(id, label, value, source, access, stability, sensitive)
}

/** Thrown inside a read when the thing is not there (no such service, radio off), so it shows as Unavailable, not Blocked. */
class Absent(reason: String) : RuntimeException(reason)

fun toFieldValue(raw: Any?): FieldValue = when (raw) {
    null -> FieldValue.Unavailable("null")
    is FieldValue -> raw
    is Array<*> -> listValue(raw.asList())
    is Iterable<*> -> listValue(raw.toList())
    else -> raw.toString().let { if (it.isEmpty()) FieldValue.Unavailable("empty") else FieldValue.Ok(it) }
}

private fun listValue(items: List<*>): FieldValue =
    if (items.isEmpty()) FieldValue.Unavailable("empty") else FieldValue.Ok(items.joinToString(", "))

/** Sections reduced to the fields whose label, value, id or source contains the query. */
fun search(sections: List<Section>, query: String): List<Section> {
    val q = query.trim()
    if (q.isEmpty()) return sections
    return sections.mapNotNull { section ->
        val hits = section.fields.filter { f ->
            f.label.contains(q, true) || f.id.contains(q, true) || f.source.contains(q, true) ||
                (f.value as? FieldValue.Ok)?.text?.contains(q, true) == true
        }
        if (hits.isEmpty()) null else section.copy(fields = hits)
    }
}

/**
 * Fields split into groups by id prefix, in first-seen order, so a long section can be collapsed.
 * The prefix is the first id segment, or the first two when every field shares the first. A group
 * that is still very large is split one level deeper, provided the deeper groups average at least
 * two rows: each settings table becomes a group, while a flat list of single rows stays whole.
 */
fun groupFields(fields: List<Field>, splitAbove: Int = 150): List<Pair<String, List<Field>>> {
    fun prefix(f: Field, depth: Int) = f.id.split('.').take(depth).joinToString(".")
    val depth = if (fields.map { prefix(it, 1) }.distinct().size > 1) 1 else 2
    // An installed app's rows are app.<package>.<name>, and the package has dots of its own, so counting
    // segments put every com.* app in one group of thousands of rows. Each app is its own group.
    fun app(f: Field) = f.id.startsWith("app.") && f.id.count { it == '.' } >= 2
    return fields.groupBy { if (app(it)) it.id.substringBeforeLast('.') else prefix(it, depth) }.toList().flatMap { (name, group) ->
        if (app(group.first())) return@flatMap listOf(name to group)
        val deeper = group.groupBy { prefix(it, depth + 1) }
        if (group.size > splitAbove && deeper.size >= 2 && deeper.size * 2 <= group.size) deeper.toList() else listOf(name to group)
    }
}
