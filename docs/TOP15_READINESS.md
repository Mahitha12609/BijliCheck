# Top 15 readiness | iQOO Builders Cup Round 2

> The artifact details below describe the earlier debug build. For the current signed submission candidate see the [release security audit](APK_SECURITY_AUDIT.md).

**Decision — software candidate verified on the build host. Hold a claim of submission readiness until the physical workflow and final team video are reviewed.** The most persuasive proof is one household whose increase can be explained without reporting a fault. No official score, cutoff or selection probability can be inferred from repository evidence.

The [organiser’s Round 2 rubric](https://iqoobuilderscup.reskilll.com/) confirms the weights below and permits any Android phone for the prototype. The finals use different criteria. These are evidence assessments, not awarded marks.

| Criterion | Weight | Evidence judges can inspect | Weakness and deciding action |
|---|---:|---|---|
| Technical merit and feasibility | 35 | Offline build, 124 app and 5 billing tests. Reviewable recognition, dated comparisons, screened pulses, rule checks and proof filters. | Strongest host evidence. Test actual digit errors, pulse misses, clean and planted bills. UP, Andhra and disputed Maharashtra pricing constrain claims. |
| Innovation | 20 | Independent meter observations, time-normalised bills, runtime estimates and optional screening can corroborate or challenge one explanation. | Show the app changing its conclusion when evidence changes. No custom-trained meter model, LLM or accuracy benchmark. |
| Business viability | 20 | [Pilot, alternatives, cost model and sponsorship hypothesis](BUSINESS_VIABILITY.md). The same user can return next bill cycle. | No measured adoption, savings, sponsor commitments or resolution uplift. Record unaided completions and sponsor interviews. |
| Phone readiness | 15 | Signed Android 8+ APK, camera, torch, local gallery, bundled OCR, video decoding, optional location, offline files and Android print/share. | Unverified on hardware. Demonstrate a cold offline launch, camera capture, persisted evidence, permission denial and Hindi on a real phone. |
| Team video presentation | 10 | [Script](DEMO_SCRIPT.md), [button guide](DEMO_GUIDE.md), [two-person pitch](TEAM_PITCH.md) and [Q&A](JUDGE_QA.md). | No finished team video available for review. Film both roles, show real app output and verify audio, captions, privacy and submission format. |

## First-time consumer walkthrough

This is a source walkthrough plus JVM evidence. No observed participant or touchscreen session is implied.

1. MainActivity → CameraScreen.Home gives **Investigate high bill** first and a separate sample. No account is needed. A reviewed current bill is required, so a photo alone cannot produce a bill diagnosis.
2. A saved bill avoids repeat entry. Camera or gallery uses BillReview. Check the dates, tariff selection and meter identity. The long form and technical fields remain a first-use risk. Do not default unknown readings or load.
3. A previous bill must match meter and utility, end by the current start and pass user account confirmation. No earlier bill means no daily-change attribution. Select independent readings by date. Typed observations persist but cannot masquerade as photos. Multiple incompatible values on one day are withheld from guided complaint proof.
4. Explain changes at home. One appliance can be quantified. The family can save its name, watts and current hours on this phone. For the same meter and utility, **Use and edit saved details** proposes those hours as the earlier baseline. Supply fresh runtime and days. A valid change permits replacement. **Delete saved details and clear answers** removes this preset. Occupancy, uncertainty and “nothing changed” remain case-specific. The sample never uses private records.
5. Diagnosis shows previous and current daily rates, signed contributions, compatible dated readings where available, and a qualified normal-load message when relevant. Findings carry evidence, uncertainty and actions. A reported change in people is qualitative. Rated power × reported runtime is an estimate, never an independently measured appliance share.
6. On a genuine increase use the seven-day measurement trial. Longer periods, old dues and uncertain rates alone no longer offer the guided complaint shortcut. The route requires a strong bill discrepancy or relevant screening point. A letter is a request for review. General letter preparation remains accessible through Records.

## How to prove the difference

- **Control:** 240 kWh / 30 days → 324 / 36. The previous rate explains 48 extra units from days. The extra unit per day explains 36 more. One additional hour on a 1 kW heater for 36 days could explain that second component. It is not a third cause to add. The change in rupees still depends on charges.
- **Counterexample:** A regression test substitutes 288 units over 36 days. Increased pace becomes zero. A second test checks that a later lower reading can surface a discrepancy and that contradictory same-day observations cannot be cherry-picked for guided proof.
- **Incomplete case:** Skip the prior bill, meter observation or household estimate in turn. Point to what the app cannot infer. Check arrears against a receipt. Repeat uncertain screening. Do not infer accuracy from a single normal test.

## What actually runs on a phone

**Learned recognition.** The packaged ML Kit Latin text recogniser extracts text and coordinates from images. Label, utility and bill field interpretation uses application rules. Hindi UI does not imply Hindi document OCR.

**Computer vision and signal processing.** MeterReader and SegmentDisplay examine digit shapes around a kWh marker. CameraX records silent clips at a supported rate. PulseVideo decodes frames. PulseCounter compares brightness and timing. RedFlashes searches for transient red peaks when framing changes. Uncertain or shaky footage cannot confirm baseline blinking. Visibility and camera sampling remain constraints.

**Deterministic measurement.** TruthTest computes watts from pulse spacing and meter constant, then compares with a range accounting for rated load, voltage, timing and background. This is screening. BillCheck, BillXray and tariff schedules handle item checks. BillInvestigation attributes units using elapsed days and compares observations, charges, user inputs and matching tests. Bilingual text and complaint templates are rule-based.

**Phone necessity.** A household can capture the display and LED in situ, preserve original dates, compare the images with printed values, keep a private longitudinal record and prepare proof at the meter without a network connection. Arithmetic alone could run elsewhere. The phone supplies the observation, evidence continuity and action in one device. No claim of OpenCV, proprietary model training, NPU acceleration, voice assistant or cloud inference.

## Final quality gate

- Source commit **7e4c7ac**, feature/final-integration, preserving the original two-parent merge. No Gradle dependency changes. JDK 17, SDK 35, Gradle 8.9, populated offline cache. [Commands and artifacts](FINAL_INTEGRATION_REPORT.md).
- Offline debug build successful in 1m 24s. App 124/124, billing 5/5, separate reference checks 4/4. Lint 0 errors and 40 warnings. Twelve device tests compiled, none run. ADB had no connected device. Hindi and English resource arguments agree for 434 localised keys. Product name shared. On-screen rendering remains unverified.
- APK package bijlicheck.app, label BijliCheck, adaptive icon, v2 signature verified. Camera and optional location, no internet permission. DEX inspection found live investigation, preset, display, screening, letter and records code. Preview and prepaid classes absent.
- Submission file `D:\BijliCheck-Final\submission\BijliCheck.apk` weighs 54,457,279 bytes. SHA-256 `19FE4445BF675BBA544219BC54A37A69814A32439BA8B7575E1B419662FF7A00`. Superseded for submission by the release candidate.

## Decision sequence before December 20

1. Install the exact APK on a test phone. Run the [device checklist](DEVICE_TEST_CHECKLIST.md) and collect the [field results](REAL_WORLD_TEST_RESULTS.md). Block on crashes, unsupported fault claims, wrong-household joins, broken evidence or privacy leaks.
2. Record one consented real two-bill case with a dated reading. Show one correction, a seven-day action and an honest failed/uncertain capture if available. Demonstrate the labelled sample separately. Report measured denominators. Leave unmet proposal targets open.
3. Record and watch the final team video on a small screen. Include the problem, why a phone, the calculation, the practical action, one business hypothesis and the measurement limits. Check no personal data appears. Confirm length, file type, sharing access, required credits and deadline in the submission portal.
4. Compare the uploaded artifact checksum if downloadable. Preserve [contributions](../CONTRIBUTIONS.md). Do not claim all original prototype features are implemented. [Full compliance matrix](PROPOSAL_COMPLIANCE.md).
