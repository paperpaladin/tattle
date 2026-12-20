# Audit status

This document records, row by row, what the app does about each item in `docs/android-docs-audit.md`. It was written by opening the providers (`app/src/main/kotlin/io/github/paperpaladin/tattle/providers/`, plus `elevated/`, `monitor/` and `hwtest/`), not by reading field names. Nothing here has been run on a device.

Counts over the 108 rows of parts 1 and 2. Before the additions: done 66, missing 39, not attemptable 2, wrong 1. After: done 103, not attemptable 4 (rows 3, 30, 35 and 62), fixed 1 (part 2 row 19).

The audit was written when the app had three sections. It now has 22, and most items were implemented along the way.

Status values:

| Status | Meaning |
|---|---|
| done | A field covers the row. The id is given. |
| wrong | The app still does what the documentation contradicts. |
| fixed | Was wrong, and has been corrected. The note says how. |
| missing | No field reads it, and an ordinary app can attempt it. |
| not attemptable | An ordinary app cannot read it, or reading it would change state, start a scan or show a prompt. The reason is given and, where the app shows a refusal, the id. |

Ids that end in a placeholder (for example `$id`) are built from a loop variable. Rows added by this work are in files named `<Tab>AuditRows.kt` and are marked "added" in the note column.

## Part 1 of the audit: missing from the inventory

### 1.1 Identifiers and build

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 1 Platform advertising ID (AdIdManager) | done | `id.adservices.ad_id`, `id.adservices.state` | Added. Needs ACCESS_ADSERVICES_AD_ID, which the app does not declare (level not in the framework manifest), so a refusal is expected and is the row |
| 2 Platform app set ID (AppSetIdManager) | done | `id.adservices.app_set_id` | Added. The page lists no permission |
| 3 Play services app set ID | not attemptable | `id.adservices.gms_app_set_id` | Added as an explained Unavailable row. Google documents the ID only through a library the app does not contain |
| 4 Topics (TopicsManager) | done | `id.adservices.topics` | Added. Needs ACCESS_ADSERVICES_TOPICS, not declared. Deprecated in API 37 |
| 5 Subscription ID as an identifier | done | `cell.sub.default`, `cell.sub.default_data`, `cell.sub.active_data` | CellBasic.kt |
| 6 Device properties in the attestation certificate | done | `id.attestation.device_brand`, `device_device`, `device_product`, `device_manufacturer`, `device_model` | Added in AttestationReads.kt, from a second key so a refusal cannot cost the existing rows |
| 7 Keystore module hash | done | `id.keystore.module_hash` | Added |
| 8 Newer Build members | done | `build.version.sdk_int_full`, `build.version.release_or_preview_display`, `build.strongbox_manufacturer`, `build.strongbox_model`, `build.fingerprinted_partitions`, `build.backported_fix_status` | The backported fix row was added as Unavailable: it needs a known issue identifier and the reference gives no example |
| 9 SecurityStateManager bundle | done | `policy.security_state` | SecurityCredentials.kt |
| 10 SdkExtensions | done | `build.sdk_extensions`, `build.sdk_extension.ad_services` | Added |
| 11 net.hostname and net.dns1 to 4 | done | `id.net_property.net.hostname`, `id.net_property.net.dns1` to `dns4` | Added. An empty value is shown as the evidence |
| 12 MMS user agent and profile URL | done | `cell.mms.user_agent`, `cell.mms.uaprof_url` | CellBasic.kt |

### 1.2 Telephony and calls

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 13 READ_BASIC_PHONE_STATE reads | done | `cell.basic.data_network_type`, `cell.basic.voice_network_type`, `cell.basic.imei_sv`, `cell.basic.multi_sim`, `cell.basic.cards.count`, `cell.basic.modem_enabled.slot$slot`, `cell.data.roaming_enabled`, `cell.live.carrier_restriction`, `cell.explanation.basic` | Permission is declared in the manifest |
| 14 Mobile data switches under ACCESS_NETWORK_STATE | done | `cell.data.enabled`, `cell.data.enabled_for.$name`, `cell.data.connection_allowed`, `cell.data.roaming_enabled` | CellBasic.kt |
| 15 Call state | done | `cell.phone_state.call_state`, `cell.phone_state.call_state_sub` | Shows the targetSdk 31 refusal |
| 16 Telephony callbacks as a live feed | done | `cell.live.*` | CellLive.kt, CellLiveRows.kt |
| 17 Carrier configuration | done | `cell.carrier_config.count`, `cell.carrier_config.$key` | CellIms.kt |
| 18 Further READ_PHONE_STATE reads | done | `cell.phone_state.group_id_level1`, `forbidden_plmns`, `visual_voicemail`, `voicemail_tag`, `preferred_opportunistic`, `$id.group_uuid`, `cell.phone_state.multisim_reboot`, `cell.phone_state.sms_capacity` | The last two were added |
| 19 Telecom defaults | done | `cell.telecom.default_dialer`, `cell.telecom.system_dialer`, `cell.telecom.sim_call_manager`, `cell.telecom.tty_supported`, `role.default.dialer` | CellIms.kt |
| 20 Public-looking privileged reads | done | `cell.privileged.network_selection_mode`, `cell.privileged.supported_radio_families`, `cell.privileged.tty_mode` and others in the group | Shown as refusals |
| 21 Satellite state | done | `cell.service.ntn`, `$id.ntn`, `cell.live.satellite_enabled` | |

### 1.3 Signals about the user's behaviour that need no permission

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 22 Next alarm | done | `alarm.next`, `alarm.next.creator` | SettingsTime.kt. `NEXT_ALARM_FORMATTED` is not read |
| 23 Camera availability callback | done | `camera.$id.availability`, `camera.torch.callback` | CameraLive.kt |
| 24 Clipboard metadata | done | `clipboard.has_clip`, `clipboard.label`, `clipboard.mime_types`, `clipboard.timestamp`, `clipboard.styled`, `clipboard.classification`, `clipboard.confidence`, `clipboard.flags` | SettingsClipboard.kt |
| 25 takeMyUidSnapshot | done | `battery.uid_stats.cpu_time`, `network_bytes`, `radio_time`, `wakelocks` | Added |
| 26 Power monitors | done | `battery.power_monitors.supported`, `battery.power_monitors.readings` | Added. Asynchronous, 500 ms wait |
| 27 CPU and GPU headroom | done | `cpu.headroom.cpu`, `cpu.headroom.gpu` and the window, interval and thread rows | Added. 500 ms limit on a helper thread |
| 28 VirtualDeviceManager | done | `credential.virtual_devices` | SecurityCredentials.kt |
| 29 Media routes | done | `audio.routes.count`, `audio.routes.list`, `audio.routes.selected`, `audio.routes.router2` | Added. MediaRouter2 lists routes only after a callback is registered, so its row may be empty |
| 30 Wi-Fi scan completions | not attemptable | `hwtest/WirelessTests.kt` listens in the hardware test | A field would have to wait for a scan the platform starts, with no bound |
| 31 Dark theme schedule | done | `time.night_mode.start`, `time.night_mode.end` | Added |
| 32 Home time zone | done | `time.home_zone` | Added. API 37.2 |
| 33 Grammatical gender | done | `locale.grammatical.application`, `locale.grammatical.configuration`, `locale.grammatical.system` | SettingsLocale.kt |
| 34 getLastAuthenticationTime | done | `biometric.explanation.last_auth` and the per-class rows beside it | SecurityKeyguard.kt |
| 35 Screenshot and screen recording detection | not attemptable | `credential.screenshot_detection`, `credential.screen_recording_detection` | Added as explained Unavailable rows. Both callbacks need a window, which a field does not have |
| 36 Process start reasons and exit reasons | done | `apps.self.exit_reasons`, `apps.audit.start_reasons` | Start reasons added |
| 37 queryEventsForSelf and isAppInactive | done | `apps.self.own_events`, `apps.self.inactive`, `apps.usage.standby` | AppsSelf.kt, AppsUsage.kt |

### 1.4 Security, users and policy

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 38 Factory reset protection | done | `credential.frp.active` | SecurityCredentials.kt |
| 39 Advanced Protection | done | `credential.advanced_protection.enabled` | Permission declared |
| 40 Private space visibility | done | `user.private_space.launcher_profiles` | UserProfiles.kt |
| 41 Further UserManager facts | done | `user.state.is_admin_user`, `user.state.headless_system_user`, `user.profile.is_profile`, `user.state.is_foreground`, `user.state.supports_multiple_users` | |
| 42 CrossProfileApps | done | `user.cross_profile.targets`, `user.cross_profile.managed` | |
| 43 Further device policy reads | done | `policy.owner.management_role_holder`, `policy.owner.org_owned_managed_profile`, `policy.device.unique_attestation_supported`, `policy.common_criteria.enabled`, `policy.usb.data_signaling_enabled`, `policy.usb.can_be_disabled` | PolicyAdmin.kt |
| 44 Device lock controller | done | `policy.device_lock.feature`, `policy.device.financed` | DeviceLockManager needs MANAGE_DEVICE_LOCK_STATE, which an app cannot hold. Only the feature flag is read |
| 45 Lock task and safe mode | done | `user.process.lock_task_state`, `user.state.safe_mode`, `user.state.device_upgrading` | The last two were added |
| 46 Autofill, credential and content capture state | done | `credential.autofill.supported`, `credential.autofill.enabled`, `credential.autofill.service_enabled`, `credential.content_capture.enabled` | Added. `CredentialManager.isEnabledCredentialProviderService` is still not called: it answers for one component name only |
| 47 Platform integrity facts | done | `credential.integrity.apk_verity`, `credential.network_policy.cleartext`, `credential.network_policy.ct_required`, `credential.network_policy.domain_encryption`, `credential.keychain.rsa_supported`, `credential.keychain.ec_supported` | Added. The probe host is example.com |
| 48 Own app-op modes | done | `apps.usage.access`, `apps.audit.appop.*` | Nine more modes of the app's own uid added. Six use string literals, since only five OPSTR constants are public |

### 1.5 Display, input, audio and media

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 49 Further display capabilities | done | `display.overlay.*`, `display.adaptive_refresh_rate`, `display.minimal_post_processing`, `display.hdr.highest_sdr_ratio`, `display.hdr.types`, `display.hdr.mode_types`, `display.<id>.shape`, `display.<id>.internal`; alternative refresh rates are part of each mode row | DisplayModes.kt, DisplayPanel.kt |
| 50 Stylus and touch details | done | `input.touch.usi_version`, `input.touch.stylus_pointer_icon`, `input.touch.obscuring_opacity`, `$p.microphone`, `$p.letters`, `$p.display` | |
| 51 Device lights | done | `$p.lights` | Per input device, in InputDevices.kt |
| 52 HID and serial ports | done | `input.hid.can_enumerate`, `input.hid.devices`, `input.serial.ports` | Added. HID needs ACCESS_HID (internal|appop), so a refusal is expected |
| 53 Further audio state | done | `audio.state.communication_device`, `audio.state.communication_devices`, `$id.db`, `audio.state.supported_output_types`, `audio.state.supported_input_types`, `audio.state.ramping_ringer`, `audio.state.surround_mode`, `audio.state.capture_policy`, `audio.state.call_screening` | |
| 54 MediaCas and DrmManagerClient | done | `codec.cas.plugins`, `codec.drm_client.engines`, `codec.drm_client.support_info` | Added |
| 55 Television parental controls and picture settings | done | `audio.tv.inputs`, `audio.tv.parental_controls`, `audio.tv.blocked_ratings`, `audio.tv.auto_picture_quality`, `audio.tv.super_resolution` | Added |
| 56 Ringtone list | done | `fp.ringtone.list` | FingerprintPersonal.kt |
| 57 Wallpaper identity | done | `fp.wallpaper.id.system`, `fp.wallpaper.id.lock` and the colour rows | FingerprintPersonal.kt. The live wallpaper component is not read |

### 1.6 Network and connectivity

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 58 Wi-Fi reads under ACCESS_WIFI_STATE | done | `wifi.settings.scan_throttle`, `auto_wakeup`, `passpoint_enabled`, `carrier_offload_unmerged`, `carrier_offload_merged`, `wifi.support.multi_internet_mode`, `wifi.scan.suggestions`, `wifi.configured.caller_configured` | WifiSupport.kt, WifiScan.kt |
| 59 Wi-Fi channel data | done | `wifi.channels.usable_*` | Needs NEARBY_WIFI_DEVICES (runtime) |
| 60 Wi-Fi capability flags | done | `wifi.support.wep`, `wpa_personal`, `tls_v13`, `dual_band_simultaneous`, `aggressive_roaming` | |
| 61 Connectivity extras | done | `net.watchlist_hash`, `net.default_proxy`, `net.default_network_active`, `owner_uid`, `enterprise_ids`, `subscription_ids`, `net.connection_owner_uid` | The last was added as an attempt that a VPN-only API should refuse |
| 62 Local network | not attemptable | `net.local_network_permission` | The permission state is shown. NsdManager discovery starts a scan, so it is not run |
| 63 Further Bluetooth reads | done | `bt.connected.*`, `bt.cap.*`, A2DP codec refusal in BtConnect.kt | |
| 64 NFC antenna and newer state | done | `nfc.antenna.device_size`, `nfc.observe_mode.supported`, `nfc.tag_intent.allowed`, `nfc.power_saving.supported` | NfcRows.kt |
| 65 Preferred payment service | done | `nfc.payment.*` | |
| 66 Ranging capabilities | done | `radio.*` rows in RadioLive.kt | |
| 67 GNSS clock and flags | done | `gnss.cap.signal_types`, `gnss.*` (code type), the gnss time clock in SettingsTime.kt | |

### 1.7 Storage, apps and personal data

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 68 StorageStatsManager | done | `apps.usage.storage`, `storage.statfs.*` | Behind usage access for other packages |
| 69 NetworkStatsManager | done | `apps.usage.*` network rows | AppsUsage.kt |
| 70 Usage access: queryConfigurations, queryEventStats | done | `apps.usage.event_stats`, `apps.audit.usage_configurations` | queryConfigurations added |
| 71 Further storage facts | done | `storage.encryption.app_data`, `storage.cache_quota`, `storage.checkpoint`, `storage.volume.$i.storage_uuid`, `storage.env.manager`, `storage.env.legacy`, `storage.recent_volumes` | getRecentStorageVolumes added |
| 72 Media readable with no permission | done | `media.count.downloads`, `fp.instance.media_store_file` | |
| 73 OWNER_PACKAGE_NAME | done | `media.owner_packages` | Added. Behind the media permission |
| 74 Health Connect | done | `health.connect.service`, `health.connect.packages`, `health.connect.features`, `health.connect.read_permissions`, `health.connect.explanation` | Added. No health read permission was added to the manifest |
| 75 Other personal-data providers | done | `media.provider.profile_contact`, `sim_contacts`, `calendar_accounts`, `call_log_locations`, `blocked_numbers`, `voicemail`, `user_dictionary`, `carriers` | Added. Row counts and account names only |
| 76 Sync and account side channels | done | `sync.adapter_types`, `sync.master`, `sync.current`, `account.visible_to_package`, `fp.accounts.*` | Added. READ_SYNC_SETTINGS and READ_SYNC_STATS were declared for the two sync rows |
| 77 Installed-app side channels | done | `ime.installed_count`, `fp.accessibility.*`, `fp.tts.engines`, `audio.midi.*`, `apps.audit.widget_providers`, `apps.audit.global_search` | The last two were added |
| 78 Installs in progress and package state | done | `apps.summary.install_sessions`, `apps.audit.package_stopped`, `apps.audit.app_archivable` | The last two were added, for the app's own package |
| 79 Notification listener and media sessions | done | `apps.audit.media_sessions`, `apps.audit.active_notifications` | Added as an attempt that should be refused, and an explained Unavailable row. Reading notifications needs a bound listener service |
| 80 Notification and interruption extras | done | `notify.app.paused`, `notify.bubbles.enabled`, `notify.full_screen_intent`, `notify.policy_access`, `notify.policy.*` | |
| 81 Languages and text services | done | `ime.spell.enabled_checkers`, `ime.current`, `ime.stylus_handwriting`, `a11y.manager.audio_description`, `locale.translation_capabilities` | The translation row was added |
| 82 Settings constants the minimum list omits | done | `settings.secure.*` (every public constant of Settings.Secure, read by reflection in SettingsTables.kt) | ALLOWED_GEOLOCATION_ORIGINS and PARENTAL_CONTROL_ENABLED are public constants, so they were already read. The first grep missed this |
| 83 Process facts | done | `partitions.process_64`, `memory.process.rss`, `apps.audit.process.*` | Added. MemoryBudgetManager is not in the SDK, so it has no row |
| 84 System-only hardware managers, as refusals | done | `battery.hardware_properties.cpu_temperatures`, `battery.hardware_properties.fan_speeds`, `battery.dropbox.next_entry` | Added as attempts that are expected to be refused |

## Part 2 of the audit: inventory items the documentation contradicts

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 1 Sensor 200 Hz cap depends on targetSdk | done | `sensor.*` (SensorProvider.kt line 89), SensorSampler.kt | Row states target SDK and the permission |
| 2 Heart rate: READ_HEART_RATE for targetSdk 36+ | done | SensorReadingRows.kt | Manifest has BODY_SENSORS up to 35 and READ_HEART_RATE |
| 3 MediaStore.getVersion is per app | done | `storage.mediastore.version`, `id.other.mediastore_version` | Both PER_INSTALL |
| 4 Scan results need fine location | done | `wifi.scan.*` | Access is the location permission |
| 5 READ_BASIC_PHONE_STATE tier | done | `cell.basic.data_network_type`, `cell.basic.imei_sv` | Access is normal permission |
| 6 getSupportedRadioAccessFamily is privileged | done | `cell.privileged.supported_radio_families` | |
| 7 Service state needs two permissions | done | `cell.service.state` | |
| 8 Battery properties 7 to 10 are not public API | done | `battery.manufacturing_date`, `first_usage_date`, `charging_policy`, `state_of_health` | In BatteryManagerRows.kt, which this work does not edit |
| 9 USE_BIOMETRIC on the biometric reads | done | `biometric.*` | Declared in the manifest |
| 10 FEATURE_DEVICE_ID_ATTESTATION passed as a string | done | `id.attestation.feature_device_id` | |
| 11 getManufacturerCode and getMeid deprecated | done | `id.telephony.manufacturer_code`, `id.telephony.meid`, `id.telephony.tac` | |
| 12 getHardwareAddress and the other blocked routes | done | `id.mac.network_interfaces`, `net.interfaces.*` | A comment in IdentifiersProvider.kt still says "null for targetSdk 30+". That file is not edited here |
| 13 bluetooth_name settings key mechanism | done | `device.bluetooth_name.settings` | Source text states the observed result only |
| 14 /proc/stat blocked since 8 | done | `system.files.*` (SystemFiles.kt) | Comment says it is not confirmed |
| 15 getAccounts depends on targetSdk 26 | done | `fp.accounts.visible` | |
| 16 Phone number needs READ_PHONE_NUMBERS | done | CellSubscriptions.kt | |
| 17 getIccId is an empty string | done | `$id.iccid` | Empty string shown as redacted |
| 18 getConnectionInfo deprecated | done | `wifi.explain`, `wifi.connection.*` | |
| 19 getRealSize and getSize differ | fixed | `display.<id>.size`, `display.<id>.real_size` | The note on the difference was added as `explain_display_0_size` and `explain_display_0_real_size`. It applies to display 0 |
| 20 Bandwidth estimates are a history | done | `net.*.down_kbps` and the explanation | |
| 21 Video location needs no permission | done | `media.count.location` | |
| 22 Clipboard notice only on first read of another app's clip | done | `explain_clipboard` | |
| 23 Advertising ID zeros without AD_ID | done | `id.gms.advertising_id` | |
| 24 A2DP codec | done | `bt.connect.*` | Public supported list is annotated BLUETOOTH_PRIVILEGED, shown as a refusal |

## Part 4.1: normal permissions that unlock reads

Protection levels were read from the framework manifest in android.jar (`aapt2 dump xmltree`). A level of 0 means normal.

| Permission | Status | Note |
|---|---|---|
| ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE | done | Declared. |
| BLUETOOTH, BLUETOOTH_ADMIN | done | Declared with maxSdkVersion 30. |
| READ_BASIC_PHONE_STATE, REQUEST_PASSWORD_COMPLEXITY, QUERY_ADVANCED_PROTECTION_MODE, READ_NEARBY_STREAMING_POLICY | done | Declared. |
| QUERY_ALL_PACKAGES | done | Declared. |
| USE_BIOMETRIC, USE_FINGERPRINT, NFC, NFC_PREFERRED_PAYMENT_INFO, TRANSMIT_IR | done | Declared. |
| HIGH_SAMPLING_RATE_SENSORS | not added | Left out on purpose, so the 200 Hz cap stays visible (README). |
| PACKAGE_USAGE_STATS | done | Special access, declared. |
| DETECT_SCREEN_CAPTURE, DETECT_SCREEN_RECORDING | not added | Normal (level 0 in the framework manifest). Both callbacks need an Activity or a window, which a field does not have, so `credential.screenshot_detection` and `credential.screen_recording_detection` explain this. |
| READ_SYNC_SETTINGS, READ_SYNC_STATS | done | Normal (level 0). Added to the manifest and the README for `sync.master` and `sync.current` (row 76). |
| ACCESS_NOTIFICATION_POLICY | not added | Normal. The reads that need it are guarded by Do Not Disturb access, which the user grants in settings. |
| GET_PACKAGE_SIZE | not added | Normal. Superseded by StorageStatsManager. |
| ACCESS_HIDDEN_PROFILES | not added | Normal. Effective only for the default launcher. |
| ACCESS_ADSERVICES_AD_ID, ACCESS_ADSERVICES_TOPICS | not added | Not in the framework manifest, so the level cannot be verified here. |

## Lines left for the owners of two files

`IdentifiersProvider.kt` and `BatteryProvider.kt` are not edited here. Their new rows exist and are not shown until each file gets one more term.

| File | Change |
|---|---|
| `IdentifiersProvider.kt`, last line of `identifierFields` | `... + attestationFields(context) + other + identifiersAuditRows(context)` |
| `BatteryProvider.kt`, last term of `batteryFields` | `... + thermalZoneFields() + batteryAuditRows(context)` |

The attested device property rows (`id.attestation.device_*`) are in `AttestationReads.kt` and already show.
