// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val LISTED = "listed"
private const val VIA = "EGL14 pbuffer context"

private fun limitRows(rows: List<GpuGlLimit>, idPrefix: String, label: (GpuGlLimit) -> String, call: String): List<Field> =
    rows.map { limit ->
        field("$idPrefix.${limit.id}", label(limit), "$VIA, $call(${limit.glName})", stability = Stability.PERMANENT_HARDWARE) {
            limit.value.getOrThrow().let { text -> if (limit.unit == null) text else FieldValue.Ok(text, limit.unit) }
        }
    }

/**
 * Rows for OpenGL ES and EGL, built from one read. When the read as a whole failed (a timeout, no
 * display), the fixed rows each show that failure and the list rows collapse to one Blocked row.
 */
internal fun gpuGlFields(context: Context, graphics: Result<GpuGraphics>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val gl = graphics.mapCatching { it.gl.getOrThrow() }
    val egl = graphics.mapCatching { it.egl.getOrThrow() }
    val out = ArrayList<Field>()

    out += field("gpu.gl.obtained", s(R.string.gpu_gl_obtained), "$VIA, eglCreateContext(EGL_CONTEXT_CLIENT_VERSION 3, then 2)") {
        gl.getOrThrow().obtained
    }
    out += field("gpu.gl.vendor", s(R.string.gpu_gl_vendor), "$VIA, GLES20.glGetString(GL_VENDOR)", stability = Stability.PERMANENT_HARDWARE) {
        gl.getOrThrow().vendor
    }
    out += field("gpu.gl.renderer", s(R.string.gpu_gl_renderer), "$VIA, GLES20.glGetString(GL_RENDERER)", stability = Stability.PERMANENT_HARDWARE) {
        gl.getOrThrow().renderer
    }
    // The version string carries the driver build, so it changes with driver updates.
    out += field("gpu.gl.version", s(R.string.gpu_gl_version), "$VIA, GLES20.glGetString(GL_VERSION)") { gl.getOrThrow().version }
    out += field("gpu.gl.glsl", s(R.string.gpu_gl_glsl), "$VIA, GLES20.glGetString(GL_SHADING_LANGUAGE_VERSION)") {
        gl.getOrThrow().shadingLanguage
    }

    // The extension list shows which driver and which optional features the GPU has.
    out += listRows(context, 
        "gpu.gl.extensions", s(R.string.gpu_gl_extensions), "$VIA, GLES20.glGetString(GL_EXTENSIONS)",
        stability = Stability.PERMANENT_HARDWARE,
    ) { gl.getOrThrow().extensions.map { it to LISTED } }

    val glOk = gl.getOrNull()
    if (glOk == null) {
        out += field("gpu.gl.limits", s(R.string.gpu_gl_limits), "$VIA, GLES20.glGetIntegerv, glGetFloatv") { gl.getOrThrow() }
        out += field("gpu.gl.precision", s(R.string.gpu_gl_precision_all), "$VIA, GLES20.glGetShaderPrecisionFormat") { gl.getOrThrow() }
    } else {
        out += limitRows(glOk.limits, "gpu.gl.limit", { s2(context, R.string.gpu_gl_limit_n, it.glName) }, "GLES20.glGet*v")
        out += limitRows(glOk.precision, "gpu.gl.precision", { s2(context, R.string.gpu_gl_precision_n, it.glName) }, "GLES20.glGetShaderPrecisionFormat")
    }
    out += field(
        "gpu.gl.compressed_formats", s(R.string.gpu_gl_compressed), "$VIA, GLES20.glGetIntegerv(GL_COMPRESSED_TEXTURE_FORMATS)",
        stability = Stability.PERMANENT_HARDWARE,
    ) {
        val formats = gl.getOrThrow().compressedFormats.getOrThrow()
        if (formats.isEmpty()) "none" else "${entryCount(context, formats.size)}: " + formats.joinToString(", ") { "0x" + Integer.toHexString(it).uppercase() }
    }

    out += field("gpu.egl.vendor", s(R.string.gpu_egl_vendor), "EGL14.eglQueryString(EGL_VENDOR)", stability = Stability.PERMANENT_HARDWARE) {
        egl.getOrThrow().vendor
    }
    out += field("gpu.egl.version", s(R.string.gpu_egl_version), "EGL14.eglQueryString(EGL_VERSION)") { egl.getOrThrow().version }
    out += listRows(context, 
        "gpu.egl.client_apis", s(R.string.gpu_egl_apis), "EGL14.eglQueryString(EGL_CLIENT_APIS)",
        stability = Stability.PERMANENT_HARDWARE,
    ) { egl.getOrThrow().clientApis.map { it to LISTED } }
    out += listRows(context, 
        "gpu.egl.extensions", s(R.string.gpu_egl_extensions), "EGL14.eglQueryString(EGL_EXTENSIONS)",
        stability = Stability.PERMANENT_HARDWARE,
    ) { egl.getOrThrow().extensions.map { it to LISTED } }
    out += field("gpu.egl.configs", s(R.string.gpu_egl_configs), "EGL14.eglGetConfigs, eglGetConfigAttrib", stability = Stability.PERMANENT_HARDWARE) {
        entryCount(context, egl.getOrThrow().configs.size)
    }
    egl.getOrNull()?.configs?.forEachIndexed { i, config ->
        out += field(
            "gpu.egl.config.$i", context.getString(R.string.gpu_egl_config_n, i, config.id), "EGL14.eglGetConfigAttrib",
            stability = Stability.PERMANENT_HARDWARE,
        ) { GpuLogic.eglConfigText(config.attrs) }
    }
    return out
}

private fun s2(context: Context, id: Int, arg: String) = context.getString(id, arg)
