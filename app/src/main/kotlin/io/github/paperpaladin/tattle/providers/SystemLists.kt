// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.FeatureInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionGroupInfo
import android.content.pm.PermissionInfo
import android.content.pm.SharedLibraryInfo
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.security.KeyStore
import java.security.Provider
import java.security.Security
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext

// The long lists of the system section. Each list is one summary row with the count, then one
// row per entry. The entry rows are built from what the summary read, so a failed list read
// leaves a single Blocked summary row.

/** Security providers, TLS protocols and cipher suites, and the CA store. */
internal fun systemSecurityFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)

    var providers = emptyList<Provider>()
    val providerSummary = field("security.providers", s(R.string.sys_security_providers), "Security.getProviders()") {
        providers = Security.getProviders().toList()
        entryCount(context, providers.size)
    }
    val providerRows = providers.map { p ->
        field("security.provider.${p.name}", p.name, "Security.getProviders()") { "version ${p.version}: ${p.info}" }
    }

    val ssl = runCatching { SSLContext.getDefault() }
    var supported = emptyList<String>()
    var enabled = emptySet<String>()
    val tlsSource = "SSLContext.getDefault()"
    val tlsRows = listOf(
        field("tls.protocols.supported", s(R.string.sys_tls_supported), "$tlsSource.supportedSSLParameters.protocols") {
            ssl.getOrThrow().supportedSSLParameters.protocols
        },
        field("tls.protocols.default", s(R.string.sys_tls_default), "$tlsSource.defaultSSLParameters.protocols") {
            ssl.getOrThrow().defaultSSLParameters.protocols
        },
        field("tls.cipher_suites", s(R.string.sys_cipher_suites), "$tlsSource.supportedSSLParameters.cipherSuites") {
            supported = ssl.getOrThrow().supportedSSLParameters.cipherSuites.distinct()
            enabled = ssl.getOrThrow().defaultSSLParameters.cipherSuites.toSet()
            "${supported.size} supported, ${enabled.size} enabled by default"
        },
    )
    val cipherRows = supported.map { name ->
        field("tls.cipher_suite.$name", name, "$tlsSource.supportedSSLParameters.cipherSuites") {
            if (name in enabled) "supported, enabled by default" else "supported, not enabled by default"
        }
    }

    // AndroidCAStore lists the certificates this app would trust by default. It needs no
    // permission. Aliases start with "system:" or "user:".
    val caSource = "KeyStore.getInstance(\"AndroidCAStore\")"
    val store = runCatching { KeyStore.getInstance("AndroidCAStore").apply { load(null) } }
    val aliases = runCatching { SystemParsers.splitCaAliases(store.getOrThrow().aliases().toList()) }
    fun caRow(alias: String, user: Boolean) = field(
        SystemParsers.caFieldId(alias), alias, "$caSource.getCertificate(\"$alias\")",
        stability = if (user) Stability.USER_CHANGEABLE else null, sensitive = user,
    ) {
        val cert = store.getOrThrow().getCertificate(alias) as X509Certificate
        "${cert.subjectX500Principal.name}, expires ${cert.notAfter.toInstant()}"
    }
    val (systemCas, userCas) = aliases.getOrDefault(emptyList<String>() to emptyList())
    val caRows = listOf(
        // A user-installed CA can read this device's TLS traffic if the app trusts user CAs,
        // so it has its own row. It can also be a work profile or a local ad blocker.
        field(
            "ca.user", s(R.string.sys_ca_user), "$caSource.aliases(), prefix user:",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val n = aliases.getOrThrow().second.size
            if (n == 0) "none installed" else "$n installed"
        },
    ) + userCas.map { caRow(it, true) } +
        field("ca.system", s(R.string.sys_ca_system), "$caSource.aliases(), prefix system:") {
            entryCount(context, aliases.getOrThrow().first.size)
        } +
        systemCas.map { caRow(it, false) }

    return listOf(providerSummary) + providerRows + tlsRows + cipherRows + caRows
}

/** Mainline modules, APEX packages, features, shared libraries, permission groups and permissions. */
internal fun systemPackageFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager

    // Entries are reduced to id and text inside the guarded read, because ModuleInfo and
    // PackageInfo.isApex only exist from API 29.
    var modules = emptyList<Pair<String, String>>()
    val moduleSource = "PackageManager.getInstalledModules(MATCH_ALL)"
    val moduleSummary = field("modules", s(R.string.sys_modules), moduleSource, minSdk = 29) {
        modules = pm.getInstalledModules(PackageManager.MATCH_ALL)
            .map { (it.packageName ?: "unknown") to "${it.name ?: "no name"}" + if (it.isHidden) " (hidden)" else "" }
            .distinctBy { it.first }.sortedBy { it.first }
        entryCount(context, modules.size)
    }
    val moduleRows = modules.map { (pkg, text) -> field("modules.$pkg", pkg, moduleSource) { text } }

    // MATCH_APEX adds active APEX packages to the normal package list. The normal packages in
    // that list are subject to package visibility. Whether APEX entries are filtered too is
    // not documented.
    var apexes = emptyList<Pair<String, String>>()
    val apexSource = "PackageManager.getInstalledPackages(MATCH_APEX), isApex"
    val apexSummary = field("apex", s(R.string.sys_apex), apexSource, minSdk = 29) {
        apexes = pm.getInstalledPackages(PackageManager.MATCH_APEX).filter { it.isApex }
            .map { it.packageName to "${it.versionName} (${it.longVersionCode})" }
            .distinctBy { it.first }.sortedBy { it.first }
        entryCount(context, apexes.size)
    }
    val apexRows = apexes.map { (pkg, text) -> field("apex.$pkg", pkg, apexSource) { text } }

    var features = emptyList<FeatureInfo>()
    val featureSource = "PackageManager.getSystemAvailableFeatures()"
    val featureSummary = field("features", s(R.string.sys_features), featureSource) {
        features = pm.systemAvailableFeatures.orEmpty().distinctBy { it.name }.sortedBy { it.name.orEmpty() }
        entryCount(context, features.size)
    }
    val featureRows = features.map { f ->
        // The one entry without a name carries the OpenGL ES version.
        val name = f.name ?: return@map field("features.opengles", s(R.string.sys_feature_gles), featureSource) { f.glEsVersion }
        field("features.$name", name, featureSource) { if (f.version > 0) "present, version ${f.version}" else "present" }
    }

    val libraryNames = field("library_names", s(R.string.sys_library_names), "PackageManager.getSystemSharedLibraryNames()") {
        val names = pm.systemSharedLibraryNames.orEmpty().sorted()
        "${entryCount(context, names.size)}: ${names.joinToString(", ")}"
    }
    var libraries = emptyList<Pair<String, SharedLibraryInfo>>()
    val librarySource = "PackageManager.getSharedLibraries(0)"
    val librarySummary = field("libraries", s(R.string.sys_libraries), librarySource) {
        libraries = pm.getSharedLibraries(0).map { libraryId(it) to it }.distinctBy { it.first }.sortedBy { it.first }
        entryCount(context, libraries.size)
    }
    val libraryRows = libraries.map { (id, lib) ->
        field(id, lib.name, librarySource) {
            val type = when (lib.type) {
                SharedLibraryInfo.TYPE_BUILTIN -> "built-in"
                SharedLibraryInfo.TYPE_DYNAMIC -> "dynamic"
                SharedLibraryInfo.TYPE_STATIC -> "static"
                SharedLibraryInfo.TYPE_SDK_PACKAGE -> "SDK package"
                else -> "type ${lib.type}"
            }
            val version = libraryVersion(lib).let { if (it == SharedLibraryInfo.VERSION_UNDEFINED.toLong()) "" else ", version $it" }
            "$type$version, declared by ${lib.declaringPackage.packageName}"
        }
    }

    var groups = emptyList<PermissionGroupInfo>()
    val groupSource = "PackageManager.getAllPermissionGroups(0)"
    val groupSummary = field("permission_groups", s(R.string.sys_permission_groups), groupSource) {
        groups = pm.getAllPermissionGroups(0).distinctBy { it.name }.sortedBy { it.name }
        entryCount(context, groups.size)
    }
    val groupRows = groups.map { g ->
        field("permission_groups.${g.name}", g.name, groupSource) { "declared by ${g.packageName}" }
    }

    // Every permission is either in a group or in none, so asking for each group and then for
    // null covers all of them. Since Android 10 the platform reports its runtime permissions
    // in the group android.permission-group.UNDEFINED, not in the group shown in Settings.
    var permissions = emptyList<PermissionInfo>()
    val permissionSource = "PackageManager.queryPermissionsByGroup() for each group and for null"
    val permissionSummary = field("permissions", s(R.string.sys_permissions), permissionSource) {
        permissions = (groups.map { it.name } + null).flatMap { pm.queryPermissionsByGroup(it, 0) }
            .distinctBy { it.name }.sortedBy { it.name }
        entryCount(context, permissions.size)
    }
    val permissionRows = permissions.map { p ->
        field("permissions.${p.name}", p.name, permissionSource) {
            @Suppress("DEPRECATION") // getProtection() and getProtectionFlags() need API 28.
            val level = p.protectionLevel
            "${SystemParsers.protectionText(level)}, group ${p.group ?: "none"}, declared by ${p.packageName}"
        }
    }

    return listOf(moduleSummary) + moduleRows + apexSummary + apexRows + featureSummary + featureRows +
        libraryNames + librarySummary + libraryRows + groupSummary + groupRows + permissionSummary + permissionRows
}

private fun libraryVersion(lib: SharedLibraryInfo): Long =
    @Suppress("DEPRECATION") // getLongVersion() needs API 28.
    if (Build.VERSION.SDK_INT >= 28) lib.longVersion else lib.version.toLong()

// Static libraries can be installed in several versions under one name.
private fun libraryId(lib: SharedLibraryInfo): String {
    val version = libraryVersion(lib)
    return "libraries.${lib.name}" + if (version == SharedLibraryInfo.VERSION_UNDEFINED.toLong()) "" else ".$version"
}
