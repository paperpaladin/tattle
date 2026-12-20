// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.MediaDrm
import android.os.Build
import android.os.PersistableBundle
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.util.UUID

// MediaDrm needs no permission at any targetSdk. Constructing it and reading properties
// works offline. Opening a session can fail with NotProvisionedException, and this app
// cannot provision because it has no INTERNET permission. That failure is shown as it is.

private val SCHEMES = listOf(
    Triple("widevine", "Widevine", UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")),
    Triple("clearkey", "ClearKey", UUID.fromString("e2719d58-a985-b3c9-781a-b030af78d30e")),
    Triple("playready", "PlayReady", UUID.fromString("9a04f079-9840-4286-ab92-e65be0885f95")),
)

// vendor, version, description and algorithms are the documented standard properties.
// The rest are Widevine plugin properties. A plugin that lacks one throws, and the row shows that.
private val STRING_PROPERTIES = listOf(
    MediaDrm.PROPERTY_VENDOR, MediaDrm.PROPERTY_VERSION, MediaDrm.PROPERTY_DESCRIPTION, MediaDrm.PROPERTY_ALGORITHMS,
    "securityLevel", "systemId", "hdcpLevel", "maxHdcpLevel", "maxNumberOfSessions", "numberOfOpenSessions",
    "privacyMode", "sessionSharing", "usageReportingSupport",
)

private fun drmSecurityLevelName(level: Int): String = when (level) {
    MediaDrm.SECURITY_LEVEL_UNKNOWN -> "SECURITY_LEVEL_UNKNOWN"
    MediaDrm.SECURITY_LEVEL_SW_SECURE_CRYPTO -> "SECURITY_LEVEL_SW_SECURE_CRYPTO"
    MediaDrm.SECURITY_LEVEL_SW_SECURE_DECODE -> "SECURITY_LEVEL_SW_SECURE_DECODE"
    MediaDrm.SECURITY_LEVEL_HW_SECURE_CRYPTO -> "SECURITY_LEVEL_HW_SECURE_CRYPTO"
    MediaDrm.SECURITY_LEVEL_HW_SECURE_DECODE -> "SECURITY_LEVEL_HW_SECURE_DECODE"
    MediaDrm.SECURITY_LEVEL_HW_SECURE_ALL -> "SECURITY_LEVEL_HW_SECURE_ALL"
    else -> "unknown"
} + " ($level)"

private fun hdcpLevelName(level: Int): String = when (level) {
    MediaDrm.HDCP_LEVEL_UNKNOWN -> "HDCP_LEVEL_UNKNOWN"
    MediaDrm.HDCP_NONE -> "HDCP_NONE"
    MediaDrm.HDCP_V1 -> "HDCP_V1"
    MediaDrm.HDCP_V2 -> "HDCP_V2"
    MediaDrm.HDCP_V2_1 -> "HDCP_V2_1"
    MediaDrm.HDCP_V2_2 -> "HDCP_V2_2"
    MediaDrm.HDCP_V2_3 -> "HDCP_V2_3"
    MediaDrm.HDCP_NO_DIGITAL_OUTPUT -> "HDCP_NO_DIGITAL_OUTPUT"
    else -> "unknown"
} + " ($level)"

private fun bundleText(bundle: PersistableBundle): String = bundle.keySet().sorted().joinToString(", ") { key ->
    val value = bundle.get(key)
    "$key=" + if (value is PersistableBundle) "{${bundleText(value)}}" else value
}

private fun schemeName(uuid: UUID): String = SCHEMES.firstOrNull { it.third == uuid }?.let { "${it.second} $uuid" } ?: uuid.toString()

internal fun mediaDrmFields(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val fields = mutableListOf(
        // The inventory said API 33. The reference and api-versions.xml say 30.
        field("id.mediadrm.supported_schemes", s(R.string.id_drm_supported_schemes), "MediaDrm.getSupportedCryptoSchemes()", minSdk = 30) {
            MediaDrm.getSupportedCryptoSchemes().map(::schemeName)
        },
    )
    for ((key, name, uuid) in SCHEMES) {
        val prefix = "id.mediadrm.$key"
        fields += field("$prefix.supported", s(R.string.id_drm_supported, name), "MediaDrm.isCryptoSchemeSupported($uuid)") {
            MediaDrm.isCryptoSchemeSupported(uuid)
        }
        // An unsupported scheme throws UnsupportedSchemeException here, and every row below shows it.
        val opened = runCatching { MediaDrm(uuid) }
        try {
            // The Android identifier guidance calls the Widevine ID a per-APK identifier. Stability is
            // tagged as until factory reset, which the reference does not state. See the report.
            fields += field(
                "$prefix.device_unique_id", s(R.string.id_drm_unique_id, name), "MediaDrm.getPropertyByteArray(\"deviceUniqueId\")",
                stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
            ) { opened.getOrThrow().getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID).toHex() }
            fields += field(
                "$prefix.device_unique_id_sha256", s(R.string.id_drm_unique_id_sha256, name),
                "SHA-256 of MediaDrm.getPropertyByteArray(\"deviceUniqueId\")",
                stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
            ) { sha256Hex(opened.getOrThrow().getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)) }
            for (property in STRING_PROPERTIES) {
                val label = if (key == "widevine" && property == "securityLevel") {
                    s(R.string.id_drm_widevine_level)
                } else {
                    s(R.string.id_drm_property, name, property)
                }
                fields += field("$prefix.property.$property", label, "MediaDrm.getPropertyString(\"$property\")") {
                    opened.getOrThrow().getPropertyString(property)
                }
            }
            fields += field(
                "$prefix.session_security_level", s(R.string.id_drm_session_level, name),
                "MediaDrm.getSecurityLevel(openSession())", minSdk = 28,
            ) {
                val drm = opened.getOrThrow()
                val session = drm.openSession()
                try {
                    drmSecurityLevelName(drm.getSecurityLevel(session))
                } finally {
                    drm.closeSession(session)
                }
            }
            // Not a device value: a constant to pass to openSession(int) to ask for the highest level.
            fields += field(
                "$prefix.max_security_level", s(R.string.id_drm_max_level, name), "MediaDrm.getMaxSecurityLevel()", minSdk = 28,
            ) { MediaDrm.getMaxSecurityLevel() }
            fields += field(
                "$prefix.connected_hdcp_level", s(R.string.id_drm_connected_hdcp, name), "MediaDrm.getConnectedHdcpLevel()", minSdk = 28,
            ) { hdcpLevelName(opened.getOrThrow().connectedHdcpLevel) }
            fields += field(
                "$prefix.max_hdcp_level", s(R.string.id_drm_max_hdcp, name), "MediaDrm.getMaxHdcpLevel()", minSdk = 28,
            ) { hdcpLevelName(opened.getOrThrow().maxHdcpLevel) }
            fields += field(
                "$prefix.open_session_count", s(R.string.id_drm_open_sessions, name), "MediaDrm.getOpenSessionCount()", minSdk = 28,
            ) { opened.getOrThrow().openSessionCount }
            fields += field(
                "$prefix.max_session_count", s(R.string.id_drm_max_sessions, name), "MediaDrm.getMaxSessionCount()", minSdk = 28,
            ) { opened.getOrThrow().maxSessionCount }
            fields += field("$prefix.metrics", s(R.string.id_drm_metrics, name), "MediaDrm.getMetrics()", minSdk = 28) {
                bundleText(opened.getOrThrow().metrics)
            }
        } finally {
            // close() replaced release() in API 28.
            runCatching { opened.getOrNull()?.let { if (Build.VERSION.SDK_INT >= 28) it.close() else @Suppress("DEPRECATION") it.release() } }
        }
    }
    return fields
}
