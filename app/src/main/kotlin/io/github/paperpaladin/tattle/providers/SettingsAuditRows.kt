// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.accounts.AccountManager
import android.app.UiModeManager
import android.app.time.TimeManager
import android.content.ContentResolver
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import android.view.translation.TranslationManager
import android.view.translation.TranslationSpec
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit rows 31, 32, 76 and 81 (docs/audit-status.md). One line adds this to settingsTabFields():
//     ... + guarded("settings.wallpaper") { settingsWallpaperFields(context) } + guarded("audit") { settingsAuditRows(context) }
//
// UiModeManager.getCustomNightModeStart() and getCustomNightModeEnd() (API 30), TimeManager.getHomeTimeZone()
// (API 37.2), ContentResolver.getSyncAdapterTypes() and AccountManager.getAccountsByTypeForPackage() have no
// @RequiresPermission in annotations.zip. getMasterSyncAutomatically() needs READ_SYNC_SETTINGS and
// getCurrentSyncs() needs READ_SYNC_STATS; both are normal permissions in the framework manifest and are
// declared in the manifest.

private const val READ_SYNC_SETTINGS = "android.permission.READ_SYNC_SETTINGS"
private const val READ_SYNC_STATS = "android.permission.READ_SYNC_STATS"

// TimeManager is API 37.2. SDK_INT alone does not tell 37.0 from 37.2, so the full version is checked.
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES_FULL.CINNAMON_BUN_2)
private fun auditAtLeast372(): Boolean = Build.VERSION.SDK_INT >= 37 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2

private const val TRANSLATION_WAIT_MS = 3000L

/**
 * The translation query, started at the top of the settings section so its wait overlaps the other reads
 * instead of adding to them. Null when the system has no such manager.
 */
@androidx.annotation.RequiresApi(31)
internal fun startTranslationRead(context: Context): TranslationRead? {
    val manager = context.getSystemService(TranslationManager::class.java) ?: return null
    val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
    val future = pool.submit<List<String>> {
        manager.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
            .map { "${it.sourceSpec.locale.toLanguageTag()} to ${it.targetSpec.locale.toLanguageTag()}" }
    }
    pool.shutdown()
    return TranslationRead(future, android.os.SystemClock.elapsedRealtime())
}

internal class TranslationRead(val future: java.util.concurrent.Future<List<String>>, val startedAt: Long)

internal fun settingsAuditRows(context: Context, translation: TranslationRead? = null): List<Field> {
    fun s(id: Int) = context.getString(id)
    val user = Stability.USER_CHANGEABLE
    return listOf(
        field("time.night_mode.start", s(R.string.audit_night_start), "UiModeManager.getCustomNightModeStart(), API 30", stability = user, sensitive = true, minSdk = 30) {
            context.getSystemService(UiModeManager::class.java).customNightModeStart.toString()
        },
        field("time.night_mode.end", s(R.string.audit_night_end), "UiModeManager.getCustomNightModeEnd(), API 30", stability = user, sensitive = true, minSdk = 30) {
            context.getSystemService(UiModeManager::class.java).customNightModeEnd.toString()
        },
        field("time.home_zone", s(R.string.audit_home_zone), "TimeManager.getHomeTimeZone(), API 37.2", stability = user, sensitive = true, minSdk = 37) {
            if (!auditAtLeast372()) return@field FieldValue.Unavailable(s(R.string.audit_needs_372))
            (context.getSystemService(TimeManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).homeTimeZone?.id ?: FieldValue.Unavailable(s(R.string.audit_none))
        },
        field("sync.adapter_types", s(R.string.audit_sync_adapters), "ContentResolver.getSyncAdapterTypes()", stability = user, sensitive = true) {
            ContentResolver.getSyncAdapterTypes().filter { it.isUserVisible }.map { "${it.authority} (${it.accountType})" }
                .ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
        field(
            "sync.master", s(R.string.audit_sync_master), "ContentResolver.getMasterSyncAutomatically()",
            access = Access.NormalPermission(READ_SYNC_SETTINGS), stability = user,
        ) { ContentResolver.getMasterSyncAutomatically() },
        field(
            "sync.current", s(R.string.audit_sync_current), "ContentResolver.getCurrentSyncs()",
            access = Access.NormalPermission(READ_SYNC_STATS), stability = user, sensitive = true,
        ) {
            ContentResolver.getCurrentSyncs().map { "${it.authority} (${it.account.type})" }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
        field(
            "account.visible_to_package", s(R.string.audit_accounts_for_package),
            "AccountManager.getAccountsByTypeForPackage(\"com.google\", own package)", stability = user, sensitive = true,
        ) {
            val accounts = AccountManager.get(context).getAccountsByTypeForPackage("com.google", context.packageName)
            if (accounts.isEmpty()) FieldValue.Unavailable(s(R.string.audit_none)) else "${accounts.size} visible to this app"
        },
        field(
            "locale.translation_capabilities", s(R.string.audit_translation), "TranslationManager.getOnDeviceTranslationCapabilities(DATA_FORMAT_TEXT, DATA_FORMAT_TEXT), API 31",
            stability = user, sensitive = true, minSdk = 31,
        ) {
            val read = translation ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))
            // On Android 12 with no translation service (most phones that are not Pixels, GrapheneOS too) this
            // waits about a minute for an answer that never comes, which held up the whole section.
            val left = (TRANSLATION_WAIT_MS - (android.os.SystemClock.elapsedRealtime() - read.startedAt)).coerceAtLeast(0)
            val capabilities = try {
                read.future.get(left, java.util.concurrent.TimeUnit.MILLISECONDS)
            } catch (e: java.util.concurrent.TimeoutException) {
                read.future.cancel(true)
                return@field FieldValue.Unavailable(context.getString(R.string.audit_translation_timeout, TRANSLATION_WAIT_MS / 1000))
            } catch (e: java.util.concurrent.ExecutionException) {
                throw e.cause ?: e
            }
            capabilities
                .ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
    )
}
