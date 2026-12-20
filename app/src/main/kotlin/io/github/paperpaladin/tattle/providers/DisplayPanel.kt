// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the RoundedCorner positions are plain ints and are only passed on API 31 and later.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.graphics.Insets
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.RoundedCorner
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

internal fun rectText(r: Rect): String = "${r.left},${r.top} to ${r.right},${r.bottom}"

@RequiresApi(29)
internal fun insetsText(i: Insets): String = "left ${i.left}, top ${i.top}, right ${i.right}, bottom ${i.bottom}"

// A Path has no text form before API 34, so a path is summarised by the box that encloses it.
internal fun pathText(path: Path): String {
    if (path.isEmpty) return "empty path"
    val box = RectF().also { path.computeBounds(it, true) }
    val shape = if (path.isRect(null)) "rectangle" else "outline"
    return "$shape within ${trimNumber(box.left, 1)},${trimNumber(box.top, 1)} to " +
        "${trimNumber(box.right, 1)},${trimNumber(box.bottom, 1)}"
}

/**
 * Cutout, rounded corners and outline of the panel, read from the Display itself. These are in display
 * coordinates for the current rotation and need no window. The window-relative versions are in the
 * window metrics rows.
 */
internal fun DisplayRows.panel(): List<Field> {
    val hardware = Stability.PERMANENT_HARDWARE
    val noCutout = FieldValue.Unavailable(s(R.string.dp_no_cutout))
    val corners = listOf(
        Triple("top_left", R.string.dp_corner_top_left, RoundedCorner.POSITION_TOP_LEFT),
        Triple("top_right", R.string.dp_corner_top_right, RoundedCorner.POSITION_TOP_RIGHT),
        Triple("bottom_right", R.string.dp_corner_bottom_right, RoundedCorner.POSITION_BOTTOM_RIGHT),
        Triple("bottom_left", R.string.dp_corner_bottom_left, RoundedCorner.POSITION_BOTTOM_LEFT),
    )
    return listOf(
        // Display.getCutout() arrived in API 29. API 28 only exposes the cutout through a window's insets.
        row(
            "cutout.bounding_rects", R.string.dp_cutout_rects, "Display.getCutout().getBoundingRects()",
            minSdk = 29, stability = hardware,
        ) {
            val cutout = display.cutout ?: return@row noCutout
            cutout.boundingRects.map { rectText(it) }.ifEmpty { null }?.let { FieldValue.Ok(it.joinToString("\n"), "px") }
                ?: noCutout
        },
        row(
            "cutout.safe_insets", R.string.dp_cutout_safe_insets, "Display.getCutout().getSafeInset*()",
            minSdk = 29, stability = hardware,
        ) {
            val c = display.cutout ?: return@row noCutout
            px("left ${c.safeInsetLeft}, top ${c.safeInsetTop}, right ${c.safeInsetRight}, bottom ${c.safeInsetBottom}")
        },
        row(
            "cutout.waterfall_insets", R.string.dp_cutout_waterfall, "Display.getCutout().getWaterfallInsets()",
            minSdk = 30, stability = hardware,
        ) { display.cutout?.let { px(insetsText(it.waterfallInsets)) } ?: noCutout },
        row(
            "cutout.path", R.string.dp_cutout_path, "Display.getCutout().getCutoutPath()",
            minSdk = 31, stability = hardware,
        ) {
            val cutout = display.cutout ?: return@row noCutout
            cutout.cutoutPath?.let { px(pathText(it)) } ?: FieldValue.Unavailable(s(R.string.dp_no_cutout_path))
        },
    ) + corners.map { (name, label, position) ->
        row("corner.$name", label, "Display.getRoundedCorner()", minSdk = 31, stability = hardware) {
            display.getRoundedCorner(position)?.let { px("radius ${it.radius}, centre ${it.center.x},${it.center.y}") }
                ?: FieldValue.Unavailable(s(R.string.dp_no_rounded_corner))
        }
    } + row("shape", R.string.dp_shape, "Display.getShape().getPath()", minSdk = 34, stability = hardware) {
        px(pathText(display.shape.path))
    }
}

/**
 * Display.getDeviceProductInfo(), API 31: the EDID identity of the panel or of the device directly
 * connected on the display chain. For an external monitor this names its maker and model, which is
 * the same for every unit of that model. The reference lists no serial number getter.
 */
internal fun DisplayRows.productInfo(): List<Field> {
    val hardware = Stability.PERMANENT_HARDWARE
    val none = FieldValue.Unavailable(s(R.string.dp_no_product_info))
    val notReported = FieldValue.Unavailable(s(R.string.dp_not_reported))
    fun year(value: Int): Any = if (value < 0) notReported else value
    return listOf(
        row("product.name", R.string.dp_product_name, "Display.getDeviceProductInfo().getName()", 31, hardware) {
            val info = display.deviceProductInfo ?: return@row none
            info.name ?: notReported
        },
        row(
            "product.manufacturer_pnp_id", R.string.dp_product_pnp_id,
            "Display.getDeviceProductInfo().getManufacturerPnpId()", 31, hardware,
        ) { display.deviceProductInfo?.manufacturerPnpId ?: none },
        row("product.product_id", R.string.dp_product_id, "Display.getDeviceProductInfo().getProductId()", 31, hardware) {
            display.deviceProductInfo?.productId ?: none
        },
        row("product.model_year", R.string.dp_product_model_year, "Display.getDeviceProductInfo().getModelYear()", 31, hardware) {
            display.deviceProductInfo?.let { year(it.modelYear) } ?: none
        },
        row(
            "product.manufacture_year", R.string.dp_product_manufacture_year,
            "Display.getDeviceProductInfo().getManufactureYear()", 31, hardware,
        ) { display.deviceProductInfo?.let { year(it.manufactureYear) } ?: none },
        row(
            "product.manufacture_week", R.string.dp_product_manufacture_week,
            "Display.getDeviceProductInfo().getManufactureWeek()", 31, hardware,
        ) { display.deviceProductInfo?.let { year(it.manufactureWeek) } ?: none },
        row(
            "product.connection_to_sink", R.string.dp_product_connection,
            "Display.getDeviceProductInfo().getConnectionToSinkType()", 31, hardware,
        ) { display.deviceProductInfo?.let { connectionToSinkName(it.connectionToSinkType) } ?: none },
        row(
            "product.video_input_type", R.string.dp_product_video_input,
            "Display.getDeviceProductInfo().getVideoInputType()", 37, hardware,
        ) { display.deviceProductInfo?.let { videoInputTypeName(it.videoInputType) } ?: none },
        row(
            "product.edid_version", R.string.dp_product_edid_version,
            "Display.getDeviceProductInfo().getEdidStructureMetadata()", 37, hardware,
        ) {
            val info = display.deviceProductInfo ?: return@row none
            info.edidStructureMetadata?.let { "${it.version}.${it.revision}" } ?: notReported
        },
    )
}
