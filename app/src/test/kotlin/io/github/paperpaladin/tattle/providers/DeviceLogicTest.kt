// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.pm.PackageManager
import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLogicTest {
    @Test fun getpropLines() = assertEquals(
        mapOf("ro.hardware" to "ranchu", "ro.empty" to "", "ro.odd" to "a]: [b", "ro.multi" to "one\ntwo"),
        parseGetprop("[ro.hardware]: [ranchu]\n[ro.empty]: []\nnoise\n[ro.odd]: [a]: [b]\n[ro.multi]: [one\ntwo]\n"),
    )

    @Test fun buildPropLines() = assertEquals(
        mapOf("ro.build.id" to "AP4A", "ro.a" to "b=c", "ro.blank" to ""),
        parseBuildProp("# comment\n\nro.build.id=AP4A\n ro.a = b=c \nimport /oem/oem.prop\nro.blank=\n=x\n"),
    )

    @Test fun sensitiveProps() {
        assertTrue(isSensitiveProp("ro.boot.serialno"))
        assertTrue(isSensitiveProp("net.hostname"))
        assertTrue(isSensitiveProp("persist.service.bdroid.bdaddr"))
        assertTrue(isSensitiveProp("ro.ril.oem.psno"))
        assertFalse(isSensitiveProp("ro.build.fingerprint"))
    }

    private fun type(mode: Int = Configuration.UI_MODE_TYPE_NORMAL, sw: Int = 411, vararg features: String) =
        classifyDeviceType(mode, features.toSet(), sw)

    @Test fun deviceTypes() {
        assertEquals(DeviceType.PHONE, type())
        assertEquals(DeviceType.TABLET, type(sw = 600))
        assertEquals(DeviceType.FOLDABLE, type(Configuration.UI_MODE_TYPE_NORMAL, 700, PackageManager.FEATURE_SENSOR_HINGE_ANGLE))
        assertEquals(DeviceType.TV, type(Configuration.UI_MODE_TYPE_TELEVISION, 540))
        assertEquals(DeviceType.TV, type(Configuration.UI_MODE_TYPE_NORMAL, 540, PackageManager.FEATURE_LEANBACK))
        assertEquals(DeviceType.WATCH, type(Configuration.UI_MODE_TYPE_WATCH, 200))
        assertEquals(DeviceType.CAR, type(Configuration.UI_MODE_TYPE_CAR, 800, PackageManager.FEATURE_AUTOMOTIVE))
        assertEquals(DeviceType.PC, type(Configuration.UI_MODE_TYPE_DESK, 900, PackageManager.FEATURE_PC))
    }

    @Test fun phoneInCarDockIsStillAPhone() = assertEquals(DeviceType.PHONE, type(Configuration.UI_MODE_TYPE_CAR))

    @Test fun emulatorIsDetected() = assertEquals(
        listOf(
            "Build.HARDWARE=ranchu",
            "Build.BOARD=goldfish_x86_64",
            "Build.FINGERPRINT=google/sdk_gphone64_x86_64/emu64xa:15/AE3A/1:userdebug/dev-keys",
            "Build.MODEL=sdk_gphone64_x86_64",
            "Build.PRODUCT=sdk_gphone64_x86_64",
            "Build.DEVICE=emu64xa",
            "ro.boot.qemu=1",
            "ro.hardware=ranchu",
            "ro.boot.qemu.avd_name is set",
        ),
        emulatorSignals(
            mapOf(
                "HARDWARE" to "ranchu", "BOARD" to "goldfish_x86_64", "MANUFACTURER" to "Google",
                "FINGERPRINT" to "google/sdk_gphone64_x86_64/emu64xa:15/AE3A/1:userdebug/dev-keys",
                "MODEL" to "sdk_gphone64_x86_64", "PRODUCT" to "sdk_gphone64_x86_64", "DEVICE" to "emu64xa",
            ),
            mapOf("ro.boot.qemu" to "1", "ro.hardware" to "ranchu", "ro.boot.qemu.avd_name" to "x"),
        ),
    )

    @Test fun realPhoneHasNoEmulatorSignals() = assertEquals(
        emptyList<String>(),
        emulatorSignals(
            mapOf(
                "HARDWARE" to "tokay", "BOARD" to "tokay", "MANUFACTURER" to "Google", "MODEL" to "Pixel 9",
                "FINGERPRINT" to "google/tokay/tokay:15/AP4A.250105.002/12701944:user/release-keys",
                "PRODUCT" to "tokay", "DEVICE" to "tokay",
            ),
            mapOf("ro.hardware" to "tokay", "ro.kernel.qemu" to "0"),
        ),
    )
}
