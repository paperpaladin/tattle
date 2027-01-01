// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.GnssCapabilities
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * GNSS and location without any permission: the chip's hardware model and year, every capability flag, the antenna
 * list, the location providers and their properties, and the state of the location permissions. None of these
 * is annotated with a permission in platform 37.2. The live satellite rows and the last known fix ages are in
 * GnssLive.kt, behind ACCESS_FINE_LOCATION.
 *
 * Capability flags by release: getGnssCapabilities() is API 30; hasMeasurements(), hasNavigationMessages() and
 * hasAntennaInfo() are 31; the other 25 flags and getGnssSignalTypes() were added in 34; the engine restart flag in 37.
 * docs/android-docs-audit.md row 67 asks for these. The hardware model name and the year of hardware are API 28.
 *
 * NMEA has no capability flag in GnssCapabilities, so support for it cannot be read without registering a listener,
 * which needs fine location and is not done here (a continuing satellite view is a later milestone).
 */
internal fun gnssFields(context: Context, live: RadioLive): List<Field> =
    radioGroup(context, "gnss.hardware") { gnssHardwareFields(context) } +
        radioGroup(context, "gnss.capabilities") { gnssCapabilityFields(context) } +
        radioGroup(context, "gnss.providers") { gnssProviderFields(context) } +
        radioGroup(context, "gnss.permissions") { gnssPermissionFields(context) } +
        radioGroup(context, "gnss.live") { gnssLiveFields(context, live) }

private fun gnssNoManager(context: Context) = FieldValue.Unavailable(context.getString(R.string.gnss_no_manager))

private fun gnssHardwareFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val lmResult = runCatching { context.getSystemService(LocationManager::class.java) }
    val noLm = gnssNoManager(context)
    val pm = context.packageManager
    return listOf(
        field("gnss.explanation", s(R.string.gnss_hardware_explanation_label), "LocationManager.getGnssHardwareModelName()") {
            s(R.string.explain_gnss_hardware)
        },
        field("gnss.hardware.model", s(R.string.gnss_hardware_model), "LocationManager.getGnssHardwareModelName(), API 28", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            lmResult.getOrThrow()?.gnssHardwareModelName ?: FieldValue.Unavailable(s(R.string.gnss_no_model))
        },
        field("gnss.hardware.year", s(R.string.gnss_hardware_year), "LocationManager.getGnssYearOfHardware(), API 28", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            lmResult.getOrThrow()?.gnssYearOfHardware?.let { if (it == 0) FieldValue.Unavailable(s(R.string.gnss_year_zero)) else it.toString() } ?: noLm
        },
        field("gnss.feature.location", s(R.string.gnss_feature_location), "PackageManager.hasSystemFeature(FEATURE_LOCATION)") {
            pm.hasSystemFeature(PackageManager.FEATURE_LOCATION)
        },
        field("gnss.feature.gps", s(R.string.gnss_feature_gps), "PackageManager.hasSystemFeature(FEATURE_LOCATION_GPS)") {
            pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
        },
        field("gnss.feature.network", s(R.string.gnss_feature_network), "PackageManager.hasSystemFeature(FEATURE_LOCATION_NETWORK)") {
            pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_NETWORK)
        },
        field("gnss.geocoder.present", s(R.string.gnss_geocoder_present), "Geocoder.isPresent()") { Geocoder.isPresent() },
        field("gnss.nmea.support", s(R.string.gnss_nmea_support), "no capability flag: LocationManager.addNmeaListener() is the only test, and needs ACCESS_FINE_LOCATION") {
            FieldValue.Unavailable(s(R.string.gnss_nmea_reason))
        },
    )
}

@Suppress("DEPRECATION")
private fun gnssCapabilityFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val capsResult = if (Build.VERSION.SDK_INT >= 30) {
        runCatching { context.getSystemService(LocationManager::class.java)?.gnssCapabilities }
    } else {
        Result.success<GnssCapabilities?>(null)
    }
    val noCaps = FieldValue.Unavailable(s(R.string.gnss_no_capabilities))
    val hw = Stability.PERMANENT_HARDWARE
    val rows = mutableListOf<Field>()

    // The three 31 flags first, then the 34 flags in the order the reference lists them. Each is its own row.
    rows += field("gnss.cap.gnss_antenna_info", s(R.string.gnss_cap_antenna_info_old), "GnssCapabilities.hasGnssAntennaInfo(), API 30, deprecated in 31", stability = hw, minSdk = 30) {
        capsResult.getOrThrow()?.hasGnssAntennaInfo() ?: noCaps
    }
    rows += field("gnss.cap.antenna_info", s(R.string.gnss_cap_antenna_info), "GnssCapabilities.hasAntennaInfo(), API 31", stability = hw, minSdk = 31) {
        capsResult.getOrThrow()?.hasAntennaInfo() ?: noCaps
    }
    rows += field("gnss.cap.measurements", s(R.string.gnss_cap_measurements), "GnssCapabilities.hasMeasurements(), API 31. Flag only: no measurement callback is registered", stability = hw, minSdk = 31) {
        capsResult.getOrThrow()?.hasMeasurements() ?: noCaps
    }
    rows += field("gnss.cap.navigation_messages", s(R.string.gnss_cap_nav_messages), "GnssCapabilities.hasNavigationMessages(), API 31", stability = hw, minSdk = 31) {
        capsResult.getOrThrow()?.hasNavigationMessages() ?: noCaps
    }
    rows += field("gnss.cap.msb", s(R.string.gnss_cap_msb), "GnssCapabilities.hasMsb(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMsb() ?: noCaps
    }
    rows += field("gnss.cap.msa", s(R.string.gnss_cap_msa), "GnssCapabilities.hasMsa(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMsa() ?: noCaps
    }
    rows += field("gnss.cap.single_shot_fix", s(R.string.gnss_cap_single_shot), "GnssCapabilities.hasSingleShotFix(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasSingleShotFix() ?: noCaps
    }
    rows += field("gnss.cap.on_demand_time", s(R.string.gnss_cap_on_demand_time), "GnssCapabilities.hasOnDemandTime(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasOnDemandTime() ?: noCaps
    }
    rows += field("gnss.cap.geofencing", s(R.string.gnss_cap_geofencing), "GnssCapabilities.hasGeofencing(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasGeofencing() ?: noCaps
    }
    rows += field("gnss.cap.scheduling", s(R.string.gnss_cap_scheduling), "GnssCapabilities.hasScheduling(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasScheduling() ?: noCaps
    }
    rows += field("gnss.cap.low_power_mode", s(R.string.gnss_cap_low_power), "GnssCapabilities.hasLowPowerMode(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasLowPowerMode() ?: noCaps
    }
    rows += field("gnss.cap.satellite_blocklist", s(R.string.gnss_cap_blocklist), "GnssCapabilities.hasSatelliteBlocklist(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasSatelliteBlocklist() ?: noCaps
    }
    rows += field("gnss.cap.satellite_pvt", s(R.string.gnss_cap_pvt), "GnssCapabilities.hasSatellitePvt(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasSatellitePvt() ?: noCaps
    }
    rows += field("gnss.cap.accumulated_delta_range", s(R.string.gnss_cap_adr), "GnssCapabilities.hasAccumulatedDeltaRange(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.let { gnssCapabilityName(it.hasAccumulatedDeltaRange()) } ?: noCaps
    }
    rows += field("gnss.cap.corrections", s(R.string.gnss_cap_corrections), "GnssCapabilities.hasMeasurementCorrections(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrections() ?: noCaps
    }
    rows += field("gnss.cap.corrections_driving", s(R.string.gnss_cap_corrections_driving), "GnssCapabilities.hasMeasurementCorrectionsForDriving(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrectionsForDriving() ?: noCaps
    }
    rows += field("gnss.cap.corrections_los_sats", s(R.string.gnss_cap_corrections_los), "GnssCapabilities.hasMeasurementCorrectionsLosSats(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrectionsLosSats() ?: noCaps
    }
    rows += field("gnss.cap.corrections_excess_path", s(R.string.gnss_cap_corrections_excess), "GnssCapabilities.hasMeasurementCorrectionsExcessPathLength(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrectionsExcessPathLength() ?: noCaps
    }
    rows += field("gnss.cap.corrections_reflecting_plane", s(R.string.gnss_cap_corrections_plane), "GnssCapabilities.hasMeasurementCorrectionsReflectingPlane(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrectionsReflectingPlane() ?: noCaps
    }
    rows += field("gnss.cap.correlation_vectors", s(R.string.gnss_cap_correlation), "GnssCapabilities.hasMeasurementCorrelationVectors(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasMeasurementCorrelationVectors() ?: noCaps
    }
    rows += field("gnss.cap.power_total", s(R.string.gnss_cap_power_total), "GnssCapabilities.hasPowerTotal(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerTotal() ?: noCaps
    }
    rows += field("gnss.cap.power_singleband_tracking", s(R.string.gnss_cap_power_sb_track), "GnssCapabilities.hasPowerSinglebandTracking(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerSinglebandTracking() ?: noCaps
    }
    rows += field("gnss.cap.power_multiband_tracking", s(R.string.gnss_cap_power_mb_track), "GnssCapabilities.hasPowerMultibandTracking(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerMultibandTracking() ?: noCaps
    }
    rows += field("gnss.cap.power_singleband_acquisition", s(R.string.gnss_cap_power_sb_acq), "GnssCapabilities.hasPowerSinglebandAcquisition(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerSinglebandAcquisition() ?: noCaps
    }
    rows += field("gnss.cap.power_multiband_acquisition", s(R.string.gnss_cap_power_mb_acq), "GnssCapabilities.hasPowerMultibandAcquisition(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerMultibandAcquisition() ?: noCaps
    }
    rows += field("gnss.cap.power_other_modes", s(R.string.gnss_cap_power_other), "GnssCapabilities.hasPowerOtherModes(), API 34", stability = hw, minSdk = 34) {
        capsResult.getOrThrow()?.hasPowerOtherModes() ?: noCaps
    }
    rows += field("gnss.cap.engine_restart", s(R.string.gnss_cap_engine_restart), "GnssCapabilities.hasGnssEngineRestartAfterPowerModeChange(), API 37", stability = hw, minSdk = 37) {
        capsResult.getOrThrow()?.hasGnssEngineRestartAfterPowerModeChange() ?: noCaps
    }
    rows += field("gnss.cap.signal_types", s(R.string.gnss_cap_signal_types), "GnssCapabilities.getGnssSignalTypes(), API 34", stability = hw, minSdk = 34) {
        val caps = capsResult.getOrThrow() ?: return@field noCaps
        caps.gnssSignalTypes.map { t ->
            "${gnssConstellationName(t.constellationType)} ${t.carrierFrequencyHz / 1_000_000.0} MHz ${t.codeType}"
        }.ifEmpty { FieldValue.Unavailable(s(R.string.gnss_no_signal_types)) }
    }
    rows += field("gnss.antennas", s(R.string.gnss_antennas), "LocationManager.getGnssAntennaInfos(), API 31", stability = hw, minSdk = 31) {
        val lm = context.getSystemService(LocationManager::class.java) ?: return@field gnssNoManager(context)
        val list = lm.gnssAntennaInfos.orEmpty()
        if (list.isEmpty()) FieldValue.Unavailable(s(R.string.gnss_no_antennas)) else context.resources.getQuantityString(R.plurals.gnss_antennas_value, list.size, list.size, list.joinToString(", ") { "${it.carrierFrequencyMHz} MHz" })
    }
    return rows
}

@Suppress("DEPRECATION")
private fun gnssProviderFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val lmResult = runCatching { context.getSystemService(LocationManager::class.java) }
    val noLm = gnssNoManager(context)
    val rows = mutableListOf<Field>()
    rows += field("gnss.location.enabled", s(R.string.gnss_location_enabled), "LocationManager.isLocationEnabled(), API 28", minSdk = 28) {
        lmResult.getOrThrow()?.isLocationEnabled ?: noLm
    }
    // Settings.Secure.LOCATION_MODE is deprecated from API 28 but is still the only way to see the mode's name.
    rows += field("gnss.location.mode", s(R.string.gnss_location_mode), "Settings.Secure.LOCATION_MODE, deprecated in API 28") {
        gnssLocationModeName(Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE))
    }
    rows += field("gnss.providers.all", s(R.string.gnss_providers_all), "LocationManager.getAllProviders()") {
        lmResult.getOrThrow()?.allProviders ?: noLm
    }
    rows += field("gnss.providers.enabled", s(R.string.gnss_providers_enabled), "LocationManager.getProviders(true)") {
        lmResult.getOrThrow()?.getProviders(true)?.ifEmpty { null } ?: FieldValue.Unavailable(s(R.string.gnss_no_enabled_providers))
    }
    val names = runCatching { lmResult.getOrThrow()?.allProviders.orEmpty() }.getOrDefault(emptyList())
    for (name in names) {
        rows += field("gnss.provider.$name.enabled", s(R.string.gnss_provider_enabled, name), "LocationManager.isProviderEnabled(\"$name\")") {
            lmResult.getOrThrow()?.isProviderEnabled(name) ?: noLm
        }
        rows += field("gnss.provider.$name.properties", s(R.string.gnss_provider_properties, name), "LocationManager.getProviderProperties(\"$name\"), API 31", minSdk = 31) {
            val p = lmResult.getOrThrow()?.getProviderProperties(name) ?: return@field FieldValue.Unavailable(s(R.string.gnss_no_properties))
            s(
                R.string.gnss_properties_value, gnssProviderAccuracyName(p.accuracy), gnssPowerUsageName(p.powerUsage),
                p.hasAltitudeSupport(), p.hasSpeedSupport(), p.hasBearingSupport(), p.hasSatelliteRequirement(),
                p.hasNetworkRequirement(), p.hasCellRequirement(), p.hasMonetaryCost(),
            )
        }
    }
    return rows
}

private fun gnssPermissionFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun state(permission: String) = if (radioGranted(context, permission)) s(R.string.radio_granted) else s(R.string.radio_denied)
    val fine = Manifest.permission.ACCESS_FINE_LOCATION
    val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
    return listOf(
        field("gnss.permission.fine", s(R.string.gnss_permission_fine), "Context.checkSelfPermission(ACCESS_FINE_LOCATION)", access = Access.RuntimePermission(fine)) { state(fine) },
        field("gnss.permission.coarse", s(R.string.gnss_permission_coarse), "Context.checkSelfPermission(ACCESS_COARSE_LOCATION)", access = Access.RuntimePermission(coarse)) {
            // From Android 12 the user can grant approximate location only: coarse granted and fine not.
            val approximateOnly = Build.VERSION.SDK_INT >= 31 && radioGranted(context, coarse) && !radioGranted(context, fine)
            if (approximateOnly) s(R.string.gnss_approximate_only) else state(coarse)
        },
        field(
            "gnss.permission.background", s(R.string.gnss_permission_background),
            "Context.checkSelfPermission(ACCESS_BACKGROUND_LOCATION), a separate grant from Android 10",
            access = Access.RuntimePermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
        ) {
            if (Build.VERSION.SDK_INT < 29) s(R.string.gnss_background_not_separate) else state(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        },
    )
}
