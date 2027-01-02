// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val POWER_PROFILE = "com.android.internal.os.PowerProfile"

/**
 * Design capacity and the capacity the battery seems to have now. There is no public API for
 * the design capacity. PowerProfile is a hidden framework class, reached by reflection.
 */
// Non-SDK interface limits apply to apps that target API 28 or later, so whether this
// reflection is allowed depends on the hidden API list of the Android version it runs on. A
// refusal shows as NoSuchMethodException or similar in the row. The value comes from the
// OEM's power_profile.xml; AOSP's placeholder is 1000 mAh, so that exact figure usually
// means the OEM never filled it in. The identifiers section shows the same value as a
// fingerprinting signal.
@SuppressLint("PrivateApi")
internal fun batteryCapacityFields(context: Context, sticky: Result<Intent>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val profile = runCatching {
        val type = Class.forName(POWER_PROFILE)
        type to type.getConstructor(Context::class.java).newInstance(context)
    }
    val design = runCatching {
        val (type, instance) = profile.getOrThrow()
        type.getMethod("getBatteryCapacity").invoke(instance) as Double
    }
    // Null when either input is missing; the row then says so.
    val estimate = runCatching {
        val intent = sticky.getOrThrow()
        val counter = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        BatteryLogic.estimatedFullCapacityMah(
            counter, intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        )
    }
    val noEstimate = FieldValue.Unavailable(context.getString(R.string.na_no_usable_charge_counter_or))
    return listOf(
        field(
            "battery.design_capacity", s(R.string.bat_design_capacity), "$POWER_PROFILE.getBatteryCapacity(), by reflection",
            stability = Stability.PERMANENT_HARDWARE,
        ) { FieldValue.Ok(BatteryLogic.oneDecimal(design.getOrThrow()), "mAh") },
        // The inventory names the "battery.capacity" key. This is the same figure by that route.
        field(
            "battery.design_capacity.key", s(R.string.bat_design_capacity_key),
            "$POWER_PROFILE.getAveragePower(\"battery.capacity\"), by reflection", stability = Stability.PERMANENT_HARDWARE,
        ) {
            val (type, instance) = profile.getOrThrow()
            val value = type.getMethod("getAveragePower", String::class.java).invoke(instance, "battery.capacity") as Double
            FieldValue.Ok(BatteryLogic.oneDecimal(value), "mAh")
        },
        // Charge counter divided by the fraction the level reports. It is rough: the level is
        // a whole number, so at a low level one step moves the result a long way.
        field(
            "battery.estimated_capacity", s(R.string.bat_estimated_capacity),
            "BATTERY_PROPERTY_CHARGE_COUNTER / (EXTRA_LEVEL / EXTRA_SCALE)",
        ) { estimate.getOrThrow()?.let { FieldValue.Ok(BatteryLogic.oneDecimal(it), "mAh") } ?: noEstimate },
        field(
            "battery.estimated_health", s(R.string.bat_estimated_health),
            "estimated real capacity / PowerProfile design capacity",
        ) {
            val real = estimate.getOrThrow() ?: return@field noEstimate
            val designed = design.getOrThrow()
            if (designed <= 0) FieldValue.Unavailable(context.getString(R.string.na_design_capacity_is, designed.toString()))
            else (real * 100 / designed).let { FieldValue.Ok(BatteryLogic.oneDecimal(it), BatteryLogic.healthUnit(it)) }
        },
    )
}
