# Audit status

This document records, row by row, what the app does about each item in `docs/android-docs-audit.md`. It was written by opening the providers (`app/src/main/kotlin/io/github/paperpaladin/tattle/providers/`, plus `elevated/`, `monitor/` and `hwtest/`), not by reading field names. Nothing here has been run on a device.

The audit was written when the app had three sections. It now has 22, and most items were implemented along the way.

Status values:

| Status | Meaning |
|---|---|
| done | A field covers the row. The id is given. |
| wrong | The app still does what the documentation contradicts. |
| missing | No field reads it, and an ordinary app can attempt it. |
| not attemptable | An ordinary app cannot read it, or reading it would change state, start a scan or show a prompt. The reason is given and, where the app shows a refusal, the id. |

Ids that end in a placeholder (for example `$id`) are built from a loop variable. Rows added by this work are in files named `<Tab>AuditRows.kt` and are marked "added" in the note column.

## Part 1 of the audit: missing from the inventory

### 1.1 Identifiers and build

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 1 Platform advertising ID (AdIdManager) | missing | | |
| 2 Platform app set ID (AppSetIdManager) | missing | | |
| 3 Play services app set ID | missing | | |
| 4 Topics (TopicsManager) | missing | | |
| 5 Subscription ID as an identifier | done | `cell.sub.default`, `cell.sub.default_data`, `cell.sub.active_data` | CellBasic.kt |
| 6 Device properties in the attestation certificate | missing | | |
| 7 Keystore module hash | missing | | |
| 8 Newer Build members | missing | `build.version.sdk_int_full` (SDK_INT_FULL, major and minor), `build.version.release_or_preview_display`, `build.strongbox_manufacturer`, `build.strongbox_model`, `build.fingerprinted_partitions` (includes partition build times) | `getBackportedFixStatus` is not read |
| 9 SecurityStateManager bundle | done | `policy.security_state` | SecurityCredentials.kt |
| 10 SdkExtensions | missing | | |
| 11 net.hostname and net.dns1 to 4 | missing | | |
| 12 MMS user agent and profile URL | done | `cell.mms.user_agent`, `cell.mms.uaprof_url` | CellBasic.kt |

### 1.2 Telephony and calls

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 13 READ_BASIC_PHONE_STATE reads | done | `cell.basic.data_network_type`, `cell.basic.voice_network_type`, `cell.basic.imei_sv`, `cell.basic.multi_sim`, `cell.basic.cards.count`, `cell.basic.modem_enabled.slot$slot`, `cell.data.roaming_enabled`, `cell.live.carrier_restriction`, `cell.explanation.basic` | Permission is declared in the manifest |
| 14 Mobile data switches under ACCESS_NETWORK_STATE | done | `cell.data.enabled`, `cell.data.enabled_for.$name`, `cell.data.connection_allowed`, `cell.data.roaming_enabled` | CellBasic.kt |
| 15 Call state | done | `cell.phone_state.call_state`, `cell.phone_state.call_state_sub` | Shows the targetSdk 31 refusal |
| 16 Telephony callbacks as a live feed | done | `cell.live.*` | CellLive.kt, CellLiveRows.kt |
| 17 Carrier configuration | done | `cell.carrier_config.count`, `cell.carrier_config.$key` | CellIms.kt |
| 18 Further READ_PHONE_STATE reads | missing | `cell.phone_state.group_id_level1`, `forbidden_plmns`, `visual_voicemail`, `voicemail_tag`, `preferred_opportunistic`, `$id.group_uuid` exist | `doesSwitchMultiSimConfigTriggerReboot()` and `getSmsCapacityOnIcc()` are not read |
| 19 Telecom defaults | done | `cell.telecom.default_dialer`, `cell.telecom.system_dialer`, `cell.telecom.sim_call_manager`, `cell.telecom.tty_supported`, `role.default.dialer` | CellIms.kt |
| 20 Public-looking privileged reads | done | `cell.privileged.network_selection_mode`, `cell.privileged.supported_radio_families`, `cell.privileged.tty_mode` and others in the group | Shown as refusals |
| 21 Satellite state | done | `cell.service.ntn`, `$id.ntn`, `cell.live.satellite_enabled` | |

### 1.3 Signals about the user's behaviour that need no permission

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 22 Next alarm | done | `alarm.next`, `alarm.next.creator` | SettingsTime.kt. `NEXT_ALARM_FORMATTED` is not read |
| 23 Camera availability callback | done | `camera.$id.availability`, `camera.torch.callback` | CameraLive.kt |
| 24 Clipboard metadata | done | `clipboard.has_clip`, `clipboard.label`, `clipboard.mime_types`, `clipboard.timestamp`, `clipboard.styled`, `clipboard.classification`, `clipboard.confidence`, `clipboard.flags` | SettingsClipboard.kt |
| 25 takeMyUidSnapshot | missing | | |
| 26 Power monitors | missing | | |
| 27 CPU and GPU headroom | missing | | The monitor reads `getThermalHeadroom` only |
| 28 VirtualDeviceManager | done | `credential.virtual_devices` | SecurityCredentials.kt |
| 29 Media routes | missing | | |
| 30 Wi-Fi scan completions | not attemptable | `hwtest/WirelessTests.kt` listens in the hardware test | A field would have to wait for a scan the platform starts, with no bound |
| 31 Dark theme schedule | missing | | |
| 32 Home time zone | missing | | |
| 33 Grammatical gender | done | `locale.grammatical.application`, `locale.grammatical.configuration`, `locale.grammatical.system` | SettingsLocale.kt |
| 34 getLastAuthenticationTime | done | `biometric.explanation.last_auth` and the per-class rows beside it | SecurityKeyguard.kt |
| 35 Screenshot and screen recording detection | missing | | |
| 36 Process start reasons and exit reasons | missing | `apps.self.exit_reasons` covers exits | `getHistoricalProcessStartReasons` is not read |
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
| 45 Lock task and safe mode | missing | `user.process.lock_task_state` covers lock task | `isSafeMode()` and `isDeviceUpgrading()` are not read |
| 46 Autofill, credential and content capture state | missing | | `CredentialManager.isEnabledCredentialProviderService` is deliberately not called (see SecurityCredentials.kt: it answers for one component name only) |
| 47 Platform integrity facts | missing | `credential.keychain.rsa_supported`, `credential.keychain.ec_supported` cover KeyChain | The other four reads are missing |
| 48 Own app-op modes | missing | `apps.usage.access` covers GET_USAGE_STATS only | The other special accesses are not read |

### 1.5 Display, input, audio and media

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 49 Further display capabilities | done | `display.overlay.*`, `display.adaptive_refresh_rate`, `display.minimal_post_processing`, `display.hdr.highest_sdr_ratio`, `display.hdr.types`, `display.hdr.mode_types`, `display.<id>.shape`, `display.<id>.internal`; alternative refresh rates are part of each mode row | DisplayModes.kt, DisplayPanel.kt |
| 50 Stylus and touch details | done | `input.touch.usi_version`, `input.touch.stylus_pointer_icon`, `input.touch.obscuring_opacity`, `$p.microphone`, `$p.letters`, `$p.display` | |
| 51 Device lights | done | `$p.lights` | Per input device, in InputDevices.kt |
| 52 HID and serial ports | missing | | |
| 53 Further audio state | done | `audio.state.communication_device`, `audio.state.communication_devices`, `$id.db`, `audio.state.supported_output_types`, `audio.state.supported_input_types`, `audio.state.ramping_ringer`, `audio.state.surround_mode`, `audio.state.capture_policy`, `audio.state.call_screening` | |
| 54 MediaCas and DrmManagerClient | missing | | |
| 55 Television parental controls and picture settings | missing | | |
| 56 Ringtone list | done | `fp.ringtone.list` | FingerprintPersonal.kt |
| 57 Wallpaper identity | done | `fp.wallpaper.id.system`, `fp.wallpaper.id.lock` and the colour rows | FingerprintPersonal.kt. The live wallpaper component is not read |

### 1.6 Network and connectivity

| Audit row | Status | Field id or file | Note |
|---|---|---|---|
| 58 Wi-Fi reads under ACCESS_WIFI_STATE | done | `wifi.settings.scan_throttle`, `auto_wakeup`, `passpoint_enabled`, `carrier_offload_unmerged`, `carrier_offload_merged`, `wifi.support.multi_internet_mode`, `wifi.scan.suggestions`, `wifi.configured.caller_configured` | WifiSupport.kt, WifiScan.kt |
| 59 Wi-Fi channel data | done | `wifi.channels.usable_*` | Needs NEARBY_WIFI_DEVICES (runtime) |
| 60 Wi-Fi capability flags | done | `wifi.support.wep`, `wpa_personal`, `tls_v13`, `dual_band_simultaneous`, `aggressive_roaming` | |
| 61 Connectivity extras | missing | `net.watchlist_hash`, `net.default_proxy`, `net.default_network_active`, `owner_uid`, `enterprise_ids`, `subscription_ids` | `getConnectionOwnerUid` is not read |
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
| 70 Usage access: queryConfigurations, queryEventStats | missing | `apps.usage.event_stats` covers `queryEventStats` | `queryConfigurations` is not read |
| 71 Further storage facts | missing | `storage.encryption.app_data`, `storage.cache_quota`, `storage.checkpoint`, `storage.volume.$i.storage_uuid`, `storage.env.manager`, `storage.env.legacy` | `getRecentStorageVolumes()` is not read |
| 72 Media readable with no permission | done | `media.count.downloads`, `fp.instance.media_store_file` | |
| 73 OWNER_PACKAGE_NAME | missing | | |
| 74 Health Connect | missing | | |
| 75 Other personal-data providers | missing | `media.count.calendars`, `media.count.calendar_events` cover calendars only | |
| 76 Sync and account side channels | missing | `fp.accounts.authenticator_types`, `fp.accounts.visible` cover accounts | |
| 77 Installed-app side channels | missing | `ime.installed_count`, `ime.installed`, `fp.ime.installed`, `fp.accessibility.*`, `fp.tts.engines`, `audio.midi.*` | AppWidgetManager and SearchManager are not read |
| 78 Installs in progress and package state | missing | `apps.summary.install_sessions` | `isPackageStopped` and `isAppArchivable` are not read |
| 79 Notification listener and media sessions | missing | | |
| 80 Notification and interruption extras | done | `notify.app.paused`, `notify.bubbles.enabled`, `notify.full_screen_intent`, `notify.policy_access`, `notify.policy.*` | |
| 81 Languages and text services | missing | `ime.spell.enabled_checkers`, `ime.current`, `ime.stylus_handwriting`, `a11y.manager.audio_description` | `TranslationManager` is not read |
| 82 Settings constants the minimum list omits | missing | `settings.*` tables hold ENABLED_ACCESSIBILITY_SERVICES, RTT_CALLING_MODE, SKIP_FIRST_USE_HINTS and TTS_DEFAULT_SYNTH | `ALLOWED_GEOLOCATION_ORIGINS` and `PARENTAL_CONTROL_ENABLED` are not read |
| 83 Process facts | missing | `partitions.process_64`, `memory.process.rss` | The others are not read |
| 84 System-only hardware managers, as refusals | missing | | |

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
| 19 getRealSize and getSize differ | wrong | `display.<id>.size`, `display.<id>.real_size` | Both shown, no note on the difference |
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
| DETECT_SCREEN_CAPTURE, DETECT_SCREEN_RECORDING | missing | Normal. Both callbacks need an Activity or Window, which a field provider does not have. |
| READ_SYNC_SETTINGS, READ_SYNC_STATS | missing | Normal in the framework manifest. Needed by `ContentResolver.getMasterSyncAutomatically()` and `getCurrentSyncs()` (row 76). |
| ACCESS_NOTIFICATION_POLICY | not added | Normal. The reads that need it are guarded by Do Not Disturb access, which the user grants in settings. |
| GET_PACKAGE_SIZE | not added | Normal. Superseded by StorageStatsManager. |
| ACCESS_HIDDEN_PROFILES | not added | Normal. Effective only for the default launcher. |
| ACCESS_ADSERVICES_AD_ID, ACCESS_ADSERVICES_TOPICS | not added | Not in the framework manifest, so the level cannot be verified here. |
