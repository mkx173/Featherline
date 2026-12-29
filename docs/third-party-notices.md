# Third-party notices

Featherline is released under [GPL-3.0](../LICENSE). This page lists third-party
runtime dependencies, assets, and adapted source material used by the app.

## Generated dependency inventory

The runtime dependency inventory is generated from Gradle metadata:

- [HTML dependency report](generated/dependency-license-report.html)
- [CSV dependency report](generated/dependency-license-report.csv)

Regenerate these files before a release:

```bash
./gradlew generateLicenseReport --no-parallel
```

## Manual notices

The generated report inventories Gradle dependencies. These entries add explicit
implementation notes for critical dependencies and cover copied, adapted, or
design-derived material that Gradle cannot detect.

### Hipparchus Core

The calibration solver uses the bisection root solver and Cholesky
decomposition, and the predictive-band renderer uses the Brent root solver,
Gauss-Hermite integration and Student-t distribution APIs, from
`org.hipparchus:hipparchus-core:4.0.3`.

- License: Apache License, Version 2.0
- Source: [Hipparchus](https://www.hipparchus.org/)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### Argon2 reference implementation (iOS only)

`:shared` includes the C reference implementation of Argon2, release
`20190702`, unchanged but for the files it doesn't need
(`shared/src/nativeInterop/argon2`). It derives a backup file's key from its
password on iOS. The Android app doesn't contain it: argon2kt, in the
generated inventory, brings its own copy.

- License: CC0 1.0 or Apache License, Version 2.0, at your option
- Copyright: Copyright 2015 Daniel Dinu, Dmitry Khovratovich, Jean-Philippe Aumasson, and Samuel Neves
- Source: [P-H-C/phc-winner-argon2](https://github.com/P-H-C/phc-winner-argon2/tree/20190702)
- Local license text: [LICENSE](../shared/src/nativeInterop/argon2/LICENSE)

### cryptography-kotlin (iOS only)

`:shared` calls Apple's CryptoKit for AES-GCM on iOS through
`dev.whyoleg.cryptography:cryptography-provider-cryptokit:0.6.0`. The Android
app doesn't contain it.

- License: Apache License, Version 2.0
- Source: [whyoleg/cryptography-kotlin](https://github.com/whyoleg/cryptography-kotlin/tree/0.6.0)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### ML Kit (Google Play build only)

The blood test report scan uses ML Kit's GenAI Prompt API (Gemini Nano),
Chinese text recognition, and document scanner, from
`com.google.mlkit:genai-prompt`,
`com.google.android.gms:play-services-mlkit-text-recognition-chinese`, and
`com.google.android.gms:play-services-mlkit-document-scanner`. The `arm64` and
`x64` builds (GitHub Releases and F-Droid) do not include them.

- License: [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms)

### Radix Colors

Featherline's neutral (slate) medication group color palette adapts selected
scale values from [Radix Colors](https://github.com/radix-ui/colors).

- License: MIT License
- Copyright: Copyright (c) 2021-2022 Modulz; Copyright (c) 2022-Present WorkOS
- Local license text: [MIT.txt](licenses/MIT.txt)

### BIP39 English word list

With the new backup on (off in 1.5.0), Featherline names each recovery key
with a word from the BIP39 English word list (`bip39-english.txt`), taken unchanged from Trezor's
[python-mnemonic](https://github.com/trezor/python-mnemonic).

- License: MIT License
- Copyright: Copyright (c) 2013-2016 Pavol Rusnak
- Local license text: [MIT.txt](licenses/MIT.txt)

### Material Symbols

Featherline includes Material Symbols vector icons from Google.

- License: Apache License, Version 2.0
- Source: [Material Symbols guide](https://developers.google.cn/fonts/docs/material_symbols?hl=en)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### Health Connect logo

Featherline includes the monochrome Health Connect logo vector
(`ic_health_connect.xml`) from the Android Open Source Project's Health
Connect app, unchanged, to label Health Connect sync.

- License: Apache License, Version 2.0
- Copyright: Copyright (C) 2022 The Android Open Source Project
- Source: [platform/packages/modules/HealthFitness](https://android.googlesource.com/platform/packages/modules/HealthFitness/+/refs/heads/main/apk/res/drawable/ic_health_connect.xml)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### Material 3 scroll field

The scroll wheels (`ui/components/ScrollField.kt`) of the time picker, the
repeat reminders and patch wear time rows, and Journal's month filter are a
modified copy of `ScrollField.kt` from Jetpack Compose Material 3 1.5.0
(`androidx.compose.material3`). The file's header names its source and the
main changes.

- License: Apache License, Version 2.0
- Copyright: Copyright 2026 The Android Open Source Project
- Source: [platform/frameworks/support](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ScrollField.kt)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### miuix

The top-level pager's swipe handling (`ui/components/PagerSwipe.kt`), which
takes sideways swipes from page content even while a list is still scrolling,
and its settle spring are adapted from `horizontalPagerSwipeOverride` and
`PagerNavigationSpringSpec` in miuix's `PagerGestureUtils.kt` (v0.9.4).

- License: Apache License, Version 2.0
- Copyright: Copyright 2026 compose-miuix-ui contributors
- Source: [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix/blob/v0.9.4/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/utils/PagerGestureUtils.kt)
- Local license text: [APACHE-2.0.txt](licenses/APACHE-2.0.txt)

### Oyama's HRT Tracker

Featherline adapts plot display logic from
[Oyama's HRT Tracker](https://github.com/SmirnovaOyama/Oyama-s-HRT-Tracker).

- License: MIT License
- Copyright: Copyright (c) 2025 Joseph Smirnova Oyama
- Local license text: [MIT.txt](licenses/MIT.txt)

### HRT-Recorder-PKcomponent-Test

Featherline's pharmacokinetic projection draws on the model and math reference
from [HRT-Recorder-PKcomponent-Test](https://github.com/LaoZhong-Mihari/HRT-Recorder-PKcomponent-Test).
This is listed here as a source attribution for the PK reference material.

### Roboto (modified metrics)

The app bundles Roboto Regular, Medium, SemiBold and Bold
(`app/src/main/res/font/roboto_featherline_*.ttf`), instanced from the official
Roboto variable font (version 3.015) with the `hhea`/`OS/2` vertical metrics
raised to 1.50/0.76 em and the family renamed "Roboto Featherline". The taller
line box covers every CJK fallback font, so Chinese text no longer moves the
baseline. The family is used only on devices whose system CJK fallback font is
taller than their Latin font (see `ui/theme/CjkFallbackMetrics.kt`).

- License: SIL Open Font License, Version 1.1 (no Reserved Font Name)
- Source: [google/fonts, ofl/roboto](https://github.com/google/fonts/tree/main/ofl/roboto)
- Local license text: [OFL-1.1.txt](licenses/OFL-1.1.txt)

### Passkey provider and security key names

The names shown for passkeys and security keys under Backup & restore ›
Passkeys & security keys, with the new backup on (off in 1.5.0), come from a table in `data/backup/AuthenticatorNames.kt`, looked
up by the authenticator's AAGUID.

- Password manager and platform names: a snapshot of `aaguid.json` (names only,
  no icons) from [passkeydeveloper/passkey-authenticator-aaguids](https://github.com/passkeydeveloper/passkey-authenticator-aaguids/blob/cd4f847a6144acb2281e6b7bd98326e3bac3fdc7/aaguid.json)
  at commit `cd4f847a6144acb2281e6b7bd98326e3bac3fdc7`. The repository states no
  licence; the names are used for its stated purpose of naming passkeys in
  management UIs.
- Hardware key names were compiled by hand from each vendor's own public
  source, not from the FIDO Metadata Service or lists built from it: the
  support, product and documentation pages of Yubico, Feitian, Token2, Thetis,
  GoTrust, Swissbit and HID; and the AAGUID values (facts only, no code copied)
  in the vendors' own open-source repositories, each cited by path and commit in
  `AuthenticatorNames.kt`: Nitrokey (`nitrokey-3-firmware`, Apache-2.0 or MIT;
  `nitrokey-fido2-firmware`, Apache-2.0 or MIT), SoloKeys (`solo1`, Apache-2.0
  or MIT), OnlyKey (`trustcrypto/libraries`, Apache-2.0 or MIT), Trezor
  (`trezor-firmware`, GPL-3.0) and Ledger (`app-security-key`, Apache-2.0).
- Google Titan Security Key v2 and Kensington VeriMark rows, and the generic
  name of Token2 `ab32f0c6`, come from "Microsoft Entra ID attestation for
  FIDO2 security key vendors" by Microsoft (© Microsoft), on [Microsoft Learn](https://learn.microsoft.com/en-us/entra/identity/authentication/concept-fido2-hardware-vendor)
  (page updated 2026-11-18), licensed under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); only these AAGUIDs
  and names were taken, names lightly shortened and the maker's name added.
- Product names are trademarks of their respective owners.
