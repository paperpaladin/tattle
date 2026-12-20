// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.hardware.SensorPrivacyManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field

/**
 * Whether the device has a camera or microphone privacy toggle. SensorPrivacyManager is API 31 and
 * needs no permission. supportsSensorToggle(int) is API 31; the overload that names the toggle
 * type, and TOGGLE_TYPE_SOFTWARE and TOGGLE_TYPE_HARDWARE, are API 33 (reference page and
 * api-versions.xml, platform 37.2). The specification gives 31 for all of it, so the two
 * per-type rows are held back to 33 and the plain row to 31.
 */
// The Sensors constants are compile-time ints; each read is held back by minSdk.
@android.annotation.SuppressLint("InlinedApi")
internal fun sensorPrivacyFields(context: Context): List<Field> {
    @androidx.annotation.RequiresApi(31)
    fun manager() = context.getSystemService(SensorPrivacyManager::class.java)
        ?: throw IllegalStateException("SensorPrivacyManager is not available")

    fun rows(key: String, label: Int, sensor: Int): List<Field> = listOf(
        field(
            "sensor.privacy.$key", context.getString(label), "SensorPrivacyManager.supportsSensorToggle(Sensors.${key.uppercase()})",
            minSdk = 31,
        ) { yesNo(manager().supportsSensorToggle(sensor)) },
        field(
            "sensor.privacy.${key}_software", context.getString(R.string.sensor_privacy_software, context.getString(label)),
            "SensorPrivacyManager.supportsSensorToggle(TOGGLE_TYPE_SOFTWARE, Sensors.${key.uppercase()})", minSdk = 33,
        ) { yesNo(manager().supportsSensorToggle(SensorPrivacyManager.TOGGLE_TYPE_SOFTWARE, sensor)) },
        field(
            "sensor.privacy.${key}_hardware", context.getString(R.string.sensor_privacy_hardware, context.getString(label)),
            "SensorPrivacyManager.supportsSensorToggle(TOGGLE_TYPE_HARDWARE, Sensors.${key.uppercase()})", minSdk = 33,
        ) { yesNo(manager().supportsSensorToggle(SensorPrivacyManager.TOGGLE_TYPE_HARDWARE, sensor)) },
    )
    return rows("camera", R.string.sensor_privacy_camera, SensorPrivacyManager.Sensors.CAMERA) +
        rows("microphone", R.string.sensor_privacy_microphone, SensorPrivacyManager.Sensors.MICROPHONE)
}

private fun yesNo(b: Boolean) = if (b) "yes" else "no"
