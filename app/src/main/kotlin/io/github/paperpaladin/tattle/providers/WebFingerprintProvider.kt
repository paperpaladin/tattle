// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import io.github.paperpaladin.tattle.model.toFieldValue
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.json.JSONTokener

// Tab: browser fingerprint. Every id starts with "web.".
//
// The values are computed by assets/web/fingerprint.js inside an offscreen WebView. A website
// needs no permission for any of them, and neither does an app that embeds a WebView, so
// every row is Access.None. The WebView loads the bundled page and nothing else: the app
// has no INTERNET permission, network loads are switched off in the settings, and the
// WebViewClient answers every request outside the asset folder with an empty response.
//
// What the page sees is what a WebView with default settings and JavaScript switched on
// sees. DOM storage is left off, as it is by default, so localStorage reads as null here
// although a browser has it. The WebView is never attached to a window, so the page is
// reported as hidden.

private const val ASSET_FOLDER = "file:///android_asset/web/"
private const val PAGE_URL = ASSET_FOLDER + "fingerprint.html"
private const val PAGE_TIMEOUT_SECONDS = 10L

/** One row of the tab. source is the JavaScript expression. hash rows show the SHA-256 of what the page returned. */
internal class WebSignal(
    val id: String,
    val label: Int,
    val source: String,
    val stability: Stability? = null,
    val sensitive: Boolean = false,
    val hash: Boolean = false,
)

/** What the page reported for one signal: a value, a reason it is not available, or an error. */
internal class WebResult(val v: String? = null, val u: String? = null, val e: String? = null)

/** The results of one page run. timeout is set when the page had to be cut off before every signal finished. */
private class PageRun(val results: Map<String, WebResult>, val timeout: TimeoutException?)

// A row has a stability when it is the same on every visit, which makes it a fingerprint
// input. hardware: fixed by the device. changeable: follows a setting, the installed fonts
// or the WebView version, so it can change, but rarely does.
private val hardware = Stability.PERMANENT_HARDWARE
private val changeable = Stability.USER_CHANGEABLE

/** Every signal, in display order. The ids must match the signal() calls in fingerprint.js. */
internal val webSignals: List<WebSignal> = listOf(
    WebSignal("web.context.location", R.string.web_context_location, "location.href"),
    WebSignal("web.context.secure", R.string.web_context_secure, "window.isSecureContext"),
    WebSignal("web.context.visibility", R.string.web_context_visibility, "document.visibilityState"),

    WebSignal("web.nav.user_agent", R.string.web_nav_user_agent, "navigator.userAgent", changeable, sensitive = true),
    WebSignal("web.nav.ua_data.brands", R.string.web_nav_ua_brands, "navigator.userAgentData.brands", changeable),
    WebSignal("web.nav.ua_data.mobile", R.string.web_nav_ua_mobile, "navigator.userAgentData.mobile", hardware),
    WebSignal("web.nav.ua_data.platform", R.string.web_nav_ua_platform, "navigator.userAgentData.platform", hardware),
    WebSignal(
        "web.nav.ua_data.high_entropy", R.string.web_nav_ua_high_entropy,
        "navigator.userAgentData.getHighEntropyValues([\"architecture\", \"bitness\", \"formFactors\", " +
            "\"fullVersionList\", \"model\", \"platformVersion\", \"uaFullVersion\", \"wow64\"])",
        changeable, sensitive = true,
    ),
    WebSignal("web.nav.platform", R.string.web_nav_platform, "navigator.platform", hardware),
    WebSignal("web.nav.vendor", R.string.web_nav_vendor, "navigator.vendor", changeable),
    WebSignal("web.nav.language", R.string.web_nav_language, "navigator.language", changeable),
    WebSignal("web.nav.languages", R.string.web_nav_languages, "navigator.languages", changeable),
    WebSignal("web.nav.hardware_concurrency", R.string.web_nav_hardware_concurrency, "navigator.hardwareConcurrency", hardware),
    WebSignal("web.nav.device_memory", R.string.web_nav_device_memory, "navigator.deviceMemory", hardware),
    WebSignal("web.nav.max_touch_points", R.string.web_nav_max_touch_points, "navigator.maxTouchPoints", hardware),
    WebSignal("web.nav.cookie_enabled", R.string.web_nav_cookie_enabled, "navigator.cookieEnabled", changeable),
    WebSignal("web.nav.do_not_track", R.string.web_nav_do_not_track, "navigator.doNotTrack", changeable),
    WebSignal("web.nav.pdf_viewer_enabled", R.string.web_nav_pdf_viewer_enabled, "navigator.pdfViewerEnabled", changeable),
    WebSignal("web.nav.webdriver", R.string.web_nav_webdriver, "navigator.webdriver", changeable),
    WebSignal("web.nav.online", R.string.web_nav_online, "navigator.onLine"),
    WebSignal("web.nav.plugins_count", R.string.web_nav_plugins_count, "navigator.plugins.length", changeable),
    WebSignal("web.nav.mime_types_count", R.string.web_nav_mime_types_count, "navigator.mimeTypes.length", changeable),

    WebSignal("web.screen.width", R.string.web_screen_width, "screen.width", hardware),
    WebSignal("web.screen.height", R.string.web_screen_height, "screen.height", hardware),
    WebSignal("web.screen.avail_width", R.string.web_screen_avail_width, "screen.availWidth", changeable),
    WebSignal("web.screen.avail_height", R.string.web_screen_avail_height, "screen.availHeight", changeable),
    WebSignal("web.screen.color_depth", R.string.web_screen_color_depth, "screen.colorDepth", hardware),
    WebSignal("web.screen.pixel_depth", R.string.web_screen_pixel_depth, "screen.pixelDepth", hardware),
    WebSignal("web.screen.device_pixel_ratio", R.string.web_screen_device_pixel_ratio, "window.devicePixelRatio", changeable),
    WebSignal("web.screen.orientation", R.string.web_screen_orientation, "screen.orientation.type, screen.orientation.angle"),

    WebSignal("web.media.color_scheme", R.string.web_media_color_scheme, "matchMedia(\"(prefers-color-scheme: dark)\").matches", changeable),
    WebSignal("web.media.reduced_motion", R.string.web_media_reduced_motion, "matchMedia(\"(prefers-reduced-motion: reduce)\").matches", changeable),
    WebSignal("web.media.contrast", R.string.web_media_contrast, "matchMedia(\"(prefers-contrast: more)\").matches", changeable),
    WebSignal("web.media.forced_colors", R.string.web_media_forced_colors, "matchMedia(\"(forced-colors: active)\").matches", changeable),
    WebSignal("web.media.color_gamut", R.string.web_media_color_gamut, "matchMedia(\"(color-gamut: p3)\").matches", hardware),
    WebSignal("web.media.dynamic_range", R.string.web_media_dynamic_range, "matchMedia(\"(dynamic-range: high)\").matches", hardware),
    WebSignal("web.media.hover", R.string.web_media_hover, "matchMedia(\"(hover: hover)\").matches", hardware),
    WebSignal("web.media.any_hover", R.string.web_media_any_hover, "matchMedia(\"(any-hover: hover)\").matches", changeable),
    WebSignal("web.media.pointer", R.string.web_media_pointer, "matchMedia(\"(pointer: coarse)\").matches", hardware),
    WebSignal("web.media.any_pointer", R.string.web_media_any_pointer, "matchMedia(\"(any-pointer: fine)\").matches", changeable),
    WebSignal("web.media.inverted_colors", R.string.web_media_inverted_colors, "matchMedia(\"(inverted-colors: inverted)\").matches", changeable),
    WebSignal("web.media.monochrome", R.string.web_media_monochrome, "matchMedia(\"(monochrome: 0)\").matches", hardware),

    WebSignal("web.intl.time_zone", R.string.web_intl_time_zone, "Intl.DateTimeFormat().resolvedOptions().timeZone", changeable),
    WebSignal("web.intl.locale", R.string.web_intl_locale, "Intl.DateTimeFormat().resolvedOptions().locale", changeable),
    WebSignal("web.intl.calendar", R.string.web_intl_calendar, "Intl.DateTimeFormat().resolvedOptions().calendar", changeable),
    WebSignal("web.intl.numbering_system", R.string.web_intl_numbering_system, "Intl.DateTimeFormat().resolvedOptions().numberingSystem", changeable),
    WebSignal("web.intl.hour_cycle", R.string.web_intl_hour_cycle, "Intl.DateTimeFormat(undefined, {hour: \"numeric\"}).resolvedOptions().hourCycle", changeable),
    WebSignal("web.intl.timezone_offset", R.string.web_intl_timezone_offset, "new Date().getTimezoneOffset()"),
    WebSignal("web.intl.number_sample", R.string.web_intl_number_sample, "(1234567.891).toLocaleString()", changeable),
    WebSignal("web.intl.date_sample", R.string.web_intl_date_sample, "new Date(Date.UTC(2021, 1, 3, 16, 5, 6)).toLocaleString()", changeable),

    WebSignal("web.canvas.hash", R.string.web_canvas_hash, "SHA-256 of canvas.toDataURL() after drawing text, an emoji and shapes", changeable, sensitive = true, hash = true),
    WebSignal("web.canvas.repeatable", R.string.web_canvas_repeatable, "canvas.toDataURL() === canvas.toDataURL() for two identical drawings"),
    WebSignal("web.canvas.winding", R.string.web_canvas_winding, "context.isPointInPath(5, 5, \"evenodd\") === false", changeable),
    WebSignal("web.canvas.text_width", R.string.web_canvas_text_width, "context.measureText(\"Sphinx of black quartz, judge my vow\").width at 23px serif", changeable),

    WebSignal("web.webgl.vendor", R.string.web_webgl_vendor, "gl.getParameter(gl.VENDOR)", changeable),
    WebSignal("web.webgl.renderer", R.string.web_webgl_renderer, "gl.getParameter(gl.RENDERER)", changeable),
    WebSignal(
        "web.webgl.unmasked_vendor", R.string.web_webgl_unmasked_vendor,
        "gl.getParameter(gl.getExtension(\"WEBGL_debug_renderer_info\").UNMASKED_VENDOR_WEBGL)", hardware,
    ),
    WebSignal(
        "web.webgl.unmasked_renderer", R.string.web_webgl_unmasked_renderer,
        "gl.getParameter(gl.getExtension(\"WEBGL_debug_renderer_info\").UNMASKED_RENDERER_WEBGL)", hardware,
    ),
    WebSignal("web.webgl.version", R.string.web_webgl_version, "gl.getParameter(gl.VERSION)", changeable),
    WebSignal("web.webgl.shading_language_version", R.string.web_webgl_shading_language_version, "gl.getParameter(gl.SHADING_LANGUAGE_VERSION)", changeable),
    WebSignal("web.webgl.extensions", R.string.web_webgl_extensions, "gl.getSupportedExtensions()", changeable),
    WebSignal("web.webgl.extensions_hash", R.string.web_webgl_extensions_hash, "SHA-256 of gl.getSupportedExtensions().join(\", \")", changeable, sensitive = true, hash = true),
    WebSignal("web.webgl.max_texture_size", R.string.web_webgl_max_texture_size, "gl.getParameter(gl.MAX_TEXTURE_SIZE)", hardware),
    WebSignal("web.webgl.max_viewport_dims", R.string.web_webgl_max_viewport_dims, "gl.getParameter(gl.MAX_VIEWPORT_DIMS)", hardware),
    WebSignal("web.webgl.aliased_line_width_range", R.string.web_webgl_aliased_line_width_range, "gl.getParameter(gl.ALIASED_LINE_WIDTH_RANGE)", hardware),
    WebSignal("web.webgl.aliased_point_size_range", R.string.web_webgl_aliased_point_size_range, "gl.getParameter(gl.ALIASED_POINT_SIZE_RANGE)", hardware),
    WebSignal("web.webgl.max_renderbuffer_size", R.string.web_webgl_max_renderbuffer_size, "gl.getParameter(gl.MAX_RENDERBUFFER_SIZE)", hardware),
    WebSignal(
        "web.webgl.max_anisotropy", R.string.web_webgl_max_anisotropy,
        "gl.getParameter(gl.getExtension(\"EXT_texture_filter_anisotropic\").MAX_TEXTURE_MAX_ANISOTROPY_EXT)", hardware,
    ),
    WebSignal("web.webgl.limits", R.string.web_webgl_limits, "gl.getParameter() for each named limit", hardware),
    WebSignal("web.webgl.precision", R.string.web_webgl_precision, "gl.getShaderPrecisionFormat(shaderType, precisionType): rangeMin/rangeMax/precision", hardware),
    WebSignal("web.webgl.antialias", R.string.web_webgl_antialias, "gl.getContextAttributes().antialias", changeable),
    WebSignal("web.webgl.scene_hash", R.string.web_webgl_scene_hash, "SHA-256 of gl.canvas.toDataURL() after drawing a shaded quad", changeable, sensitive = true, hash = true),

    WebSignal("web.webgl2.available", R.string.web_webgl2_available, "!!canvas.getContext(\"webgl2\")", changeable),
    WebSignal("web.webgl2.version", R.string.web_webgl2_version, "gl2.getParameter(gl2.VERSION)", changeable),
    WebSignal("web.webgl2.max_3d_texture_size", R.string.web_webgl2_max_3d_texture_size, "gl2.getParameter(gl2.MAX_3D_TEXTURE_SIZE)", hardware),
    WebSignal("web.webgl2.max_samples", R.string.web_webgl2_max_samples, "gl2.getParameter(gl2.MAX_SAMPLES)", hardware),
    WebSignal("web.webgl2.extensions", R.string.web_webgl2_extensions, "gl2.getSupportedExtensions()", changeable),

    WebSignal("web.webgpu.available", R.string.web_webgpu_available, "\"gpu\" in navigator", changeable),
    WebSignal("web.webgpu.adapter_info", R.string.web_webgpu_adapter_info, "(await navigator.gpu.requestAdapter()).info", hardware),
    WebSignal("web.webgpu.features", R.string.web_webgpu_features, "(await navigator.gpu.requestAdapter()).features", hardware),
    WebSignal("web.webgpu.preferred_format", R.string.web_webgpu_preferred_format, "navigator.gpu.getPreferredCanvasFormat()", hardware),

    WebSignal(
        "web.audio.offline_sum", R.string.web_audio_offline_sum,
        "OfflineAudioContext: OscillatorNode into DynamicsCompressorNode, sum of Math.abs(sample) from sample 4000",
        changeable, sensitive = true,
    ),
    WebSignal(
        "web.audio.offline_hash", R.string.web_audio_offline_hash,
        "SHA-256 of samples 4000 to 4499 of the same OfflineAudioContext rendering",
        changeable, sensitive = true, hash = true,
    ),
    WebSignal("web.audio.sample_rate", R.string.web_audio_sample_rate, "new AudioContext().sampleRate", changeable),
    WebSignal("web.audio.base_latency", R.string.web_audio_base_latency, "new AudioContext().baseLatency"),
    WebSignal("web.audio.output_latency", R.string.web_audio_output_latency, "new AudioContext().outputLatency"),
    WebSignal("web.audio.max_channel_count", R.string.web_audio_max_channel_count, "new AudioContext().destination.maxChannelCount", changeable),
    WebSignal("web.audio.channel_count", R.string.web_audio_channel_count, "new AudioContext().destination.channelCount"),
    WebSignal("web.audio.state", R.string.web_audio_state, "new AudioContext().state"),

    WebSignal("web.fonts.detected", R.string.web_fonts_detected, "context.measureText(sample).width for each candidate family, compared with monospace, sans-serif and serif", changeable),
    WebSignal("web.fonts.hash", R.string.web_fonts_hash, "SHA-256 of the detected font families joined with \", \"", changeable, sensitive = true, hash = true),
    WebSignal("web.fonts.candidates", R.string.web_fonts_candidates, "the fixed list in fingerprint.js"),

    WebSignal("web.speech.voices", R.string.web_speech_voices, "speechSynthesis.getVoices()", changeable),
    WebSignal("web.media_devices.list", R.string.web_media_devices_list, "navigator.mediaDevices.enumerateDevices()", changeable),
    WebSignal("web.codecs.can_play_type", R.string.web_codecs_can_play_type, "document.createElement(\"video\").canPlayType(type)", changeable),
    WebSignal("web.codecs.media_source", R.string.web_codecs_media_source, "MediaSource.isTypeSupported(type)", changeable),
    WebSignal("web.keyboard.layout", R.string.web_keyboard_layout, "navigator.keyboard.getLayoutMap()", changeable),

    WebSignal("web.battery.charging", R.string.web_battery_charging, "(await navigator.getBattery()).charging"),
    WebSignal("web.battery.level", R.string.web_battery_level, "(await navigator.getBattery()).level"),
    WebSignal("web.battery.charging_time", R.string.web_battery_charging_time, "(await navigator.getBattery()).chargingTime"),
    WebSignal("web.battery.discharging_time", R.string.web_battery_discharging_time, "(await navigator.getBattery()).dischargingTime"),

    WebSignal("web.connection.effective_type", R.string.web_connection_effective_type, "navigator.connection.effectiveType"),
    WebSignal("web.connection.downlink", R.string.web_connection_downlink, "navigator.connection.downlink"),
    WebSignal("web.connection.rtt", R.string.web_connection_rtt, "navigator.connection.rtt"),
    WebSignal("web.connection.save_data", R.string.web_connection_save_data, "navigator.connection.saveData"),
    WebSignal("web.connection.type", R.string.web_connection_type, "navigator.connection.type"),

    WebSignal("web.storage.quota", R.string.web_storage_quota, "(await navigator.storage.estimate()).quota"),
    WebSignal("web.storage.usage", R.string.web_storage_usage, "(await navigator.storage.estimate()).usage"),
    WebSignal("web.storage.apis", R.string.web_storage_apis, "window.localStorage, sessionStorage, indexedDB, caches, openDatabase", changeable),

    WebSignal("web.permissions.states", R.string.web_permissions_states, "(await navigator.permissions.query({name})).state", changeable),

    WebSignal("web.engine.math", R.string.web_engine_math, "Math.tan(-1e300), Math.sin(1e22), Math.cosh(10) and six more", changeable),
    WebSignal("web.engine.error_stack", R.string.web_engine_error_stack, "new Error(\"probe\").stack, first three lines", changeable),
    WebSignal("web.engine.error_message", R.string.web_engine_error_message, "the message of the TypeError thrown by null.probe", changeable),
    WebSignal("web.engine.eval_length", R.string.web_engine_eval_length, "eval.toString().length", changeable),
    WebSignal("web.engine.js_heap_limit", R.string.web_engine_js_heap_limit, "performance.memory.jsHeapSizeLimit", hardware),
    WebSignal("web.engine.features", R.string.web_engine_features, "name in window, name in navigator, for a fixed list of names", changeable),
)

fun webFingerprintFields(context: Context): List<Field> {
    // One page run serves every row. If it fails, each row shows that failure.
    val page = runCatching { runFingerprintPage(context) }
    val signals = webSignals.map { signal ->
        field(signal.id, context.getString(signal.label), signal.source, stability = signal.stability, sensitive = signal.sensitive) {
            val run = page.getOrThrow()
            val result = run.results[signal.id]
            // After a timeout, a signal that had finished is still shown. The others show the timeout.
            if (result == null && run.timeout != null) throw run.timeout
            webValue(result, signal.hash, context.getString(R.string.na_the_page_returned_no_result))
        }
    }
    val inputs = signals.filter { it.stability != null }
    return signals + listOf(
        field(
            "web.fingerprint.combined", context.getString(R.string.web_fingerprint_combined),
            "SHA-256 of one line \"id=value\" for each row named in web.fingerprint.inputs",
            stability = changeable, sensitive = true,
        ) {
            page.getOrThrow().timeout?.let { throw it } // not computed from an incomplete set
            combinedFingerprint(inputs)
        },
        field("web.fingerprint.inputs", context.getString(R.string.web_fingerprint_inputs), "the rows of this tab that are marked with a stability") {
            inputs.map { it.id }
        },
    )
}

/** Maps what the page reported for one signal to a FieldValue. A missing result is shown, not hidden. */
internal fun webValue(result: WebResult?, hash: Boolean, missing: String): FieldValue = when {
    result == null -> FieldValue.Unavailable(missing)
    result.e != null -> FieldValue.Blocked(result.e)
    result.u != null -> FieldValue.Unavailable(result.u)
    hash && !result.v.isNullOrEmpty() -> FieldValue.Ok(sha256Hex(result.v.toByteArray()))
    else -> toFieldValue(result.v)
}

/**
 * SHA-256 over one line "id=value" per input, in the order given. An input without a value
 * contributes an empty value, so the hash also changes when an API appears or disappears.
 */
internal fun combinedFingerprint(inputs: List<Field>): String =
    sha256Hex(inputs.joinToString("\n") { "${it.id}=${(it.value as? FieldValue.Ok)?.text.orEmpty()}" }.toByteArray())

private fun parseWebResults(json: String): Map<String, WebResult> {
    val root = JSONObject(json)
    return root.keys().asSequence().associateWith { id ->
        val o = root.getJSONObject(id)
        fun text(key: String) = if (o.has(key)) o.getString(key) else null
        WebResult(text("v"), text("u"), text("e"))
    }
}

private class Bridge(private val onDone: (Result<String>) -> Unit) {
    // Called by the page, on a WebView thread, with every result as one JSON object.
    @JavascriptInterface
    fun done(json: String) = onDone(Result.success(json))

    // Called by the page if its script stops with an uncaught error.
    @JavascriptInterface
    fun failed(message: String) = onDone(Result.failure(IllegalStateException("the page script failed: $message")))
}

/**
 * Loads the bundled page in a WebView on the main thread and waits for its JSON. Must be
 * called from a background thread. Throws what went wrong: no WebView provider installed,
 * a page error, or a TimeoutException after ten seconds. If the page is still waiting for
 * some signals at that point but can be asked for the ones it has, those are returned
 * together with the TimeoutException.
 */
// JavaScript is switched on for this one WebView. It only ever loads the page bundled in
// assets/web, navigation away from it is cancelled, and every other request is refused.
@SuppressLint("SetJavaScriptEnabled")
private fun runFingerprintPage(context: Context): PageRun {
    check(Looper.myLooper() != Looper.getMainLooper()) { "the fingerprint page cannot be awaited on the main thread" }
    val latch = CountDownLatch(1)
    val outcome = AtomicReference<Result<String>>()
    fun finish(result: Result<String>) {
        if (outcome.compareAndSet(null, result)) latch.countDown()
    }

    val main = Handler(Looper.getMainLooper())
    var webView: WebView? = null // only touched on the main thread
    main.post {
        try {
            // Throws here if the device has no WebView provider.
            val view = WebView(context)
            webView = view
            view.settings.javaScriptEnabled = true
            view.settings.blockNetworkLoads = true
            view.settings.allowFileAccess = false // file:///android_asset stays readable
            view.settings.allowContentAccess = false
            view.settings.setGeolocationEnabled(false)
            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    if (request.url.toString().startsWith(ASSET_FOLDER)) {
                        null // let the WebView read the bundled file
                    } else {
                        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        finish(Result.failure(IllegalStateException("page load failed: ${error.errorCode} ${error.description}")))
                    }
                }

                // Returning true keeps the app alive if the WebView renderer process dies.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    finish(Result.failure(IllegalStateException("the WebView renderer process ended (crashed: ${detail.didCrash()})")))
                    return true
                }
            }
            view.addJavascriptInterface(Bridge(::finish), "TattleBridge")
            // Never shown. The size gives the page a viewport like a full-screen one.
            val metrics = context.resources.displayMetrics
            view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            view.loadUrl(PAGE_URL)
        } catch (t: Throwable) {
            finish(Result.failure(t))
        }
    }
    val timeout = if (latch.await(PAGE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        null
    } else {
        TimeoutException("the fingerprint page did not finish within $PAGE_TIMEOUT_SECONDS s")
    }
    if (timeout != null) {
        // Ask the page for what it has so far. No answer within a second means it is stuck.
        val asked = CountDownLatch(1)
        main.post {
            try {
                webView?.evaluateJavascript("JSON.stringify(results)") { quoted ->
                    // The answer is a JSON string literal that holds the JSON text.
                    (JSONTokener(quoted).nextValue() as? String)?.let { finish(Result.success(it)) }
                    asked.countDown()
                }
            } catch (t: Throwable) {
                asked.countDown()
            }
        }
        asked.await(1, TimeUnit.SECONDS)
    }
    main.post { webView?.destroy() }
    val json = outcome.get() ?: throw (timeout ?: IllegalStateException("the page finished without a result"))
    return PageRun(parseWebResults(json.getOrThrow()), timeout)
}
