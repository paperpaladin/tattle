// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.view.textservice.TextServicesManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability

// Part 5: keyboards (input methods) and the spell checker, ids ime.*.
//
// Already in the fingerprint tab and not repeated: the default IME setting (fp.ime.default), the enabled IMEs
// (fp.ime.enabled), the languages and modes of the enabled subtypes (fp.ime.subtype_locales) and one row per installed
// IME (fp.ime.installed). This group adds counts, the details of each IME, the subtypes without their language tag and
// mode, the current and last subtype, stylus handwriting and the spell checker.
// isAcceptingText() is not read: it describes the focused text field of this app's own window, which is UI-bound.
// The lists follow package visibility for apps that target 30 or later, so an app without QUERY_ALL_PACKAGES may see fewer.
// The enabled lists are in the order the system keeps them. The installed list is sorted by id so that the index in
// a field id stays the same between runs.

private val keyboardStability = Stability.USER_CHANGEABLE

private fun imeSubtypes(info: InputMethodInfo): List<InputMethodSubtype> = (0 until info.subtypeCount).map { info.getSubtypeAt(it) }

internal fun imeKeyboardFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val imm = context.getSystemService(InputMethodManager::class.java)
    val installed = try { imm.inputMethodList.sortedBy { it.id } } catch (t: Throwable) { null }
    val enabled = try { imm.enabledInputMethodList } catch (t: Throwable) { null }
    val enabledIds = enabled?.map { it.id }?.toSet() ?: emptySet()
    val head = listOf(
        inputTabField("ime.current", s(R.string.ime_current), "InputMethodManager.getCurrentInputMethodInfo()", keyboardStability, sensitive = true, minSdk = 34) {
            imm.currentInputMethodInfo?.let { "${it.packageName} / ${it.serviceName}" }
        },
        inputTabField("ime.enabled_count", s(R.string.ime_enabled_count), "InputMethodManager.getEnabledInputMethodList()", keyboardStability) {
            (enabled ?: imm.enabledInputMethodList).size
        },
        inputTabField("ime.installed_count", s(R.string.ime_installed_count), "InputMethodManager.getInputMethodList()", keyboardStability) {
            (installed ?: imm.inputMethodList).size
        },
        inputTabField("ime.current_subtype", s(R.string.ime_current_subtype), "InputMethodManager.getCurrentInputMethodSubtype()", keyboardStability, sensitive = true, minSdk = 11) {
            imm.currentInputMethodSubtype?.let { imeSubtypeText(it) }
        },
        inputTabField("ime.last_subtype", s(R.string.ime_last_subtype), "InputMethodManager.getLastInputMethodSubtype()", keyboardStability, sensitive = true, minSdk = 14) {
            imm.lastInputMethodSubtype?.let { imeSubtypeText(it) }
        },
        inputTabField("ime.stylus_handwriting", s(R.string.ime_stylus_available), "InputMethodManager.isStylusHandwritingAvailable()", keyboardStability, minSdk = 34) {
            imm.isStylusHandwritingAvailable
        },
        inputTabField("ime.stylus_connectionless", s(R.string.ime_stylus_connectionless), "InputMethodManager.isConnectionlessStylusHandwritingAvailable()", keyboardStability, minSdk = 35) {
            imm.isConnectionlessStylusHandwritingAvailable
        },
        inputTabField("ime.suppressing_spell_checker", s(R.string.ime_suppressing), "InputMethodManager.isInputMethodSuppressingSpellChecker()", keyboardStability, minSdk = 31) {
            imm.isInputMethodSuppressingSpellChecker
        },
    )
    val perIme = installed?.flatMapIndexed { n, info -> imeOne(context, n, info, info.id in enabledIds) }
        ?: listOf(inputTabField("ime.installed", s(R.string.ime_installed_count), "InputMethodManager.getInputMethodList()") { imm.inputMethodList })
    val subtypes = enabled?.flatMapIndexed { e, info -> imeSubtypeRows(context, imm, e, info) }
        ?: listOf(inputTabField("ime.subtypes", s(R.string.ime_subtypes), "InputMethodManager.getEnabledInputMethodList()") { imm.enabledInputMethodList })
    return head + perIme + subtypes + imeSpellFields(context)
}

private fun imeSubtypeText(st: InputMethodSubtype): String =
    "${st.languageTag.ifEmpty { st.locale }.ifEmpty { "no language" }}, mode ${st.mode.ifEmpty { "none" }}"

private fun imeOne(context: Context, n: Int, info: InputMethodInfo, isEnabled: Boolean): List<Field> {
    fun s(id: Int) = context.getString(id)
    val p = "ime." + inputTabKey(n, info.id)
    fun label(res: Int) = context.getString(R.string.input_label, info.packageName, s(res))
    return listOf(
        inputTabField("$p.package", label(R.string.ime_package), "InputMethodInfo.getPackageName()", keyboardStability, sensitive = true) { info.packageName },
        inputTabField("$p.service", label(R.string.ime_service), "InputMethodInfo.getServiceName()", keyboardStability, sensitive = true) { info.serviceName },
        inputTabField("$p.settings_activity", label(R.string.ime_settings), "InputMethodInfo.getSettingsActivity()", keyboardStability, sensitive = true) { info.settingsActivity ?: "none" },
        inputTabField("$p.system_app", label(R.string.ime_system), "InputMethodInfo.getServiceInfo().applicationInfo.flags", keyboardStability, sensitive = true) {
            info.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
        },
        inputTabField("$p.enabled", label(R.string.ime_enabled), "InputMethodManager.getEnabledInputMethodList()", keyboardStability, sensitive = true) { isEnabled },
        inputTabField("$p.subtype_count", label(R.string.ime_subtype_count), "InputMethodInfo.getSubtypeCount()", keyboardStability, sensitive = true) { info.subtypeCount },
        inputTabField("$p.auxiliary_subtypes", label(R.string.ime_aux_count), "InputMethodInfo.getSubtypeAt(int).isAuxiliary()", keyboardStability, sensitive = true) {
            imeSubtypes(info).count { it.isAuxiliary }
        },
        inputTabField("$p.stylus_handwriting", label(R.string.ime_stylus), "InputMethodInfo.supportsStylusHandwriting()", keyboardStability, sensitive = true, minSdk = 33) { info.supportsStylusHandwriting() },
        inputTabField("$p.stylus_connectionless", label(R.string.ime_stylus_cl), "InputMethodInfo.supportsConnectionlessStylusHandwriting()", keyboardStability, sensitive = true, minSdk = 35) {
            info.supportsConnectionlessStylusHandwriting()
        },
        inputTabField("$p.suppresses_spell_checker", label(R.string.ime_suppresses), "InputMethodInfo.suppressesSpellChecker()", keyboardStability, sensitive = true, minSdk = 31) {
            info.suppressesSpellChecker()
        },
        inputTabField("$p.in_picker", label(R.string.ime_in_picker), "InputMethodInfo.shouldShowInInputMethodPicker()", keyboardStability, sensitive = true, minSdk = 31) {
            info.shouldShowInInputMethodPicker()
        },
    )
}

/** The enabled subtypes of one enabled IME. The language tag and mode are in fp.ime.subtype_locales, so they are not repeated. */
private fun imeSubtypeRows(context: Context, imm: InputMethodManager, e: Int, info: InputMethodInfo): List<Field> {
    fun s(id: Int) = context.getString(id)
    val list = try { imm.getEnabledInputMethodSubtypeList(info, true) } catch (t: Throwable) {
        return listOf(inputTabField("ime.subtypes.${inputTabKey(e, info.id)}", s(R.string.ime_subtypes), "InputMethodManager.getEnabledInputMethodSubtypeList()") { throw t })
    }
    val base = "ime.subtypes." + inputTabKey(e, info.id)
    return listOf(inputTabField("$base.count", context.getString(R.string.input_label, info.packageName, s(R.string.ime_subtypes)), "InputMethodManager.getEnabledInputMethodSubtypeList(info, true)", keyboardStability, sensitive = true) { list.size }) +
        list.flatMapIndexed { k, st ->
            val p = "$base.$k"
            fun label(res: Int) = context.getString(R.string.input_label, "${info.packageName} #$k", s(res))
            val src = "InputMethodSubtype."
            listOf(
                inputTabField("$p.locale", label(R.string.ime_st_locale), src + "getLocale()", keyboardStability, sensitive = true) { st.locale.ifEmpty { "none" } },
                inputTabField("$p.extra_value", label(R.string.ime_st_extra), src + "getExtraValue()", keyboardStability, sensitive = true) { st.extraValue.ifEmpty { "none" } },
                inputTabField("$p.ascii_capable", label(R.string.ime_st_ascii), src + "isAsciiCapable()", keyboardStability, sensitive = true, minSdk = 19) { st.isAsciiCapable },
                inputTabField("$p.auxiliary", label(R.string.ime_st_aux), src + "isAuxiliary()", keyboardStability, sensitive = true) { st.isAuxiliary },
                inputTabField("$p.overrides_implicit", label(R.string.ime_st_overrides), src + "overridesImplicitlyEnabledSubtype()", keyboardStability, sensitive = true, minSdk = 14) {
                    st.overridesImplicitlyEnabledSubtype()
                },
                inputTabField("$p.hint_language", label(R.string.ime_st_hint_lang), src + "getPhysicalKeyboardHintLanguageTag()", keyboardStability, sensitive = true, minSdk = 34) {
                    st.physicalKeyboardHintLanguageTag?.toLanguageTag() ?: "none"
                },
                inputTabField("$p.hint_layout", label(R.string.ime_st_hint_layout), src + "getPhysicalKeyboardHintLayoutType()", keyboardStability, sensitive = true, minSdk = 34) {
                    st.physicalKeyboardHintLayoutType.ifEmpty { "none" }
                },
            )
        }
}

private fun imeSpellFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val tsm = context.getSystemService(TextServicesManager::class.java)
    return listOf(
        inputTabField("ime.spell.enabled", s(R.string.ime_spell_enabled), "TextServicesManager.isSpellCheckerEnabled()", keyboardStability, minSdk = 31) { tsm.isSpellCheckerEnabled },
        inputTabField("ime.spell.current", s(R.string.ime_spell_current), "TextServicesManager.getCurrentSpellCheckerInfo()", keyboardStability, sensitive = true, minSdk = 31) {
            tsm.currentSpellCheckerInfo?.let { "${it.packageName} / ${it.id}" }
        },
        // The specification places getEnabledSpellCheckerInfos in 34. api-versions.xml says 31.
        inputTabField("ime.spell.enabled_checkers", s(R.string.ime_spell_list), "TextServicesManager.getEnabledSpellCheckerInfos()", keyboardStability, sensitive = true, minSdk = 31) {
            tsm.enabledSpellCheckerInfos.map { info ->
                "${info.id} (" + (0 until info.subtypeCount).joinToString(", ") { info.getSubtypeAt(it).languageTag.ifEmpty { "any" } } + ")"
            }
        },
    )
}
