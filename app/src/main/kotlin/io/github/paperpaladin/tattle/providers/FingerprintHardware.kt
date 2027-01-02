// SPDX-License-Identifier: GPL-3.0-or-later
@file:Suppress("DEPRECATION") // Display.getRealMetrics() is deprecated in API 31 and still works without a window.

package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.os.BatteryManager
import android.os.storage.StorageManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.InputDevice
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// Hardware values. They are the same on every unit of a model, so one of them says little,
// but together they name the model and its storage and memory variant. None needs a permission.

internal fun hardwareFields(context: Context): List<Field> =
    fpDisplayFields(context) + fpMemoryFields(context) + fpSensorFields(context) + fpCameraFields(context) +
        fpCodecFields(context) + fpInputFields(context) + fpAudioFields(context) + fpBatteryFields(context) + fpStorageFields(context)

private fun fpDisplayFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val display = runCatching { context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) }
    // Real metrics ignore the system bars. Width and height swap with rotation, so the
    // smaller one is always given first to keep the value the same in both orientations.
    val metrics = runCatching { DisplayMetrics().also { display.getOrThrow().getRealMetrics(it) } }
    val source = "DisplayManager.getDisplay(DEFAULT_DISPLAY).getRealMetrics()"
    return listOf(
        field("fp.display.resolution", s(R.string.fp_display_resolution), source, stability = Stability.PERMANENT_HARDWARE) {
            val m = metrics.getOrThrow()
            FieldValue.Ok("${min(m.widthPixels, m.heightPixels)}x${max(m.widthPixels, m.heightPixels)}", "px")
        },
        // Changes when the user changes "Display size" in the settings.
        field("fp.display.density_dpi", s(R.string.fp_display_density), "$source.densityDpi", stability = Stability.USER_CHANGEABLE) {
            FieldValue.Ok(metrics.getOrThrow().densityDpi.toString(), "dpi")
        },
        field("fp.display.xdpi_ydpi", s(R.string.fp_display_xdpi), "$source.xdpi, ydpi", stability = Stability.PERMANENT_HARDWARE) {
            val m = metrics.getOrThrow()
            "${min(m.xdpi, m.ydpi)} x ${max(m.xdpi, m.ydpi)}"
        },
        field("fp.display.diagonal", s(R.string.fp_display_diagonal), "$source: pixels / xdpi, ydpi", stability = Stability.PERMANENT_HARDWARE) {
            val m = metrics.getOrThrow()
            FieldValue.Ok(String.format(Locale.ROOT, "%.2f", hypot(m.widthPixels / m.xdpi, m.heightPixels / m.ydpi)), "in")
        },
        field("fp.display.refresh_rate", s(R.string.fp_display_refresh), "Display.getRefreshRate()", stability = Stability.USER_CHANGEABLE) {
            FieldValue.Ok(display.getOrThrow().refreshRate.toString(), "Hz")
        },
        field("fp.display.modes", s(R.string.fp_display_modes), "Display.getSupportedModes()", stability = Stability.PERMANENT_HARDWARE) {
            display.getOrThrow().supportedModes.map { "${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate}" }.distinct().sorted()
        },
    )
}

private fun fpMemoryFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val activity = context.getSystemService(ActivityManager::class.java)
    val info = runCatching { ActivityManager.MemoryInfo().also { activity.getMemoryInfo(it) } }
    val cores = Runtime.getRuntime().availableProcessors()
    return listOf(
        // The RAM the kernel sees. It is a little under the advertised size and differs between
        // RAM variants of one model.
// Observed on the emulator: the exact byte count moved by one 4096-byte page between two boots.
        // A tracker rounds it to the nearest gigabyte, which does not move. The exact figure is per boot.
        field("fp.memory.total_ram", s(R.string.fp_memory_total), "ActivityManager.MemoryInfo.totalMem", stability = Stability.PER_BOOT) {
            FieldValue.Ok(info.getOrThrow().totalMem.toString(), "bytes")
        },
        field(
            "fp.memory.advertised_ram", s(R.string.fp_memory_advertised), "ActivityManager.MemoryInfo.advertisedMem",
            stability = Stability.PERMANENT_HARDWARE, minSdk = 34,
        ) { FieldValue.Ok(info.getOrThrow().advertisedMem.toString(), "bytes") },
        field("fp.memory.class", s(R.string.fp_memory_class), "ActivityManager.getMemoryClass(), getLargeMemoryClass(), isLowRamDevice()") {
            "${activity.memoryClass} MB, large ${activity.largeMemoryClass} MB, low RAM device ${activity.isLowRamDevice}"
        },
        field("fp.cpu.cores", s(R.string.fp_cpu_cores), "Runtime.availableProcessors()", stability = Stability.PERMANENT_HARDWARE) { cores },
        // One value per core. The set of maximum frequencies names the SoC quite precisely.
        field(
            "fp.cpu.max_freqs", s(R.string.fp_cpu_max_freqs), "/sys/devices/system/cpu/cpu*/cpufreq/cpuinfo_max_freq",
            stability = Stability.PERMANENT_HARDWARE,
        ) {
            // A core that is offline has no cpufreq directory. The row only fails if no core can be read.
            val reads = (0 until cores).map { runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim() } }
            if (reads.none { it.isSuccess }) reads.first().getOrThrow()
            FieldValue.Ok(reads.joinToString(", ") { it.getOrDefault("unreadable") }, "kHz")
        },
    )
}

private fun fpSensorFields(context: Context): List<Field> = listRows(context, 
    "fp.sensors", context.getString(R.string.fp_sensors),
    "SensorManager.getSensorList(TYPE_ALL): getName(), getVendor(), getStringType(), getMaximumRange(), getResolution(), getPower()",
    Stability.PERMANENT_HARDWARE,
) {
    // The driver version is left out so that an OS update is less likely to change the hash.
    context.getSystemService(SensorManager::class.java).getSensorList(Sensor.TYPE_ALL).map {
        it.name to "${it.vendor}, ${it.stringType}, max range ${it.maximumRange}, resolution ${it.resolution}, power ${it.power} mA"
    }
}

private fun facingName(facing: Int?): String = when (facing) {
    CameraCharacteristics.LENS_FACING_FRONT -> "front"
    CameraCharacteristics.LENS_FACING_BACK -> "back"
    CameraCharacteristics.LENS_FACING_EXTERNAL -> "external"
    else -> "unknown"
}

// From API 29 some keys need the CAMERA permission (CameraCharacteristics.getKeysNeedingPermission()).
// The ones read here are documented as available without it. A missing key shows as null.
private fun fpCameraFields(context: Context): List<Field> = listRows(context, 
    "fp.cameras", context.getString(R.string.fp_cameras),
    "CameraManager.getCameraIdList(), getCameraCharacteristics(): LENS_FACING, SENSOR_ORIENTATION, " +
        "SENSOR_INFO_PIXEL_ARRAY_SIZE, SENSOR_INFO_PHYSICAL_SIZE, LENS_INFO_AVAILABLE_FOCAL_LENGTHS, INFO_SUPPORTED_HARDWARE_LEVEL, FLASH_INFO_AVAILABLE",
    Stability.PERMANENT_HARDWARE,
) {
    // The camera service is another process. A report against one fingerprinting library says the call can hang.
    withTimeout {
        val manager = context.getSystemService(CameraManager::class.java)
        manager.cameraIdList.map { id ->
            // One camera that cannot be read (external, or disabled by a work policy) must not hide the others.
            val c = try {
                manager.getCameraCharacteristics(id)
            } catch (e: Exception) {
                return@map "camera $id" to "unreadable: $e"
            }
            "camera $id" to "${facingName(c.get(CameraCharacteristics.LENS_FACING))}, " +
                "orientation ${c.get(CameraCharacteristics.SENSOR_ORIENTATION)}, " +
                "pixel array ${c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)}, " +
                "sensor ${c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)} mm, " +
                "focal lengths ${c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.joinToString("/")} mm, " +
                "hardware level ${c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)}, " +
                "flash ${c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)}"
        }
    }
}

// The full capabilities of each codec belong to the audio and media tab. A tracker keeps the hash.
private fun fpCodecFields(context: Context): List<Field> = listRows(context, 
    "fp.codecs", context.getString(R.string.fp_codecs),
    "MediaCodecList(ALL_CODECS).getCodecInfos(): getName(), isEncoder(), getSupportedTypes()", rows = false,
) {
    withTimeout {
        MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.map {
            it.name to "${if (it.isEncoder) "encoder" else "decoder"} ${it.supportedTypes.sorted().joinToString("/")}"
        }
    }
}

// The identifiers tab shows the descriptor of each input device. Fingerprinting code reads the name and vendor ID.
private fun fpInputFields(context: Context): List<Field> = listRows(context, 
    "fp.input.devices", context.getString(R.string.fp_input_devices),
    "InputDevice.getDeviceIds(), getDevice(): getName(), getVendorId(), getProductId(), getSources()",
    Stability.PERMANENT_HARDWARE,
) {
    InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).map {
        it.name to "vendor ${it.vendorId}, product ${it.productId}, sources 0x${Integer.toHexString(it.sources)}"
    }
}

private fun fpAudioFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val audio = context.getSystemService(AudioManager::class.java)
    return listOf(
        field("fp.audio.output_sample_rate", s(R.string.fp_audio_sample_rate), "AudioManager.getProperty(PROPERTY_OUTPUT_SAMPLE_RATE)") {
            audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.let { FieldValue.Ok(it, "Hz") }
        },
        field("fp.audio.frames_per_buffer", s(R.string.fp_audio_frames), "AudioManager.getProperty(PROPERTY_OUTPUT_FRAMES_PER_BUFFER)") {
            audio.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
        },
    ) +
        // The product name of a connected Bluetooth headset is its user-visible name. No Bluetooth permission is involved.
        listRows(context, 
            "fp.audio.devices", s(R.string.fp_audio_devices),
            "AudioManager.getDevices(GET_DEVICES_INPUTS | GET_DEVICES_OUTPUTS): getProductName(), getType(), isSink()",
            Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            audio.getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS).map { d: AudioDeviceInfo ->
                "${d.productName} (type ${d.type})" to if (d.isSink) "output" else "input"
            }.distinct()
        }
}

private fun healthName(health: Int): String = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "good"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
    BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over voltage"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "unspecified failure"
    BatteryManager.BATTERY_HEALTH_COLD -> "cold"
    else -> "unknown"
} + " ($health)"

/**
 * Battery values that change slowly. The design capacity is in the identifiers tab
 * (id.other.battery_design_capacity). Level, voltage and temperature belong to the battery tab.
 */
private fun fpBatteryFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    // A sticky broadcast: passing no receiver returns the last value and registers nothing.
    val sticky = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: error("no sticky ACTION_BATTERY_CHANGED broadcast")
    }
    val manager = context.getSystemService(BatteryManager::class.java)
    val source = "ACTION_BATTERY_CHANGED"
    return listOf(
        field("fp.battery.health", s(R.string.fp_battery_health), "$source, EXTRA_HEALTH", stability = Stability.USER_CHANGEABLE) {
            healthName(sticky.getOrThrow().getIntExtra(BatteryManager.EXTRA_HEALTH, -1))
        },
        field("fp.battery.technology", s(R.string.fp_battery_technology), "$source, EXTRA_TECHNOLOGY") {
            sticky.getOrThrow().getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        },
        field(
            "fp.battery.cycle_count", s(R.string.fp_battery_cycles), "$source, EXTRA_CYCLE_COUNT",
            stability = Stability.USER_CHANGEABLE, minSdk = 34,
        ) {
            val cycles = sticky.getOrThrow().getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
            if (cycles < 0) FieldValue.Unavailable(s(R.string.fp_not_reported)) else cycles
        },
        // Charge counter divided by the level estimates the present full capacity, which falls as
        // the battery ages. The unit is µAh in the reference. Some devices report another unit.
        field(
            "fp.battery.estimated_capacity", s(R.string.fp_battery_estimated),
            "BatteryManager.getIntProperty(BATTERY_PROPERTY_CHARGE_COUNTER) / (EXTRA_LEVEL / EXTRA_SCALE)",
            // No stability, so it stays out of the fingerprint lab: on a Galaxy Note9 the estimate moved
            // by tens of mAh between two runs minutes apart, which changed the hash for no real reason.
        ) {
            val counter = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            val level = sticky.getOrThrow().getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = sticky.getOrThrow().getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (counter <= 0 || level <= 0 || scale <= 0) {
                FieldValue.Unavailable(s(R.string.fp_not_reported))
            } else {
                FieldValue.Ok((counter.toLong() * scale / level / 1000).toString(), "mAh, from charge counter $counter at level $level/$scale")
            }
        },
    )
}

// The UUID of a removable volume is the file system's serial number. It stays the same until
// the card is formatted, and it is readable with no permission.
private fun fpStorageFields(context: Context): List<Field> = listRows(context, 
    "fp.storage.volumes", context.getString(R.string.fp_storage_volumes),
    "StorageManager.getStorageVolumes(): getDescription(), getUuid(), isPrimary(), isRemovable(), isEmulated(), getState()",
    Stability.USER_CHANGEABLE, sensitive = true,
) {
    context.getSystemService(StorageManager::class.java).storageVolumes.map {
        it.getDescription(context) to listOfNotNull(
            "UUID ${it.uuid ?: "none"}", "primary".takeIf { _ -> it.isPrimary }, "removable".takeIf { _ -> it.isRemovable },
            "emulated".takeIf { _ -> it.isEmulated }, it.state,
        ).joinToString(", ")
    }
}
