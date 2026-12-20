// SPDX-License-Identifier: GPL-3.0-or-later
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.adservices.AdServicesState
import android.adservices.adid.AdId
import android.adservices.adid.AdIdManager
import android.adservices.appsetid.AppSetId
import android.adservices.appsetid.AppSetIdManager
import android.adservices.topics.GetTopicsRequest
import android.adservices.topics.GetTopicsResponse
import android.adservices.topics.TopicsManager
import android.content.Context
import android.os.Build
import android.os.OutcomeReceiver
import android.security.keystore.KeyStoreManager
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

// Audit rows 1 to 4, 7 and 11 (docs/audit-status.md). One line adds this to identifierFields():
//     ... + attestationFields(context) + other + identifiersAuditRows(context)
//
// The platform ad services calls (API 34, ad services extension 4) are asynchronous. The three
// requests are made together and share one wait of at most 500 ms. Nothing is registered, so there is
// nothing to unregister. They need ACCESS_ADSERVICES_AD_ID and ACCESS_ADSERVICES_TOPICS, which are
// defined by the AdServices module and are not in the framework manifest, so their protection level
// cannot be checked here and the app does not declare them. Without the permission the call fails and
// the failure is the row. The Topics API is deprecated in API 37.

private const val AD_ID_PERMISSION_PLATFORM = "android.permission.ACCESS_ADSERVICES_AD_ID"
private const val TOPICS_PERMISSION = "android.permission.ACCESS_ADSERVICES_TOPICS"
private const val WAIT_MS = 500L

private val directExecutor = Executor { it.run() }

private class AdServicesAnswers {
    val latch = CountDownLatch(3)
    val adId = AtomicReference<Result<String>?>(null)
    val appSetId = AtomicReference<Result<String>?>(null)
    val topics = AtomicReference<Result<String>?>(null)
}

@RequiresApi(34)
private fun startAdServices(context: Context, answers: AdServicesAnswers) {
    fun <T> receiver(slot: AtomicReference<Result<String>?>, text: (T) -> String) = object : OutcomeReceiver<T, Exception> {
        override fun onResult(result: T) {
            slot.set(runCatching { text(result) })
            answers.latch.countDown()
        }

        override fun onError(error: Exception) {
            slot.set(Result.failure(error))
            answers.latch.countDown()
        }
    }

    fun attempt(slot: AtomicReference<Result<String>?>, call: () -> Unit) {
        try {
            call()
        } catch (t: Throwable) {
            slot.set(Result.failure(t))
            answers.latch.countDown()
        }
    }
    attempt(answers.adId) {
        AdIdManager.get(context).getAdId(
            directExecutor,
            receiver<AdId>(answers.adId) { "${it.adId}, limit ad tracking ${it.isLimitAdTrackingEnabled}" },
        )
    }
    attempt(answers.appSetId) {
        AppSetIdManager.get(context).getAppSetId(
            directExecutor,
            receiver<AppSetId>(answers.appSetId) { "${it.id}, scope ${if (it.scope == AppSetId.SCOPE_APP) "app" else "developer"} (${it.scope})" },
        )
    }
    attempt(answers.topics) {
        val request = GetTopicsRequest.Builder().setShouldRecordObservation(false).build()
        TopicsManager.get(context).getTopics(
            request, directExecutor,
            receiver<GetTopicsResponse>(answers.topics) { r ->
                r.topics.joinToString(", ") { "topic ${it.topicId} (taxonomy ${it.taxonomyVersion}, model ${it.modelVersion})" }
                    .ifEmpty { "no topics" }
            },
        )
    }
}

internal fun identifiersAuditRows(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val answers = AdServicesAnswers()
    var startFailure: Throwable? = null
    if (Build.VERSION.SDK_INT >= 34) {
        try {
            startAdServices(context, answers)
            answers.latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            startFailure = t
        }
    }

    // The result of one asynchronous call: its value, its failure, or the fact that nothing came back in time.
    fun answer(slot: AtomicReference<Result<String>?>): Any {
        startFailure?.let { throw it }
        return slot.get()?.getOrThrow() ?: FieldValue.Unavailable(s(R.string.audit_adservices_no_answer))
    }

    val rows = mutableListOf<Field>()
    rows += field("id.adservices.state", s(R.string.audit_adservices_state), "AdServicesState.isAdServicesStateEnabled(), API 34", minSdk = 34) {
        AdServicesState.isAdServicesStateEnabled()
    }
    rows += field(
        "id.adservices.ad_id", s(R.string.audit_adservices_ad_id), "AdIdManager.getAdId(Executor, OutcomeReceiver), API 34",
        access = Access.NormalPermission(AD_ID_PERMISSION_PLATFORM), stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 34,
    ) { answer(answers.adId) }
    rows += field(
        "id.adservices.app_set_id", s(R.string.audit_adservices_app_set), "AppSetIdManager.getAppSetId(Executor, OutcomeReceiver), API 34",
        stability = Stability.PER_APP_SIGNING_KEY, sensitive = true, minSdk = 34,
    ) { answer(answers.appSetId) }
    rows += field(
        "id.adservices.topics", s(R.string.audit_adservices_topics), "TopicsManager.getTopics(GetTopicsRequest, Executor, OutcomeReceiver), API 34, deprecated in API 37",
        access = Access.NormalPermission(TOPICS_PERMISSION), stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 34,
    ) { answer(answers.topics) }
    rows += field("id.adservices.gms_app_set_id", s(R.string.audit_gms_app_set), "Google Play services App Set ID SDK, getScope()") {
        FieldValue.Unavailable(s(R.string.audit_gms_app_set_reason))
    }
    rows += field(
        "id.keystore.module_hash", s(R.string.audit_module_hash),
        "KeyStoreManager.getSupplementaryAttestationInfo(MODULE_HASH), API 36",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 36,
    ) {
        val bytes = context.getSystemService(KeyStoreManager::class.java).getSupplementaryAttestationInfo(KeyStoreManager.MODULE_HASH)
        bytes.joinToString("") { "%02x".format(it) }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_empty)) }
    }
    // getprop prints nothing for an unset property, and an app is not shown the ones SELinux hides.
    for (name in listOf("net.hostname", "net.dns1", "net.dns2", "net.dns3", "net.dns4")) {
        rows += field("id.net_property.$name", s(R.string.audit_net_property, name), "getprop $name", sensitive = true) {
            systemExec("getprop", name).trim().ifEmpty { FieldValue.Unavailable(s(R.string.audit_net_property_empty)) }
        }
    }
    return rows
}
