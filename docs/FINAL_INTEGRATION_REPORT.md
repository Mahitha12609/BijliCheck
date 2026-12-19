# BijliCheck Round 2 integration

> The artifact details below describe the earlier debug build. For the current signed submission candidate see the [release security audit](APK_SECURITY_AUDIT.md).

**Decision — built and verified on the host. Physical acceptance remains open.** This is a debug candidate for the December 20 submission. Neither successful compilation nor the sample establishes field performance.

## What changed

The [Top 15 review](TOP15_READINESS.md) adds source commit 7e4c7ac. The latest build figures below supersede the initial integration run. Presets are optional and scoped to a meter and utility. Guided complaint preparation requires a strong eligible point.

The existing merge on feature/final-integration completed as 9911cc1 with parents a0007c7 and c69aa17. Review follow-up 9c4e900 added typed record storage, import limits, bill form improvements and threshold checks. The earlier UI plan and implementation report describe the independent branch. [Integrated review](FINAL_UI_REVIEW.md) reconciles the five supplied review materials with this build. No work was pushed or merged into main.

Home opens the live investigation, the isolated sample and the existing meter photo, LED test, bill and records tools. Guided capture returns the saved file ID to the correct step. The user checks OCR, chooses an older bill, confirms the account and selects dated readings. The engine receives household changes, relevant tests and reviewed charges. It separates facts, possible causes and missing evidence. Step six offers a practical action and a scoped letter route when appropriate. Letters, printing, usage forecasts and appliance savings remain accessible from Records.

### Evidence safeguards

- Forecast pricing requires the correct meter. Unknown identifiers do not match. Earlier bills need matching utility, serial and eligible dates. Independent account verification is unavailable.
- Test evidence needs a known serial and matching billing dates. Uncertain and shaky baseline counts cannot establish idle blinking. Historical unreliable tests are excluded from strong conclusions.
- Manual date-only records persist privately and are selectable again. They never become photographic exhibits or timestamped forecast inputs. Session findings and household answers are recomputed according to the contract.
- Partial bill checks show counts and limits. Provisional rates cannot establish errors. Unsupported projections omit rupees. UP dates and AP rates still need official confirmation. Maharashtra conflict handling preserves valid lower slabs.
- Gallery copying stops above 200 MiB. A failed import cleans the partial file. No network or new storage permission was added.

### Sample acceptance

The sample uses fictional dated bills and observations, with no saved household files, videos or OCR. The live calculation produced 240/30 = 8 and 324/36 = 9 kWh/day. Extra time contributes (36 − 30) × 8 = 48 kWh. Changed use contributes (9 − 8) × 36 = 36 kWh. The total is 84 kWh. A 1 kW heater used an extra hour daily is a possible explanation for 36 kWh. Compare same-time readings for seven days. Replacing 324 with 288 in a test removed the pace effect.

## Executed verification

Windows, JDK 17.0.12, SDK D:\Android\Sdk, Gradle cache D:\Android\Gradle, Gradle 8.9, AGP 8.7.3. No dependency changes. Offline mode used a populated cache.

```powershell
.\gradlew.bat --offline :billing:test --rerun :app:testDebugUnitTest --rerun :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-build-cache --continue --console=plain --max-workers=3
python -B docs/billing/reference/check.py
apksigner verify --verbose submission\BijliCheck.apk
aapt dump badging submission\BijliCheck.apk
```

| Verification | Observed |
|---|---|
| Final offline Gradle run | BUILD SUCCESSFUL in 1m 24s. 24 tasks executed, 56 up to date. |
| App JVM tests | 124 passed including 15 investigation engine tests and 9 guided integration tests. Zero failed, skipped or errored. |
| Billing JVM tests | 5 passed, zero failed, skipped or errored. |
| Reference fixtures | 4 passed. These do not establish tariff authority. |
| Lint | 0 errors, 40 warnings. 24 dependency notices plus platform, metadata, launcher, backup and typography guidance. See app/build/reports/lint-results-debug.html. |
| Instrumentation | app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk compiled. 12 tests including activity recreation. Zero executed. ADB showed no device. |
| Language resources | 434 Hindi entries match the English keys and formatting arguments. The shared product name is the only remaining base-only entry. Visual and native-speaker checks pending. |
| Production implementation | One investigation input and public entry point. DEX contains the engine, guided UI, sample, display, LED, records and letter code. InvestigationPreview absent. |

One intermediate regression run failed the existing Maharashtra lower slab test after a blanket price filter. The final implementation checks eligibility just above each threshold. The original assertion and a new higher-slab regression both passed. No test was disabled.

## Artifact

- Build output `app/build/outputs/apk/debug/app-debug.apk`
- Submission copy `D:\BijliCheck-Final\submission\BijliCheck.apk` (ignored by Git)
- 54,457,279 bytes. Both files have SHA-256 `19FE4445BF675BBA544219BC54A37A69814A32439BA8B7575E1B419662FF7A00`.
- Valid APK Signature Scheme v2, one debug signer. Package bijlicheck.app, version 0.1, API 26–35 minimum and target respectively. Launcher bijlicheck.app.MainActivity, label BijliCheck, adaptive meter icon. Camera and optional location declared. No internet permission.

## Before submitting

- [ ] Install the exact APK on a physical Android phone and complete the [device checklist](DEVICE_TEST_CHECKLIST.md). Record observed results, including denial, cancellation, Hindi, accessibility, offline operation and small screens.
- [ ] Confirm sample isolation, a real two-bill comparison, corrected OCR, saved manual reading, uncertain LED retry and complaint PDF review. Run connected tests on a dedicated test profile.
- [ ] Rehearse the [two-minute guide](DEMO_GUIDE.md) and [script](DEMO_SCRIPT.md). Review [pitch](TEAM_PITCH.md), [Q&A](JUDGE_QA.md) and [credits](../CONTRIBUTIONS.md). Redact media and check the organiser’s signing, disclosure and submission requirements.

No certification, fixed screening precision or field accuracy is claimed. The bundled OCR is Latin-script. The bill form needs required fields. Register changes and meter replacements require manual care. Device access protects private files. Media metadata may include identifiers. Printing and external sharing are under user control.

## Integration files relative to a0007c7 and subsequent audit documents

InvestigationPreview.kt existed only on the UI side and was omitted from the merge result. The original proposal and untracked audit were left intact.

```text
CONTRIBUTIONS.md
README.md
app/src/androidTest/kotlin/GuidedJourneyTest.kt
app/src/main/AndroidManifest.xml
app/src/main/kotlin/BillInvestigation.kt
app/src/main/kotlin/BillScreen.kt
app/src/main/kotlin/CameraScreen.kt
app/src/main/kotlin/Capture.kt
app/src/main/kotlin/Gallery.kt
app/src/main/kotlin/GuidedCase.kt
app/src/main/kotlin/HomeUsage.kt
app/src/main/kotlin/InvestigationScreen.kt
app/src/main/kotlin/Letter.kt
app/src/main/kotlin/LetterScreen.kt
app/src/main/kotlin/RecordsScreen.kt
app/src/main/kotlin/ReviewScreen.kt
app/src/main/kotlin/SavedRecords.kt
app/src/main/kotlin/TruthTest.kt
app/src/main/res/drawable/ic_bijli.xml
app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml
app/src/main/res/values-hi/strings.xml
app/src/main/res/values/colors.xml
app/src/main/res/values/strings.xml
app/src/test/kotlin/GuidedCaseTest.kt
app/src/test/kotlin/RecordsTest.kt
app/src/test/kotlin/TruthTestTest.kt
docs/BUSINESS_VIABILITY.md
docs/DEMO_GUIDE.md
docs/DEMO_SCRIPT.md
docs/DEVICE_TEST_CHECKLIST.md
docs/FINAL_INTEGRATION_REPORT.md
docs/FINAL_UI_REVIEW.md
docs/INVESTIGATION_CONTRACT.md
docs/INVESTIGATION_PLAN.md
docs/JUDGE_QA.md
docs/PROPOSAL_COMPLIANCE.md
docs/REAL_WORLD_TEST_RESULTS.md
docs/TEAM_PITCH.md
docs/TOP15_READINESS.md
docs/UI_IMPLEMENTATION_REPORT.md
```
