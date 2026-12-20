// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: areBubblesAllowed() is deprecated in 31 and is the only bubble read before 31.
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Notifications and Do Not Disturb. getCurrentInterruptionFilter() needs no permission. The reference
// ties the notification policy and the automatic zen rules to "notification policy access", a special
// access the user grants in settings; whether getNotificationPolicy() is really refused without it
// is not stated, so it is attempted and the result, or the refusal, is shown. Nothing here depends on
// targetSdk except canUseFullScreenIntent (34), whose default for an app depends on what it targets
// and on whether the app is a calling or alarm app (the docs audit, row 80).
//
// Not applicable: isNotificationListenerAccessGranted(ComponentName) asks about one listener service.
// This app declares none, so it would answer false whatever the user has granted. Which listeners the
// user enabled is in the Settings.Secure "enabled_notification_listeners" attempt in the Secure table.

private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

fun settingsNotifyFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val nm = context.getSystemService(NotificationManager::class.java)
        ?: return listOf(
            field("notify.manager", s(R.string.settings_notify_manager), "Context.getSystemService(NotificationManager.class)") {
                FieldValue.Unavailable(s(R.string.settings_notify_no_manager))
            },
        )
    val rows = mutableListOf<Field>()
    rows += field(
        "notify.interruption_filter", s(R.string.settings_notify_filter), "NotificationManager.getCurrentInterruptionFilter()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { "${settingsInterruptionFilter(nm.currentInterruptionFilter)} (${nm.currentInterruptionFilter})" }

    // One read, shared by the policy rows.
    val policy = runCatching { nm.notificationPolicy }
    val policyAccess = Access.SpecialAccess("Do Not Disturb access (NotificationManager.isNotificationPolicyAccessGranted)")
    rows += field(
        "notify.policy.categories", s(R.string.settings_policy_categories), "NotificationManager.getNotificationPolicy().priorityCategories",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { settingsPolicyCategories(policy.getOrThrow().priorityCategories) }
    rows += field(
        "notify.policy.call_senders", s(R.string.settings_policy_calls), "NotificationManager.getNotificationPolicy().priorityCallSenders",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { settingsPrioritySenders(policy.getOrThrow().priorityCallSenders) }
    rows += field(
        "notify.policy.message_senders", s(R.string.settings_policy_messages), "NotificationManager.getNotificationPolicy().priorityMessageSenders",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { settingsPrioritySenders(policy.getOrThrow().priorityMessageSenders) }
    rows += field(
        "notify.policy.conversation_senders", s(R.string.settings_policy_conversations), "NotificationManager.getNotificationPolicy().priorityConversationSenders",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) { settingsConversationSenders(policy.getOrThrow().priorityConversationSenders) }
    rows += field(
        "notify.policy.suppressed_effects", s(R.string.settings_policy_suppressed), "NotificationManager.getNotificationPolicy().suppressedVisualEffects",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { settingsSuppressedEffects(policy.getOrThrow().suppressedVisualEffects) }
    rows += field(
        "notify.policy_access", s(R.string.settings_policy_access), "NotificationManager.isNotificationPolicyAccessGranted()",
        stability = Stability.USER_CHANGEABLE,
    ) { nm.isNotificationPolicyAccessGranted }
    rows += field(
        "notify.zen_rules", s(R.string.settings_zen_rules), "NotificationManager.getAutomaticZenRules().size()",
        access = policyAccess, stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { nm.automaticZenRules.size }

    rows += field(
        "notify.app.enabled", s(R.string.settings_app_enabled), "NotificationManager.areNotificationsEnabled()",
        stability = Stability.USER_CHANGEABLE,
    ) { nm.areNotificationsEnabled() }
    rows += field(
        "notify.app.importance", s(R.string.settings_app_importance), "NotificationManager.getImportance()",
        stability = Stability.USER_CHANGEABLE,
    ) { "${settingsImportance(nm.importance)} (${nm.importance})" }
    rows += field(
        "notify.app.paused", s(R.string.settings_app_paused), "NotificationManager.areNotificationsPaused()",
        stability = Stability.USER_CHANGEABLE, minSdk = 29,
    ) { nm.areNotificationsPaused() }
    rows += field(
        "notify.bubbles.allowed", s(R.string.settings_bubbles_allowed), "NotificationManager.areBubblesAllowed()",
        stability = Stability.USER_CHANGEABLE, minSdk = 29,
    ) { nm.areBubblesAllowed() }
    rows += field(
        "notify.bubbles.enabled", s(R.string.settings_bubbles_enabled), "NotificationManager.areBubblesEnabled()",
        stability = Stability.USER_CHANGEABLE, minSdk = 31,
    ) { nm.areBubblesEnabled() }
    rows += field(
        "notify.bubbles.preference", s(R.string.settings_bubbles_preference), "NotificationManager.getBubblePreference()",
        stability = Stability.USER_CHANGEABLE, minSdk = 31,
    ) { settingsBubblePreference(nm.bubblePreference) }
    rows += field(
        "notify.full_screen_intent", s(R.string.settings_full_screen), "NotificationManager.canUseFullScreenIntent()",
        stability = Stability.USER_CHANGEABLE, minSdk = 34,
    ) { nm.canUseFullScreenIntent() }
    rows += field(
        "notify.listener_access", s(R.string.settings_listener_access),
        "NotificationManager.isNotificationListenerAccessGranted(ComponentName)",
    ) { FieldValue.Unavailable(s(R.string.settings_listener_not_applicable)) }
    rows += field(
        "notify.post_permission", s(R.string.settings_post_permission), "Context.checkSelfPermission(POST_NOTIFICATIONS)",
        access = Access.RuntimePermission(POST_NOTIFICATIONS), stability = Stability.USER_CHANGEABLE, minSdk = 33,
    ) {
        if (context.checkSelfPermission(POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) "granted"
        else FieldValue.NeedsPermission(POST_NOTIFICATIONS)
    }
    return rows
}
