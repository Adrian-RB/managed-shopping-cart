# Project configuration and active roadmap

## Authority
Owner approved design, Code it, and scoped adoption in the managing conversation on 2026-12-02 (record in [Issue #1](https://github.com/Adrian-RB/managed-shopping-cart/issues/1)). Standards 2.0.0-alpha.6, exact qualified pin 1ac77811d8d18d8998a878e9a361133e1080ddbd, core and Android profile. No exceptions. Initial baseline README-only b7a015a00f9efe5ec09e0b53855c7041f6234f6b; no prior project policy or installed data. Adopted for v0.0.1 onward until explicitly superseded. Rollback: stop governed work and preserve evidence; no prior policy to restore. No automatic policy sync or publication. Private source remains private. Verify the pin through authorized private repository access. Owner approval does not imply workflow activation, integration or release. First maintenance review after five completed ordinary milestones; zero completed. No public release planned.

## Product constraints and Android runbook
- Native Kotlin Android app; package com.managedshoppingcart.app; debug installation com.managedshoppingcart.app.dev; version 0.0.1-dev, initial version code 1. Debug and future permanent installations separate; no release signing yet. Development signing identity supplied by owner and registered for the debug package. Permanent signer and private verified backup required before qualification. Do not substitute debug for permanent APK.
- Minimum API 26, compile/target API 35, JDK 17, Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20. Versions pinned in source; dependency/toolchain resolution not yet executed. Installed Gradle 8.11.1 required for initial candidate; wrapper generation/checksum and trust pending approved environment.
- Google Sheets source of truth, one file only, least privilege. No background service, polling, offline write queue, Walmart cart automation or checkout. No real account or spreadsheet data in tests, source or logs.
- V1 proposed matrix: exact-source GitHub Actions JDK17/SDK35, inspect task graph before execution, compileDebugKotlin, testDebugUnitTest, lintDebug if no unauthorized packaging. No review APK, emulator, signing or secrets. V3 device and APK separately approved. Codex-authored code may use approved container-native environment. Manual CI installed on main by owner approval. Run 47025874800 produced a successful Gradle dry-run but the task filter rejected four lint-only AndroidTest model tasks; actual verification has not executed. Candidate correction uses an exact observed task allowlist. Effective protection not fully readable; no enforcement claim. Formal review not requested. 
- Ordinary one correction per Code it per adopted limits; no further scope, merge, Build it or release. No private standards content or credentials in public repo. Actual selected model effort and active/wall timings unknown.

## Roadmap and evidence
| WP | Scope | Status |
|---|---|---|
| WP01 | Initial project, identity, shared diagnostics foundation | Candidate source; V1 blocked |
| WP02 | Google authorization and file-scoped connection | Pending WP01 and Google Cloud setup |
| WP03 | Catalog and permitted image source | Pending |
| WP04 | Accessible shopping interface and safe updates | Pending |
| WP05 | Integrated verification and private APK | Pending separate build authority |

Original acceptance MSC01–MSC08: Issue #1. Current changes cover project foundation and initial shared reporting, not full MSC08. Source and test map below. Exact candidate SHA and evidence in issue. No previous completed milestone, no retired features or migration. No integration, owner device acceptance or release.

## Diagnostics scope
Basic utility level: bounded app-private error/operational history; typed component/operation codes, UTC/occurrence/correlation, safe status, duration, shared report contract, explicit copy/export and confirmed clear. No automatic reporting, no raw payloads, account, sheet IDs, item names or URLs. Foundation supports reports and history; significant future operations must invoke it. Caregiver support screen separate from normal shopping controls, no privileged developer action. O01 foundation, O02 essential event history/filter, O03 correlation, O04 safe state summary, O05 operation duration, O06 cache/write state, O07 provider status/timeout, O09 provenance, O10 export, O12 production access, O13 privacy, O14 limits, O15/O16 trace/verification apply. O08 scheduled tasks not applicable (none planned); O11 advanced failure injection/state manipulation not applicable (synthetic unit/integration fixtures instead). No continuous CPU/resource monitoring; operation timing only. Pending feature instrumentation, test/verification, history filter and accessibility evidence. Do not treat scaffold as full diagnostics acceptance.

## Codebase and dependency map
- settings.gradle.kts, build.gradle.kts, app/build.gradle.kts: pinned repositories/plugins, native SDK/variant metadata, JUnit for synthetic tests; no Google SDK yet.
- app/src/main/AndroidManifest.xml: launcher, private diagnostics screen, internet permission, no backup or cleartext.
- MainActivity.kt: foundation setup placeholder, opens private diagnostics UI. No grocery controls or Google calls yet.
- Diagnostics.kt: shared typed reporting, atomic per-record private storage, age/count/size limits, safe failure fallback, crash hook.
- DiagnosticsActivity.kt: read/copy/export/clear local diagnostics, no external transmission.
- DiagnosticReport.kt: pure Kotlin report rendering and retention selection, synthetic tests in app/src/test. No user data fixtures.
- Future WP02–04 paths will be added only as implemented. No network provider calls in current candidate.

## Verification and history
Initial source: README-only baseline, executable checks N/A. Candidate V1 compile/test/lint NOT RUN (initial dry-run filter failure; correction pending rerun). Runtime/Google account/device/APK NOT RUN, not implied by Code it. Source identity injected using sourceRevision Gradle property when verified; otherwise Unavailable. Evidence link Issue #1. No measured context/timing metrics; baseline local active documentation initially README only; candidate local source and documentation lengths can be measured from exact tree. No historical product milestones yet.