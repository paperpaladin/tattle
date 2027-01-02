// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import androidx.compose.ui.platform.LocalDensity
import android.content.Context
import android.media.Spatializer
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.content.pm.PackageManager
import io.github.paperpaladin.tattle.providers.codecIsSoftwareByName
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.media.MediaCodecList
import android.hardware.SensorManager
import android.hardware.Sensor
import android.app.ActivityManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// Pure helpers, for tests.

/** The refresh rates offered at the current resolution, lowest first, rounded to whole hertz and without repeats. */
internal fun refreshRates(modes: List<Triple<Int, Int, Float>>, width: Int, height: Int): List<Int> =
    modes.filter { it.first == width && it.second == height }.map { Math.round(it.third) }.filter { it > 0 }.distinct().sorted()

internal fun hdrName(type: Int): String = when (type) {
    1 -> "Dolby Vision"
    2 -> "HDR10"
    3 -> "HLG"
    4 -> "HDR10+"
    else -> "type $type"
}

/** A number from a row the section already read, or null when the row is missing or holds no value. */
internal fun fieldNumber(fields: List<Field>, id: String): Double? =
    (fields.firstOrNull { it.id == id }?.value as? FieldValue.Ok)?.text?.trim()?.toDoubleOrNull()

/** true or false from a row the section already read, or null when the row holds no answer. */
internal fun fieldFlag(fields: List<Field>, id: String): Boolean? =
    when ((fields.firstOrNull { it.id == id }?.value as? FieldValue.Ok)?.text?.trim()) {
        "true" -> true
        "false" -> false
        else -> null
    }

/** PowerProfile's own placeholder: an OEM that left it gives 1000 mAh, which is no real phone's battery. */
internal const val PLACEHOLDER_DESIGN_MAH = 1000.0

private fun gib(bytes: Long) = String.format(Locale.ROOT, "%.1f GiB", bytes / 1073741824.0)
private fun gb(bytes: Long) = String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)

@Composable
private fun DiagramColumn(note: Int, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        content()
        Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A labelled bar, filled to [fraction], with a line of text under it. */
@Composable
private fun UsageBar(label: String, fraction: Float, detail: String) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $detail" }) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Box(Modifier.fillMaxWidth().height(14.dp).padding(vertical = 2.dp).border(1.5.dp, scheme.primary, RoundedCornerShape(5.dp))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(scheme.primary, RoundedCornerShape(5.dp)))
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

/** The display's refresh rates at its current resolution as bars, the one in use filled, and its HDR types. */
@Suppress("DEPRECATION") // Display.getHdrCapabilities: the one call that gives HDR types on every version from 26.
@Composable
internal fun DisplayDiagram() {
    val display: Display = LocalView.current.display ?: return
    val mode = display.mode
    val rates = remember(mode.modeId) {
        refreshRates(display.supportedModes.map { Triple(it.physicalWidth, it.physicalHeight, it.refreshRate) }, mode.physicalWidth, mode.physicalHeight)
    }
    val hdr = remember(mode.modeId) { runCatching { display.hdrCapabilities?.supportedHdrTypes?.map(::hdrName)?.distinct() }.getOrNull().orEmpty() }
    if (rates.isEmpty()) return
    val now = Math.round(mode.refreshRate)
    val top = rates.max().toFloat()
    val scheme = MaterialTheme.colorScheme
    DiagramColumn(R.string.diagram_display_note) {
        Text(stringResource(R.string.diagram_display_rates), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().height(96.dp * maxOf(1f, LocalDensity.current.fontScale)), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            rates.forEach { hz ->
                // Shared out evenly, but no wider than 64 dp, so one or two rates do not become slabs.
                Column(Modifier.weight(1f, fill = false).widthIn(max = 64.dp).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    val bar = Modifier.fillMaxWidth().fillMaxHeight(0.25f + 0.55f * hz / top).border(1.5.dp, scheme.primary, RoundedCornerShape(6.dp))
                    Box(if (hz == now) bar.background(scheme.primary, RoundedCornerShape(6.dp)) else bar)
                    Text("$hz Hz", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Text(
            if (hdr.isEmpty()) stringResource(R.string.diagram_display_no_hdr) else stringResource(R.string.diagram_display_hdr, hdr.joinToString(", ")),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private class MemoryUse(val ramTotal: Long, val ramFree: Long, val swapTotal: Long?, val swapFree: Long?, val diskTotal: Long, val diskFree: Long)

/** RAM, swap and the data partition as bars, filled as far as each is used. */
@Composable
internal fun MemoryDiagram() {
    val context = LocalContext.current
    val use by produceState<MemoryUse?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
                val meminfo = runCatching { File("/proc/meminfo").readLines() }.getOrDefault(emptyList())
                fun kb(key: String) = meminfo.firstOrNull { it.startsWith("$key:") }?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()?.times(1024)
                val disk = StatFs(Environment.getDataDirectory().path)
                MemoryUse(info.totalMem, info.availMem, kb("SwapTotal"), kb("SwapFree"), disk.totalBytes, disk.availableBytes)
            }.getOrNull()
        }
    }
    val m = use ?: return
    DiagramColumn(R.string.diagram_memory_note) {
        if (m.ramTotal > 0) {
            UsageBar(stringResource(R.string.diagram_memory_ram), (m.ramTotal - m.ramFree).toFloat() / m.ramTotal, stringResource(R.string.diagram_used_of, gib(m.ramTotal - m.ramFree), gib(m.ramTotal)))
        }
        if (m.swapTotal != null && m.swapFree != null && m.swapTotal > 0) {
            UsageBar(stringResource(R.string.diagram_memory_swap), (m.swapTotal - m.swapFree).toFloat() / m.swapTotal, stringResource(R.string.diagram_used_of, gib(m.swapTotal - m.swapFree), gib(m.swapTotal)))
        }
        if (m.diskTotal > 0) {
            UsageBar(stringResource(R.string.diagram_memory_storage), (m.diskTotal - m.diskFree).toFloat() / m.diskTotal, stringResource(R.string.diagram_used_of, gb(m.diskTotal - m.diskFree), gb(m.diskTotal)))
        }
    }
}

/** The battery's design capacity against today's rough estimate, from the rows the section already read. */
@Composable
internal fun BatteryDiagram(fields: List<Field>) {
    val design = fieldNumber(fields, "battery.design_capacity")?.takeIf { it > 0 && it != PLACEHOLDER_DESIGN_MAH } ?: return
    val estimate = fieldNumber(fields, "battery.estimated_capacity")?.takeIf { it > 0 } ?: return
    val share = estimate / design
    DiagramColumn(R.string.diagram_battery_note) {
        UsageBar(stringResource(R.string.diagram_battery_design), 1f, String.format(Locale.ROOT, "%.0f mAh", design))
        UsageBar(
            stringResource(R.string.diagram_battery_now), share.toFloat(),
            stringResource(R.string.diagram_battery_now_value, String.format(Locale.ROOT, "%.0f", estimate), String.format(Locale.ROOT, "%.0f", share * 100)),
        )
    }
}

/** The Wi-Fi bands on a line, filled where the chip says yes, outlined where it says no, dashed where it does not say. */
@Composable
internal fun WifiBandsDiagram(fields: List<Field>) {
    val bands = listOf("2.4" to "band_24", "5" to "band_5", "6" to "band_6", "60" to "band_60").map { (name, key) -> name to fieldFlag(fields, "wifi.support.$key") }
    if (bands.all { it.second == null }) return
    val scheme = MaterialTheme.colorScheme
    DiagramColumn(R.string.diagram_wifi_note) {
        Text(stringResource(R.string.diagram_wifi_title), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bands.forEach { (name, yes) ->
                val word = stringResource(when (yes) { true -> R.string.diagram_wifi_yes; false -> R.string.diagram_wifi_no; null -> R.string.diagram_wifi_unknown })
                StateBox("$name GHz", word, yes, Modifier.weight(1f))
            }
        }
    }
}

/** Three boxes to a row, or two with large text, so a word such as Barometer is never broken in the middle. */
@Composable
private fun gridColumns(): Int = if (LocalDensity.current.fontScale > 1.3f) 2 else 3

/**
 * A box in three states: filled for yes, outlined for no, grey outline for not reported. The colour is never the only
 * sign: the second line says the state in words.
 */
@Composable
private fun StateBox(title: String, word: String, yes: Boolean?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.border(1.5.dp, if (yes == null) scheme.outline else scheme.primary, shape)
            .then(if (yes == true) Modifier.background(scheme.primary, shape) else Modifier)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$title: $word" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (yes == true) scheme.onPrimary else scheme.onSurface, textAlign = TextAlign.Center)
        Text(word, style = MaterialTheme.typography.labelSmall, color = if (yes == true) scheme.onPrimary else scheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** How a phone handles one format in one direction. */
internal enum class CodecSupport { HARDWARE, SOFTWARE, NONE }

/** The video formats the drawing asks about, with the names people know them by. */
internal val DIAGRAM_VIDEO_FORMATS = listOf("video/avc" to "H.264", "video/hevc" to "HEVC", "video/x-vnd.on2.vp9" to "VP9", "video/av01" to "AV1")

/** Pure, for tests: hardware if any hardware codec has the format, else software if any codec has it, else none. */
internal fun codecSupport(codecs: List<Triple<String, Boolean, Boolean>>, mime: String, encoder: Boolean): CodecSupport {
    val matching = codecs.filter { it.first.equals(mime, ignoreCase = true) && it.second == encoder }
    return when {
        matching.any { it.third } -> CodecSupport.HARDWARE
        matching.isNotEmpty() -> CodecSupport.SOFTWARE
        else -> CodecSupport.NONE
    }
}

/** Each common video format, played and recorded: by the chip (hardware), by the processor (software), or not at all. */
@Composable
internal fun CodecDiagram() {
    val codecs by produceState<List<Triple<String, Boolean, Boolean>>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.flatMap { info ->
                    val hardware = if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !codecIsSoftwareByName(info.name)
                    info.supportedTypes.map { Triple(it, info.isEncoder, hardware) }
                }
            }.getOrNull()
        }
    }
    val all = codecs?.takeIf { it.isNotEmpty() } ?: return
    val words = mapOf(
        CodecSupport.HARDWARE to stringResource(R.string.diagram_codec_hardware),
        CodecSupport.SOFTWARE to stringResource(R.string.diagram_codec_software),
        CodecSupport.NONE to stringResource(R.string.diagram_codec_none),
    )
    DiagramColumn(R.string.diagram_codec_note) {
        listOf(false to R.string.diagram_codec_play, true to R.string.diagram_codec_record).forEach { (encoder, title) ->
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DIAGRAM_VIDEO_FORMATS.forEach { (mime, name) ->
                    val support = codecSupport(all, mime, encoder)
                    // Software counts as a yes, drawn outlined: it works, at a cost in battery and heat.
                    StateBox(name, words.getValue(support), if (support == CodecSupport.HARDWARE) true else if (support == CodecSupport.NONE) null else false, Modifier.weight(1f))
                }
            }
        }
    }
}

/** The common sensor types, in the order a person would look for them. Hinge angle is only asked about on Android 11 and later. */
private fun diagramSensors(): List<Pair<Int, Int>> = listOfNotNull(
    Sensor.TYPE_ACCELEROMETER to R.string.diagram_sensor_accelerometer,
    Sensor.TYPE_GYROSCOPE to R.string.diagram_sensor_gyroscope,
    Sensor.TYPE_MAGNETIC_FIELD to R.string.diagram_sensor_compass,
    Sensor.TYPE_PROXIMITY to R.string.diagram_sensor_proximity,
    Sensor.TYPE_LIGHT to R.string.diagram_sensor_light,
    Sensor.TYPE_PRESSURE to R.string.diagram_sensor_barometer,
    Sensor.TYPE_STEP_COUNTER to R.string.diagram_sensor_steps,
    Sensor.TYPE_HEART_RATE to R.string.diagram_sensor_heart,
    Sensor.TYPE_AMBIENT_TEMPERATURE to R.string.diagram_sensor_temperature,
    Sensor.TYPE_RELATIVE_HUMIDITY to R.string.diagram_sensor_humidity,
    if (Build.VERSION.SDK_INT >= 30) Sensor.TYPE_HINGE_ANGLE to R.string.diagram_sensor_hinge else null,
)

/** Which of the common sensors this phone lists, as filled or outlined boxes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SensorDiagram() {
    val context = LocalContext.current
    val present by produceState<Set<Int>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val m = context.getSystemService(SensorManager::class.java)
                diagramSensors().map { it.first }.filter { m.getDefaultSensor(it) != null }.toSet()
            }.getOrNull()
        }
    }
    val have = present ?: return
    val yes = stringResource(R.string.diagram_sensor_yes)
    val no = stringResource(R.string.diagram_sensor_no)
    DiagramColumn(R.string.diagram_sensor_note) {
        Text(stringResource(R.string.diagram_sensor_title), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = gridColumns()) {
            diagramSensors().forEach { (type, label) ->
                val on = type in have
                StateBox(stringResource(label), if (on) yes else no, on, Modifier.weight(1f))
            }
        }
    }
}

/** Pure, for tests: Vulkan's packed version (major << 22 | minor << 12) for 1.x. */
internal fun vulkanVersion(minor: Int): Int = (1 shl 22) or (minor shl 12)

/** Pure, for tests: whether OpenGL ES [major].[minor] is covered by reqGlEsVersion, which packs major << 16 | minor. */
internal fun glEsCovers(reqGlEsVersion: Int, major: Int, minor: Int): Boolean = reqGlEsVersion >= (major shl 16 or minor)

/** A titled grid of yes or no boxes, three to a row. A null answer is drawn grey as not reported. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeatureGrid(title: Int, note: Int, items: List<Pair<String, Boolean?>>) {
    val yes = stringResource(R.string.diagram_sensor_yes)
    val no = stringResource(R.string.diagram_sensor_no)
    val unknown = stringResource(R.string.diagram_wifi_unknown)
    DiagramColumn(note) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = gridColumns()) {
            items.forEach { (label, on) -> StateBox(label, when (on) { true -> yes; false -> no; null -> unknown }, on, Modifier.weight(1f)) }
        }
    }
}

/** Reads a grid's answers off the main thread; nothing is drawn until they are in, or if the read fails. */
@Composable
private fun rememberAnswers(read: (Context) -> List<Pair<String, Boolean?>>): List<Pair<String, Boolean?>>? {
    val context = LocalContext.current
    val answers by produceState<List<Pair<String, Boolean?>>?>(null) { value = withContext(Dispatchers.IO) { runCatching { read(context) }.getOrNull() } }
    return answers
}

/** The OpenGL ES and Vulkan versions the GPU declares, oldest first. */
@Composable
internal fun GpuDiagram() {
    val answers = rememberAnswers { context ->
        val pm = context.packageManager
        val gl = context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion
        listOf(2 to 0, 3 to 0, 3 to 1, 3 to 2).map { (major, minor) -> "OpenGL ES $major.$minor" to glEsCovers(gl, major, minor) } +
            (0..4).map { minor -> "Vulkan 1.$minor" to pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, vulkanVersion(minor)) }
    } ?: return
    FeatureGrid(R.string.diagram_gpu_title, R.string.diagram_gpu_note, answers)
}

/** Built-in speaker and earpiece, and the audio features the phone declares. */
@Composable
internal fun AudioDiagram() {
    val labels = listOf(
        R.string.diagram_audio_speaker, R.string.diagram_audio_earpiece, R.string.diagram_audio_microphone,
        R.string.diagram_audio_low_latency, R.string.diagram_audio_pro, R.string.diagram_audio_midi, R.string.diagram_audio_spatial,
    ).map { stringResource(it) }
    val answers = rememberAnswers { context ->
        val pm = context.packageManager
        val am = context.getSystemService(AudioManager::class.java)
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        val spatial: Boolean? = if (Build.VERSION.SDK_INT >= 32) am.spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE else null
        labels.zip(
            listOf(
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER in outputs, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE in outputs,
                pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE), pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY),
                pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO), pm.hasSystemFeature(PackageManager.FEATURE_MIDI), spatial,
            ),
        )
    } ?: return
    FeatureGrid(R.string.diagram_audio_title, R.string.diagram_audio_note, answers)
}

/** The radios the phone declares. Wi-Fi RTT did not exist before Android 9, so there it is not reported. */
@Composable
internal fun RadioDiagram() {
    val tapToPay = stringResource(R.string.diagram_radio_hce)
    val wifiDistance = stringResource(R.string.diagram_radio_rtt)
    val infrared = stringResource(R.string.diagram_radio_ir)
    val answers = rememberAnswers { context ->
        val pm = context.packageManager
        fun has(name: String) = pm.hasSystemFeature(name)
        listOf(
            "Bluetooth" to has(PackageManager.FEATURE_BLUETOOTH),
            "Bluetooth LE" to has(PackageManager.FEATURE_BLUETOOTH_LE),
            "NFC" to has(PackageManager.FEATURE_NFC),
            tapToPay to has(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION),
            // The constant is public from API 34, but it is a string copied in at build time, and phones with UWB
            // declared the feature before then, so it is asked on every version, as the UWB row below does.
            @Suppress("InlinedApi") ("UWB" to has(PackageManager.FEATURE_UWB)),
            "GPS" to has(PackageManager.FEATURE_LOCATION_GPS),
            infrared to has(PackageManager.FEATURE_CONSUMER_IR),
            "Wi-Fi Direct" to has(PackageManager.FEATURE_WIFI_DIRECT),
            "Wi-Fi Aware" to has(PackageManager.FEATURE_WIFI_AWARE),
            wifiDistance to if (Build.VERSION.SDK_INT >= 28) has(PackageManager.FEATURE_WIFI_RTT) else null,
        )
    } ?: return
    FeatureGrid(R.string.diagram_radio_title, R.string.diagram_radio_note, answers)
}
