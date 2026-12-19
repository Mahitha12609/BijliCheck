# Proposal compliance | BijliCheck Round 2

Basis — all 17 pages of [BijliCheck FINAL.pdf](../BijliCheck%20FINAL.pdf), integrated source, packaged debug code and [latest verification](TOP15_READINESS.md). Pages 1–4 and 8–10 describe the problem, users, alternatives and illustrative story. Pages 5–7 list twelve features. Pages 10–12 specify phone capabilities and stack. Pages 13–15 define prototype work, tests and impact. Pages 16–17 give limits, phases, pitch and sources. Examples, news reports, team backgrounds and target populations are not test results.

The proposal calls features 1–3 core on page 4. Replacement audit is therefore a core gap even though the prototype-week list on page 13 omits it. That list explicitly includes prepaid, complaint, voice, usage and appliance work. These are assessed as commitments. The pitch is broader than the delivered postpaid workflow.

## How to read the evidence

**Complete** means the narrowly described code path is reachable and exercised by automated evidence. **Partial** identifies a working subset, substitute or integration gap. **Missing** means no usable APK feature. **Unverified** means a live result, outcome or target has no adequate evidence. APK routes are source and package checks, never a claim that every button was tapped.

Paths below use A = `app/src/main/kotlin/`, T = `app/src/test/kotlin/`, I = `app/src/androidTest/kotlin/`, B/module = `billing/module/src/main/kotlin/`. Each filename following a prefix uses that directory. Tests below refer to these exact files.

| Evidence | Executed or available |
|---|---|
| Capture | T/CaptureTest.kt 9, T/GalleryTest.kt 8 |
| Read | T/MeterLabelTest.kt 11, T/SegmentDisplayTest.kt 8 |
| LED | T/PulseCounterTest.kt 9, T/RedFlashesTest.kt 3, T/TruthTestTest.kt 14 |
| Bills | T/BillTest.kt 17 and billing/src/test/kotlin/BillingTest.kt running the five modules under billing/{tariff,xray,usage,savings,complaint}/src/test/kotlin/{TariffTest,BillXrayTest,UsageTest,SavingPlanTest,ComplaintTest}.kt respectively |
| History | T/RecordsTest.kt 21 |
| Case | T/BillInvestigationTest.kt 15, T/GuidedCaseTest.kt 9 |
| Phone | I/VisionOnPhoneTest.kt and I/GuidedJourneyTest.kt compiled, 12 tests unrun. Generated images and clips are not field data. |
| Absent | No accessible flow or end-to-end evidence found in A/MainActivity.kt, CameraScreen.kt, InvestigationScreen.kt, RecordsScreen.kt, app/src/main/AndroidManifest.xml or billing/build.gradle.kts. A missing file has no implementation path to cite. |

## Consumer promise and prototype commitments

| Promise and pages | Actual implementation and APK access | Exact source | Test evidence | Status and remaining work |
|---|---|---|---|---|
| Explain higher use versus wrong bill versus possible meter issue, 3–4, 9, 17 | Home → Investigate high bill. Current and selected earlier bill, observations, change and eligible screenings produce ranked findings. Several causes can coexist. | A/CameraScreen.kt, InvestigationScreen.kt, GuidedCase.kt, BillInvestigation.kt | Case, History | Partial. Account is user-confirmed. No definitive fault attribution. Validate comprehension. |
| Explain daily pace and long cycles, 5, 7, 9 | Six steps and isolated sample. 240/30 → 324/36 gives 48 period + 36 pace = 84. Changing units changes result. | A/GuidedCase.kt, BillInvestigation.kt, InvestigationScreen.kt | Case, Phone pending | Complete for period arithmetic. Check real layouts. |
| 1. Read meter display and serial independently, 5, 11, 13 | Meter photo or guided capture. ML Kit label, kWh anchor, custom digit geometry and text fallback. User reviews suggestions. | A/MeterReader.kt, MeterLabel.kt, SegmentDisplay.kt, PhotoText.kt, PageText.kt, ReviewScreen.kt | Read, Capture, Phone pending | Partial. Unknown display, glare, box and dot-matrix performance. |
| 1. Count pulses, main-off baseline and loaded test, 5, 11, 16 | Meter test captures or imports clips, accepts imp/kWh and label/manual values, computes watts, bounds and retest/screening verdicts. | A/TruthScreen.kt, TruthTest.kt, ApplianceLabel.kt, PulseVideo.kt, PulseCounter.kt, RedFlashes.kt | LED, Phone pending | Partial. Real repeatability, flicker, infrared and motion coverage open. No certificate. |
| 1. Time, place and proof, 5 | Save test with clips, optional label image and optional location. Permission requested by user action. | A/FindPlace.kt, Capture.kt, TruthScreen.kt, TruthTest.kt, SavedRecords.kt | Capture, History. GPS unrun | Partial. No mandatory geotagging. Test denied permission. |
| 2. Old and new serials, readings, seals, consent and before/after chart, 5 | No replacement workflow. Serial changes are excluded from comparisons. | A/SavedRecords.kt, HomeUsage.kt, BillInvestigation.kt guards only | Case isolation only | Missing. Needs explicit paired replacement records and baseline chart. |
| 3. Bill photo and setup, 5, 9 | Bill or guided import → review editable English/Latin OCR fields, category, utility and load. No automatic verified consumer account. | A/BillScreen.kt, BillPage.kt, PhotoText.kt, BillCheck.kt | Bills, Phone pending | Partial. Compare first suggestions with real layouts. |
| 3. Bill PDF and SMS input, 5 | Image picker only. Printing a letter does not import a bill. | A/Gallery.kt, CameraScreen.kt, app/src/main/AndroidManifest.xml | Absent | Missing. Separate parsers and consent needed. |
| 3. Estimate, opening/closing, multiplier, wrong meter, arithmetic, arrears and slab questions, 5 | Bill review and diagnosis compare selected evidence, flags and totals. No proof of arrears notice. | A/BillCheck.kt, BillInvestigation.kt, B/xray/BillXray.kt, BillText.kt, Explanation.kt | Bills, Case | Partial. Taxes, adjustments, unconfirmed rates and non-monthly periods have limits. |
| 3. UP and Maharashtra domestic tariff rules, 12–13, 16 | Bill → Check bill. Coded schedules. Andhra also included. | B/tariff/Uppcl.kt, Msedcl.kt, Apepdcl.kt, Tariff.kt, A/HomeUsage.kt | Bills, History, four reference checks via docs/billing/reference/check.py | Partial. Confirm UP commencement, Maharashtra 301–500 conflict and Andhra official slabs. No automatic order refresh. |
| 4. Prepaid deductions, missing recharge proof, balance, run-out and recharge advice, 5–6, 13 | No APK route. Source excluded from Gradle modules. | billing/build.gradle.kts, B/prepaid/PrepaidGuard.kt, PrepaidText.kt, DeductionCheck.kt, Forecast.kt | No integrated replay | Missing. Consent, intake, reconciliation and month replay required. |
| 5. Grace days, holidays, wrongful cut and complaint, 6 | Rights source excluded. No disconnection event intake. | billing/build.gradle.kts, B/rights/Rights.kt | Absent | Missing. Verify rules and integrate event context. |
| 6. Evidence pack, 6, 13 | Records or eligible action → choose points and exhibits, edit, preview, save, Android print/PDF or share text. Photos embedded, videos listed. | A/Letter.kt, LetterScreen.kt, GuidedCase.kt, B/complaint/Complaint.kt, ComplaintHtml.kt | History, Case, Bills, Phone pending | Partial. Verify print and external handoff. No automatic filing. |
| 6. Hindi/English drafting, reference and escalation, 6 | Templates, manual status/reference, follow-up dates, calendar handoff and guidance. | A/LetterScreen.kt, SavedRecords.kt, B/complaint/Complaint.kt | History, Bills | Partial. No autonomous agent, verified receipt or automatic deadline service. |
| 7. Independent log, trends, projections and alerts, 6 | Records → Units used. Saved photo intervals, weekly change, monthly buckets, projections and supported threshold estimates. | A/HomeUsage.kt, RecordsScreen.kt, SavedRecords.kt, B/usage/Usage.kt, Forecast.kt | History, Bills | Partial. No guaranteed five-second capture, dedicated last-summer comparison, push alerts or monthly report. |
| 8. Household appliances, 6, 13 | Meter test label extraction, Save units manual inventory, guided step four estimates one change. Explicit saved name, watts and hours per meter/utility with replace/delete. | A/ApplianceLabel.kt, TruthScreen.kt, GuidedCase.kt, InvestigationScreen.kt, SavedRecords.kt, RecordsScreen.kt | Case, History, LED | Partial. No automatic inventory linking, star reader, appliance share chart, ageing detector or time-of-day breakdown. |
| 9. Personal savings, 6 | Records → Save units ranks estimated runtime reductions in units and supported rupees. | A/HomeUsage.kt, RecordsScreen.kt, B/savings/SavingPlan.kt | History, Bills | Partial. No time shifting or measured savings proof. |
| 10. Local news, relief and rule radar, 6 | No feed, state filtering or summaries. | Absent | None | Missing. Requires verified editorial updates. |
| 11. Ask by voice in Hindi/English, 7, 12–13 | Text UI and localised findings only. | A/InvestigationScreen.kt, BillInvestigation.kt, app/src/main/res/values/strings.xml and values-hi/strings.xml | Case covers Hindi output only | Missing voice. No speech recognition, audio answers or free-form assistant. |
| 12. Tenant and solar, 7, 16 phase 2 | No landlord pricing or dual import/export ledger. | A/HomeUsage.kt handles a single import register | Absent | Missing. Distinct tariff and register models needed. |
| 12. Family and outage diary, 7 | No remote family sync, dual alerts, charging-state log or outage exhibit. | Absent | None | Missing. Consent, sensors and false-event checks required. |

## Phone and implementation promises, pages 10–13

| Promise | Actual path and accessibility | Exact source | Evidence | Status and remaining work |
|---|---|---|---|---|
| Native Kotlin, Compose, CameraX, fast capture and flashlight | Installed Android path, device-dependent frame selection and torch, silent video | app/build.gradle.kts, gradle/libs.versions.toml, A/MainActivity.kt, CameraScreen.kt, CameraPermission.kt, Capture.kt | Build, Capture | Partial. Measure frame rate, torch and lifecycle on hardware. |
| Custom trained TFLite display model with ML Kit fallback | Bundled ML Kit is the learned OCR component. Display search uses Kotlin vision logic. | A/PhotoText.kt, MeterReader.kt, SegmentDisplay.kt | Read | Missing custom model. Validate working substitute. |
| OpenCV, LED tracking and flicker handling | Local frame decoding, brightness contrast, red-peak detection and timing checks. No OpenCV implementation. | A/PulseVideo.kt, PulseCounter.kt, RedFlashes.kt | LED | Partial. Validate lighting interference and abstentions. |
| Household anomaly detection | Deterministic period, charge and observation comparisons, reported appliance runtime. | A/BillInvestigation.kt, GuidedCase.kt | Case | Partial. No learned anomaly model, weather, deductions or swap analysis. |
| LLM bill extraction, official retrieval, MediaPipe/LiteRT explanations, cloud news | Local field parsing, coded tariffs and bilingual strings instead. No LLM, agent, cloud or verified NPU use. | A/BillPage.kt, BillInvestigation.kt, Letter.kt, app/build.gradle.kts | Bills, Case | Missing proposed model stack. Preserve deterministic checks. |
| Room, notification listener and microphone | Private files with properties, no Room, message listener or audio input. | A/Capture.kt, SavedRecords.kt, app/src/main/AndroidManifest.xml | History, manifest | Partial for persistence. Planned components missing. |
| GPS state/utility selection and all-photo stamps | Optional test place only, user reviews utility, gallery date extraction/manual correction. | A/FindPlace.kt, Gallery.kt, BillScreen.kt | Capture, GPS unrun | Partial. No automatic utility inference. |
| Private processing and user-approved proof | No internet permission, private records, backup disabled, explicit proof selection. | app/src/main/AndroidManifest.xml, A/LetterScreen.kt, Capture.kt | APK badging, History | Partial. Check exported content, metadata and device security. |
| One-tap deletion | Individual appliance removal and preset deletion only. | A/RecordsScreen.kt, InvestigationScreen.kt, SavedRecords.kt | Case, History | Missing global erase. Android storage reset is outside the app. |
| Observation only and alternatives if LED inaccessible, 16 | Safety prompts, no hardware interface, bill and log remain available. | A/TruthScreen.kt, CameraScreen.kt, Gallery.kt | Source, Phone pending | Unverified in practice. Skip blocked or unsafe setups. |

## Proof and roadmap, pages 13–17

| Target | APK and source | Actual evidence | Status and next measurement |
|---|---|---|---|
| ≥95% exact display reads, 5+ meter models, daylight/dim/box | Meter photo, A/MeterReader.kt | Read fixtures only | Unverified. First reads and blank rate by model. |
| LED manual count within 2% | Meter test, A/PulseCounter.kt, RedFlashes.kt | LED fixtures only | Unverified. Same-clip onset count. |
| About 10% repeatability across kettle, iron, heater, times and voltage | A/TruthTest.kt, TruthScreen.kt | Formula tests only | Unverified. Repeat matched runs and record visibility and voltage. |
| Every planted bill error detected, bilingual extraction reliability | A/BillCheck.kt, BillPage.kt | Bills fixtures, Latin OCR | Unverified. Real clean controls, errors and unsupported fields. |
| One month of prepaid messages, every mismatch | No route, B/prepaid/PrepaidGuard.kt | No APK replay | Missing. Defer until integrated. |
| Five non-engineers including older readers explain Hindi findings | A/InvestigationScreen.kt, BillInvestigation.kt | Localisation assertions only | Unverified. Independent teach-back. |
| Working on real UP and Maharashtra meters, household pilot, recorded demo | A/CameraScreen.kt, docs/DEMO_SCRIPT.md | Scripts and compiled Phone tests | Unverified. Device log and finished video needed. |
| Official agreement, recovered and saved rupees, complaint outcomes with/without proof, weekly households | No impact tracking in APK. A/LetterScreen.kt tracks individual status only. | No comparative study | Unverified. Opt-in outcome study. No refund, savings or trust claims. |
| Phase 2 broader coverage and languages, phase 3 anonymous clusters, phase 4 partnerships and free core | B/tariff/Apepdcl.kt extends scope provisionally. No telemetry, cluster service or partner integration. | No partnership or rollout evidence | Partial geographic extension. Remaining roadmap missing. |

See [field worksheets](REAL_WORLD_TEST_RESULTS.md) for denominators and blank results. The Ghaziabad narrative on pages 9–10 is illustrative. It is not a delivered prepaid journey or a household case study.
