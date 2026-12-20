// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLES30

// OpenGL ES and EGL without anything on screen: a context bound to a 1x1 pbuffer, made current
// on the calling thread. No permission is involved. FingerprintGl.kt keeps its own, smaller
// read for the fp.gl.* rows; this one is the full inventory.

/** One EGL config, as the numbers EGL reports for it. */
internal class GpuEglConfig(val id: Int, val attrs: Map<String, Int>)

internal class GpuEglInfo(
    val vendor: String?,
    val version: String?,
    val clientApis: List<String>,
    val extensions: List<String>,
    val configs: List<GpuEglConfig>,
)

/** One GL limit. `value` is the text, or the reason it could not be read. */
internal class GpuGlLimit(val id: String, val glName: String, val value: Result<String>, val unit: String?)

internal class GpuGlInfo(
    val obtained: String,
    val vendor: String?,
    val renderer: String?,
    val version: String?,
    val shadingLanguage: String?,
    val extensions: List<String>,
    val limits: List<GpuGlLimit>,
    val compressedFormats: Result<List<Int>>,
    val precision: List<GpuGlLimit>,
)

/** EGL and GL are read in one session, and either half can fail without losing the other. */
internal class GpuGraphics(val egl: Result<GpuEglInfo>, val gl: Result<GpuGlInfo>)

private fun hexError(): String = "EGL error 0x${Integer.toHexString(EGL14.eglGetError())}"

private val eglAttributes = listOf(
    "RED_SIZE" to EGL14.EGL_RED_SIZE, "GREEN_SIZE" to EGL14.EGL_GREEN_SIZE, "BLUE_SIZE" to EGL14.EGL_BLUE_SIZE,
    "ALPHA_SIZE" to EGL14.EGL_ALPHA_SIZE, "DEPTH_SIZE" to EGL14.EGL_DEPTH_SIZE, "STENCIL_SIZE" to EGL14.EGL_STENCIL_SIZE,
    "SAMPLES" to EGL14.EGL_SAMPLES, "SAMPLE_BUFFERS" to EGL14.EGL_SAMPLE_BUFFERS,
    "RENDERABLE_TYPE" to EGL14.EGL_RENDERABLE_TYPE, "SURFACE_TYPE" to EGL14.EGL_SURFACE_TYPE,
    "CONFIG_ID" to EGL14.EGL_CONFIG_ID,
)

private fun readEgl(display: EGLDisplay): GpuEglInfo {
    val count = IntArray(1)
    check(EGL14.eglGetConfigs(display, null, 0, 0, count, 0)) { "eglGetConfigs failed, ${hexError()}" }
    val configs = arrayOfNulls<EGLConfig>(count[0])
    check(EGL14.eglGetConfigs(display, configs, 0, configs.size, count, 0)) { "eglGetConfigs failed, ${hexError()}" }
    val value = IntArray(1)
    val rows = configs.take(count[0]).map { config ->
        val attrs = LinkedHashMap<String, Int>()
        for ((name, key) in eglAttributes) {
            if (EGL14.eglGetConfigAttrib(display, config, key, value, 0)) attrs[name] = value[0]
        }
        GpuEglConfig(attrs["CONFIG_ID"] ?: 0, attrs)
    }
    return GpuEglInfo(
        EGL14.eglQueryString(display, EGL14.EGL_VENDOR),
        EGL14.eglQueryString(display, EGL14.EGL_VERSION),
        GpuLogic.splitExtensions(EGL14.eglQueryString(display, EGL14.EGL_CLIENT_APIS)),
        GpuLogic.splitExtensions(EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS)),
        rows,
    )
}

/** What the limits table below reads. `es3` entries need an ES 3 context. */
private class Limit(val id: String, val name: String, val pname: Int, val count: Int, val float: Boolean, val unit: String?, val es3: Boolean)

private val limitTable = listOf(
    Limit("max_texture_size", "GL_MAX_TEXTURE_SIZE", GLES20.GL_MAX_TEXTURE_SIZE, 1, false, "px", false),
    Limit("max_viewport_dims", "GL_MAX_VIEWPORT_DIMS", GLES20.GL_MAX_VIEWPORT_DIMS, 2, false, "px", false),
    Limit("max_renderbuffer_size", "GL_MAX_RENDERBUFFER_SIZE", GLES20.GL_MAX_RENDERBUFFER_SIZE, 1, false, "px", false),
    Limit("max_cube_map_texture_size", "GL_MAX_CUBE_MAP_TEXTURE_SIZE", GLES20.GL_MAX_CUBE_MAP_TEXTURE_SIZE, 1, false, "px", false),
    Limit("max_vertex_attribs", "GL_MAX_VERTEX_ATTRIBS", GLES20.GL_MAX_VERTEX_ATTRIBS, 1, false, null, false),
    Limit("max_texture_image_units", "GL_MAX_TEXTURE_IMAGE_UNITS", GLES20.GL_MAX_TEXTURE_IMAGE_UNITS, 1, false, null, false),
    Limit("max_vertex_texture_image_units", "GL_MAX_VERTEX_TEXTURE_IMAGE_UNITS", GLES20.GL_MAX_VERTEX_TEXTURE_IMAGE_UNITS, 1, false, null, false),
    Limit("max_combined_texture_image_units", "GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS", GLES20.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS, 1, false, null, false),
    Limit("max_varying_vectors", "GL_MAX_VARYING_VECTORS", GLES20.GL_MAX_VARYING_VECTORS, 1, false, "vectors", false),
    Limit("max_vertex_uniform_vectors", "GL_MAX_VERTEX_UNIFORM_VECTORS", GLES20.GL_MAX_VERTEX_UNIFORM_VECTORS, 1, false, "vectors", false),
    Limit("max_fragment_uniform_vectors", "GL_MAX_FRAGMENT_UNIFORM_VECTORS", GLES20.GL_MAX_FRAGMENT_UNIFORM_VECTORS, 1, false, "vectors", false),
    Limit("aliased_line_width_range", "GL_ALIASED_LINE_WIDTH_RANGE", GLES20.GL_ALIASED_LINE_WIDTH_RANGE, 2, true, "px", false),
    Limit("aliased_point_size_range", "GL_ALIASED_POINT_SIZE_RANGE", GLES20.GL_ALIASED_POINT_SIZE_RANGE, 2, true, "px", false),
    Limit("max_3d_texture_size", "GL_MAX_3D_TEXTURE_SIZE", GLES30.GL_MAX_3D_TEXTURE_SIZE, 1, false, "px", true),
    Limit("max_array_texture_layers", "GL_MAX_ARRAY_TEXTURE_LAYERS", GLES30.GL_MAX_ARRAY_TEXTURE_LAYERS, 1, false, "layers", true),
    Limit("max_draw_buffers", "GL_MAX_DRAW_BUFFERS", GLES30.GL_MAX_DRAW_BUFFERS, 1, false, null, true),
    Limit("max_color_attachments", "GL_MAX_COLOR_ATTACHMENTS", GLES30.GL_MAX_COLOR_ATTACHMENTS, 1, false, null, true),
    Limit("max_samples", "GL_MAX_SAMPLES", GLES30.GL_MAX_SAMPLES, 1, false, null, true),
    Limit("max_uniform_buffer_bindings", "GL_MAX_UNIFORM_BUFFER_BINDINGS", GLES30.GL_MAX_UNIFORM_BUFFER_BINDINGS, 1, false, null, true),
    Limit("max_uniform_block_size", "GL_MAX_UNIFORM_BLOCK_SIZE", GLES30.GL_MAX_UNIFORM_BLOCK_SIZE, 1, false, "bytes", true),
    Limit("max_texture_lod_bias", "GL_MAX_TEXTURE_LOD_BIAS", GLES30.GL_MAX_TEXTURE_LOD_BIAS, 1, true, null, true),
)

private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF

private fun formatFloat(f: Float): String = if (f == Math.rint(f.toDouble()).toFloat()) f.toLong().toString() else f.toString()

private fun readLimit(limit: Limit, es3: Boolean): GpuGlLimit {
    val value = runCatching {
        check(!limit.es3 || es3) { "needs an OpenGL ES 3 context, and this one is ES 2" }
        GLES20.glGetError()
        val text = if (limit.float) {
            val v = FloatArray(limit.count)
            GLES20.glGetFloatv(limit.pname, v, 0)
            v.joinToString(" to ") { formatFloat(it) }
        } else {
            val v = IntArray(limit.count)
            GLES20.glGetIntegerv(limit.pname, v, 0)
            v.joinToString(" x ")
        }
        val error = GLES20.glGetError()
        check(error == GLES20.GL_NO_ERROR) { "glGetError returned 0x${Integer.toHexString(error)}" }
        text
    }
    return GpuGlLimit(limit.id, limit.name, value, limit.unit)
}

private fun readGl(display: EGLDisplay): GpuGlInfo {
    // ES 3 first, then ES 2. The reason an ES 3 context failed is kept in the "obtained" text.
    var es3Failure: String? = null
    val attempts = listOf(3 to EGLExt.EGL_OPENGL_ES3_BIT_KHR, 2 to EGL14.EGL_OPENGL_ES2_BIT)
    for ((major, bit) in attempts) {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, bit, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) || count[0] == 0) {
            if (major == 3) es3Failure = "no EGL config for an ES 3 pbuffer"
            else error("no EGL config for an ES 2 pbuffer")
            continue
        }
        val context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, major, EGL14.EGL_NONE), 0,
        )
        if (context == EGL14.EGL_NO_CONTEXT) {
            if (major == 3) es3Failure = "eglCreateContext failed, ${hexError()}"
            else error("eglCreateContext failed, ${hexError()}")
            continue
        }
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                if (major == 3) {
                    es3Failure = "eglMakeCurrent failed, ${hexError()}"
                    continue
                }
                error("eglMakeCurrent failed, ${hexError()}")
            }
            val obtained = if (major == 3) {
                "ES 3 context requested and obtained"
            } else {
                "ES 2 context obtained; the ES 3 attempt failed: ${es3Failure ?: "not tried"}"
            }
            return collectGl(obtained, major == 3)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
        }
    }
    error("no OpenGL ES context could be made")
}

private val precisionTypes = listOf(
    "low_float" to GLES20.GL_LOW_FLOAT, "medium_float" to GLES20.GL_MEDIUM_FLOAT, "high_float" to GLES20.GL_HIGH_FLOAT,
    "low_int" to GLES20.GL_LOW_INT, "medium_int" to GLES20.GL_MEDIUM_INT, "high_int" to GLES20.GL_HIGH_INT,
)

private fun collectGl(obtained: String, es3: Boolean): GpuGlInfo {
    val extensions = GpuLogic.splitExtensions(GLES20.glGetString(GLES20.GL_EXTENSIONS))
    val set = extensions.toSet()
    val limits = ArrayList<GpuGlLimit>()
    for (limit in limitTable) limits += readLimit(limit, es3)
    limits += if ("GL_EXT_texture_filter_anisotropic" in set) {
        readLimit(Limit("max_texture_anisotropy", "GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT", GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, 1, true, null, false), es3)
    } else {
        GpuGlLimit("max_texture_anisotropy", "GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT", Result.failure(IllegalStateException("GL_EXT_texture_filter_anisotropic is not listed")), null)
    }
    val compressed = runCatching {
        val n = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_NUM_COMPRESSED_TEXTURE_FORMATS, n, 0)
        val formats = IntArray(n[0].coerceIn(0, 512))
        GLES20.glGetIntegerv(GLES20.GL_COMPRESSED_TEXTURE_FORMATS, formats, 0)
        formats.toList()
    }
    val precision = ArrayList<GpuGlLimit>()
    for ((stage, shader) in listOf("vertex" to GLES20.GL_VERTEX_SHADER, "fragment" to GLES20.GL_FRAGMENT_SHADER)) {
        for ((name, type) in precisionTypes) {
            val value = runCatching {
                val range = IntArray(2)
                val bits = IntArray(1)
                GLES20.glGetShaderPrecisionFormat(shader, type, range, 0, bits, 0)
                "range 2^${range[0]} to 2^${range[1]}, ${bits[0]} bits of precision"
            }
            precision += GpuGlLimit("${stage}_$name", "$stage shader, ${name.uppercase()}", value, null)
        }
    }
    return GpuGlInfo(
        obtained, GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_RENDERER),
        GLES20.glGetString(GLES20.GL_VERSION), GLES20.glGetString(GLES20.GL_SHADING_LANGUAGE_VERSION),
        extensions, limits, compressed, precision,
    )
}

/**
 * Runs the whole read on the calling thread and ends the EGL session afterwards. The caller
 * puts a time limit around it, because a broken driver can block inside any of these calls.
 */
internal fun gpuReadGraphics(): GpuGraphics {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    if (display == EGL14.EGL_NO_DISPLAY) {
        val failure = IllegalStateException("eglGetDisplay returned EGL_NO_DISPLAY")
        return GpuGraphics(Result.failure(failure), Result.failure(failure))
    }
    val version = IntArray(2)
    if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
        val failure = IllegalStateException("eglInitialize failed, ${hexError()}")
        return GpuGraphics(Result.failure(failure), Result.failure(failure))
    }
    try {
        return GpuGraphics(runCatching { readEgl(display) }, runCatching { readGl(display) })
    } finally {
        EGL14.eglTerminate(display)
    }
}
