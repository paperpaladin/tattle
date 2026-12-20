// SPDX-License-Identifier: GPL-3.0-or-later
//
// Tattle: the values a web page can read to fingerprint a browser.
//
// This script runs only inside the page bundled with the app. It makes no network request.
// Every signal is registered with signal(id, read). Its result is one of
//   {v: text}    the value, as text
//   {u: reason}  the API is not there, or returned undefined or null
//   {e: error}   the read threw, was rejected, or did not finish in time
// and the whole set goes back to Kotlin as one JSON object, keyed by field id.
//
// All of this code was written for Tattle. Nothing is copied from a fingerprinting library.
// The techniques are public. Sources that were read, and what came from each:
//
// - P. Laperdrix, N. Bielova, B. Baudry, G. Avoine, "Browser Fingerprinting: A survey",
//   https://arxiv.org/abs/1905.01051 (read at ar5iv.labs.arxiv.org/html/1905.01051).
//   The overall list of attributes: user agent, platform, plugins and MIME types, screen
//   size and colour depth, cookies and storage support, time zone, Do Not Track, font
//   lists, canvas rendering, WebGL vendor and renderer, AudioContext, battery status, and
//   tests of which JavaScript features an engine supports. It credits canvas
//   fingerprinting to Mowery and Shacham ("Pixel Perfect", 2012), and the attribute set to
//   Eckersley (Panopticlick, 2010) and Laperdrix et al. (AmIUnique, 2016).
// - S. Englehardt, A. Narayanan, "Online Tracking: A 1-million-site Measurement and
//   Analysis" (2016), sections 6.2, 6.4 and 6.5,
//   https://www.cs.princeton.edu/~arvindn/publications/OpenWPM_1_million_site_tracking_measurement.pdf
//   Font detection by setting a canvas font and measuring text width. Audio fingerprinting
//   by sending an OscillatorNode through a DynamicsCompressorNode in an
//   OfflineAudioContext and reducing the rendered samples to one value. Reading every
//   BatteryManager property.
// - W3C, "Mitigating Browser Fingerprinting in Web Specifications",
//   https://www.w3.org/TR/fingerprinting-guidance/
//   Media device enumeration (count and kind are visible without permission, labels are
//   not), storage, and client hints as fingerprinting surface.
// - MDN, NavigatorUAData.getHighEntropyValues(): the list of hint names.
//   https://developer.mozilla.org/en-US/docs/Web/API/NavigatorUAData/getHighEntropyValues
// - MDN, WEBGL_debug_renderer_info: the two unmasked constants.
//   https://developer.mozilla.org/en-US/docs/Web/API/WEBGL_debug_renderer_info
// - MDN, GPUAdapterInfo: its properties and how to reach it from an adapter.
//   https://developer.mozilla.org/en-US/docs/Web/API/GPUAdapterInfo
//
// The remaining signals (media queries, Intl samples, speech voices, codecs, keyboard
// layout, network information, permissions, Math results, error text, eval length, the
// list of globals) came from the project brief and are plain property reads. No source
// was read for them.
//
// The syntax is kept to what an old WebView understands (no async functions, optional
// chaining or object spread), because a syntax error would lose every signal at once.

"use strict";

var SIGNAL_TIMEOUT_MS = 3000;
var results = {};
var pending = [];

// Thrown when an API is missing, so the row says "not available" instead of showing a TypeError.
function Absent(reason) {
  this.reason = reason;
}

function need(value, name) {
  if (value === undefined || value === null) throw new Absent(name + " is " + value);
  return value;
}

function text(x) {
  if (typeof x === "string") return x;
  if (ArrayBuffer.isView(x)) x = Array.prototype.slice.call(x);
  if (Array.isArray(x)) return x.map(text).join(", ");
  if (typeof x === "object") return JSON.stringify(x);
  return String(x);
}

function toResult(x) {
  if (x === undefined || x === null) return { u: String(x) };
  return { v: text(x) };
}

function toFailure(err) {
  if (err instanceof Absent) return { u: err.reason };
  return { e: String(err) };
}

function withTimeout(promise) {
  return new Promise(function (resolve, reject) {
    var timer = setTimeout(function () {
      reject(new Error("no result after " + SIGNAL_TIMEOUT_MS + " ms"));
    }, SIGNAL_TIMEOUT_MS);
    promise.then(
      function (x) { clearTimeout(timer); resolve(x); },
      function (err) { clearTimeout(timer); reject(err); }
    );
  });
}

// Registers one signal. read may return a value or a promise, and may throw.
function signal(id, read) {
  var outcome;
  try {
    outcome = read();
  } catch (err) {
    results[id] = toFailure(err);
    return;
  }
  if (!outcome || typeof outcome.then !== "function") {
    results[id] = toResult(outcome);
    return;
  }
  pending.push(withTimeout(outcome).then(
    function (x) { results[id] = toResult(x); },
    function (err) { results[id] = toFailure(err); }
  ));
}

// Runs fn at most once and replays its value or its exception to every caller.
function once(fn) {
  var done = false, value, error;
  return function () {
    if (!done) {
      done = true;
      try { value = fn(); } catch (err) { error = err; }
    }
    if (error) throw error;
    return value;
  };
}

// ---- The page itself ----

signal("web.context.location", function () { return location.href; });
signal("web.context.secure", function () { return window.isSecureContext; });
signal("web.context.visibility", function () { return document.visibilityState; });

// ---- navigator ----

signal("web.nav.user_agent", function () { return navigator.userAgent; });
signal("web.nav.platform", function () { return navigator.platform; });
signal("web.nav.vendor", function () { return navigator.vendor; });
signal("web.nav.language", function () { return navigator.language; });
signal("web.nav.languages", function () { return navigator.languages; });
signal("web.nav.hardware_concurrency", function () { return navigator.hardwareConcurrency; });
signal("web.nav.device_memory", function () { return navigator.deviceMemory; });
signal("web.nav.max_touch_points", function () { return navigator.maxTouchPoints; });
signal("web.nav.cookie_enabled", function () { return navigator.cookieEnabled; });
signal("web.nav.do_not_track", function () { return navigator.doNotTrack; });
signal("web.nav.pdf_viewer_enabled", function () { return navigator.pdfViewerEnabled; });
signal("web.nav.webdriver", function () { return navigator.webdriver; });
signal("web.nav.online", function () { return navigator.onLine; });
signal("web.nav.plugins_count", function () { return need(navigator.plugins, "navigator.plugins").length; });
signal("web.nav.mime_types_count", function () { return need(navigator.mimeTypes, "navigator.mimeTypes").length; });

function uaData() {
  return need(navigator.userAgentData, "navigator.userAgentData");
}

function brandList(brands) {
  return brands.map(function (b) { return b.brand + " " + b.version; });
}

signal("web.nav.ua_data.brands", function () { return brandList(uaData().brands); });
signal("web.nav.ua_data.mobile", function () { return uaData().mobile; });
signal("web.nav.ua_data.platform", function () { return uaData().platform; });
signal("web.nav.ua_data.high_entropy", function () {
  var hints = ["architecture", "bitness", "formFactors", "fullVersionList", "model", "platformVersion", "uaFullVersion", "wow64"];
  return uaData().getHighEntropyValues(hints).then(function (values) {
    return hints.map(function (hint) {
      var value = values[hint];
      if (hint === "fullVersionList" && Array.isArray(value)) value = brandList(value).join(" / ");
      return hint + "=" + text(value === undefined ? "not returned" : value);
    });
  });
});

// ---- screen and media queries ----

signal("web.screen.width", function () { return screen.width; });
signal("web.screen.height", function () { return screen.height; });
signal("web.screen.avail_width", function () { return screen.availWidth; });
signal("web.screen.avail_height", function () { return screen.availHeight; });
signal("web.screen.color_depth", function () { return screen.colorDepth; });
signal("web.screen.pixel_depth", function () { return screen.pixelDepth; });
signal("web.screen.device_pixel_ratio", function () { return window.devicePixelRatio; });
signal("web.screen.orientation", function () {
  var o = need(screen.orientation, "screen.orientation");
  return o.type + ", " + o.angle + " degrees";
});

// The first listed value of a media feature that matches. A feature the engine does not
// know matches none of its values.
function media(feature, values) {
  need(window.matchMedia, "window.matchMedia");
  for (var i = 0; i < values.length; i++) {
    if (matchMedia("(" + feature + ": " + values[i] + ")").matches) return values[i];
  }
  throw new Absent("no value of the media feature " + feature + " matches, so the engine does not support it");
}

function mediaSignal(id, feature, values) {
  signal(id, function () { return media(feature, values); });
}

mediaSignal("web.media.color_scheme", "prefers-color-scheme", ["dark", "light"]);
mediaSignal("web.media.reduced_motion", "prefers-reduced-motion", ["reduce", "no-preference"]);
mediaSignal("web.media.contrast", "prefers-contrast", ["more", "less", "custom", "no-preference"]);
mediaSignal("web.media.forced_colors", "forced-colors", ["active", "none"]);
mediaSignal("web.media.color_gamut", "color-gamut", ["rec2020", "p3", "srgb"]);
mediaSignal("web.media.dynamic_range", "dynamic-range", ["high", "standard"]);
mediaSignal("web.media.hover", "hover", ["hover", "none"]);
mediaSignal("web.media.any_hover", "any-hover", ["hover", "none"]);
mediaSignal("web.media.pointer", "pointer", ["fine", "coarse", "none"]);
mediaSignal("web.media.any_pointer", "any-pointer", ["fine", "coarse", "none"]);
mediaSignal("web.media.inverted_colors", "inverted-colors", ["inverted", "none"]);
signal("web.media.monochrome", function () {
  need(window.matchMedia, "window.matchMedia");
  for (var bits = 0; bits <= 16; bits++) {
    if (matchMedia("(monochrome: " + bits + ")").matches) return bits;
  }
  throw new Absent("no value of the media feature monochrome from 0 to 16 matches");
});

// ---- time and locale ----

function dateOptions() {
  return need(window.Intl, "Intl").DateTimeFormat().resolvedOptions();
}

// A fixed instant, so the sample shows the formatting rules and not the current time.
var SAMPLE_DATE = new Date(Date.UTC(2021, 1, 3, 16, 5, 6));

signal("web.intl.time_zone", function () { return dateOptions().timeZone; });
signal("web.intl.locale", function () { return dateOptions().locale; });
signal("web.intl.calendar", function () { return dateOptions().calendar; });
signal("web.intl.numbering_system", function () { return dateOptions().numberingSystem; });
signal("web.intl.hour_cycle", function () {
  return need(window.Intl, "Intl").DateTimeFormat(undefined, { hour: "numeric" }).resolvedOptions().hourCycle;
});
signal("web.intl.timezone_offset", function () { return new Date().getTimezoneOffset(); });
signal("web.intl.number_sample", function () { return (1234567.891).toLocaleString(); });
signal("web.intl.date_sample", function () { return SAMPLE_DATE.toLocaleString(); });

// ---- 2D canvas ----

// Text, an emoji, a gradient, blended circles and a curve. Small differences in fonts,
// anti-aliasing and the graphics stack change a few pixels, and so the encoded image.
function drawCanvas() {
  var canvas = document.createElement("canvas");
  canvas.width = 320;
  canvas.height = 100;
  var g = need(canvas.getContext("2d"), "canvas.getContext('2d')");

  g.fillStyle = "#f3efe4";
  g.fillRect(0, 0, 320, 100);

  var gradient = g.createLinearGradient(8, 0, 312, 0);
  gradient.addColorStop(0, "#c2185b");
  gradient.addColorStop(0.45, "#fdd835");
  gradient.addColorStop(1, "#00838f");
  g.fillStyle = gradient;
  g.fillRect(8, 6, 304, 12);

  g.globalCompositeOperation = "multiply";
  var colours = ["#ff5252", "#40c4ff", "#b2ff59"];
  for (var i = 0; i < colours.length; i++) {
    g.fillStyle = colours[i];
    g.beginPath();
    g.arc(250 + i * 17, 58 + (i % 2) * 13, 21.5, 0, Math.PI * 2);
    g.fill();
  }
  g.globalCompositeOperation = "source-over";

  g.shadowColor = "rgba(20, 20, 90, 0.6)";
  g.shadowBlur = 3.5;
  g.strokeStyle = "#263238";
  g.lineWidth = 1.7;
  g.beginPath();
  g.moveTo(10, 92);
  g.bezierCurveTo(70, 40, 130, 110, 225, 70);
  g.stroke();
  g.shadowBlur = 0;

  // The first family does not exist, so the engine falls back to its own default serif.
  g.fillStyle = "#1a237e";
  g.font = "17px 'Tattle Missing Font', serif";
  g.fillText("Sphinx of black quartz, judge my vow", 9.5, 40.25);
  g.fillStyle = "rgba(0, 105, 92, 0.8)";
  g.font = "italic 15px sans-serif";
  g.fillText("0123456789 @&%{} 😃🦉", 9, 62.5);

  return canvas.toDataURL();
}

// Kotlin hashes this string. The image itself is never shown.
signal("web.canvas.hash", drawCanvas);
// False means the engine adds noise to canvas reads, as some privacy browsers do.
signal("web.canvas.repeatable", function () { return drawCanvas() === drawCanvas(); });
signal("web.canvas.winding", function () {
  var g = need(document.createElement("canvas").getContext("2d"), "canvas.getContext('2d')");
  g.rect(0, 0, 10, 10);
  g.rect(2, 2, 6, 6);
  return g.isPointInPath(5, 5, "evenodd") === false;
});
signal("web.canvas.text_width", function () {
  var g = need(document.createElement("canvas").getContext("2d"), "canvas.getContext('2d')");
  g.font = "23px serif";
  return g.measureText("Sphinx of black quartz, judge my vow").width;
});

// ---- WebGL ----

var gl = once(function () {
  var canvas = document.createElement("canvas");
  canvas.width = 128;
  canvas.height = 128;
  var options = { preserveDrawingBuffer: true };
  var context = canvas.getContext("webgl", options) || canvas.getContext("experimental-webgl", options);
  if (!context) throw new Absent("canvas.getContext('webgl') returned null");
  return context;
});

var gl2 = once(function () {
  var context = document.createElement("canvas").getContext("webgl2");
  if (!context) throw new Absent("canvas.getContext('webgl2') returned null");
  return context;
});

function parameterSignal(id, context, name) {
  signal(id, function () {
    var g = context();
    return g.getParameter(g[name]);
  });
}

function parameterList(g, names) {
  return names.map(function (name) { return name + "=" + text(g.getParameter(g[name])); });
}

function debugInfo() {
  return need(gl().getExtension("WEBGL_debug_renderer_info"), "gl.getExtension('WEBGL_debug_renderer_info')");
}

parameterSignal("web.webgl.vendor", gl, "VENDOR");
parameterSignal("web.webgl.renderer", gl, "RENDERER");
signal("web.webgl.unmasked_vendor", function () { return gl().getParameter(debugInfo().UNMASKED_VENDOR_WEBGL); });
signal("web.webgl.unmasked_renderer", function () { return gl().getParameter(debugInfo().UNMASKED_RENDERER_WEBGL); });
parameterSignal("web.webgl.version", gl, "VERSION");
parameterSignal("web.webgl.shading_language_version", gl, "SHADING_LANGUAGE_VERSION");
signal("web.webgl.extensions", function () { return gl().getSupportedExtensions(); });
// The same list again. Kotlin hashes this copy.
signal("web.webgl.extensions_hash", function () { return gl().getSupportedExtensions(); });
parameterSignal("web.webgl.max_texture_size", gl, "MAX_TEXTURE_SIZE");
parameterSignal("web.webgl.max_viewport_dims", gl, "MAX_VIEWPORT_DIMS");
parameterSignal("web.webgl.aliased_line_width_range", gl, "ALIASED_LINE_WIDTH_RANGE");
parameterSignal("web.webgl.aliased_point_size_range", gl, "ALIASED_POINT_SIZE_RANGE");
parameterSignal("web.webgl.max_renderbuffer_size", gl, "MAX_RENDERBUFFER_SIZE");
signal("web.webgl.max_anisotropy", function () {
  var ext = need(gl().getExtension("EXT_texture_filter_anisotropic"), "gl.getExtension('EXT_texture_filter_anisotropic')");
  return gl().getParameter(ext.MAX_TEXTURE_MAX_ANISOTROPY_EXT);
});
signal("web.webgl.limits", function () {
  return parameterList(gl(), [
    "MAX_CUBE_MAP_TEXTURE_SIZE", "MAX_VERTEX_ATTRIBS", "MAX_VERTEX_UNIFORM_VECTORS",
    "MAX_FRAGMENT_UNIFORM_VECTORS", "MAX_VARYING_VECTORS", "MAX_TEXTURE_IMAGE_UNITS",
    "MAX_VERTEX_TEXTURE_IMAGE_UNITS", "MAX_COMBINED_TEXTURE_IMAGE_UNITS",
    "RED_BITS", "GREEN_BITS", "BLUE_BITS", "ALPHA_BITS", "DEPTH_BITS", "STENCIL_BITS"
  ]);
});
signal("web.webgl.precision", function () {
  var g = gl();
  var lines = [];
  ["VERTEX_SHADER", "FRAGMENT_SHADER"].forEach(function (shader) {
    ["LOW_FLOAT", "MEDIUM_FLOAT", "HIGH_FLOAT", "LOW_INT", "MEDIUM_INT", "HIGH_INT"].forEach(function (kind) {
      var format = g.getShaderPrecisionFormat(g[shader], g[kind]);
      lines.push(shader + " " + kind + "=" + format.rangeMin + "/" + format.rangeMax + "/" + format.precision);
    });
  });
  return lines;
});
signal("web.webgl.antialias", function () { return need(gl().getContextAttributes(), "gl.getContextAttributes()").antialias; });

function compileShader(g, type, source) {
  var shader = g.createShader(type);
  g.shaderSource(shader, source);
  g.compileShader(shader);
  if (!g.getShaderParameter(shader, g.COMPILE_STATUS)) {
    throw new Error("shader did not compile: " + g.getShaderInfoLog(shader));
  }
  return shader;
}

// A tilted quad shaded with sin, cos and fract. GPUs and drivers round these differently
// and anti-alias the slanted edges differently.
signal("web.webgl.scene_hash", function () {
  var g = gl();
  var program = g.createProgram();
  g.attachShader(program, compileShader(g, g.VERTEX_SHADER,
    "attribute vec2 corner;" +
    "varying vec2 place;" +
    "void main() {" +
    "  place = corner;" +
    "  float c = cos(0.37);" +
    "  float s = sin(0.37);" +
    "  gl_Position = vec4(corner.x * c - corner.y * s, corner.x * s + corner.y * c, 0.0, 1.0);" +
    "}"));
  g.attachShader(program, compileShader(g, g.FRAGMENT_SHADER,
    "precision mediump float;" +
    "varying vec2 place;" +
    "void main() {" +
    "  float r = sin(place.x * 12.9 + place.y * 4.1) * 0.5 + 0.5;" +
    "  float gr = cos(place.y * 7.3 - place.x * 3.1) * 0.5 + 0.5;" +
    "  float b = fract(place.x * place.y * 5.7 + 0.3);" +
    "  gl_FragColor = vec4(r, gr, b, 1.0);" +
    "}"));
  g.linkProgram(program);
  if (!g.getProgramParameter(program, g.LINK_STATUS)) {
    throw new Error("program did not link: " + g.getProgramInfoLog(program));
  }
  g.useProgram(program);
  g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer());
  g.bufferData(g.ARRAY_BUFFER, new Float32Array([-0.7, -0.6, 0.65, -0.7, -0.6, 0.7, 0.7, 0.55]), g.STATIC_DRAW);
  var corner = g.getAttribLocation(program, "corner");
  g.enableVertexAttribArray(corner);
  g.vertexAttribPointer(corner, 2, g.FLOAT, false, 0, 0);
  g.clearColor(0.1, 0.2, 0.3, 1.0);
  g.clear(g.COLOR_BUFFER_BIT);
  g.drawArrays(g.TRIANGLE_STRIP, 0, 4);
  return g.canvas.toDataURL();
});

signal("web.webgl2.available", function () {
  return !!document.createElement("canvas").getContext("webgl2");
});
parameterSignal("web.webgl2.version", gl2, "VERSION");
parameterSignal("web.webgl2.max_3d_texture_size", gl2, "MAX_3D_TEXTURE_SIZE");
parameterSignal("web.webgl2.max_samples", gl2, "MAX_SAMPLES");
signal("web.webgl2.extensions", function () { return gl2().getSupportedExtensions(); });

// ---- WebGPU ----

var gpuAdapter = once(function () {
  return need(navigator.gpu, "navigator.gpu").requestAdapter().then(function (adapter) {
    if (!adapter) throw new Absent("navigator.gpu.requestAdapter() resolved to null");
    return adapter;
  });
});

signal("web.webgpu.available", function () { return "gpu" in navigator; });
signal("web.webgpu.adapter_info", function () {
  return gpuAdapter().then(function (adapter) {
    // Newer engines have adapter.info. Older ones had the method requestAdapterInfo().
    if (adapter.info) return adapter.info;
    if (adapter.requestAdapterInfo) return adapter.requestAdapterInfo();
    throw new Absent("the adapter has neither info nor requestAdapterInfo()");
  }).then(function (info) {
    return ["vendor", "architecture", "device", "description"].map(function (key) {
      return key + "=" + (info[key] || "(empty)");
    });
  });
});
signal("web.webgpu.features", function () {
  return gpuAdapter().then(function (adapter) {
    var names = [];
    adapter.features.forEach(function (name) { names.push(name); });
    return names.sort();
  });
});
signal("web.webgpu.preferred_format", function () {
  return need(navigator.gpu, "navigator.gpu").getPreferredCanvasFormat();
});

// ---- audio ----

// Renders a short tone through a compressor without playing it. The arithmetic differs
// slightly between engines and CPU types, and so do the samples.
var renderedAudio = once(function () {
  var Offline = need(window.OfflineAudioContext || window.webkitOfflineAudioContext, "OfflineAudioContext");
  var context = new Offline(1, 8000, 44100);
  var oscillator = context.createOscillator();
  oscillator.type = "sawtooth";
  oscillator.frequency.value = 880;
  var compressor = context.createDynamicsCompressor();
  compressor.threshold.value = -40;
  compressor.knee.value = 30;
  compressor.ratio.value = 10;
  compressor.attack.value = 0.002;
  compressor.release.value = 0.2;
  oscillator.connect(compressor);
  compressor.connect(context.destination);
  oscillator.start(0);
  return new Promise(function (resolve, reject) {
    context.oncomplete = function (event) { resolve(event.renderedBuffer.getChannelData(0)); };
    var rendering = context.startRendering();
    if (rendering && rendering.then) rendering.then(null, reject);
  });
});

signal("web.audio.offline_sum", function () {
  return renderedAudio().then(function (samples) {
    var sum = 0;
    for (var i = 4000; i < samples.length; i++) sum += Math.abs(samples[i]);
    return sum;
  });
});
// 500 samples from the middle of the tone. Kotlin hashes them.
signal("web.audio.offline_hash", function () {
  return renderedAudio().then(function (samples) { return samples.subarray(4000, 4500); });
});

// A live context is created only to read its properties. It plays nothing and is closed at the end.
var liveAudio = once(function () {
  var Live = need(window.AudioContext || window.webkitAudioContext, "AudioContext");
  return new Live();
});

signal("web.audio.sample_rate", function () { return liveAudio().sampleRate; });
signal("web.audio.base_latency", function () { return liveAudio().baseLatency; });
signal("web.audio.output_latency", function () { return liveAudio().outputLatency; });
signal("web.audio.max_channel_count", function () { return liveAudio().destination.maxChannelCount; });
signal("web.audio.channel_count", function () { return liveAudio().destination.channelCount; });
signal("web.audio.state", function () { return liveAudio().state; });

// ---- fonts ----

// Families shipped with Android, added by phone makers, or common on desktop systems.
var FONT_CANDIDATES = [
  "Roboto", "Roboto Condensed", "Roboto Mono", "Roboto Flex", "Roboto Serif", "Noto Sans", "Noto Serif",
  "Noto Sans CJK JP", "Noto Sans CJK SC", "Noto Sans Arabic", "Noto Sans Devanagari", "Noto Color Emoji",
  "Droid Sans", "Droid Sans Mono", "Droid Serif", "Cutive Mono", "Coming Soon", "Dancing Script",
  "Carrois Gothic SC", "Source Sans Pro", "Google Sans", "Google Sans Text", "Product Sans",
  "SamsungOne", "Samsung Sans", "SEC Roboto Light", "One UI Sans", "OnePlus Sans", "OnePlus Slate",
  "MiSans", "Mi Lan Pro", "HarmonyOS Sans", "OPPO Sans", "Nothing Font",
  "Arial", "Helvetica", "Helvetica Neue", "Times New Roman", "Courier New", "Verdana", "Georgia",
  "Tahoma", "Trebuchet MS", "Comic Sans MS", "Segoe UI", "Calibri", "San Francisco", "Menlo",
  "Ubuntu", "DejaVu Sans", "Liberation Sans", "Open Sans", "Lato", "Fira Sans"
];

// A family is present if text set in it, with a generic fallback, is not the width of the
// same text in the fallback alone. Three fallbacks, so a family that is itself one of the
// defaults is still found through the other two.
var detectedFonts = once(function () {
  var g = need(document.createElement("canvas").getContext("2d"), "canvas.getContext('2d')");
  var sample = "mmMwWLliI0O&1 The five boxing wizards jump";
  var fallbacks = ["monospace", "sans-serif", "serif"];
  function width(family) {
    g.font = "72px " + family;
    return g.measureText(sample).width;
  }
  var fallbackWidths = fallbacks.map(width);
  return FONT_CANDIDATES.filter(function (name) {
    return fallbacks.some(function (fallback, i) {
      return width("'" + name + "', " + fallback) !== fallbackWidths[i];
    });
  });
});

signal("web.fonts.detected", function () { return detectedFonts(); });
// The same list again. Kotlin hashes this copy.
signal("web.fonts.hash", function () { return detectedFonts(); });
signal("web.fonts.candidates", function () { return FONT_CANDIDATES; });

// ---- voices, media devices, codecs, keyboard ----

signal("web.speech.voices", function () {
  var synth = need(window.speechSynthesis, "window.speechSynthesis");
  function list() {
    return synth.getVoices().map(function (voice) {
      return voice.name + " (" + voice.lang + (voice.localService ? ", local)" : ", remote)");
    });
  }
  var now = list();
  if (now.length > 0) return now;
  // The list is often filled a moment after the first call.
  return new Promise(function (resolve) {
    synth.onvoiceschanged = function () { resolve(list()); };
    setTimeout(function () { resolve(list()); }, 1000);
  });
});

signal("web.media_devices.list", function () {
  return need(navigator.mediaDevices, "navigator.mediaDevices").enumerateDevices().then(function (devices) {
    return devices.map(function (device) {
      return device.kind +
        (device.label ? " \"" + device.label + "\"" : " (label hidden)") +
        (device.deviceId ? " (has device ID)" : " (no device ID)");
    });
  });
});

var MEDIA_TYPES = [
  "video/mp4; codecs=\"avc1.42E01E\"", "video/mp4; codecs=\"avc1.640028\"",
  "video/mp4; codecs=\"hev1.1.6.L93.B0\"", "video/mp4; codecs=\"av01.0.05M.08\"",
  "video/webm; codecs=\"vp8\"", "video/webm; codecs=\"vp9\"", "video/webm; codecs=\"av01.0.05M.08\"",
  "video/ogg; codecs=\"theora\"", "video/3gpp", "application/vnd.apple.mpegurl",
  "audio/mpeg", "audio/mp4; codecs=\"mp4a.40.2\"", "audio/mp4; codecs=\"ac-3\"", "audio/mp4; codecs=\"ec-3\"",
  "audio/ogg; codecs=\"vorbis\"", "audio/ogg; codecs=\"opus\"", "audio/webm; codecs=\"opus\"",
  "audio/flac", "audio/wav; codecs=\"1\"", "audio/aac", "audio/amr"
];

signal("web.codecs.can_play_type", function () {
  var video = document.createElement("video");
  return MEDIA_TYPES.map(function (type) { return type + " = " + (video.canPlayType(type) || "no"); });
});
signal("web.codecs.media_source", function () {
  var source = need(window.MediaSource, "window.MediaSource");
  return MEDIA_TYPES.map(function (type) { return type + " = " + (source.isTypeSupported(type) ? "yes" : "no"); });
});

signal("web.keyboard.layout", function () {
  var keys = ["KeyQ", "KeyW", "KeyY", "KeyZ", "KeyA", "KeyM", "Semicolon", "Minus", "BracketLeft", "Backquote"];
  return need(navigator.keyboard, "navigator.keyboard").getLayoutMap().then(function (map) {
    return keys.map(function (key) { return key + "=" + map.get(key); });
  });
});

// ---- battery, network, storage, permissions ----

var battery = once(function () {
  return need(navigator.getBattery, "navigator.getBattery").call(navigator);
});

function batterySignal(id, property) {
  signal(id, function () { return battery().then(function (manager) { return manager[property]; }); });
}

batterySignal("web.battery.charging", "charging");
batterySignal("web.battery.level", "level");
batterySignal("web.battery.charging_time", "chargingTime");
batterySignal("web.battery.discharging_time", "dischargingTime");

function connectionSignal(id, property) {
  signal(id, function () { return need(navigator.connection, "navigator.connection")[property]; });
}

connectionSignal("web.connection.effective_type", "effectiveType");
connectionSignal("web.connection.downlink", "downlink");
connectionSignal("web.connection.rtt", "rtt");
connectionSignal("web.connection.save_data", "saveData");
connectionSignal("web.connection.type", "type");

var storageEstimate = once(function () {
  return need(navigator.storage, "navigator.storage").estimate();
});

signal("web.storage.quota", function () { return storageEstimate().then(function (e) { return e.quota; }); });
signal("web.storage.usage", function () { return storageEstimate().then(function (e) { return e.usage; }); });
// Reading a storage object can itself throw when storage is switched off, so each is tried alone.
signal("web.storage.apis", function () {
  return ["localStorage", "sessionStorage", "indexedDB", "caches", "openDatabase"].map(function (name) {
    try {
      var value = window[name];
      return name + "=" + (value === undefined || value === null ? String(value) : "present");
    } catch (err) {
      return name + "=" + String(err);
    }
  });
});

signal("web.permissions.states", function () {
  var permissions = need(navigator.permissions, "navigator.permissions");
  var names = [
    "geolocation", "notifications", "camera", "microphone", "persistent-storage", "midi",
    "clipboard-read", "clipboard-write", "accelerometer", "gyroscope", "magnetometer",
    "background-sync", "payment-handler", "screen-wake-lock", "storage-access", "local-fonts",
    "window-management"
  ];
  return Promise.all(names.map(function (name) {
    var query;
    try {
      query = permissions.query({ name: name });
    } catch (err) {
      query = Promise.reject(err);
    }
    // A name the engine does not know is rejected with a TypeError. That is shown as the answer.
    return query.then(
      function (status) { return name + "=" + status.state; },
      function (err) { return name + "=" + (err && err.name ? err.name : String(err)); }
    );
  }));
});

// ---- JavaScript engine ----

// The last digits of these results depend on the maths library the engine was built with.
signal("web.engine.math", function () {
  return [
    "Math.tan(-1e300)=" + Math.tan(-1e300),
    "Math.sin(1e22)=" + Math.sin(1e22),
    "Math.cosh(10)=" + Math.cosh(10),
    "Math.sinh(1)=" + Math.sinh(1),
    "Math.expm1(1)=" + Math.expm1(1),
    "Math.atanh(0.5)=" + Math.atanh(0.5),
    "Math.log1p(10)=" + Math.log1p(10),
    "Math.pow(Math.PI, -100)=" + Math.pow(Math.PI, -100),
    "Math.exp(1) - Math.E=" + (Math.exp(1) - Math.E)
  ];
});
signal("web.engine.error_stack", function () {
  return String(new Error("probe").stack).split("\n").slice(0, 3).join(" | ");
});
// Each engine words this TypeError differently.
signal("web.engine.error_message", function () {
  var nothing = null;
  try {
    return nothing.probe;
  } catch (err) {
    return err.message;
  }
});
signal("web.engine.eval_length", function () { return eval.toString().length; });
signal("web.engine.js_heap_limit", function () {
  return need(performance.memory, "performance.memory").jsHeapSizeLimit;
});
// Which of a fixed list of globals exist. The set differs between browsers, between a
// browser and a WebView, and between versions.
signal("web.engine.features", function () {
  var inWindow = [
    "chrome", "WebAssembly", "SharedArrayBuffer", "OffscreenCanvas", "Notification", "PushManager",
    "PaymentRequest", "RTCPeerConnection", "SpeechRecognition", "webkitSpeechRecognition",
    "BarcodeDetector", "NDEFReader", "showOpenFilePicker", "Sensor", "DeviceOrientationEvent",
    "TouchEvent", "PointerEvent", "ontouchstart", "BroadcastChannel", "IdleDetector", "WebTransport"
  ];
  var inNavigator = [
    "serviceWorker", "bluetooth", "usb", "serial", "hid", "share", "vibrate", "credentials",
    "geolocation", "clipboard", "wakeLock", "xr", "locks", "contacts", "getInstalledRelatedApps"
  ];
  return inWindow.filter(function (name) { return name in window; })
    .concat(inNavigator.filter(function (name) { return name in navigator; })
      .map(function (name) { return "navigator." + name; }));
});

// ---- report ----

Promise.all(pending).then(function () {
  try { liveAudio().close(); } catch (err) { /* there was no context to close */ }
  // Without the bridge (the file opened in a desktop browser) the result is only kept here.
  window.tattleResults = results;
  if (typeof TattleBridge !== "undefined") TattleBridge.done(JSON.stringify(results));
});
