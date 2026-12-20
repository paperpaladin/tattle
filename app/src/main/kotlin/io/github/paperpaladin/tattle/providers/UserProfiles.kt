// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.CrossProfileApps
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/** Permissions that an ordinary app cannot hold (privileged or signature level): the reads are attempted and refused. */
internal val securityPrivileged = Access.Shizuku

/**
 * User profiles. More than one profile means a work profile, a clone profile or a private space exists, and any app
 * can count them. Nothing here switches a profile, starts quiet mode or opens another profile.
 *
 * Documentation against the specification: UserManager.isProfile() is API 33, not 30 (api-versions.xml and
 * docs/android-docs-audit.md row 41); isManagedProfile() is API 30, and neither is annotated with a permission for the
 * calling user. getSerialNumberForUser() and isQuietModeEnabled() have no @RequiresPermission annotation.
 * The user creation time is not repeated here: it is id.other.user_creation_time (IdentifiersProvider).
 * UserManager.getUserProperties() and UserProperties are system APIs (not in the public android.jar), so the private
 * space properties cannot be read; the public routes are LauncherApps.getProfiles() and getLauncherUserInfo(), which
 * show the profile type only for profiles the launcher may see.
 *
 * targetSdk: none of these reads changes with the target. Android release: isManagedProfile 30, isProfile 33,
 * LauncherApps.getLauncherUserInfo 35, CrossProfileApps.isManagedProfile 35.
 */
internal fun userProfileFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val um = context.getSystemService(UserManager::class.java)
    val profiles = runCatching { um.userProfiles }
    val rows = mutableListOf<Field>()
    rows += field("user.explanation.profiles", s(R.string.user_explain_label), "UserManager.getUserProfiles()") { s(R.string.explain_user_profiles) }
    rows += field(
        "user.profiles.count", s(R.string.user_profiles_count), "UserManager.getUserProfiles()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { profiles.getOrThrow().size }
    // One row per profile, numbered by position. The own profile is marked, since the handle itself says nothing.
    val own = Process.myUserHandle()
    profiles.getOrNull().orEmpty().forEachIndexed { i, handle ->
        val who = if (handle == own) s(R.string.user_profile_own) else s(R.string.user_profile_other)
        rows += field(
            "user.profiles.$i.serial", s(R.string.user_profile_serial, i + 1), "UserManager.getSerialNumberForUser(UserHandle)",
            stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
        ) { "${um.getSerialNumberForUser(handle)} ($who)" }
        rows += field(
            "user.profiles.$i.quiet", s(R.string.user_profile_quiet, i + 1), "UserManager.isQuietModeEnabled(UserHandle)",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { um.isQuietModeEnabled(handle) }
    }
    rows += field(
        "user.profile.is_managed", s(R.string.user_is_managed), "UserManager.isManagedProfile(), API 30",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) { um.isManagedProfile }
    rows += field(
        "user.profile.is_profile", s(R.string.user_is_profile), "UserManager.isProfile(), API 33 (the specification says 30)",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33,
    ) { um.isProfile }
    // A second route to the same facts (audit row 42): the profiles this app could open a cross-profile screen for.
    val cross = if (Build.VERSION.SDK_INT >= 28) runCatching { context.getSystemService(CrossProfileApps::class.java).targetUserProfiles } else Result.success(emptyList<UserHandle>())
    rows += field(
        "user.cross_profile.targets", s(R.string.user_cross_targets), "CrossProfileApps.getTargetUserProfiles(), API 28",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 28,
    ) { cross.getOrThrow().size }
    rows += field(
        "user.cross_profile.managed", s(R.string.user_cross_managed), "CrossProfileApps.isManagedProfile(UserHandle) for each target, API 35",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 35,
    ) {
        val apps = context.getSystemService(CrossProfileApps::class.java)
        cross.getOrThrow().map { apps.isManagedProfile(it) }.ifEmpty { FieldValue.Unavailable(s(R.string.user_no_other_profile)) }
    }
    return rows + userPrivateSpaceFields(context, profiles.getOrNull().orEmpty(), own)
}

/** Private space (Android 15). Only the public routes are attempted, and what they say is shown as it is. */
private fun userPrivateSpaceFields(context: Context, profiles: List<UserHandle>, own: UserHandle): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val launcher = runCatching { context.getSystemService(LauncherApps::class.java) }
    return listOf(
        field(
            "user.private_space.launcher_profiles", s(R.string.user_ps_launcher_profiles), "LauncherApps.getProfiles()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { launcher.getOrThrow().profiles.size },
        // Per profile: the user type string, for example android.os.usertype.profile.PRIVATE. A hidden private space
        // is left out of the launcher's list unless the caller is the default launcher with ACCESS_HIDDEN_PROFILES.
        field(
            "user.private_space.user_types", s(R.string.user_ps_user_types), "LauncherApps.getLauncherUserInfo(UserHandle), API 35",
            stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 35,
        ) {
            val apps = launcher.getOrThrow()
            profiles.filter { it != own }.map { h -> apps.getLauncherUserInfo(h)?.userType ?: "no information" }
                .ifEmpty { FieldValue.Unavailable(s(R.string.user_no_other_profile)) }
        },
        field("user.private_space.properties", s(R.string.user_ps_properties), "UserManager.getUserProperties(UserHandle), system API") {
            FieldValue.Unavailable(s(R.string.user_ps_properties_reason))
        },
    )
}
