# Product

<!-- impeccable:product-schema 1 -->

## Platform

adaptive

Ships on Android today (Kotlin, Jetpack Compose, Material 3; minSdk 26, targetSdk 37). An iOS port is planned, so design follows each OS's own language: Android M3 Expressive, iOS 26 HIG.

## Users

People on gender-affirming HRT who track their own regimen: transfeminine users (estradiol by injection, patch, gel, oral or sublingual, plus antiandrogens and progesterone) and masculinizing HRT users (testosterone cypionate, enanthate, undecanoate, gel, patch, and oral testosterone undecanoate). Both people under a clinician and people managing HRT themselves without a prescription. They log doses as they take them, check projected estradiol or testosterone, enter blood test results, and keep stock and reminders in order, often daily and on their own phone.

## Product Purpose

Featherline (repo and package name HRTTracker, `com.mkx.hrttracker`) is an HRT medication tracker with pharmacokinetic projections and lab tracking. It logs doses across routes, reminds on schedule, projects estradiol and testosterone from dose history with a three-compartment PK model, calibrates the projection of the mode's hormone per route to the user's own results (E2 in Feminizing mode, T in Masculinizing mode), and tracks blood tests with unit conversion. Success: users keep an accurate dose record with little effort and understand roughly where their levels are, without handing their data to anyone.

## Positioning

Everything stays on device in an encrypted database: no account, no telemetry, no internet permission. Within that, it combines a dose log, a per-route calibrated estradiol or testosterone projection with a prediction interval, and a lab catalog with unit conversion, released as GPLv3 open source on Play, F-Droid and GitHub.

## Operating Context

- Daily logging from Home, the home-screen quick-log widget, or reminder notifications (Log, Skip).
- Plans group medications under one schedule; reminders repeat, a set number of times, until a dose is logged or skipped.
- Blood test results come from the user's labs, in canonical or clinical units.
- Journal tracks meaningful dates (anchors, derived milestones) and one note per day; see CONTEXT.md for the domain terms.
- Encrypted, compressed backups to a password-protected file, made by hand, that the user moves themselves; an unencrypted JSON export behind the screen lock; app lock with biometrics.
- Weight is read from Health Connect, latest value only, when sync is on.

## Capabilities and Constraints

- Not a medical device and not medical advice. The PK projection is a population-average estimate, optionally scaled to the user's results; it is never presented as a dosing instruction (docs/safety.md).
- E2 in-range reference is the fixed WPATH SOC-8 range (100–200 pg/mL); T reference range is 300–1000 ng/dL; the user's clinician's target may differ.
- No network calls, so no cloud features, update checks or remote content unless the planned opt-in end-to-end encrypted cloud backup ships.
- Maintained languages: English, Simplified Chinese, Traditional Chinese, Cantonese (Hong Kong). Other locales are community-maintained and left as they are. Chinese strings follow the punctuation rules in AGENTS.md.
- Dynamic color stays; the design palette is its fallback and the iOS palette.
- Testosterone calibration uses provisional constants and no term for the testosterone the body makes: a result counts only where the doses are expected to give at least 100 ng/dL (docs/pk-differences.md).
- Planned: a more general multi-medication PK model, iOS port.

## Brand Commitments

- Name: Featherline. Icon: `.github/app-icon.png`.
- Binding design reference for the whole app: the All-in-One redesign, https://claude.ai/artifact/1abFSFQTEfYfAKMMPHm9vJ (Home, Plan, Medicines, History, Home states, tablet/foldable, design tokens; Android and iOS variants; light, dark, AMOLED). Screens it does not draw (Journal, Settings, editors, Backup) follow its tokens and primitives.
- Voice: plain and calm, no helper text that explains the obvious; careful, explicit disclaimers wherever estimates or reference ranges appear.

## Evidence on Hand

- Shipped screenshots: `.github/screenshots/` (home, plan, history, calibration).
- Architecture, data model, reminders, backup format, safety and privacy docs: `docs/`.
- Design notes and plans: `notes/`.
- No user testimonials, usage numbers or press are recorded; do not invent them.

## Product Principles

1. Private by construction: nothing leaves the device unless the user moves it.
2. Honest estimates: projections and ranges always say what they are and defer to blood tests and clinicians.
3. Neutral about access: never assume a prescription, a clinician, or one kind of HRT.
4. Logging stays effortless: the daily path (see what's due, log it) comes first; everything else stays out of its way.
