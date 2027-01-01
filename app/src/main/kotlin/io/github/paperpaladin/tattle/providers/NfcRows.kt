// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val NFC_PAYMENT_PERMISSION = "android.permission.NFC_PREFERRED_PAYMENT_INFO"

/**
 * NFC. Nothing is switched on, no tag is read and no reader mode is enabled. NfcAdapter.getDefaultAdapter(Context)
 * returns null without the nfc feature (older releases throw instead, which is shown). The queries added in API 35
 * and 36 are called inside field(), so a release that lacks one shows the NoSuchMethodError. The 36.1 and 37.0
 * methods are gated at 36 and 37 and rely on that same catch.
 *
 * The preferred payment service names the wallet app the user pays with. Its three reads need
 * NFC_PREFERRED_PAYMENT_INFO (a normal permission, API 30); until the manifest declares it they show the
 * SecurityException, which is the answer an app without it gets.
 *
 * The OMAPI reader list comes from the shared window in RadioLive.kt.
 */
internal fun nfcFields(context: Context, live: RadioLive): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val adapterResult = runCatching { NfcAdapter.getDefaultAdapter(context) }
    val noAdapter = FieldValue.Unavailable(s(R.string.nfc_no_adapter))
    // Null without an adapter, and without the HCE feature, where getInstance() throws: the rows then say no card emulation.
    val cardResult = runCatching { adapterResult.getOrThrow()?.let { runCatching { CardEmulation.getInstance(it) }.getOrNull() } }
    val noCard = FieldValue.Unavailable(s(R.string.nfc_no_card_emulation))
    val rows = mutableListOf<Field>()

    // A feature name newer than the phone's Android is never declared there, so the row says which version it
    // needs rather than "false".
    fun feature(key: String, label: Int, name: String, constant: String, minSdk: Int = 1) =
        field("nfc.feature.$key", s(label), "PackageManager.hasSystemFeature($name)", minSdk = minSdk) { pm.hasSystemFeature(constant) }
    rows += feature("nfc", R.string.nfc_feature_nfc, "FEATURE_NFC", PackageManager.FEATURE_NFC)
    rows += feature("hce", R.string.nfc_feature_hce, "FEATURE_NFC_HOST_CARD_EMULATION", PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
    rows += feature("hcef", R.string.nfc_feature_hcef, "FEATURE_NFC_HOST_CARD_EMULATION_NFCF", PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF)
    rows += feature("uicc", R.string.nfc_feature_uicc, "FEATURE_NFC_OFF_HOST_CARD_EMULATION_UICC", PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_UICC, minSdk = 29)
    rows += feature("ese", R.string.nfc_feature_ese, "FEATURE_NFC_OFF_HOST_CARD_EMULATION_ESE", PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_ESE, minSdk = 29)
    // The beam feature was removed with Android Beam in Android 14, so it normally reads false on a new phone.
    rows += feature("beam", R.string.nfc_feature_beam, "FEATURE_NFC_BEAM", PackageManager.FEATURE_NFC_BEAM)

    rows += field("nfc.adapter.present", s(R.string.nfc_adapter_present), "NfcAdapter.getDefaultAdapter(Context)") {
        adapterResult.getOrThrow() != null
    }
    rows += field("nfc.adapter.enabled", s(R.string.nfc_adapter_enabled), "NfcAdapter.isEnabled()") {
        adapterResult.getOrThrow()?.isEnabled ?: noAdapter
    }
    rows += field("nfc.secure.supported", s(R.string.nfc_secure_supported), "NfcAdapter.isSecureNfcSupported(), API 29", minSdk = 29) {
        adapterResult.getOrThrow()?.isSecureNfcSupported ?: noAdapter
    }
    rows += field("nfc.secure.enabled", s(R.string.nfc_secure_enabled), "NfcAdapter.isSecureNfcEnabled(), API 29", minSdk = 29) {
        adapterResult.getOrThrow()?.isSecureNfcEnabled ?: noAdapter
    }
    rows += field("nfc.reader_option.supported", s(R.string.nfc_reader_option_supported), "NfcAdapter.isReaderOptionSupported(), API 35", minSdk = 35) {
        adapterResult.getOrThrow()?.isReaderOptionSupported ?: noAdapter
    }
    rows += field("nfc.reader_option.enabled", s(R.string.nfc_reader_option_enabled), "NfcAdapter.isReaderOptionEnabled(), API 35", minSdk = 35) {
        adapterResult.getOrThrow()?.isReaderOptionEnabled ?: noAdapter
    }
    rows += field("nfc.observe_mode.supported", s(R.string.nfc_observe_supported), "NfcAdapter.isObserveModeSupported(), API 35", minSdk = 35) {
        adapterResult.getOrThrow()?.isObserveModeSupported ?: noAdapter
    }
    rows += field("nfc.observe_mode.enabled", s(R.string.nfc_observe_enabled), "NfcAdapter.isObserveModeEnabled(), API 35", minSdk = 35) {
        adapterResult.getOrThrow()?.isObserveModeEnabled ?: noAdapter
    }
    rows += field("nfc.tag_intent.allowed", s(R.string.nfc_tag_intent_allowed), "NfcAdapter.isTagIntentAllowed(), API 36", minSdk = 36) {
        adapterResult.getOrThrow()?.isTagIntentAllowed ?: noAdapter
    }
    rows += field("nfc.tag_intent.app_preference", s(R.string.nfc_tag_intent_pref), "NfcAdapter.isTagIntentAppPreferenceSupported(), API 36", minSdk = 36) {
        adapterResult.getOrThrow()?.isTagIntentAppPreferenceSupported ?: noAdapter
    }
    rows += field("nfc.power_saving.supported", s(R.string.nfc_power_saving_supported), "NfcAdapter.isPowerSavingModeSupported(), API 36.1", minSdk = 36) {
        adapterResult.getOrThrow()?.let(::nfcPowerSaving) ?: noAdapter
    }
    rows += field("nfc.exit_frames.supported", s(R.string.nfc_exit_frames_supported), "NfcAdapter.isExitFramesSupported(), API 36.1", minSdk = 36) {
        adapterResult.getOrThrow()?.let(::nfcExitFrames) ?: noAdapter
    }
    rows += field(
        "nfc.reader_mode_annotation.supported", s(R.string.nfc_reader_annotation_supported),
        "NfcAdapter.isReaderModeAnnotationSupported(), API 37", minSdk = 37,
    ) { adapterResult.getOrThrow()?.isReaderModeAnnotationSupported ?: noAdapter }

    // Antenna geometry (API 34): the physical size of the phone in millimetres and where the antenna sits.
    // It is a hardware fact, so it also helps identify the model.
    rows += field(
        "nfc.antenna.device_size", s(R.string.nfc_antenna_device_size), "NfcAdapter.getNfcAntennaInfo(), API 34",
        stability = Stability.PERMANENT_HARDWARE, minSdk = 34,
    ) {
        val info = adapterResult.getOrThrow()?.nfcAntennaInfo ?: return@field FieldValue.Unavailable(s(R.string.nfc_no_antenna_info))
        FieldValue.Ok("${info.deviceWidth} x ${info.deviceHeight}", "mm")
    }
    rows += field(
        "nfc.antenna.foldable", s(R.string.nfc_antenna_foldable), "NfcAntennaInfo.isDeviceFoldable(), API 34",
        stability = Stability.PERMANENT_HARDWARE, minSdk = 34,
    ) {
        adapterResult.getOrThrow()?.nfcAntennaInfo?.isDeviceFoldable ?: FieldValue.Unavailable(s(R.string.nfc_no_antenna_info))
    }
    rows += field(
        "nfc.antenna.positions", s(R.string.nfc_antenna_positions), "NfcAntennaInfo.getAvailableNfcAntennas(), API 34",
        stability = Stability.PERMANENT_HARDWARE, minSdk = 34,
    ) {
        val info = adapterResult.getOrThrow()?.nfcAntennaInfo ?: return@field FieldValue.Unavailable(s(R.string.nfc_no_antenna_info))
        info.availableNfcAntennas.joinToString("; ") { "x ${it.locationX} mm, y ${it.locationY} mm" }
            .ifEmpty { FieldValue.Unavailable(s(R.string.nfc_no_antennas)) }
    }

    // Card emulation. The selection queries need no permission.
    val payment = CardEmulation.CATEGORY_PAYMENT
    val other = CardEmulation.CATEGORY_OTHER
    val thisApp = ComponentName(context.packageName, "${context.packageName}.NoHostApduService")
    rows += field("nfc.card.payment.foreground", s(R.string.nfc_payment_foreground), "CardEmulation.categoryAllowsForegroundPreference(\"payment\")") {
        cardResult.getOrThrow()?.categoryAllowsForegroundPreference(payment) ?: noCard
    }
    rows += field("nfc.card.payment.selection_mode", s(R.string.nfc_payment_selection), "CardEmulation.getSelectionModeForCategory(\"payment\")") {
        cardResult.getOrThrow()?.let { nfcSelectionModeName(it.getSelectionModeForCategory(payment)) } ?: noCard
    }
    rows += field("nfc.card.other.selection_mode", s(R.string.nfc_other_selection), "CardEmulation.getSelectionModeForCategory(\"other\")") {
        cardResult.getOrThrow()?.let { nfcSelectionModeName(it.getSelectionModeForCategory(other)) } ?: noCard
    }
    rows += field("nfc.card.payment.this_app_default", s(R.string.nfc_this_app_default), "CardEmulation.isDefaultServiceForCategory(ComponentName, \"payment\")") {
        cardResult.getOrThrow()?.isDefaultServiceForCategory(thisApp, payment) ?: noCard
    }
    rows += field("nfc.card.euicc", s(R.string.nfc_euicc), "CardEmulation.isEuiccSupported(), API 36", minSdk = 36) {
        cardResult.getOrThrow()?.isEuiccSupported ?: noCard
    }
    rows += field("nfc.card.default_subscription", s(R.string.nfc_default_subscription), "CardEmulation.getDefaultNfcSubscriptionId(), API 36", minSdk = 36) {
        cardResult.getOrThrow()?.defaultNfcSubscriptionId ?: noCard
    }

    // The user's payment app: description, AIDs and route. All three need NFC_PREFERRED_PAYMENT_INFO.
    val paymentAccess = Access.NormalPermission(NFC_PAYMENT_PERMISSION)
    rows += field("nfc.payment.explanation", s(R.string.nfc_payment_explanation_label), "CardEmulation.getDescriptionForPreferredPaymentService()") {
        s(R.string.explain_nfc_payment)
    }
    rows += field(
        "nfc.payment.description", s(R.string.nfc_payment_description),
        "CardEmulation.getDescriptionForPreferredPaymentService(), API 30", access = paymentAccess,
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) { cardResult.getOrThrow()?.descriptionForPreferredPaymentService?.toString() ?: noCard }
    rows += field(
        "nfc.payment.aids", s(R.string.nfc_payment_aids),
        "CardEmulation.getAidsForPreferredPaymentService(), API 30", access = paymentAccess,
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) { cardResult.getOrThrow()?.aidsForPreferredPaymentService ?: noCard }
    rows += field(
        "nfc.payment.route", s(R.string.nfc_payment_route),
        "CardEmulation.getRouteDestinationForPreferredPaymentService(), API 30", access = paymentAccess,
        stability = Stability.USER_CHANGEABLE, minSdk = 30,
    ) { cardResult.getOrThrow()?.routeDestinationForPreferredPaymentService ?: noCard }

    // Off-host secure elements through OMAPI, with the feature flags that say which kinds exist.
    for (kind in listOf("ese", "sd", "uicc")) {
        rows += field("nfc.omapi.feature.$kind", s(R.string.nfc_omapi_feature, kind), "PackageManager.hasSystemFeature(\"android.hardware.se.omapi.$kind\")") {
            pm.hasSystemFeature("android.hardware.se.omapi.$kind")
        }
    }
    rows += field("nfc.omapi.readers", s(R.string.nfc_omapi_readers), "android.se.omapi.SEService.getReaders(), API 28", minSdk = 28) {
        live.omapiSkip?.let { return@field FieldValue.Unavailable(it) }
        live.omapiReaders?.getOrThrow()?.ifEmpty { null } ?: FieldValue.Unavailable(s(R.string.nfc_omapi_none))
    }
    return rows
}

// Platform 36.1 added these two. Lint only knows the major level, so each call is isolated here. The rows are gated at
// API 36 and a release without the method shows the NoSuchMethodError it throws.
@SuppressLint("NewApi")
private fun nfcPowerSaving(a: NfcAdapter) = a.isPowerSavingModeSupported

@SuppressLint("NewApi")
private fun nfcExitFrames(a: NfcAdapter) = a.isExitFramesSupported
