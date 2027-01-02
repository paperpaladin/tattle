// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.TimeZone

// Time beyond fp.time.*. Already covered there and not repeated: the zone id, name and offset
// (fp.time.zone, fp.time.zone_name) and the auto time and auto time zone settings
// (fp.settings.global.auto_time, fp.settings.global.auto_time_zone).
//
// SystemClock.currentNetworkTimeClock() (33) and currentGnssTimeClock() (29) need no permission and
// throw DateTimeException when the platform has no such time yet, which is shown as the refusal.
// getNextAlarmClock() (21) needs no permission, and is the one row of this group that reveals
// something about the person, so it is marked sensitive. Nothing here depends on targetSdk.

fun settingsTimeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val rows = mutableListOf<Field>()
    val zone = TimeZone.getDefault()
    val now = System.currentTimeMillis()

    rows += field(
        "time.dst.next_transition", s(R.string.settings_dst_next), "ZoneId.systemDefault().getRules().nextTransition(Instant.now())",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val t = ZoneId.systemDefault().rules.nextTransition(Instant.ofEpochMilli(now))
            ?: return@field FieldValue.Unavailable(s(R.string.settings_dst_none))
        settingsDstTransition(t.instant.epochSecond, t.offsetBefore.totalSeconds, t.offsetAfter.totalSeconds,
            DstWords(
                s(R.string.settings_dst_forward), s(R.string.settings_dst_back), s(R.string.settings_dst_unchanged),
                s(R.string.settings_dst_hours), s(R.string.settings_dst_minutes),
            ),
        )
    }
    rows += field(
        "time.dst.in_effect", s(R.string.settings_dst_state), "TimeZone.inDaylightTime(Date), useDaylightTime(), getDSTSavings()",
        stability = Stability.USER_CHANGEABLE,
    ) {
        "in effect ${zone.inDaylightTime(Date(now))}, zone uses daylight saving ${zone.useDaylightTime()}, saving ${zone.dstSavings / 60000} minutes"
    }

    // Each clock is read once; the value row and the skew row share the result. The reads are guarded by
    // the version check as well, since they sit outside field().
    val network = if (Build.VERSION.SDK_INT >= 33) runCatching { clockReading(SystemClock.currentNetworkTimeClock()) } else null
    rows += clockRows(context, "network", R.string.settings_network_time, R.string.settings_network_skew, "SystemClock.currentNetworkTimeClock()", 33, network)
    val gnss = if (Build.VERSION.SDK_INT >= 29) runCatching { clockReading(SystemClock.currentGnssTimeClock()) } else null
    rows += clockRows(context, "gnss", R.string.settings_gnss_time, R.string.settings_gnss_skew, "SystemClock.currentGnssTimeClock()", 29, gnss)

    // Any app can read this, whoever set the alarm: it covers every alarm set with setAlarmClock(). Read once.
    val alarm = runCatching { context.getSystemService(AlarmManager::class.java).nextAlarmClock }
    rows += field(
        "alarm.next", s(R.string.settings_alarm_next), "AlarmManager.getNextAlarmClock().getTriggerTime()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val info = alarm.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.settings_alarm_none))
        Instant.ofEpochMilli(info.triggerTime).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()
    }
    // The app that owns the alarm is the creator of the intent that opens it.
    rows += field(
        "alarm.next.creator", s(R.string.settings_alarm_creator), "AlarmManager.getNextAlarmClock().getShowIntent().getCreatorPackage()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val info = alarm.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.settings_alarm_none))
        info.showIntent?.creatorPackage ?: FieldValue.Unavailable(s(R.string.settings_alarm_no_intent))
    }
    rows += field(
        "alarm.can_schedule_exact", s(R.string.settings_alarm_exact), "AlarmManager.canScheduleExactAlarms()",
        stability = Stability.USER_CHANGEABLE, minSdk = 31,
    ) { context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
    return rows
}

/** The clock's time and its distance from the device clock, both taken at one moment. */
private class ClockReading(val millis: Long, val skewMillis: Long)

private fun clockReading(clock: Clock): ClockReading {
    val device = System.currentTimeMillis()
    val other = clock.millis()
    return ClockReading(other, other - device)
}

private fun clockRows(
    context: Context, name: String, timeLabel: Int, skewLabel: Int, source: String, minSdk: Int, reading: Result<ClockReading>?,
): List<Field> = listOf(
    field("time.$name.now", context.getString(timeLabel), "$source.millis()", minSdk = minSdk) {
        Instant.ofEpochMilli(reading!!.getOrThrow().millis).toString()
    },
    // Positive means the other clock is ahead of the device clock.
    field("time.$name.skew", context.getString(skewLabel), "$source.millis() - System.currentTimeMillis()", minSdk = minSdk) {
        FieldValue.Ok(reading!!.getOrThrow().skewMillis.toString(), "ms")
    },
)
