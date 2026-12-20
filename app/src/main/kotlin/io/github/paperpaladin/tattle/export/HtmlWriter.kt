// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Section

/** Escapes text for element content and for double- or single-quoted attributes. */
fun escapeHtml(s: String): String = buildString(s.length + 16) {
    for (c in s) when (c) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(c)
    }
}

private const val STYLE = """
:root{color-scheme:light dark;--bg:#fff;--fg:#1c1b1f;--muted:#5f5b66;--line:#d6d2dc;--chip:#e8e4ee}
@media (prefers-color-scheme:dark){:root{--bg:#141318;--fg:#e6e1e9;--muted:#a9a4b0;--line:#3a3740;--chip:#2c2a33}}
body{margin:0 auto;max-width:60rem;padding:1rem;background:var(--bg);color:var(--fg);font:15px/1.4 system-ui,sans-serif}
h1{font-size:1.4rem;margin:.2em 0}
.meta{color:var(--muted);margin:.2em 0 1em}
#q{width:100%;box-sizing:border-box;padding:.5em;font:inherit;color:inherit;background:var(--bg);border:1px solid var(--line);border-radius:6px}
details{border-top:1px solid var(--line);margin-top:.8em;padding-top:.3em}
summary{cursor:pointer;font-weight:600;padding:.3em 0}
.row{padding:.35em 0;border-bottom:1px solid var(--line)}
.row[hidden],details[hidden]{display:none}
.l{color:var(--muted);font-size:.85em}
.v{font-family:ui-monospace,monospace;white-space:pre-wrap;overflow-wrap:anywhere}
.t{float:right;margin-left:.5em;padding:0 .4em;border-radius:4px;background:var(--chip);font-size:.75em}
.s{color:var(--muted);font-size:.75em;overflow-wrap:anywhere}
"""

private const val SCRIPT =
    "var q=document.getElementById('q');q.addEventListener('input',function(){" +
        "var t=q.value.toLowerCase();" +
        "document.querySelectorAll('.row').forEach(function(r){r.hidden=t!==''&&r.dataset.t.indexOf(t)<0});" +
        "document.querySelectorAll('details').forEach(function(d){" +
        "var any=!t||d.querySelector('.row:not([hidden])')!==null;d.hidden=!any;if(t&&any)d.open=true})})"

/** One self-contained page: inline CSS, one inline script for the search box, nothing fetched. */
fun writeHtml(sections: List<Section>, meta: ExportMeta, labels: ExportLabels): String = buildString {
    val e = ::escapeHtml
    append("<!doctype html>\n<html>\n<head>\n<meta charset=\"utf-8\">\n")
    append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n")
    append("<title>").append(e(labels.title)).append("</title>\n<style>").append(STYLE).append("</style>\n</head>\n<body>\n")
    append("<h1>").append(e(labels.title)).append("</h1>\n<p class=\"meta\">")
    append(e(labels.exportedAt)).append(": ").append(e(meta.exportedAt)).append("<br>")
    append(e(labels.app)).append(": ").append(e(meta.appVersionName)).append(" (").append(meta.appVersionCode).append(")<br>")
    append(e(labels.device)).append(": ").append(e(meta.deviceModel)).append("<br>")
    append(e(labels.android)).append(": ").append(e(meta.androidRelease)).append(" (API ").append(meta.sdk).append(")<br>")
    append(e(labels.redaction)).append(": ").append(e(labels.levelName(meta.level))).append("</p>\n")
    append("<input id=\"q\" type=\"search\" placeholder=\"").append(e(labels.searchHint))
        .append("\" aria-label=\"").append(e(labels.searchHint)).append("\">\n")
    for (s in sections) {
        append("<details>\n<summary>").append(e(s.title)).append(" (").append(s.fields.size).append(")</summary>\n")
        for (f in s.fields) {
            val value = labels.valueText(f.value)
            val search = "${f.label} $value ${f.id} ${f.source}".lowercase()
            append("<div class=\"row\" data-t=\"").append(e(search)).append("\">")
            append("<span class=\"t\">").append(e(labels.accessTier(f.access))).append("</span>")
            append("<div class=\"l\">").append(e(f.label)).append("</div>")
            append("<div class=\"v\">").append(e(value)).append("</div>")
            append("<div class=\"s\">").append(e(labels.source)).append(": ").append(e(f.source))
            accessName(f.access)?.let { append(" | ").append(e(labels.access)).append(": ").append(e(it)) }
            f.stability?.let { append(" | ").append(e(labels.stability)).append(": ").append(e(it.name)) }
            if (f.sensitive) append(" | ").append(e(labels.sensitive))
            append("</div></div>\n")
        }
        append("</details>\n")
    }
    append("<script>").append(SCRIPT).append("</script>\n</body>\n</html>\n")
}
