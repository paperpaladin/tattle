// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File

/**
 * The GPU related system features and the required OpenGL ES version. The feature constants
 * are used as literals. Since levels in api-versions.xml for android-37.2: FEATURE_VULKAN_HARDWARE_LEVEL
 * and _VERSION 24, FEATURE_VULKAN_HARDWARE_COMPUTE 26, FEATURE_VULKAN_DEQP_LEVEL 30,
 * FEATURE_OPENGLES_DEQP_LEVEL 31. The strings work on every API level; an older system just does not declare them.
 */
private enum class Kind { VULKAN_VERSION, LEVEL, COMPUTE, DEQP }

private val gpuFeatures = listOf(
    Triple("android.hardware.vulkan.level", R.string.gpu_feat_vk_level, Kind.LEVEL),
    Triple("android.hardware.vulkan.version", R.string.gpu_feat_vk_version, Kind.VULKAN_VERSION),
    Triple("android.hardware.vulkan.compute", R.string.gpu_feat_vk_compute, Kind.COMPUTE),
    Triple("android.software.vulkan.deqp.level", R.string.gpu_feat_vk_deqp, Kind.DEQP),
    Triple("android.software.opengles.deqp.level", R.string.gpu_feat_gl_deqp, Kind.DEQP),
)

internal fun gpuFeatureFields(context: Context): List<Field> {
    val declared = runCatching { context.packageManager.systemAvailableFeatures.filter { it.name != null }.associateBy { it.name } }
    val out = ArrayList<Field>()
    for ((name, label, kind) in gpuFeatures) {
        out += field("gpu.feature.$name", context.getString(label), "PackageManager.getSystemAvailableFeatures(), FeatureInfo.version of $name",
            stability = Stability.PERMANENT_HARDWARE) {
            val info = declared.getOrThrow()[name]
            if (info == null) {
                "not declared by this device"
            } else {
                val v = info.version
                val decoded = when (kind) {
                    Kind.VULKAN_VERSION -> "Vulkan ${GpuLogic.vulkanFeatureVersion(v)}"
                    Kind.LEVEL -> "level $v"
                    Kind.COMPUTE -> "declared, version value $v"
                    Kind.DEQP -> "passed dEQP of ${GpuLogic.deqpLevelText(v, context.getString(R.string.gpu_not_a_date))}"
                }
                "$decoded (raw version ${GpuLogic.hex(v.toLong() and 0xFFFFFFFFL)})"
            }
        }
    }
    out += field(
        "gpu.gl.required_version", context.getString(R.string.gpu_gl_required), "ActivityManager.getDeviceConfigurationInfo().reqGlEsVersion",
        stability = Stability.PERMANENT_HARDWARE,
    ) {
        val req = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).deviceConfigurationInfo.reqGlEsVersion
        "${GpuLogic.glEsVersionText(req)} (raw ${GpuLogic.hex(req.toLong() and 0xFFFFFFFFL)})"
    }
    return out
}

private val angleProperties = listOf("ro.hardware.egl", "ro.gfx.angle.supported", "persist.graphics.egl")
private val angleSettings = listOf("angle_gl_driver_all_angle", "angle_gl_driver_selection_pkgs", "angle_gl_driver_selection_values")
private val angleLibraries = listOf(
    "/system/lib64/libEGL_angle.so", "/system/lib/libEGL_angle.so", "/vendor/lib64/egl/libEGL_angle.so",
    "/vendor/lib/egl/libEGL_angle.so", "/system/lib64/libGLESv2_angle.so", "/vendor/lib64/egl/libGLESv2_angle.so",
)

/** ANGLE is Google's OpenGL ES layer over Vulkan. These rows show whether this device uses it, and what selects it. */
@SuppressLint("QueryPermissionsNeeded")
internal fun gpuAngleFields(context: Context, graphics: Result<GpuGraphics>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val out = ArrayList<Field>()
    out += field("gpu.angle.renderer", s(R.string.gpu_angle_renderer), "GLES20.glGetString(GL_RENDERER) contains \"ANGLE\"") {
        val renderer = graphics.getOrThrow().gl.getOrThrow().renderer
        if (GpuLogic.isAngleRenderer(renderer)) "yes: the OpenGL ES renderer is ANGLE ($renderer)" else "no: the renderer name does not mention ANGLE ($renderer)"
    }
    for (name in angleProperties) {
        out += field("gpu.angle.prop.$name", context.getString(R.string.gpu_angle_prop_n, name), "getprop $name") {
            val process = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
            val value = process.inputStream.bufferedReader().use { it.readText() }.trim()
            process.waitFor()
            value.ifEmpty { FieldValue.Unavailable(s(R.string.gpu_not_set_or_hidden)) }
        }
    }
    for (key in angleSettings) {
        // Not in the public Settings.Global; these are hidden keys, and a null may be "not set" or "hidden from this app".
        out += field("gpu.angle.setting.$key", context.getString(R.string.gpu_angle_setting_n, key), "Settings.Global.getString(\"$key\")") {
            Settings.Global.getString(context.contentResolver, key) ?: FieldValue.Unavailable(s(R.string.gpu_not_set_or_hidden))
        }
    }
    val access = Access.NormalPermission("android.permission.QUERY_ALL_PACKAGES")
    out += field("gpu.angle.package", s(R.string.gpu_angle_package), "PackageManager.getInstalledPackages(0), names containing \"angle\"", access) {
        val found = context.packageManager.getInstalledPackages(0).filter { it.packageName.contains("angle", ignoreCase = true) }
        if (found.isEmpty()) "no installed package has \"angle\" in its name" else found.joinToString(", ") { "${it.packageName} ${it.versionName}" }
    }
    out += field("gpu.angle.package.com_android_angle", s(R.string.gpu_angle_package_system), "PackageManager.getPackageInfo(\"com.android.angle\", 0)") {
        try {
            val info = context.packageManager.getPackageInfo("com.android.angle", 0)
            "installed, version ${info.versionName}"
        } catch (e: PackageManager.NameNotFoundException) {
            // A name that is missing is an answer, not a failure of the read.
            "not visible to this app (not installed, or hidden by package visibility)"
        }
    }
    out += field("gpu.angle.libraries", s(R.string.gpu_angle_libraries), "File.exists() on the usual ANGLE library paths") {
        val present = angleLibraries.filter { File(it).exists() }
        if (present.isEmpty()) "none found (a missing file and one hidden by SELinux look the same)" else present.joinToString(", ")
    }
    return out
}
