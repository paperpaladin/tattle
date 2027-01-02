// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.UserManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The documented restriction keys, as the values of the UserManager DISALLOW_* constants in platform 37.2. They are
 * written as strings so that a constant missing on an older release cannot break the class; a key the release does
 * not know simply reads as not set. The list is the one annotations.zip gives for hasUserRestriction(String).
 */
private val RESTRICTION_KEYS = listOf(
    "allow_parent_profile_app_linking", "no_add_managed_profile", "no_add_private_profile", "no_add_user",
    "no_add_wifi_config", "no_adjust_volume", "no_airplane_mode", "no_ambient_display", "no_control_apps",
    "no_assist_content", "no_autofill", "no_bluetooth", "no_bluetooth_sharing", "disallow_camera_toggle",
    "no_cellular_2g", "no_change_near_field_communication_radio", "no_change_wifi_state", "no_config_bluetooth",
    "no_config_brightness", "no_config_cell_broadcasts", "no_config_credentials", "no_config_date_time",
    "disallow_config_default_apps", "no_config_locale", "no_config_location", "no_config_mobile_networks",
    "disallow_config_private_dns", "no_config_screen_timeout", "no_config_tethering", "no_config_vpn",
    "no_config_wifi", "no_content_capture", "no_content_suggestions", "no_create_windows",
    "no_cross_profile_copy_paste", "no_data_roaming", "no_debugging_features", "no_factory_reset", "no_fun",
    "no_grant_admin", "no_install_apps", "no_install_unknown_sources", "no_install_unknown_sources_globally",
    "no_install_unknown_sources_including_registered_app_stores", "disallow_microphone_toggle",
    "no_modify_accounts", "no_physical_media", "no_near_field_communication_radio", "no_network_reset",
    "no_outgoing_beam", "no_outgoing_calls", "no_printing", "no_remove_managed_profile", "no_remove_user",
    "no_safe_boot", "no_set_user_icon", "no_set_wallpaper", "no_sharing_into_profile", "no_share_location",
    "no_sharing_admin_configured_wifi", "no_sim_globally", "no_sms", "no_system_error_dialogs",
    "no_task_continuity_handoff", "no_thread_network", "no_ultra_wideband_radio", "no_unified_password",
    "no_uninstall_apps", "no_unmute_microphone", "no_usb_file_transfer", "no_user_switch", "no_wifi_direct",
    "no_wifi_tethering", "ensure_verify_apps",
)

/**
 * Own user restrictions. Each one that is set is a decision somebody made for this user: an administrator, a parent
 * through a supervision app, or a device management policy. A phone with none set is an ordinary personal phone.
 * getUserRestrictions() for the calling user needs no permission (the UserHandle overload has a conditional
 * MANAGE_USERS or INTERACT_ACROSS_USERS requirement for other users). hasUserRestriction(String) needs none.
 * The restrictions do not depend on targetSdk; the keys added by later releases (private profile 35, thread network
 * 36 and so on) read as not set on a release that does not know them.
 */
internal fun userRestrictionFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val um = context.getSystemService(UserManager::class.java)
    return listOf(
        field("user.explanation.restrictions", s(R.string.user_explain_label), "UserManager.getUserRestrictions()") { s(R.string.explain_user_restrictions) },
        field("user.restrictions.set", s(R.string.user_restrictions_set), "UserManager.getUserRestrictions()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
            val bundle = um.userRestrictions
            userRestrictionText(bundle.keySet().associateWith { bundle.get(it) })
        },
    ) + listRows(context, 
        "user.restrictions.checked", s(R.string.user_restrictions_checked), "UserManager.hasUserRestriction(String) for each documented key",
        Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        RESTRICTION_KEYS.map { key -> key to if (um.hasUserRestriction(key)) "set" else "not set" }
    }
}
