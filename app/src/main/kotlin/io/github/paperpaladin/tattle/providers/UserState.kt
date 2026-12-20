// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: ActivityManager.isRunningInTestHarness() has been deprecated since API 29 and is still what test detection calls.
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.UserManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The state of the user this app runs as, and of the process around it. Every read is of the calling user, which is
 * the case the documentation allows without a permission; the same calls for another user need MANAGE_USERS or
 * INTERACT_ACROSS_USERS (annotations.zip marks isUserRunning, isUserUnlocked and getUserRestrictions with a
 * conditional requirement for that reason).
 *
 * getUserName() needs MANAGE_USERS, CREATE_USERS, QUERY_USERS or GET_ACCOUNTS_PRIVILEGED and getUserCount() needs
 * MANAGE_USERS or CREATE_USERS: both are attempted and the refusal is the answer. Release levels: isUserForeground and
 * isHeadlessSystemUserMode 31, isAdminUser 34, isRunningInUserTestHarness 29, isBackgroundRestricted 28.
 * isRunningInTestHarness is deprecated from 29; the specification lists it with 29 but it exists from API 11.
 * isLowRamDevice is the memory tab's. ActivityManager.isActivityStartAllowedOnDisplay is out of scope.
 * None of these reads depends on targetSdk.
 */
internal fun userStateFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val um = context.getSystemService(UserManager::class.java)
    val am = context.getSystemService(ActivityManager::class.java)
    val me = Process.myUserHandle()
    val u = Stability.USER_CHANGEABLE
    return listOf(
        field("user.state.serial", s(R.string.user_serial), "UserManager.getSerialNumberForUser(Process.myUserHandle())", stability = Stability.UNTIL_FACTORY_RESET, sensitive = true) {
            um.getSerialNumberForUser(me)
        },
        field("user.state.is_system_user", s(R.string.user_is_system), "UserManager.isSystemUser()", stability = u) { um.isSystemUser },
        field("user.state.is_admin_user", s(R.string.user_is_admin), "UserManager.isAdminUser(), API 34", stability = u, minSdk = 34) { um.isAdminUser },
        field("user.state.is_demo_user", s(R.string.user_is_demo), "UserManager.isDemoUser()", stability = u) { um.isDemoUser },
        field("user.state.is_unlocked", s(R.string.user_is_unlocked), "UserManager.isUserUnlocked()", stability = u) { um.isUserUnlocked },
        field("user.state.is_running", s(R.string.user_is_running), "UserManager.isUserRunning(Process.myUserHandle())", stability = u) { um.isUserRunning(me) },
        field("user.state.is_foreground", s(R.string.user_is_foreground), "UserManager.isUserForeground(), API 31", stability = u, minSdk = 31) { um.isUserForeground },
        field("user.state.is_a_goat", s(R.string.user_is_goat), "UserManager.isUserAGoat()") { um.isUserAGoat },
        field("user.state.headless_system_user", s(R.string.user_headless), "UserManager.isHeadlessSystemUserMode(), API 31", minSdk = 31) {
            UserManager.isHeadlessSystemUserMode()
        },
        field("user.state.supports_multiple_users", s(R.string.user_multi), "UserManager.supportsMultipleUsers()") { UserManager.supportsMultipleUsers() },
        // Both need a permission an installed app cannot hold. The refusal is the finding.
        field("user.state.user_name", s(R.string.user_name), "UserManager.getUserName()", securityPrivileged, sensitive = true) { um.userName },
        field("user.state.user_count", s(R.string.user_count), "UserManager.getUserCount()", securityPrivileged, sensitive = true) { um.userCount },
        field("user.process.is_monkey", s(R.string.user_monkey), "ActivityManager.isUserAMonkey()") { ActivityManager.isUserAMonkey() },
        field("user.process.test_harness", s(R.string.user_test_harness), "ActivityManager.isRunningInTestHarness(), deprecated in API 29") {
            ActivityManager.isRunningInTestHarness()
        },
        field("user.process.user_test_harness", s(R.string.user_user_test_harness), "ActivityManager.isRunningInUserTestHarness(), API 29", minSdk = 29) {
            ActivityManager.isRunningInUserTestHarness()
        },
        field("user.process.lock_task_state", s(R.string.user_lock_task), "ActivityManager.getLockTaskModeState()", stability = u) {
            userLockTaskName(am.lockTaskModeState)
        },
        field("user.process.background_restricted", s(R.string.user_bg_restricted), "ActivityManager.isBackgroundRestricted(), API 28", stability = u, minSdk = 28) {
            am.isBackgroundRestricted
        },
    )
}
