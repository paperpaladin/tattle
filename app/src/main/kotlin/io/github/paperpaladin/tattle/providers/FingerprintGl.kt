// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// GL strings without anything on screen: an EGL context bound to a 1x1 off-screen pbuffer.
// No permission is involved. The full GPU inventory, with Vulkan, belongs to the GPU tab.

private class GlStrings(val vendor: String?, val renderer: String?, val version: String?, val extensions: List<String>, val egl: String)

private fun readGl(): GlStrings {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    check(display != EGL14.EGL_NO_DISPLAY) { "eglGetDisplay returned EGL_NO_DISPLAY" }
    val version = IntArray(2)
    check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed, EGL error 0x${Integer.toHexString(EGL14.eglGetError())}" }
    try {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0) { "no EGL config for an ES 2 pbuffer" }
        val context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed, EGL error 0x${Integer.toHexString(EGL14.eglGetError())}" }
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        try {
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) {
                "eglMakeCurrent failed, EGL error 0x${Integer.toHexString(EGL14.eglGetError())}"
            }
            return GlStrings(
                GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_RENDERER), GLES20.glGetString(GLES20.GL_VERSION),
                GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty().split(' ').filter { it.isNotEmpty() },
                "${EGL14.eglQueryString(display, EGL14.EGL_VENDOR)}, EGL ${EGL14.eglQueryString(display, EGL14.EGL_VERSION)}",
            )
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
        }
    } finally {
        EGL14.eglTerminate(display)
    }
}

internal fun glFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    // The context is made current on the worker thread, which ends with the read.
    val gl = runCatching { withTimeout { readGl() } }
    val via = "EGL14 pbuffer context"
    return listOf(
        field("fp.gl.vendor", s(R.string.fp_gl_vendor), "$via, GLES20.glGetString(GL_VENDOR)", stability = Stability.PERMANENT_HARDWARE) {
            gl.getOrThrow().vendor
        },
        field("fp.gl.renderer", s(R.string.fp_gl_renderer), "$via, GLES20.glGetString(GL_RENDERER)", stability = Stability.PERMANENT_HARDWARE) {
            gl.getOrThrow().renderer
        },
        // The version string carries the driver build, so it changes with OS updates.
        field("fp.gl.version", s(R.string.fp_gl_version), "$via, GLES20.glGetString(GL_VERSION)") { gl.getOrThrow().version },
        field("fp.gl.extensions", s(R.string.fp_gl_extensions), "$via, GLES20.glGetString(GL_EXTENSIONS)") {
            FingerprintHash.listSummary(context, gl.getOrThrow().extensions)
        },
        field("fp.gl.egl", s(R.string.fp_gl_egl), "EGL14.eglQueryString(EGL_VENDOR), eglQueryString(EGL_VERSION)") { gl.getOrThrow().egl },
    )
}
