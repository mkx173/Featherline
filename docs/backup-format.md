# Backup format

How Featherline exports user data to a single encrypted file and how
that file is read back. The snapshot, its JSON and the password envelope
(v2 and v3) are in the `:shared` module's
[`data/backup/`](https://github.com/mkx173/Featherline/tree/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup),
for Android and iOS; v4, the keyring, export and restore are in the app's
[`data/backup/`](https://github.com/mkx173/Featherline/tree/main/app/src/main/java/com/mkx/hrttracker/data/backup).

> **Held in 1.5.0.** Release builds leave `newBackup` off (`app/build.gradle.kts`), so they write
> only the v3 password envelope (`.hrtbackup`) and refuse a v4 file as a newer version's. Everything
> here about v4, keyrings, recovery keys, passkeys, security keys and automatic backup describes
> builds with `-PnewBackup=true`. v4 has not been released and may still change.

## Two version numbers

- **Envelope format version** —
  [`KEY_BACKUP_CONTAINER_VERSION = 4`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupCrypto.kt)
  is what an export writes with `newBackup` on: the payload is encrypted
  under the backup key, and the keyring that unlocks it rides in the header.
  [`PasswordBackupContainer.VERSION = 3`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt)
  is the password envelope earlier versions exported, and what a 1.5.0
  release build exports. It is still read, and with `newBackup` on still
  written in one place: the keyring's recovery slot wraps the backup key
  as a small v3 envelope. The version describes
  the on-disk byte layout. Bumps are rare and crypto-breaking — they
  cover changes to the framing or to the cryptographic primitives.
- **Snapshot JSON version** —
  [`CURRENT_BACKUP_SNAPSHOT_VERSION = 9`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupSnapshot.kt).
  Describes the plaintext payload — the `BackupSnapshot` data-class
  tree serialized as JSON. Bumps are reserved for renames, removals,
  or semantic changes to existing fields. The restore path also
  enforces a floor of
  [`MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION = 2`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupRestoreService.kt):
  v1 files are rejected with no migration path, because the medicine-
  identity refactor renamed and removed denormalized fields on group
  items and log entries (see "Cross-version restore matrix" below).

The envelope reader still accepts v3 files, and a legacy v2 envelope:
v3's framing without the compression byte or uncompressed-length
field, payload stored as-is. With `newBackup` on, exports only emit version
`4`; a release build emits version `3`.

## Magic and file name

Every envelope starts with a 7-byte ASCII magic, and there are two:

- `FLNBKUP`
  ([`MAGIC_BYTES`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupEnvelope.kt)):
  what a v4 file is written with, named
  `featherline-backup-<yyyy-MM-dd_HH-mm-ss>.flbackup`
  ([`BACKUP_FILE_EXTENSION`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupExportService.kt)).
  It is fixed: every later envelope version starts with `FLNBKUP` too.
  The magic carries no version; the envelope version byte right after
  it (offset 7) is what changes.
- `HRTBKP1` (`LEGACY_MAGIC_BYTES`): v1.4.2 named its files `.hrtbackup`
  and started them with it, as did the first v4 builds
  (`LEGACY_BACKUP_FILE_EXTENSION`). With `newBackup` on it is read, never
  written for a file; a release build still writes its v3 files with
  it, named `featherline-backup-<yyyy-MM-dd_HH-mm-ss>.hrtbackup`.

Readers accept both magics with any envelope version, and both names:
restore never looks at the name or type at all (the picker offers every
file) and goes by the magic. Both magics are 7 bytes, so everything
after them is at the same offset.
A synced folder shows file names on every computer it reaches, so new
files name neither the app's old name nor what it tracks.

The v3 envelope keeps `HRTBKP1` when written: it is v1.4.2's format,
and the one a keyring's recovery slot wraps MK in. With `newBackup` on
it is never a file of its own; in a release build it is the backup file.

## v3 envelope structure

One contiguous byte sequence: a 65-byte header followed by AES-GCM
ciphertext with its 16-byte tag appended. Built by
[`buildHeader`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt)
and parsed by
[`parse`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt):

```text
offset  size  field
------  ----  -----------------------------------------------
   0      7   magic               "HRTBKP1" (ASCII)
   7      1   envelope version    3
   8      1   kdf identifier      2  (Argon2id)
   9      1   cipher identifier   1  (AES-256-GCM)
  10      1   compression         1  (gzip)
  11      8   uncompressed length big-endian int64, plaintext bytes
  19      4   argon2 time cost    big-endian int32, iterations
  23      4   argon2 memory cost  big-endian int32, KiB
  27      4   argon2 parallelism  big-endian int32, lanes
  31      4   argon2 hash length  big-endian int32, key bytes (32)
  35      1   salt length         16
  36      1   nonce length        12
  37     16   salt                Argon2 input salt
  53     12   nonce               AES-GCM IV
  65      N   ciphertext + tag    GCM ciphertext || 16-byte tag
```

All multi-byte integers are big-endian.
The full 65-byte header is fed to AES-GCM as Additional Authenticated
Data, so tampering with any declared parameter fails the auth check at
decrypt time. Salt and nonce lengths are read from the header rather
than assumed, so differently-sized envelopes still parse.
[`FIXED_HEADER_LENGTH_V3 = 37`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt)
gates the minimum-bytes check; the legacy v2 header was 28 bytes.

## v4 envelope structure

The v3 field layout with no KDF: the key is not derived from a
password, so the KDF byte is `0`, the Argon2 fields and the salt length
are zero, and a length-prefixed keyring follows the nonce. Built by
[`buildKeyHeader`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupCrypto.kt)
and parsed by
[`parseKeyContainer`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupCrypto.kt):

```text
offset  size  field
------  ----  -----------------------------------------------
   0      7   magic               "FLNBKUP" (ASCII); "HRTBKP1" read too
   7      1   envelope version    4
   8      1   kdf identifier      0  (none)
   9      1   cipher identifier   1  (AES-256-GCM)
  10      1   compression         1  (gzip)
  11      8   uncompressed length big-endian int64, plaintext bytes
  19     16   argon2 parameters   all zero
  35      1   salt length         0
  36      1   nonce length        12
  37     12   nonce               AES-GCM IV
  49      4   keyring length      big-endian int32, K; 0 = no keyring
  53      K   keyring             UTF-8 JSON, at most 64 KiB
  53+K    N   ciphertext + tag    GCM ciphertext || 16-byte tag
```

The whole header, keyring included, is the AAD: a keyring swapped or
edited in a file fails the tag at decrypt. Until then it is untrusted
input. It is read before any tag check (`peekKeyring`), so the keyring
decoder caps its size and rejects malformed JSON, and a keyring is
only installed on the phone after the payload it came with has
decrypted. Every exported file has a keyring; a v4 file without one is
reserved for a later format and is refused as incompatible.

### Keyring

A JSON document
([`Keyring.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/Keyring.kt))
in which each slot wraps the same 32-byte backup master key (MK) under
one way of unlocking it. The phone keeps its copy in
`files/keyring.json`; every export embeds that copy.

```json
{
  "version": 1,
  "createdAt": 1760140000000,
  "mkCheck": "<base64, 16 bytes>",
  "recoveryKeyWrapped": "<base64: 12-byte nonce || AES-256-GCM ciphertext>",
  "slots": [
    { "type": "recovery", "id": "<uuid>", "createdAt": 1760140000000,
      "wrapped": "<base64: a v3 envelope of MK under the recovery key>" },
    { "type": "passkey", "id": "<uuid>", "createdAt": 1760140000000,
      "rpId": "featherline.asterismlabs.io", "credentialId": "<base64url>",
      "prfSalt": "<base64, 32 bytes>", "nonce": "<base64, 12 bytes>",
      "wrapped": "<base64: AES-256-GCM(MK)>",
      "meta": "<base64: 12-byte nonce || AES-256-GCM ciphertext>" },
    { "type": "securityKey", "id": "<uuid>", "createdAt": 1760140000000,
      "rpId": "featherline.asterismlabs.io", "credentialId": "<base64url>",
      "hmacSalt": "<base64, 32 bytes>", "nonce": "<base64, 12 bytes>",
      "wrapped": "<base64: AES-256-GCM(MK)>",
      "meta": "<base64: 12-byte nonce || AES-256-GCM ciphertext>" }
  ]
}
```

- `mkCheck` is `HMAC-SHA256(MK, "featherline-keyring-check-v1")` cut
  to 16 bytes. A phone that holds MK uses it to recognise its own
  files without unwrapping a slot. It is the same in every file made
  under one key.
- Every keyring this app writes has a **recovery** slot. The recovery
  key is 80 random bits shown as 16 Crockford Base32 characters
  ([`RecoveryKey.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/RecoveryKey.kt));
  it goes through Argon2id exactly as a v3 password does.
- A **passkey** slot wraps MK with AES-256-GCM under the passkey's
  32-byte WebAuthn PRF output for `prfSalt` (the request's
  `prf.eval.first`), with the slot id's UTF-8 bytes as AAD.
  A keyring's passkey slots share one `prfSalt`, so one Credential
  Manager request offers all of them; each passkey's output still
  differs.
- A **security key** slot does the same under the key's CTAP2
  hmac-secret output, always with the key's PIN. `hmacSalt` is a
  WebAuthn PRF input, not the salt sent to the key: the key gets
  `SHA-256("WebAuthn PRF" || 0x00 || hmacSalt)`, so the same slot
  opens through any WebAuthn PRF client. A slot is asserted under its
  own `rpId`: new slots use the passkeys' domain, which a platform
  security-key API (an iPhone's) accepts, and slots made by earlier
  test builds keep `featherline-backup`.
- `recoveryKeyWrapped` is the recovery key's 16 characters under
  AES-256-GCM, keyed by `HMAC-SHA256(MK, "featherline-recovery-wrap-v1")`
  with the UTF-8 bytes of `recoveryKeyWrapped` as AAD, so a phone that
  unlocked with a passkey or security key can still show it.
- `meta`, on passkey and security-key slots, is the JSON
  `{"aaguid": "<uuid>", "name": "<text>"}` under AES-256-GCM, keyed by
  `HMAC-SHA256(MK, "featherline-slot-meta-v1")` with the slot id's
  UTF-8 bytes as AAD. `aaguid` is the authenticator's model id, from
  which the app names the password manager or key; `name`, on a
  security key only, is the name the user gave it, absent where it goes
  by its model's name or "Security key". Either may be absent; the
  header, readable without a key, names neither. A reader skips members
  it doesn't know, so a build from before `name` still reads the AAGUID,
  and a rename keeps every other member of the meta. `meta` is absent in
  older slots and where there is neither (an unknown or all-zero AAGUID
  and no name).
- The recovery key's ID is a word, a hyphen and three hex digits, such
  as `Maple-7ad`, made from its `recovery` slot's `id`: of
  `h = SHA-256(the id's UTF-8 bytes)`, the word is the line of BIP39's
  English list
  (`app/src/main/resources/com/mkx/hrttracker/data/backup/bip39-english.txt`)
  numbered from 0 by `h`'s first 11 bits, big-endian, its first letter
  upper-case, and the digits are the next 12 bits, lower-case. The word is English in
  every language. `recovery-key-id-vectors.json` in the test resources
  freezes the list's SHA-256 and the IDs of a few dozen slot ids. It is not
  derived from the key, so the header gives nothing away with it. A phone
  makes a new key's slot id again until the ID differs, case aside, from
  every recovery key's ID it has installed. The app shows it on the Recovery key page and on Unlock,
  and saves the key to a password manager under the entry
  `Featherline (<ID>)`: each key has its own entry, and the same key saved
  from a second device lands on the same one.
- A passkey has an ID too, six lower-case hex digits with no word, such as
  `7ad3f1`, so it never reads as a recovery key's: `h`'s first 24 bits, of
  `h` as above from its `passkey` slot's `id`, which the app chooses before
  the passkey is created. `recovery-key-id-vectors.json` freezes these as
  well. The passkey's user name and display name are
  `Featherline backup (<ID>)`, so the row on the Passkeys & security keys
  page finds its password manager entry. A phone makes a new passkey's slot
  id again until its ID differs from every passkey's it has installed. Keeping an old passkey for a replaced key
  keeps its slot `id`, so its ID stays. A passkey made before passkeys had
  IDs is named `Featherline backup`; the app still shows the ID of its
  slot. A security key has no ID: it stores no name.

**Forward compatibility. These rules are permanent: every reader and
writer, on every platform, keeps them.**

- A slot is a JSON object with a string `type`. That is the only slot
  field a reader requires; a keyring with a slot that isn't an object or
  has no string `type` is malformed. Every later slot shape must keep it.
- Readers skip slots they can't use: an unknown `type`; a slot without
  `id`, `createdAt` (an integer) or a string `wrapped`; or a passkey or
  security-key slot whose `credentialId`, salt, 12-byte `nonce` or
  48-byte `wrapped` can't unwrap MK. Such a slot is never offered at
  unlock and never makes the file read as damaged.
- Writers keep them: a slot edit copies every slot, member and field it
  doesn't change through as written (below).
- The recovery key uses the first readable `recovery` slot: the first
  `recovery` slot in the list that the rule above doesn't skip. A
  `recovery` slot that rule skips is passed over like any other slot, and
  the next one is used. No readable `recovery` slot, or a first readable
  one whose `wrapped` isn't a v3 envelope, is an error of its own
  ("Keyring has no readable recovery slot." / "Keyring recovery slot is
  malformed."), shown as a damaged file; a later `recovery` slot isn't
  tried then.
- `version` is read before anything else, the slots included: a reader
  checks only that the keyring is one JSON object, then reads `version`
  from its top-level members, and only then checks `slots`. A version
  above this build's (`1`) is `NewerBackupVersionException`, whatever
  else that version changed (no `slots`, `slots` of another shape, slots
  without a `type`), shown as a newer file version is: "Created by a
  newer version of Featherline. Update the app first." A missing or
  lower version is malformed. A change old readers can live with (a new
  member, slot type or slot field) doesn't bump it.

Slots are picked by `type` and unknown fields are skipped, so a
keyring from a newer build still opens with the methods this build
knows. A keyring taken from a restored file is stored verbatim. Adding,
removing or re-linking a slot edits the stored JSON
([`KeyringJson`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/KeyringJson.kt)),
not the model: each top-level member and each slot is kept as the raw
JSON it was written as, only the slot list changes, and everything else
is written back as it came, so a phone never strips what a newer build
added. Compact JSON comes back byte for byte; whitespace between
members or between slots does not. Setup and Replace key write a new
keyring for a new MK, and carry nothing over from the old one.

## Encryption

### Keys

A v4 payload is encrypted under `HMAC-SHA256(MK,
"featherline-payload-v1")`
([`payloadKey`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupCrypto.kt)),
not under MK itself: MK is only ever an HMAC key, with one label per
use (the payload, `mkCheck`, the recovery-key wrap, and a slot's
`meta` under `featherline-slot-meta-v1`). MK is 32 bytes
from `SecureRandom`, made at the first backup and replaced only by
Replace key; on the phone it is kept wrapped under an Android Keystore
key ([`BackupKeyStore`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupKeyStore.kt)).

A v3 envelope's key (a password-protected file, or the recovery slot)
comes from Argon2id:

[`BackupArgon2KeyDeriver`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt)
takes the parameters read from the header and a 16-byte random salt. On
Android it is the [argon2kt][argon2kt] library, on iOS the
[reference implementation](https://github.com/mkx173/Featherline/tree/main/shared/src/nativeInterop/argon2)
that argon2kt wraps too.
Defaults from
[`DEFAULT_ARGON2_PARAMETERS`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt):
time cost `3` iterations, memory cost `65 536` KiB (64 MiB),
parallelism `1` lane, hash length `32` bytes (matches AES-256 key
length), mode Argon2id. Storing parameters in the envelope rather than
the binary means raising defaults later won't break old backups —
they decrypt with the parameters they were written with. A reader
refuses, before deriving anything, a time cost outside 1..10, a memory
cost outside 1..262 144 KiB (256 MiB), parallelism outside 1..4, or a
hash length other than 32.

Passwords arrive as `CharArray`; intermediate buffers (UTF-8 password
bytes, derived key, salt, nonce, decompressed plaintext) are zeroed
via `fill(0)` in `finally` blocks. This bounds heap exposure but is
not a defence against an in-process attacker.

[argon2kt]: https://github.com/lambdapioneer/argon2kt

### Symmetric encryption

AES-256-GCM in
[`BackupEnvelope.seal`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupEnvelope.kt),
by the platform's JCA on Android and CryptoKit on iOS:
32-byte key (above); 12-byte nonce fresh per export from
a secure random source, never reused; 128-bit auth tag appended to the
ciphertext. The full header is the AAD (65 bytes in v3; 53
bytes plus the keyring in v4), so tampering with any declared
parameter fails the tag check. On decrypt, a tag mismatch becomes
`BackupDecryptionException`, an `IOException`. For a v2 or v3 file
Settings reports that as a wrong password, on the password field. If
the key still turns the payload's first 8 bytes into the start of a
gzip stream or of snapshot JSON, the password was right and the file is
damaged further on: `DamagedBackupFileException`. Damage to the salt,
the nonce or those first bytes still reads as a wrong password, because
nothing in the file tells them apart. A v4 payload is only decrypted once MK is
known to be right (`mkCheck` matched, or a slot unwrapped it), so
there a tag failure means the file: `DamagedBackupFileException`,
"The backup file is corrupted". A recovery key that fails its slot's
tag is `WrongRecoveryKeyException`, "That recovery key does not open
this backup".

The plaintext fed into AES-GCM is `gzip(json)`, not the JSON. The
header's uncompressed-length field is the pre-gzip JSON byte count;
gunzip refuses payloads that don't match or that exceed the
[`MAX_BACKUP_JSON_BYTES = 128 MiB`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupEnvelope.kt)
cap (decompression-bomb defence). An export refuses a snapshot above
the same cap, so it never writes a file no restore would take.

### Frozen test vectors

[`app/src/test/resources/backup/crypto-vectors-v4.json`](https://github.com/mkx173/Featherline/blob/main/app/src/test/resources/backup/crypto-vectors-v4.json)
holds one complete v4 file and everything needed to open it, generated
once from fixed inputs: MK, the recovery key, `mkCheck`, the payload key,
a keyring with a recovery, a passkey and a security-key slot, each
slot's PRF or hmac-secret output, the salt a security key is sent
(`SHA-256("WebAuthn PRF" || 0x00 || hmacSalt)`), the payload JSON, and
the same file with the old `HRTBKP1` magic. `CryptoVectorsV4Test` only
reads it and checks it against the code (real Argon2id, through Bouncy
Castle); it never encrypts. The iOS app runs the same file. It is
frozen: a change that fails it would stop shipped files opening, so the
code is what gets fixed, never the file. A new format version gets a
file of its own.

The v2 and v3 envelopes and the snapshot's JSON have theirs in
[`shared/src/commonTest/fixtures/backup/`](https://github.com/mkx173/Featherline/tree/main/shared/src/commonTest/fixtures/backup),
made by the code 1.5.1 shipped and run on the host JVM and on iOS:
`password-container-vectors.json` holds files under real Argon2id keys
and what a restore says to each one whole, cut, changed or under a wrong
password; `snapshot-*.json` hold snapshots byte for byte as written then,
older versions with what they read as, and unusual JSON with whether it
is read. They are frozen in the same way.

## Snapshot tree

Sixteen `@JsonClass` data classes in
[`BackupSnapshot.kt`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupSnapshot.kt).
The tree is the wire-format mirror of the Room schema documented in
[`data-model.md`](data-model.md#entities); each row maps one
snapshot class to its entity. Nested-in-line snapshots are children
flattened into the parent's JSON.

- `BackupSnapshot` — top-level: `snapshotVersion`,
  `exportedAtEpochMillis`, plus the sub-snapshots below. Three
  nullable fields say which device made the backup, for the restore
  sheet only (nothing restores from them, so they came without a
  version bump): `deviceName` (the name set in the phone's settings,
  else its model, at most 64 code points), `deviceId` (8 random hex
  characters per install) and `appVersion` (`versionName
  (versionCode)`). The
  `medicines` list is positioned ahead of `medicationGroups` and
  `medicationLogs` so the importer can build its valid-medicine FK set
  before walking any item or log that references one. The
  `trackedDates` and `notes` lists are defaulted to `emptyList()` so
  old backups restore with an empty Journal. The 5→6 bump added
  `BackupTrackedDateSnapshot.heroBackgroundKey`, so journal hero
  backgrounds round-trip through backups; it too defaults to `null` so
  older backups restore cleanly. The 6→7 bump added the per-result
  calibration review fields described under
  `BackupBloodTestResultSnapshot` below.
- `BackupAppSnapshot` — just `packageName`; exports write the stable
  backup identity (`com.mkx.hrttracker`), and restore rejects other app
  identities.
- `BackupSettingsSnapshot` — flat DataStore values (dark mode,
  adaptive color, AMOLED pure-black, `hazeBlurEnabled`,
  `classicNavigationBarEnabled`, reminders,
  archived-record visibility,
  reference-range visibility, app-lock grace period, hide-screen-content,
  `onboardingCompleted` (exported but not restored: the device keeps its
  own, so a backup made before onboarding finished doesn't show it again),
  `pkCalibrationIntroSeen` (the calibration screen's one-time
  intro sheet), language, `firstDayOfWeekOption`, home E2 display unit,
  `homeTDisplayUnit` and `hrtMode` (both absent before 1.5, and the
  restore then keeps the device's own; a testosterone unit it doesn't
  know or allow restores as ng/dL, and an unknown mode as `FEMINIZING`),
  home E2 chart window, per-analyte calibration default units,
  last-seen time-zone, `hideMedicationDetails`, `widgetAppearance` (the
  encoded widget-appearance default — accent hue, saturation, light
  balance, scale, opacity, dark mode), the `groupNameCounter` used to
  suffix default group names, the stock-tracking-nudge flags
  `stockNudgeEnabled` / `stockNudgeUserEnabled`,
  `healthConnectWeightSyncEnabled` (absent before weight sync; the restore
  then keeps the device's setting), `reminderRepeatCount` /
  `reminderRepeatIntervalMinutes` (the reminder repeats, 0-4 and 15-60 in
  steps of 5; both absent before repeats, and the restore then keeps the
  device's; an interval under 15, as earlier builds offered, restores as
  15 with its count; one without the other, or any other value outside
  those, rejects the backup), and the home-card layout
  `homeCardOrder` / `homeCardHidden`). `appLanguageOption` is an
  `AppLanguageOption` name, or `FOLLOW_SYSTEM` when the app follows the
  phone's language; it came without a snapshot version bump. The restore
  follows the system for `FOLLOW_SYSTEM` and for a name it doesn't know (a
  language from a later release) instead of rejecting the backup, and keeps
  an older backup's explicit language. `CZECH` came after `FOLLOW_SYSTEM`,
  also without a bump: a build without it restores it as a name it doesn't
  know. An older build that reads v8
  restores `FOLLOW_SYSTEM` (and `CZECH`) as the phone's language mapped to
  a supported one, chosen explicitly, as for any name it doesn't know
  (lenient since v1.4.0); released builds up to v1.4.2 reject a v8 backup
  by its version anyway. The legacy
  `widgetContentScale` / `widgetBackgroundAlpha` / `widgetDarkModeOption`
  fields are still written as mirrors of the appearance so older app
  versions can read new backups; on restore, a present `widgetAppearance`
  wins and backups predating it restore through the legacy fields.
  `screenLockProtectionEnabled`
  is intentionally excluded — app-lock stays local to the device that set
  it. Restore ignores the grace period and hide-screen-content too, so a
  backup can't loosen the device's privacy; exports still write both
  because older app versions require them. The nudge's running dismiss count is also excluded: restore clears it
  so the auto-disable threshold starts fresh on the new device.
- `BackupUserProfileSnapshot` →
  [`UserProfileEntity`](data-model.md#userprofileentity); carries
  `weightKg` plus the original value + unit for display round-trip, and
  `weightMeasuredAtEpochMillis` (the weight's date, typed or synced).
  That field was added without a snapshot version bump: a backup without it
  restores null, an undated weight until the next typed or synced one.
- `BackupMedicineSnapshot` →
  [`MedicineEntity`](data-model.md#medicineentity); the canonical
  identity row that most group items and log entries point at via
  `medicineUuid` (normal app-created PATCH_OFF rows store `null`
  instead and rely on `applicationType = PATCH_OFF`; restore also
  accepts compatible backups whose PATCH_OFF rows point at the
  singleton UUID). Carries the `selectionKind` discriminator plus
  `medicationKey` (catalog selections) or
  `customMedicationName` + `customMedicationNameNormalized` (custom
  selections); `category`; the `preparationType` enum plus its
  per-shape numeric strengths (`strengthMgPerTablet` — dual-purpose
  for PILL and CAPSULE — `strengthMgPerVial`, `concentrationMgPerMl`,
  `vialVolumeMl`, `concentrationPercent`, `sachetWeightGrams`,
  `containerWeightGrams`, `patchTotalMg`,
  `patchReleaseRateMcgPerDay`; import-only injection/gel preparations
  store their administered/applied mg in `strengthMgPerVial` and are
  discriminated by `preparationType`); optional `displayName`;
  `identityKey` for duplicate detection; created/updated/archived
  timestamps; an
  optional `displayDoseUnit` (added when the custom-medicine unit
  picker shipped; missing values default to `MG` on restore);
  `importedFromExternalTracker` (missing values default to `false`);
  and an
  optional nested `stock` →
  `BackupMedicineStockSnapshot` (`trackingEnabled`, `unitsRemaining`,
  `unitsLastTotal`, `openContainerAmount`, `warnAtDaysRemaining`,
  `stockGeneration`). The export path writes `stock` **only when
  tracking is enabled** for the medicine, otherwise `null`; restore maps
  the fields back with null-safe defaults (`warnAtDaysRemaining` → 14,
  `stockGeneration` → 0), so backups predating the stock feature simply
  restore as untracked.
- `BackupMedicationGroupSnapshot` →
  [`MedicationGroupEntity`](data-model.md#medicationgroupentity),
  with three child snapshots nested in-line:
  `BackupMedicationGroupScheduleSnapshot` (schedule shape + times
  list); `BackupMedicationGroupScheduleTimeSnapshot` →
  [`MedicationGroupScheduleTimeEntity`](data-model.md#medicationgroupscheduletimeentity);
  `BackupMedicationGroupItemSnapshot` →
  [`MedicationGroupItemEntity`](data-model.md#medicationgroupitementity).
  Group-item rows carry `count`, a nullable `medicineUuid` (PATCH_OFF
  rows may omit it; restore also accepts a UUID pointing at the
  PATCH_OFF sentinel), `applicationType`,
  `doseInstructionKind`, and the dose-shape numerics matching that
  kind (`tabletFractionNumerator` / `tabletFractionDenominator`,
  `doseVolumeMl`, `doseWeightGrams`, `gelApplicationArea`). The
  pre-refactor denormalized identity fields (`medicationKey`,
  `customMedicationName`, `doseKind`, `doseValueMg`, `customDoseUnit`,
  `doseValuePercent`, `doseReleaseRateMcgPerDay`) are gone — the
  referenced `BackupMedicineSnapshot` owns identity and per-medicine
  strength now. Weekly days are not a snapshot class — they
  reconstruct from `schedule.weeklyDaysOfWeek`. The group's
  `dayEndsAtFourAm` (added in v8) is the plan's own day ending, true
  for night owl; a backup without it restores the plan at midnight.
  An item's nullable `patchWearHours` (also v8) is a PATCH_ON item's
  planned wear time in hours; null keeps each patch on until a removal.
  An item's nullable `isSubcutaneous` (v9) marks an injection given
  under the skin; null or false is intramuscular. Records carry the
  same field.
- `BackupMedicationLogSnapshot` →
  [`MedicationLogEntryEntity`](data-model.md#medicationlogentryentity);
  carries the historical `category` (preserved so logs stay
  classifiable even after the referenced medicine is archived or
  recategorised), a nullable `medicineUuid` (PATCH_OFF logs may omit
  it; restore also accepts a UUID pointing at the PATCH_OFF sentinel),
  `applicationType`, `doseInstructionKind` plus matching
  dose-shape numerics (`tabletFractionNumerator` /
  `tabletFractionDenominator`, `doseVolumeMl`, `doseWeightGrams`,
  `gelApplicationArea`), `equivalentE2Mg` (the snapshotted PK input —
  nullable whenever `DoseInstructionCalculator` cannot derive a
  catalog equivalent (the testosterone equivalent for testosterone
  medicines): categories other than estradiol and testosterone, custom
  medicines, all catalog patches, and PATCH_OFF), the
  slot-fulfillment link
  (`sourceGroupUuid` / `scheduleTimeUuid` / `scheduledForIso`),
  applied time + zone, `count`, and the nullable `doseAmountDelta`
  (the actual-vs-scheduled amount difference; null when taken as
  planned), the nullable `patchWearHours` (a PATCH_ON record's planned
  wear time in hours, v8; restore rejects it on any other route or when
  it is not a positive number), the nullable `patchRemovedAtEpochMillis`
  (v8: when a PATCH_ON was taken off by hand; restore rejects it on any
  other route or before `appliedAtEpochMillis`; absent, the patch has none
  and ends at the next PATCH_OFF record or its wear time; see
  [`MedicationLogEntryEntity`](data-model.md#medicationlogentryentity)),
  the nullable `patchEndImported` (v10, left out when null: whether an
  imported patch's end is the file's or was set in the app; restore drops it
  on any other record),
  plus nullable `importSourceApp` / `importExternalId`
  provenance for imported external rows. The pre-refactor denormalized
  identity fields (`selectionKind`, `medicationKey`,
  `customMedicationName`, `doseKind`, `doseValueMg`, `customDoseUnit`,
  `doseValuePercent`, `doseReleaseRateMcgPerDay`,
  `dosageMgAsEstradiol`) were dropped in the same v1 → v2 cut.
- `BackupCustomBloodAnalyteSnapshot` →
  [`CustomBloodAnalyteEntity`](data-model.md#custombloodanalyteentity).
- `BackupBloodTestPanelSnapshot` →
  [`BloodTestPanelEntity`](data-model.md#bloodtestpanelentity);
  carries panel timing/notes/dose-offset snapshots plus nullable
  `importSourceApp` / `importPanelKey` provenance; results are nested
  in-line.
- `BackupBloodTestResultSnapshot` →
  [`BloodTestResultEntity`](data-model.md#bloodtestresultentity);
  carries either `builtinAnalyteKey` or `customAnalyteUuid`
  (exclusive), `value` + `unitSnapshot`, `canonicalValue`, and
  nullable `importSourceApp` / `importExternalId` provenance. Since
  snapshot 7 it also carries nullable `calibrationDisposition`
  (`AUTO`, `REVIEWED`, or `EXCLUDED`) and
  `calibrationMetadataUpdatedAtEpochMillis`, mirroring
  [`E2CalibrationMetadataEntity`](data-model.md#e2calibrationmetadataentity).
  Both null means the result has no metadata row. Restore accepts them
  only on built-in E2 or T results, requires both when either is present,
  and restores `AUTO` (and the pre-release value `ACCEPTED`) as no row.
- `BackupTrackedDateSnapshot` →
  [`TrackedDateEntity`](data-model.md#trackeddateentity); carries the
  journal anchor UUID, `name`, `iconKey`, wall-clock `dateIso`, nullable
  `paletteKey`, nullable `heroBackgroundKey`, nullable `pinnedOrder`,
  and created/updated timestamps.
  Restore validates UUID shape, trims `name`, rejects blank names,
  rejects duplicate tracked-date UUIDs, and rejects negative
  `pinnedOrder` values. Duplicate `pinnedOrder` values are tolerated —
  it is a sort key, not a uniqueness invariant, and read-time ordering
  breaks ties deterministically — so a reorder/unpin that leaves two
  rows sharing an order still round-trips. `iconKey`, `paletteKey`, and
  `heroBackgroundKey` are restored as stored, even when this build does
  not know the key yet; read-time mappers apply their fallbacks without
  rewriting the backup value.
- `BackupNoteSnapshot` →
  [`NoteEntity`](data-model.md#noteentity); carries the note UUID,
  unique wall-clock `dateIso`, `text`, and created/updated timestamps.
  Restore rejects duplicate note UUIDs and duplicate note dates in the
  same file, preserving the one-note-per-day invariant before SQLite's
  unique index is reached.

Serialization is by kotlinx.serialization via
[`BackupSnapshotJsonCodec`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupSnapshotJsonCodec.kt)
— `null` fields are written explicitly and distinguishable from
missing-on-read. Up to 1.5.1 Moshi did it, and files must read the same
in both directions, so
[`SnapshotValues.kt`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/SnapshotValues.kt)
keeps Moshi's reading of the values: a number may be quoted, a whole
number may be written `14.0` or `1.4e1`, a string may be a bare number,
`"true"` is not a Boolean, and a map key given twice is refused. Of a
member given twice the last one counts, unknown members are skipped, and
`null` for a field that can't be null is refused.

## Export flow

[`BackupExportService.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupExportService.kt)
runs on `Dispatchers.IO`:

1. Read every backed-up table via its repository, including journal
   tracked dates and notes through `JournalRepository`.
2. Build the in-memory `BackupSnapshot`, mapping each Room entity to
   its `Backup*Snapshot`.
3. Encode to JSON via `BackupSnapshotJsonCodec.encode`.
4. Gzip the JSON.
5. Check that the keyring handed in belongs to MK (`mkCheck`), so a
   file is never written with a keyring that can't open it, and derive
   the payload key from MK.
6. Encrypt with AES-GCM under a fresh 12-byte nonce; the header, with
   the keyring in it, is the AAD.
7. Write the envelope to a temp file in `context.cacheDir`
   (`prepareBackupExport`).
8. Once the user has named and placed the file in the system's save
   dialog (`ACTION_CREATE_DOCUMENT`), copy the temp file into the
   document the dialog made (`exportPreparedBackup`); delete the temp
   file in `finally` whether the copy succeeded or failed, and delete
   the document if the copy failed. The copy goes only into a new,
   empty document: a file that already exists is refused and left as
   it was (`ChosenFileExistsException`), as is one whose size can't be
   read.

Splitting at step 7 lets key setup and the save dialog run as
separate user steps without holding plaintext or unsealed keys
between them. The first backup on a phone has no key yet: Settings
makes MK and a recovery key, shows the recovery key, and installs both
with a one-slot keyring before step 1.

With `newBackup` off, as in 1.5.0, there is no key setup and steps 5 and
6 differ: Back up to file asks for a password, typed twice, and
`prepareBackupExport(password)` derives the key from it with Argon2id
and writes the v3 envelope, named `.hrtbackup`.

## Scheduled backup file names

Automatic backup and Back up now write into the backup folder under names that say what the Manage backups page shows, so listing the folder
reads no file. The rules are in
[`ScheduledBackupRules.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/ScheduledBackupRules.kt),
free of Android code. The file inside is an ordinary v4 envelope.

```text
featherline-<kind>-<model>-<deviceId>-<yyyy-MM-dd_HH-mm-ss>Z[ (n)].flbackup
```

- `kind`: `auto` for automatic backup, `manual` for Back up now.
- `model`: the phone's model code (Android's `Build.MODEL`) as a file
  name allows it. Each run of characters outside `[A-Za-z0-9._-]`
  becomes one `_`, then `_` is trimmed from both ends, the result is cut
  to 32 characters and trimmed of a trailing `_` again, and `device`
  stands in when nothing is left. `Pixel 9 Pro` becomes `Pixel_9_Pro`,
  `Redmi Note 13 Pro+` becomes `Redmi_Note_13_Pro`. There is never a
  `+`: S3 signing and WebDAV paths commonly turn it into a space. The
  model may contain `-`, so a reader parses the name from the right.
- `deviceId`: 8 lowercase hex characters, random per install and kept
  (`BackupDevice.id`), the same id the snapshot's `deviceId` carries.
- The time is when the backup was made, in UTC, to the second, followed
  by a literal `Z`. UTC makes name order time order.
- ` (n)`: a space and a number in parentheses that a storage provider
  may add before the extension when the name already exists. Readers
  accept it; writers never add it.
- The extension is `.flbackup`. Names from earlier builds ending in
  `.hrtbackup` still parse, and keep their label and their place in
  retention.

A name that doesn't match this pattern exactly, or whose time isn't a
real date and time, is not a scheduled backup: a Back up to file export,
for one. Retention runs once a new file is written and verified, and
deletes only this device's (same `deviceId`) `auto` files beyond the
newest 10, the new one counted when it is one of them (a `manual` one
takes none of the 10 places); after a Replace key, every one of this
device's other `auto` files. It never deletes a `manual` file, a Back up
to file export, or another device's file.

A run that finds its own name already in the folder writes nothing:
there is one backup a second. Before a run writes, it notes the name it writes under, and forgets it
once the file is verified. A file still noted at the next run was left
cut short by a run that died: it is deleted before files are counted. An
automatic run whose data hasn't changed skips its write only while the
last file is still listed at the size it was verified at; one that is
gone or has another size is written again. No backup is written with a
keyring a restore would refuse (`KeyringCrypto.requireIntact`).

The names are plaintext to the storage provider and on every computer
the folder syncs to, so they hold the model code, never the name the
user gave the phone (that is only inside the encrypted snapshot, as
`deviceName`).

[`app/src/test/resources/backup/scheduled-backup-cases.json`](https://github.com/mkx173/Featherline/blob/main/app/src/test/resources/backup/scheduled-backup-cases.json)
holds these rules as cases (file names, parsing, retention, catch-up,
staleness and the Manage backups page labels). It is normative for both apps:
`ScheduledBackupRulesTest` and the iOS app's tests run the same file,
and where this section and the file differ, the file wins. The names
are a contract once released.

## Restore flow

[`BackupRestoreService.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupRestoreService.kt)
runs on `Dispatchers.IO`. Validation is layered into four passes so
incompatible files are rejected at the cheapest detection point.

1. **Buffer the file.** SAF picker grants are single-use, so the
   bytes are read into memory up front (`loadEncryptedBackupBytes`);
   later passes re-read the buffer (`validateBackupBytes`, then
   `restoreBackupBytes` with the password or MK). The read stops at once on a
   file that doesn't start with the magic, and fails past 192 MiB
   (`MAX_ENCRYPTED_BACKUP_BYTES`); running out of heap before the
   database is touched fails only the restore, as an `IOException`.
2. **Pass 1 — envelope shape.**
   [`validateEncryptedBackupContainer`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupCrypto.kt)
   parses magic, version, KDF / cipher / compression identifiers, and
   Argon2 parameters. The file starts with the magic (step 1 refused
   any other as an `IncompatibleBackupFileException`), so a header
   that doesn't hold together is damage: `DamagedBackupFileException`,
   which Settings shows as "The backup file is corrupted", apart from
   "wrong password". A container version above this
   app's throws `NewerBackupVersionException`, which Settings shows as
   "Created by a newer version of Featherline. Update the app first." Runs
   before any dialog opens.
3. **Unlock (v4 only).** `peekRestoreKeyring` reads the keyring from
   the header; one that doesn't decode, has no readable recovery slot,
   or whose first readable recovery slot isn't a v3 envelope, is a
   `DamagedBackupFileException`, and a newer keyring version a
   `NewerBackupVersionException`. If this phone's MK matches its
   `mkCheck`, there is nothing to unlock. Otherwise the user enters or
   scans the recovery key, or uses a passkey or security key from the
   keyring, and the slot yields MK. A phone with no key of its own can
   keep the file's key ("Use the same recovery key on this device?");
   the keyring is installed only after pass 2 has succeeded and the
   data is in.
4. **Pass 2 — decrypt + auth-tag verify.** For v2 and v3,
   [`decrypt`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/PasswordBackupContainer.kt)
   derives the key from the entered password and the envelope's salt;
   for v4, `decryptWithKey` derives the payload key from MK. Both run
   AES-GCM with the header as AAD.
5. **Pass 3 — decompress + JSON decode.** Gunzip refuses payloads
   whose expansion exceeds the declared `uncompressedLengthBytes` or
   the 128 MiB cap; `BackupSnapshotJsonCodec.decode` throws on
   missing required fields.
6. **Pass 4 — semantic validation.**
   [`toValidatedSnapshot`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupRestoreService.kt)
   runs these checks:
   - version + identity: `snapshotVersion` must fall in
     `MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION..CURRENT_BACKUP_SNAPSHOT_VERSION`
     (currently `2..9`). One above it is checked first, right after
     decryption, and throws `NewerBackupVersionException`; v1
     backups are rejected here with no migration path because the
     medicine-identity refactor removed
     the denormalized identity fields older payloads relied on.
     `app.packageName` must match the stable backup identity
     (`com.mkx.hrttracker`), not the installed package name.
   - parseability: enum-name resolution, UUID parsing, `DayOfWeek`
     and `ZoneId.of` round-trips
   - value sanity: positive-finite doses, including `equivalentE2Mg`
     on log entries when present; plan dose times with `hourOfDay` in
     0..23 and `minuteOfHour` in 0..59; a plan's item counts, each
     above 0 and, summed over the items of one medication signature
     (medicine, route, dose), within an `Int` (the editor keeps one
     item per signature; past it the sum wraps, and Home throws while
     Plan, Batch Add and the reminder pass never return); a plan's dates in the years
     0001..9999: its `sinceEpochDay`, each slot's effective start and
     the archive time (the start date picker offers 1900..2100 and other
     starts are the clock or an existing start, so only a hand-edited
     file goes past them; a plan date far beyond would overflow the
     reminder pass or throw in Home's and Plan's dose lists); a log's
     `scheduledForIso` and note and tracked-date `dateIso` in the same
     years (no writer leaves them). A log's `appliedAtEpochMillis` and a
     panel's `collectedAtInstantEpochMillis` are not bounded: an import
     by an older build can have stored a far-off one, and a backup the
     app wrote always restores
   - FK consistency: the medicines section is consumed first, and the
     resulting `{medicineUuid → MedicineEntity}` map is what every
     subsequent group-item and log-entry check resolves against —
     non-PATCH_OFF rows must point at a medicine present in this
     backup, active groups must not reference an archived medicine,
     and medicine identity keys must be unique within the file. After
     that, every log's `sourceGroupUuid` must reference a restored
     group; every custom-analyte-keyed result must reference a custom
     analyte in the same snapshot; every `scheduleTimeUuid` must
     belong to its log's source group.
   - journal invariants: tracked-date UUIDs must parse and be unique;
     tracked-date names are trimmed and must not be blank; non-null
     tracked-date `pinnedOrder` values must not be negative (duplicates
     are allowed — read-time ordering tie-breaks); tracked-date and
     note `dateIso` values must parse as `LocalDate`; note UUIDs must
     parse and be unique; note text is trimmed and must not be blank;
     and note dates must be unique within the file. A tracked date's,
     note's or medicine's `updatedAtEpochMillis`, and a medicine's
     `archivedAtEpochMillis`, before its `createdAtEpochMillis` is raised
     to `createdAtEpochMillis` rather than rejected: the app writes such
     rows itself when a row is edited after the wall clock was set back.
     A medicine's `createdAtEpochMillis` must not be negative. Journal
     `iconKey`, `paletteKey`, and `heroBackgroundKey` values are
     preserved as stored so newer key values can round-trip; the app's
     read-time mappers own fallbacks for unknown keys.
   - external-import invariants: imported medicines must use the
     `E|` identity namespace, cannot include stock blocks, cannot be
     referenced by medication groups, and are the only medicines that
     may carry `IMPORTED_INJECTION` or `IMPORTED_GEL` preparations.
     An `IMPORTED_INJECTION` is in the `ESTRADIOL` or `TESTOSTERONE`
     category, and its ester key must belong to that category; a gel
     carries `ESTRADIOL` or `TESTOSTERONE_GEL`, a patch
     `ESTRADIOL_PATCH` or `TESTOSTERONE_PATCH`, and a capsule
     `TESTOSTERONE_UNDECYLATE` or, since v10, `DUTASTERIDE`. A pill is
     estradiol or its valerate, an antiandrogen, or, since v10,
     `RALOXIFENE` or a custom medication in the `CUSTOM` category. A
     GnRH agonist is an `INJECTION_SINGLE_USE_VIAL` (since v10).
     Imported medication logs must carry both provenance fields and
     either reference an imported medicine or be a PATCH_OFF row;
     imported panels/results likewise require complete source/key
     pairs. Duplicate provenance within a row type is rejected so
     restoring a backup preserves later reimport idempotency.
   - canonical-value invariant: built-in results agree with
     `BloodTestCatalog.toCanonical` within `1e-6`; custom results
     have `value == canonicalValue`
   - names are checked as the file has them, then turned into Unicode
     NFC (`namesInNfc`): files from before 1.6.0 can hold one visible
     name in two forms, and the second gets " (1)"

   The settings sub-pass
   [`toValidatedSettings`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/BackupRestoreService.kt)
   constructs each unit choice through `AllowedAnalyteUnit.of`, so an
   unsupported unit fails before the database is touched. It also
   parses `homeE2ChartWindow` as a `HomeE2ChartWindowOption`, so an
   unknown chart-window name rejects the backup during validation.
7. **Mark a reconcile owed.** Inside
   `homeSnapshotRepository.runHomeDataMutation`,
   `markReconcilePending` stores a flag, so the next app launch runs a
   full reminder pass if the process dies before the restore's own.
   It is best-effort: if the flag can't be stored, the restore goes
   ahead without it, since a cold start runs a full pass anyway.
   Reminders on screen are left alone; the reschedule in step 10
   reconciles them with the restored data.
8. **Restore in one transaction.** Still inside the mutation,
   `databaseHolder.runTransaction { … }` deletes every backed-up
   table in dependency order, including `notes` and `tracked_dates`,
   then inserts the validated entities. Journal rows are restored via
   `JournalDao.insertTrackedDates` and `JournalDao.insertNotes` after
   the core medication and blood-test rows are back in place.
   Either the whole import lands or none of it does.
9. **Restore settings.** `settingsRepository.restoreSettings` writes
   the validated `BackupSettingsSnapshot` to DataStore, inside the
   mutation but outside the Room transaction — DataStore is a separate
   storage layer. From here on the data is restored, so a failure,
   even a `CancellationException` (the mutation is `NonCancellable`),
   no longer fails the restore; it is reported as `FOLLOW_UP_FAILED`
   (step 10).
10. **Best-effort follow-ups.** After the mutation, in
   `withContext(NonCancellable)` so a cancelled caller can't skip
   them: the widget appearance write, `clearSkips` (each plan's skip
   watermark was this phone's), then a forced
   `ReminderCapabilityReconciler.reconcile` with `repostShown`, then
   the Health Connect reconcile. The capability reconcile turns
   reminders off when the phone has no notification access, though the
   backup had them on (decision B11), and runs `rescheduleAll`, which
   keeps a reminder still due in the restored data, drops the rest,
   and reposts every one it keeps, silently, so none shows the old
   language or Hide medication details (decision B3). A process death
   before it leaves the reconcile mark owed, and the next start's pass
   reposts likewise. A failed step is logged via `AppDiagnosticsLogger.warning`,
   and the others still run. The restore then returns
   `BackupRestoreOutcome.FOLLOW_UP_FAILED` instead of `RESTORED`,
   and Settings shows "Unable to restore this backup. Try again.", the same
   as any failure that is neither the password's nor the file's (a file
   that isn't a backup, or fails a later validation pass, shows
   "Not a compatible backup"; one whose header doesn't
   hold together, "The backup file is corrupted"). A reschedule that didn't
   run is left to the next app launch.

## Plain JSON export

Export as JSON (Backup & restore › Export & import) writes the snapshot
itself, unencrypted, for moving data to and from other tools. It is not
a backup: no envelope, no keyring, no compression.

- **The file is a bare `BackupSnapshot`**, the same JSON as step 3 of
  the export flow, with no wrapper or container. `snapshotVersion` is
  its version, under the same rules as above, and `app.packageName`
  (`com.mkx.hrttracker`) marks it as Featherline's. A tool that wants
  only the records, plans and blood tests reads `medicationLogs`,
  `medicationGroups` (with the `medicines` they point at) and
  `bloodTestPanels`, and ignores the rest.
- **Left out:** `deviceId`, `deviceName`, and the app lock's
  `settings.appLockGracePeriodOption` and
  `settings.hideScreenContentEnabled` are written as `null`
  (`BackupSnapshot.forPlainExport` in
  [`PlainExport.kt`](https://github.com/mkx173/Featherline/blob/main/app/src/main/java/com/mkx/hrttracker/data/backup/PlainExport.kt)).
  Restore never read them; the two settings became nullable for this,
  and backups still write them for older readers. A reader must also
  accept them absent. `appVersion` stays.
- **Writing:** behind the device credential (none set: straight on),
  the system's save dialog (`ACTION_CREATE_DOCUMENT`,
  `application/json`) offers `featherline-export-<yyyy-MM-dd_HH-mm-ss>.json`.
  `BackupExportService.writePlainExport` builds the JSON in memory and
  writes it straight to that document; nothing goes through
  `cacheDir`. A failed write deletes the document. As for a backup, a
  file that already exists is refused and left as it was.
- **Re-import replaces.** Import external data asks for the file's
  source first: JSON export, Oyama Tracker, Kira HRT Tracker,
  Transmtf HRT Tracker or HRT Recorder. With JSON export chosen, the file must be a snapshot of
  this app's (`isFeatherlineSnapshot`: `snapshotVersion` and
  `app.packageName`). It then runs `validateSnapshotJson` (passes 3
  and 4 above; a newer `snapshotVersion` is refused as newer), then,
  after its confirm, `BackupRestoreService.restoreValidatedSnapshot`:
  restore steps 7-10, the same commit and follow-ups as a backup's
  restore. Everything on the device is replaced, as by a restore; it is
  not merged, and it never goes through the external importer. With
  another source chosen, the file goes to the external importer. A file
  that isn't from the chosen source is refused
  (`WrongImportSourceException`).
- **Frozen by a fixture:**
  `app/src/test/resources/import/featherline-export-v8.json`, which
  `BackupRestoreServiceTest` reads back. A v9 snapshot with the
  testosterone fields is frozen in
  `app/src/test/resources/backup/snapshot-v9-golden.json`
  (`BackupV9GoldenTest`).

## Forward-compatibility policy

**Adding fields without bumping the snapshot version.** New
`Backup*Snapshot` fields with a Kotlin default value at the
declaration are forward-compatible: Moshi reads missing fields as the
default. This is how `lastSeenTimeZoneId`, `hideReferenceRanges`,
`pkCalibrationIntroSeen`, `healthConnectWeightSyncEnabled`,
`reminderRepeatCount` / `reminderRepeatIntervalMinutes`,
`homeE2ChartWindow`, `homeCardOrder` / `homeCardHidden`, `archivedAtLocalIso`,
`includePastScheduledSlots`, `replacedByGroupUuid`,
`recreatedFromGroupUuid`, `BackupMedicineSnapshot.displayDoseUnit`, and
the optional `BackupMedicineSnapshot.stock` object (the entire stock
feature), and `BackupMedicationLogSnapshot.doseAmountDelta` (the
actual-amount feature) all shipped without a snapshot-version bump.
`replacedByGroupUuid` and `recreatedFromGroupUuid` are now only carried:
the app no longer reads them or sets them on a new plan, but exports and
restores them as the backup has them (the restore no longer derives a
missing `recreatedFromGroupUuid` from its source's `replacedByGroupUuid`),
so the format is unchanged.
`BackupSnapshot.trackedDates` and `BackupSnapshot.notes` are the same
kind of additive change: both top-level lists default to `emptyList()`,
so v2-v5 backups that omit them restore with no journal rows, and
a same-version pre-field v5 reader may restore a v5 backup containing
them and ignore the unknown keys. This does not apply to future
snapshot versions, which are rejected by version checks. The later
`BackupTrackedDateSnapshot.heroBackgroundKey` field is nullable and
defaulted too, but shipped with a v5→v6 gate so older apps reject
backups carrying journal hero backgrounds instead of silently dropping
that choice.
Removing or renaming a field is *not* in this bucket, with one narrow
exception: a field that already has a Kotlin default can be dropped
without a bump when older readers can live with that default. They read
the missing key as the default, and the generated adapters skip the
leftover key in backups written before the removal (the codec never
sets `failOnUnknown`), so restores keep working in both directions. The
retired "Adjust Chinese text display" setting left
`BackupSettingsSnapshot` this way, and so did the app-wide night owl
switch `medicationDayEndsAtFourAm` once each plan carried its own day
ending (`BackupMedicationGroupSnapshot.dayEndsAtFourAm`, v8). A backup
that still carries the switch restores without it.
The external-import provenance fields themselves are nullable/defaulted
(`BackupMedicineSnapshot.importedFromExternalTracker`,
`BackupMedicationLogSnapshot.importSourceApp` / `importExternalId`,
`BackupBloodTestPanelSnapshot.importSourceApp` / `importPanelKey`, and
`BackupBloodTestResultSnapshot.importSourceApp` / `importExternalId`),
but the feature also introduced new preparation enum values, so the
snapshot version still bumped.

`widgetAppearance` is additive too, but with a caveat: it is an opaque codec
string carrying its own version, so bumping that version makes the field
undecodable by older apps — whose restore *hard-fails* on it rather than
defaulting — and must therefore ship with a snapshot-version bump. (Its legacy
scale / alpha / dark-mode mirrors only keep apps predating the field entirely
restoring.)

**Bumping the snapshot version (envelope unchanged).** Required when
a field's *meaning* changes — a rename, removal, unit change, or a
constraint that breaks older payloads. The medicine-identity refactor
is a textbook case: `medicationKey` / `customMedicationName` and the
old `doseKind` family on `BackupMedicationGroupItemSnapshot` /
`BackupMedicationLogSnapshot` were *removed* (their data is now
sourced from the new `BackupMedicineSnapshot` row via `medicineUuid`),
`dosageMgAsEstradiol` was renamed to `equivalentE2Mg` with PK-input
semantics, and a non-additive `BackupMedicineSnapshot` section was
introduced — so v1 → v2 was mandatory. The v2 → v3 bump added
`CAPSULE` to `preparationType`; older apps would coerce the unknown
enum to `PILL` and silently misclassify capsules. The v3 → v4 bump paired
with the `widgetAppearance` codec's own v3 → v4 (bidirectional light
balance), per the caveat above. The v4 → v5 bump added
`IMPORTED_INJECTION` and `IMPORTED_GEL` to `preparationType`; older
apps would coerce unknown preparation types to `PILL`, silently
corrupting imported medicine semantics. The v5 → v6 bump added
`BackupTrackedDateSnapshot.heroBackgroundKey` so journal hero
backgrounds are preserved across backup restore. The v7 → v8 bump added
`BackupMedicationGroupSnapshot.dayEndsAtFourAm`, a plan's own night owl
day ending; an older app would ignore it and silently move the plan's
doses before 04:00 to the next day. The same unreleased bump carries
`patchWearHours` on plan items and records, which an older app would drop,
keeping timed patches on until a removal. v8 also carries
`patchRemovedAtEpochMillis` on records, added without a bump: v8 never
shipped (1.4.2 wrote v7), and a file without it restores patches that end at
the next PATCH_OFF record, as they did. The v8 → v9 bump added the
nullable `isSubcutaneous` on plan items and records, with the
testosterone medications an older app does not know. v9 also carries
the settings' `homeTDisplayUnit` and `hrtMode`, added without a bump
while v9 was unreleased: a file without them keeps the device's unit
and mode. The v9 → v10 bump widened what an imported
medicine can be (finasteride, dutasteride, raloxifene, a GnRH agonist,
or a custom medication) and added the import source `kira`. An older
app refuses a whole backup that holds one; the bump makes it say the
backup is from a newer version instead. v10 also carries the nullable
`patchEndImported` on records, and `earlierRevisions` on a plan: what it
asked for before each change, oldest first, with the local moment the change
took over (`untilLocalIso`) and the day ending it had (the nullable
`dayEndsAtFourAm`; without it, the plan's own). A slot and an item keep their UUIDs across a
plan's revisions, and one in two plans is refused. A record may name a slot
that only an earlier revision has. The validator gates
on `snapshotVersion in MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION..CURRENT_BACKUP_SNAPSHOT_VERSION`,
so bumping `MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION` is how we drop
support for a version when carrying its reader logic is no longer
worth it.

**Bumping the envelope version (crypto break).** Required when framing
or primitives change. KDF and cipher are recorded as identifier bytes
([`KDF_ARGON2_ID = 2`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupEnvelope.kt),
[`CIPHER_AES_256_GCM = 1`](https://github.com/mkx173/Featherline/blob/main/shared/src/commonMain/kotlin/com/mkx/hrttracker/data/backup/BackupEnvelope.kt)),
so additions can extend the readable set without bumping. An older
reader takes a KDF, cipher or compression id above its known ones for
`NewerBackupVersionException` ("Created by a newer version of
Featherline. Update the app first."). A bump is reserved for changes
that break parser invariants — different field ordering, a different
fixed-header length, a different AAD contract. The magic stays
`FLNBKUP` across a bump; only the version byte changes.
The medicine-identity refactor did *not* touch the envelope; only the
inner snapshot version moved.

**Cross-version restore matrix:**

| Envelope | Snapshot | Reader | Outcome |
| --- | --- | --- | --- |
| v2 | v2, v3, v4, v5, v6, v7, v8, v9, or v10 | This version | Restores. Legacy framing, payload uncompressed. |
| v3 | v2 | This version | Restores normally. |
| v3 | v3, v4, v5, v6, v7, v8, v9, or v10 | This version | Restores normally. |
| v3 | v7 or older, with no group `dayEndsAtFourAm` | This version | Restores; every plan ends its day at midnight. |
| v3 | v8 or older, or v9 with no `hrtMode` / `homeTDisplayUnit` | This version | Restores; the device keeps its own HRT mode and testosterone unit. |
| v3 | v3 with omitted optional fields | This version | Restores; missing fields take their data-class defaults, including omitted journal `trackedDates` / `notes` lists defaulting empty. |
| v3 | v4, v5, v6, v7, v8, v9, or v10 with omitted external-import fields | This version | Restores; missing import fields default to non-imported rows. |
| v3 | v5 with additive same-version fields, such as `trackedDates` / `notes` | Same-version pre-field v5 reader | May restore after the version gate; Moshi ignores unknown keys, so the additive data is not imported. |
| v4 | v2 through v10 | This version | Restores as the same snapshot would from v3, once the recovery key, a passkey or a security key (or this phone's own key) has unlocked it. |
| v4 | any | v1.4.2 or older | Rejected at `parseContainer`, which there knows no envelope above v3: "Selected file is not a compatible backup". |
| v4, keyring version 2 or later | any | This version | Rejected when the file is opened with `NewerBackupVersionException`: "Created by a newer version of Featherline. Update the app first." |
| v4, keyring with slots this version can't use | any | This version | Restores; those slots are not offered at unlock. |
| v4, no keyring | any | This version | Rejected before any dialog: "Not a compatible backup". |
| Any | v1 | This version | Rejected by `toValidatedSnapshot`'s floor check — `MIN_SUPPORTED_BACKUP_SNAPSHOT_VERSION = 2`. No migration path: the medicine-identity refactor removed the denormalized fields v1 carried. |
| Future | any | This version | Rejected at `parseContainer` with `NewerBackupVersionException`: "Created by a newer version of Featherline. Update the app first." |
| v3 or v4 | Future snapshot version | This version | Rejected right after decryption with `NewerBackupVersionException`: "Created by a newer version of Featherline. Update the app first." |

The v4 rows hold for builds with `newBackup` on; a release build refuses
an intact v4 file as a newer version's.

Writers only emit current envelope + current snapshot version. The
asymmetry is intentional: older-into-newer restores are supported down
to the declared floor; future envelope versions and future
non-additive snapshot versions are rejected by version checks; and
additive fields kept on the same snapshot version may be accepted by
same-version pre-field readers and ignored by design.

## Relation to Room migrations

Room migrations in [`data-model.md`](data-model.md#migration-policy)
handle in-place schema upgrades: when a user updates the app on the
same device, every schema-version bump ships a `Migration` object
that rewrites the existing tables. The backup format handles the
cross-device / cross-app-version case — the file is read by whatever
app version is running on the target device, validated against that
app's `CURRENT_BACKUP_SNAPSHOT_VERSION`, and inserted through
current-schema DAOs. The two paths share no code; restore wipes and
refills, Room migration patches in place.
