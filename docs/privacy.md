# Privacy

The contributor-facing technical companion to the Play Store privacy policy. Explains the implementation behind each user-facing claim.

## Canonical policy is authoritative

The legally-binding privacy policy for Featherline lives at <https://asterismlabs.io/featherline/privacy/>. That document controls in any conflict. This page does not restate the legal commitments — it documents how those commitments are enforced in code, manifest, and resource files, so an auditor or contributor can verify each claim against source.

## What's stored on device

User data lives in four places under the app sandbox:

- The encrypted Room database `hrt_tracker.db`, with the SQLite WAL/SHM siblings `hrt_tracker.db-shm` and `hrt_tracker.db-wal`. Contents are described in [data-model.md](data-model.md).
- The `SharedPreferences` file `hrt_tracker_secure_storage.xml` (`PREFS_NAME` in [`KeystoreWrappedSecret.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/KeystoreWrappedSecret.kt)). Holds the AES-GCM-wrapped SQLCipher passphrase and, with the new backup on (off in 1.5.0) and once a backup has been made, the wrapped backup master key and recovery key. Two values sit beside them unencrypted: `backup_device_id`, 8 random hex characters made at the first backup to tell this install's backups from another's, and `passkey_failed_provider_aaguid`, the model id (AAGUID) of a password manager whose passkey turned out unable to unlock backups, kept until a passkey works. No health data.
- `files/keyring.json`, with the new backup on (off in 1.5.0) and once a backup has been made: the backup keyring described in [backup-format.md](backup-format.md#keyring). No health data. It holds the backup master key wrapped under each way of unlocking a backup (the recovery key, and any passkeys or security keys the user added), each passkey's and security key's credential id, and the times they were created. The same keyring is written, unencrypted, into the header of every backup file.
- Ten DataStore files under `datastore/`: `settings.preferences_pb`, `widget_appearance.preferences_pb`, `home_snapshot.pb`, `home_e2_inputs.pb`, `home_e2_estimate.pb`, `widget_snapshot.pb`, `anchor_snapshot.pb`, `home_snapshot_metadata.preferences_pb`, `reminder_schedule.preferences_pb` (each plan's armed alert and its skip watermark: the time of the latest dose you tapped Skip on; armed patch-removal alarms; a mark that a reminder pass is still owed; and, for the reminders' "Check permissions" warning, when a reminder last came late or not at all, when reminders last looked fine, and which warnings you chose not to see again), `scheduled_backup.preferences_pb` (automatic backup's folder, when it was turned on and last backed up, the last file's id and size, a hash of what it holds, the name of a file being written, why backups stopped, whether older files still have to be deleted, and, for its "Check permissions" warning, when the daily work last ran, whether it came late, when the warning was dismissed and whether you chose not to see it again; no health data). v1.4.2 also kept `medication_reminder_snoozes.preferences_pb`; the first start of a later version cancels its alarms and deletes it. Settings (including `pk_calibration_intro_seen`, which only records that the calibration intro was shown), widget appearance, home-screen cache, the E2 estimate's inputs cache, Home's E2 estimate cache, widget cache, anchor-widget cache, and reminder and automatic backup bookkeeping.

If `settings.preferences_pb` can't be parsed, it is replaced rather than crashing the app (`settingsCorruptionHandler` in `SettingsRepository.kt`). Over an existing database the replacement fails closed: Hide screen content is on, App Lock is on when the phone can authenticate for it, by the check Settings uses (off on a phone that can't, where the user couldn't get in), and onboarding counts as done, so setup isn't walked through again over existing data; everything else is back to defaults. With no database yet it is empty, as on a fresh install. Known limit: the database file exists from the first launch, so a corruption before onboarding first finished would skip its disclaimer too.

**Debug builds only** also write a rolling diagnostics log at `files/diagnostics/app-diagnostics.log`. The [`AppDiagnosticsLogger`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/util/AppDiagnosticsLogger.kt) defaults to `enabled = BuildConfig.DEBUG`, and the export service that surfaces this file refuses to run unless `BuildConfig.DEBUG` is true. Release builds neither write nor expose this file. The log records timestamps, tags, and short event strings (reminder fires, snapshot rebuilds, widget refresh reasons, passkey and security-key steps without keys, PINs or secrets) and is not user-visible in release builds.

Temporary files hold user content for a short time: a backup prepared by Back up to file waits, encrypted, in the cache until the save dialog returns (one left by a process that died is deleted at a later visit to Backup & restore), and the `play` build's [report scan](#report-scan-play-build) keeps its page photos there while it reads them. A reminder's Log now or Confirm tapped while the database takes over 5 seconds to open waits in WorkManager's database (`no_backup/androidx.work.workdb`): its plan, medication and record IDs, dose route and amount, and times are encrypted with the anchor cache's Keystore key ([`ReminderActionWorker`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/reminder/ReminderActionWorker.kt)), and the row goes after the work is over, at a later start at least a day on. `no_backup/used_recovery_key_ids` lists the IDs of the recovery keys and passkeys this phone has had, so a new one doesn't repeat one; no health data. Apart from these and the debug-only diagnostics log, nothing else the app writes under the sandbox holds user content.

Estimate calibration adds no new storage location. Per-result review choices live in the `e2_calibration_metadata` table of the encrypted database, and the fit itself runs entirely on device; nothing is sent anywhere.

## Encryption at rest

The Room database is encrypted with SQLCipher using a 256-bit passphrase. The passphrase itself is wrapped with a hardware-bound key:

- [`DatabasePassphraseProvider`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/DatabasePassphraseProvider.kt) generates the SQLCipher passphrase from [`SecureRandom`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/DatabasePassphraseProvider.kt) on first launch.
- The passphrase is encrypted with an [`AES/GCM/NoPadding`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/KeystoreWrappedSecret.kt) wrapping key whose alias is [`hrt_tracker_database_master_key`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/DatabasePassphraseProvider.kt). The key is generated in and stored by the [`AndroidKeyStore`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/local/KeystoreWrappedSecret.kt) provider; on devices with a hardware-backed Keystore, the key never leaves the secure element.
- The wrapped passphrase blob and its per-encryption IV are persisted to `hrt_tracker_secure_storage.xml`. The wrapping key itself is never persisted to app storage — it lives inside Keystore.
- A new passphrase is made only while no database file exists. If the stored passphrase or the Keystore key is lost, or the key doesn't unwrap it, the app never makes a new one (which couldn't open the old database and would replace it): it shows "The database is corrupted. Clear app data to continue." and closes (`DatabaseKeyUnavailableException`, `StartupPreloader.closeOnLostDatabaseKey`). Clearing the app's data is the only way back; a backup file can then be restored.

Consequences: a copy of `hrt_tracker.db` lifted off the device cannot be decrypted without the Keystore-bound wrapping key, which is bound to that specific device.

With the [new backup](#new-backup-off-in-this-version) on, the backup key is kept the same way. [`BackupKeyStore`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupKeyStore.kt) wraps the 32-byte backup master key and the recovery key under a second Keystore key, alias `featherline_backup_master_key`, and stores both blobs in `hrt_tracker_secure_storage.xml`. The Keystore key needs no user authentication, so a backup needs no prompt; showing the recovery key, replacing the key, adding a security key and removing a passkey or security key ask for the device credential in the app first (skipped on a phone with no screen lock), and adding a passkey is verified by its provider. Unlike the database passphrase, a backup key that can no longer be unwrapped is replaced: the next backup sets up a new key and shows its recovery key. Files made under the old key still open with the old recovery key.

## Network behavior

The app makes no network calls. The built app does **not** hold the `android.permission.INTERNET` permission: the app doesn't ask for it, and [`AndroidManifest.xml`](https://github.com/mkx173/Featherline/blob/main/app/src/main/AndroidManifest.xml) removes (`tools:node="remove"`) the one that the `play` build's [ML Kit libraries](#report-scan-play-build) would merge in, so the Android runtime would block any networking syscall before the app could attempt it. The layer map in [architecture.md](architecture.md) reflects this — no networking sub-package exists under `data/`, and no library in [`gradle/libs.versions.toml`](https://github.com/mkx173/Featherline/blob/main/gradle/libs.versions.toml) is a networking client (no Retrofit, OkHttp-as-client, Ktor, etc.).

One optional feature makes other software on the phone use the network: in the `play` build, downloading the [report scan's](#report-scan-play-build) models through Google Play services.

The [new backup](#new-backup-off-in-this-version), off in this version, has two more: a **passkey** for backups and a **recovery key saved to a password manager**. For a passkey, the app asks Android's Credential Manager ([`PasskeySlots`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/PasskeySlots.kt)), which works through the phone's passkey provider (Google Password Manager through Google Play services, or a provider the user installed).

- To check that the app may use passkeys for `featherline.asterismlabs.io`, the system or the provider fetches `https://featherline.asterismlabs.io/.well-known/assetlinks.json`. The request carries no user data; the server sees the phone's IP address, as for any web request.
- The provider stores the passkey and may sync it to the user's account with that provider, under the provider's own policy. The passkey record holds the site (`featherline.asterismlabs.io`), the name "Featherline backup" with the passkey's ID, such as "Featherline backup (7ad3f1)" (six hex characters from the passkey's keyring slot id, which every backup file's header carries too), and a random user id; it holds no health data and no backup.
- Whoever can use that passkey can open the user's backup files with it, since the passkey yields the secret that unwraps the backup key. The app says so when one is added from the Passkeys & security keys page.

For a saved recovery key, the app hands the key to the password manager the user picks in Credential Manager's sheet ([`RecoveryKeyPasswordManager`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/RecoveryKeyPasswordManager.kt)), as an entry named `Featherline (<key ID>)`.

- The password manager stores the recovery key and may sync it to the user's account with it, under its own policy. It may fetch the same `assetlinks.json` to file the entry under the site.
- Whoever can read that entry can open the user's backup files, as with the recovery key written down anywhere else.

A passkey is never created, and the recovery key never handed to a password manager, unless the user chooses it. Recovery keys and security keys (USB or NFC, talked to directly through [`SecurityKeySlots`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/SecurityKeySlots.kt)) involve no network at all.

## Report scan (`play` build)

The `play` build can fill a new blood test from a photo of a lab report (Scan report, [`MlKitBloodReportScanner`](https://github.com/mkx173/Featherline/blob/main/app/src/play/java/com/mkx/hrttracker/data/reportscan/MlKitBloodReportScanner.kt)). The `arm64` and `x64` builds, which F-Droid ships, have no scanner and show no button. Everything below except the app's own file handling depends on Google Play services.

- **Photo.** Google's document scanner screen, part of Google Play services, takes the photo, or takes an image chosen in it, and returns the pages as JPEG files in the app's cache.
- **Reading.** ML Kit's text recognition reads the text on the phone, and that text, which includes whatever the report prints (such as a name or record number), goes to Gemini Nano through Android's AICore service on the phone, which picks out the collection time and results. The app sends neither the photo nor the text anywhere else, and keeps neither: what it read goes into the form, and is stored only if you save it.
- **Deletion.** The pages are deleted once read, or once the scan stops. If the app's process dies first, a later start deletes them, using a list of their paths (`report-scan-pending-pages.txt`, in the cache), and deletes files more than 10 minutes old from the document scanner's folder in the cache.
- **Model download.** The models and the document scanner come through Google Play services. The app asks for them when you tap Download reading model in the scan sheet.
- **Usage logging.** ML Kit brings Google's usage-logging libraries (`com.google.android.datatransport`), which ask for the INTERNET permission. The app removes it, so they cannot send anything from the app. They may still queue log events in a database of their own in the app's storage (`com.google.android.datatransport.events`).

What Google Play services, its document scanner screen and AICore do in their own processes is under Google's policies; the app neither controls nor sees it.

## Android Auto Backup exclusions

The manifest declares [`android:allowBackup="true"`](https://github.com/mkx173/Featherline/blob/main/app/src/main/AndroidManifest.xml#L26), which would normally enroll the app in Google's Auto Backup service and Android-to-Android device transfer. The granular exclusion rules below remove every file that holds user data from both paths.

### DataStore exclusions

Five sensitive DataStore files are excluded to prevent device-to-device de-sync and re-identification:

- `datastore/home_snapshot.pb`: Cached home screen state. Contains encrypted medical data derived from the medication schedule (dose completion, the latest estradiol dose, stock and weight) and the first pinned Journal date. Encrypted at rest with AES-256-GCM. Excluded to prevent inconsistency when transferring to a device where the cached state no longer matches the authoritative database.
- `datastore/home_e2_inputs.pb`: What the estradiol and testosterone estimates are worked out from: the logged estradiol and testosterone doses, the plans with such a dose, the weight and, when results of your mode's hormone (E2 or T) are logged, those results, their review status and the calibration fit. Encrypted at rest with AES-256-GCM, with the same key as the home snapshot. Excluded for the same reasons.
- `datastore/home_e2_estimate.pb`: The last estradiol or testosterone estimate Home showed: the curve, its prediction interval and calibration status. Encrypted at rest with AES-256-GCM, with the same key as the home snapshot. Excluded for the same reasons.
- `datastore/widget_snapshot.pb`: Cached dose status for widget display. Contains encrypted medical data derived from the medication schedule (dose completion status, E2 or T estimate). Encrypted at rest with AES-256-GCM. Excluded to prevent widget state divergence and re-identification risk if transferred alongside backup data.
- `datastore/anchor_snapshot.pb`: Cached anchor-widget state. Contains encrypted Journal data (tracked-date names, dates, icons, and palettes) that seeds the anchor widget and its milestones deep link before the database opens. Encrypted at rest with AES-256-GCM. Excluded to prevent inconsistency and re-identification risk when transferred alongside backup data.

The following rules enforce these exclusions across all Android versions:

- [`res/xml/data_extraction_rules.xml`](https://github.com/mkx173/Featherline/blob/main/app/src/main/res/xml/data_extraction_rules.xml) (API 31+) excludes `hrt_tracker.db` + WAL/SHM siblings, `hrt_tracker_secure_storage.xml`, `files/keyring.json`, the sensitive/cache DataStore files named in the rule (all except `widget_appearance.preferences_pb`), the `files/diagnostics/` directory, and ML Kit's usage-log database and settings (`play` build) from both `<cloud-backup>` and `<device-transfer>`.
- [`res/xml/backup_rules.xml`](https://github.com/mkx173/Featherline/blob/main/app/src/main/res/xml/backup_rules.xml) (pre-API-31 fallback) applies the same exclusions to `<full-backup-content>`.

Net effect: Google Auto Backup copies the app binary, resources, and widget appearance preferences, but none of the app's database, cache, reminder, backup-key, or diagnostics data. Android-to-Android device transfer follows the same exclusions. The `allowBackup="true"` flag is kept rather than set to `false` because Android lint discourages a blanket `false` when granular rules are available, and the granular rules document the policy more clearly.

Even if Auto Backup did copy `hrt_tracker.db` (it doesn't), the file would be useless on a new device because the Keystore-wrapped passphrase is bound to the original device's secure element.

## User-initiated backups

The in-app Backup and Restore feature is the user-controlled path off the device. It produces a file encrypted under a password the user sets (the v3 envelope described in [backup-format.md](backup-format.md)) and writes it to a SAF location of the user's choice — local storage, manual upload to a personal cloud, or transfer to another device.

The developer operates no backup server, never receives these files, and has no way to decrypt them. The app doesn't store the password: a backup whose password is lost can't be opened by anyone.

Inside the encrypted part, each backup also says which device made it: the device's name as set in the phone's settings (often the owner's name; the model where none is set), the install's `backup_device_id` and the app version. They are readable only with the password.

### New backup, off in this version

A backup under a key kept on the phone, and automatic backup, are in the source but off in this version's builds; nothing in this section, and nothing said elsewhere here about a backup key, keyring, passkey, security key or automatic backup, happens in them. Where it is on, the file is encrypted under a key derived from the backup master key, which is made on the phone at the first backup and never leaves it unwrapped. A file opens with the 16-character recovery key shown at that first backup, or with a passkey or security key the user added. Older password-protected files (v2 and v3 envelopes) still restore with their password.

A backup file's header is not encrypted. Besides the format fields it carries the keyring: which unlock methods exist, when the key and each method were created (to the millisecond), each passkey's and security key's credential id, and a check value that is the same in every file made under one key. Anyone holding two files can therefore tell they belong to the same key. None of it reveals the contents. The model id (AAGUID) of each passkey's password manager and each security key, and the name the user gave a security key, are in the keyring too, but encrypted under the backup master key, so the header names no provider, key model or key.

Automatic backup, off until the user turns it on, writes the same encrypted files once a day to a folder the user picks on the phone's internal storage, and Back up now writes one there at once. The names of these files are not encrypted. Each holds `auto` or `manual`, the phone's model code, the install's `backup_device_id` and the time the backup was made, as [backup-format.md](backup-format.md#scheduled-backup-file-names) describes; the name the user gave the phone is never in a file name. Any app or person who can list that folder, and any service the folder syncs to, can read the names.

### Export as JSON

User-initiated exports are not only encrypted files. Export as JSON, in Backup & restore's Export & import section, writes the backup's snapshot as plain, unencrypted JSON ([backup-format.md](backup-format.md#plain-json-export)) to one file the user names and places through the system's save dialog. It holds the same health data as a backup: medicines, plans, every dose record, blood tests with their calibration choices, tracked dates, notes, the weight and the app's settings. Anyone who gets the file can read all of it, and the sheet before the export says so.

It is gated by the screen lock: the export asks for the device credential (biometric or PIN, pattern or password), as turning on app lock does. On a phone with no screen lock set it goes straight on. It leaves out the device's name, the install's `backup_device_id` and the app lock's settings, and holds no key: the keyring is never in a snapshot. The file is built in memory and written straight to the chosen document; no copy is kept in the app's cache.

## Permissions

These permissions are declared in [`AndroidManifest.xml`](https://github.com/mkx173/Featherline/blob/main/app/src/main/AndroidManifest.xml):

- `android.permission.POST_NOTIFICATIONS` — dose reminder notifications. On Android 13+ the app asks for it when you turn reminders on (in onboarding, Settings or a plan's editor); on earlier API levels the permission is granted at install.
- `android.permission.RECEIVE_BOOT_COMPLETED` — lets [`MedicationReminderRescheduleReceiver`](https://github.com/mkx173/Featherline/blob/main/app/src/main/AndroidManifest.xml#L105-L116) re-arm pending alarms after a reboot. Without this, reminders silently stop after the device restarts.
- `android.permission.SCHEDULE_EXACT_ALARM` — exact-time dose reminders. The reminder pipeline calls `setExactAndAllowWhileIdle` to fire alarms during Doze; the runtime requires this permission for that API. See [reminders.md](reminders.md) for the full pipeline.
- `android.permission.health.READ_WEIGHT` — optional Health Connect weight sync. Requested only when the user turns sync on in the weight sheet; Health Connect shows its own grant screen, which links to the canonical policy. After a denial, the sheet shows a message that opens Health Connect, every time it opens, until access is granted or the app restarts; access granted on the return from that message turns sync on, granted any other way it turns nothing on. The app reads the latest weight record and its measurement time and stores them in the user profile in the encrypted database, replacing the weight there. Nothing is written to Health Connect.
- `android.permission.health.READ_HEALTH_DATA_HISTORY` — requested alongside READ_WEIGHT where Health Connect supports it, because without it Health Connect hides records from more than 30 days before the first grant. Sync works without it.

- `android.permission.NFC` — removed from this version's builds ([`newBackupOff`](https://github.com/mkx173/Featherline/blob/main/app/src/newBackupOff/AndroidManifest.xml)), as the [new backup](#new-backup-off-in-this-version) is off. With it on: talking to a security key held to the phone, only while the security-key sheet is open (adding one, re-linking one after the key is replaced, or unlocking a backup with one). NFC and USB host are declared as optional features, so the app installs on phones without them. A security key on USB needs no manifest permission; Android asks for access to that device while the sheet is open.

Turning sync off, or losing access, stops reading; the weight already stored stays until the user changes it.

The camera permission is removed from this version's builds too. With the new backup on, `android.permission.CAMERA` is merged in from the QR scanner library (`zxing-android-embedded`). The scanner opens only when the user taps Scan while unlocking a backup, to read the recovery key's QR code from another phone, and that is when Android asks for the camera. Frames are decoded on the device and nothing is saved; the scanner window is kept out of screenshots and screen recordings. Without the permission, the recovery key can still be typed or pasted.

Biometric authentication for the optional app lock uses the AndroidX biometric library, which talks to `BiometricManager` and `BiometricPrompt` directly. The app's own manifest declares nothing for it; the library merges in `android.permission.USE_BIOMETRIC` and `android.permission.USE_FINGERPRINT`, which Android grants without asking. The canonical user-facing policy refers to this as "biometric permission".

Libraries merge in a few more that Android also grants without asking: `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` (WorkManager, which runs the daily work and the backups), AndroidX's app-private `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, and, in the `play` build only, `com.google.android.apps.aicore.service.BIND_SERVICE` for Gemini Nano.

## Uninstall

Android removes the entire app sandbox on uninstall, including the encrypted database, the secure-storage SharedPreferences, the keyring, and every DataStore file listed above. The Keystore keys for the database passphrase and the backup key are also discarded when the app's UID is removed. Because no remote copy of any of this data exists, no deletion request is needed.

Files the user saved outside the sandbox stay: backups and exports, wherever they were saved. With the new backup on, so do any passkey added for backups, which lives with its provider until deleted there; and a recovery key saved to a password manager, which stays there until deleted there. A security key stores nothing for the app.

## See also

- [safety.md](safety.md) — sister page covering the medical-disclaimer side of user trust.
- [architecture.md](architecture.md) — layer map confirming the absence of a networking sub-package.
- [data-model.md](data-model.md) — Room entities held inside `hrt_tracker.db`.
- [backup-format.md](backup-format.md) — the user-controlled encrypted backup format.
- [reminders.md](reminders.md) — the reminder pipeline that consumes the three reminder permissions.
