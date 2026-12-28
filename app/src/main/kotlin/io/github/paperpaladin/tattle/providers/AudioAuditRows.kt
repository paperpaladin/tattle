// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.MediaRouter
import android.media.MediaRouter2
import android.media.quality.MediaQualityManager
import android.media.tv.TvInputManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit rows 29 and 55 (docs/audit-status.md). One line adds this to audioFields():
//     ... + audioAdvancedFields(context, audio) + audioAuditRows(context)
//
// MediaRouter (API 16) and MediaRouter2 (API 30) list the routes the system offers for playback. The reference
// names no permission for getRouteCount, getRouteAt, getSelectedRoute or MediaRouter2.getRoutes. MediaRouter2
// lists routes only after a callback is registered, which would start discovery, so the app does not register
// one and the list may be shorter than what the Settings screen shows. TvInputManager (API 21) and
// MediaQualityManager (API 36) have no @RequiresPermission in annotations.zip. All are read only.

internal fun audioAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val rows = mutableListOf<Field>()

    val router = runCatching { context.getSystemService(MediaRouter::class.java) ?: error(s(R.string.audit_no_service)) }
    rows += field("audio.routes.count", s(R.string.audit_routes_count), "MediaRouter.getRouteCount()", sensitive = true) {
        router.getOrThrow().getRouteCount()
    }
    rows += field("audio.routes.list", s(R.string.audit_routes_list), "MediaRouter.getRouteAt(int).getName(Context)", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        val r = router.getOrThrow()
        (0 until r.routeCount).map { r.getRouteAt(it).getName(context).toString() }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("audio.routes.selected", s(R.string.audit_routes_selected), "MediaRouter.getSelectedRoute(ROUTE_TYPE_LIVE_AUDIO)", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        router.getOrThrow().getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.getName(context)?.toString() ?: FieldValue.Unavailable(s(R.string.audit_none))
    }
    rows += field("audio.routes.router2", s(R.string.audit_router2), "MediaRouter2.getInstance(Context).getRoutes(), API 30", sensitive = true, minSdk = 30) {
        val r = MediaRouter2.getInstance(context) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))
        r.routes.map { it.name.toString() }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_router2_empty)) }
    }

    // Null on phones and tablets: TV inputs exist only with android.software.live_tv.
    val tv = runCatching { context.getSystemService(TvInputManager::class.java) }
    rows += field("audio.tv.inputs", s(R.string.audit_tv_inputs), "TvInputManager.getTvInputList()", stability = Stability.PERMANENT_HARDWARE) {
        (tv.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).tvInputList.map { it.id }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("audio.tv.parental_controls", s(R.string.audit_tv_parental), "TvInputManager.isParentalControlsEnabled()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        (tv.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isParentalControlsEnabled
    }
    rows += field("audio.tv.blocked_ratings", s(R.string.audit_tv_blocked), "TvInputManager.getBlockedRatings(), API 28", stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 28) {
        (tv.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).blockedRatings.map { it.flattenToString() }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("audio.tv.auto_picture_quality", s(R.string.audit_tv_auto_picture), "MediaQualityManager.isAutoPictureQualityEnabled(), API 36", stability = Stability.USER_CHANGEABLE, minSdk = 36) {
        (context.getSystemService(MediaQualityManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isAutoPictureQualityEnabled
    }
    rows += field("audio.tv.super_resolution", s(R.string.audit_tv_super_resolution), "MediaQualityManager.isSuperResolutionEnabled(), API 36", stability = Stability.USER_CHANGEABLE, minSdk = 36) {
        (context.getSystemService(MediaQualityManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isSuperResolutionEnabled
    }
    return rows
}
