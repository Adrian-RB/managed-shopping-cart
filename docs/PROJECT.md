# Project configuration and active roadmap

## Authority
Owner approved design, Code it, and scoped adoption in the managing conversation on 2026-12-02 (record in [Issue #1](https://github.com/Adrian-RB/managed-shopping-cart/issues/1)). Standards 2.0.0-rc.3, exact qualified pin 1274414098897327bd6f835cdf606263858106c1, core and Android profile. Explicit owner transition; see [adoption record](ADOPTION.md). Initial baseline README-only b7a015a00f9efe5ec09e0b53855c7041f6234f6b; no prior project policy or installed data. Adopted for v0.0.1 onward until explicitly superseded. Rollback: stop affected work and preserve evidence; previous alpha.6 pin retained in history, restoration requires owner approval. No automatic policy sync or publication. Private source remains private. Verify the pin through authorized private repository access. Owner approval does not imply workflow activation, integration or release. First maintenance review after five completed ordinary milestones; zero completed. No public release planned.

## Product constraints and Android runbook
- Native Kotlin Android app; package com.managedshoppingcart.app; debug installation com.managedshoppingcart.app.dev; version 0.0.1-dev, initial version code 1. Debug and future permanent installations separate; no release signing yet. Development signing identity supplied by owner and registered for the debug package. Permanent signer and private verified backup required before qualification. Do not substitute debug for permanent APK.
- Minimum API 26, compile/target API 35, JDK 17, Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20. Versions pinned in source; foundation dependency/toolchain resolution passed in exact-source CI; new dependencies require verification. Installed Gradle 8.11.1 required for initial candidate; wrapper generation/checksum and trust pending approved environment.
- Google Sheets source of truth, one file only, least privilege. No background service, polling, offline write queue, Walmart cart automation or checkout. No real account or spreadsheet data in tests, source or logs.
- V1 proposed matrix: exact-source GitHub Actions JDK17/SDK35, inspect task graph before execution, compileDebugKotlin, testDebugUnitTest, lintDebug if no unauthorized packaging. No review APK, emulator, signing or secrets. V3 device and APK separately approved. Codex-authored code may use approved container-native environment. Manual CI installed on main by owner approval. Run 47025874800 produced a successful Gradle dry-run but the task filter rejected four lint-only AndroidTest model tasks; corrected allowlist passed dry-run 47747134351 and executable V1 47747333557 at 9731e7ac5a95b070edef586a63ec39d6e36848ec. Effective protection not fully readable; no enforcement claim. Formal review not requested. Native-first trigger preference; current manual workflow remains authorized. No automatic trigger activation. No qualified reusable cache yet; assess when materially needed. 
- Ordinary one correction per Code it per adopted limits; no further scope, merge, Build it or release. No private standards content or credentials in public repo. Actual selected model effort and active/wall timings unknown.

## Roadmap and evidence
| WP | Scope | Status |
|---|---|---|
| WP01 | Initial project, identity, shared diagnostics foundation | Foundation V1 PASS; not integrated |
| WP02 | Google authorization and file-scoped connection | Owner Google Cloud setup reported complete; implementation authorized, V1 pending |
| WP03 | Catalog and permitted image source | Pending |
| WP04 | Accessible shopping interface and safe updates | Pending |
| WP05 | Integrated verification and private APK | Pending separate build authority |

Original acceptance MSC01–MSC08: Issue #1. Current changes cover project foundation and initial shared reporting, not full MSC08. Source and test map below. Exact candidate SHA and evidence in issue. No previous completed milestone, no retired features or migration. No integration, owner device acceptance or release.

## Diagnostics scope
Basic utility level: bounded app-private error/operational history; typed component/operation codes, UTC/occurrence/correlation, safe status, duration, shared report contract, explicit copy/export and confirmed clear. No automatic reporting, no raw payloads, account, sheet IDs, item names or URLs. Foundation supports reports and history; significant future operations must invoke it. Caregiver support screen separate from normal shopping controls, no privileged developer action. O01 foundation, O02 essential event history/filter, O03 correlation, O04 safe state summary, O05 operation duration, O06 cache/write state, O07 provider status/timeout, O09 provenance, O10 export, O12 production access, O13 privacy, O14 limits, O15/O16 trace/verification apply. O08 scheduled tasks not applicable (none planned); O11 advanced failure injection/state manipulation not applicable (synthetic unit/integration fixtures instead). No continuous CPU/resource monitoring; operation timing only. Pending feature instrumentation, test/verification, history filter and accessibility evidence. Do not treat scaffold as full diagnostics acceptance.

## Codebase and dependency map
- settings.gradle.kts, build.gradle.kts, app/build.gradle.kts: pinned repositories/plugins, native SDK/variant metadata, JUnit for synthetic tests; Google Identity Services authorization library 22.0.0 (new dependency, verification pending).
- app/src/main/AndroidManifest.xml: launcher, private diagnostics screen, internet permission, no backup or cleartext.
- MainActivity.kt: caregiver Google Picker, permission/access checks and private selected-file configuration; no grocery controls yet. SheetContract.kt validates one ID and header contract; SheetConnection.kt checks Drive edit capability and Sheets header via bounded HTTPS GET, no write or persistent token. SheetContractTest.kt synthetic unit tests.
- Diagnostics.kt: shared typed reporting, atomic per-record private storage, age/count/size limits, safe failure fallback, crash hook.
- DiagnosticsActivity.kt: read/copy/export/clear local diagnostics, no external transmission.
- DiagnosticReport.kt: pure Kotlin report rendering and retention selection, synthetic tests in app/src/test. No user data fixtures.
- Future WP02–04 paths will be added only as implemented. WP02 uses Google-only read requests; no write path until safe quantity implementation.

## Verification and history
Initial source: README-only baseline, executable checks N/A. WP01 V1 compile/test/lint PASS at 9731e7ac5a95b070edef586a63ec39d6e36848ec (run 47747333557, 34 executed tasks); WP02 source candidate; V1 and signed device proof pending. Runtime/Google account/device/APK NOT RUN, not implied by Code it. Source identity injected using sourceRevision Gradle property when verified; otherwise Unavailable. Evidence link Issue #1. No measured context/timing metrics; baseline local active documentation initially README only; candidate local source and documentation lengths can be measured from exact tree. No historical product milestones yet.