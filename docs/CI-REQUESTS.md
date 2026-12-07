# Native verification request route

Owner-authorized CI correction, v0.0.1. Reuse TCG's issue-comment pattern; no app or signing changes. Main-only trusted workflow accepts issue #1, owner identity, authorized connector attribution, exact current candidate branch/SHA and trusted workflow SHA. Separate approval record must reflect a real owner instruction in the managing conversation; neither a bot comment nor the workflow itself creates approval. GitHub cannot independently authenticate an instruction in Chat; operator remains responsible for recording actual authorization. Do not use this mechanism for signing or APK builds. 

Plan: post an approval comment (two lines, exact fields):
```
MSC_APPROVED_V1 plan SOURCE BRANCH TRUST - 0 0
Owner authorization: actual command/reference and scope
```
Then post `MSC_VERIFY_V1 plan SOURCE BRANCH TRUST - 0 0 APPROVAL_COMMENT_ID`. Inspect the native run, task graph and digest. Execute: separate recorded approval for `execute SOURCE BRANCH TRUST DIGEST PLAN_COMMENT_ID PLAN_RUN_ID`, then corresponding `MSC_VERIFY_V1 execute ... APPROVAL_COMMENT_ID`. Each approval used once; reject rerun attempts and duplicate execution of a prior plan. Deletion/editing of comments is not an immutable audit ledger; retain run evidence and reconcile prior requests. Manual dispatch from trusted main remains owner-only fallback. Digest includes trusted workflow SHA, so prior manual plan digests are not reusable. No credentials are passed to Gradle; only read-only contents access in verification job. No packaging, emulator, signing or release. Future signed DEV route must separately isolate signing from untrusted code and bind actual Build authorization to exact candidate.

Activation: CI-only commit must be merged to main by explicit authorization. Verify actual default-branch identity, trigger and authorization tests; then submit a plan-only probe for current WP02 candidate. Existing manual workflow and app branches remain intact until activation. No cache installation or automatic push trigger. Existing Gradle download retry uses at least 5 seconds; underlying Gradle resolver cadence not independently established. No branch protection enforcement claim.
