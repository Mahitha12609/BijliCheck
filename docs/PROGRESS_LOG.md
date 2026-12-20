# Progress Log

## 2026-12-19
- Added `CLAUDE.md` (module map, Windows build/test commands, rules, status table).
- Started this `PROGRESS_LOG.md`.
- Wired real engine to investigation UI: ViewModel calls `investigate()` off main thread,
  `withBillCheck()` enriches result with tariff verification, error states with EN/HI messages.
- Added 5 integration tests feeding M2 bill from `tgspdcl_ground_truth.json` through engine.
- Tests: 111 backend + 98 UI (93 existing + 5 new integration). assembleDebug: SUCCESS.
- Open: sample demo, device testing, release APK.

## 2026-12-19 (PM)
- Added TGSPDCL LT-I domestic tariff engine (Tgspdcl.kt) with 3 slab categories.
- Added ELECTRICITY_DUTY, TRUE_UP charges; TgCategory, TgAccount types to Tariff.kt.
- Bill X-ray now outputs PASS/FLAG/CANNOT_VERIFY with bilingual maths per line.
- TRUE_UP always CANNOT_VERIFY; M2 fixed charge FLAG with "ask utility" wording.
- Totals compared after rounding to rupee; true_up included in NET comparison.
- 3 real bills (M1/M2/M3) + 4 planted-error cases parameterised in xray tests.
- Tests: 5 billing tests pass (tariff, xray, usage, savings, complaint) + all UI tests.

## 2026-12-19 (merge)
- Merged `feature/guided-investigation` into `feature/final-integration`; resolved 5 conflicts
  keeping full `investigate()` engine + `withBillCheck()`/`usageChanges()` + ViewModel error/retry.
- Deleted duplicate stub `InvestigationPreview.kt`; kept English/Hindi union in both strings.xml.
- Fixed integration test data (M2 true_up) + stale stub assertions; real engine drives diagnosis.
- Wrote `docs/FEATURE_AUDIT.md` (18 features; 10 WORKS, 2 PARTIAL, 6 MISSING).
- Copied debug APK to submission/BijliCheck-test.apk.
- Tests: gradlew test BUILD SUCCESSFUL (5 billing + 137 app unit tests). assembleDebug: SUCCESS.
- Open: prepaid/rights modules, creep/replacement/news/voice/tenant modes, release signing.

## 2026-12-20
- Fixed Bill X-ray: M2 FIXED delta 15.40 → 0. Recorded MD corrected to 1.94 kW in test fixture.
  Removed MD_EXCEEDS_CONTRACTED provisional flag on FIXED charge (tariff calc is correct).
- True-up now verifiable: parse "FY-xxxx-xx Units N @PP" (paise rate) → units×rate vs printed.
  Added TrueUpDetail to Bill, TRUEUP_FY field to BillField, readTelangana FY capture.
  All 3 bills now PASS true-up; CANNOT_VERIFY only when detail unavailable/blank.
- Changed netBeforeUtilityRounding to ignore advisory issues like MD_EXCEEDS_CONTRACTED.
- Tests: gradlew test BUILD SUCCESSFUL (5 billing suites, 137 app unit tests).
  assembleDebug: SUCCESS. APK copied to submission/BijliCheck-test.apk.
- Open: sample demo, device testing, release signing.

## 2026-12-20
- Added RECORDED_MD extraction (BillField + BillPage label + TelanganaBill regex).
- TGSPDCL fixed charge now uses max(contracted kW, Recorded MD) × Rs 10; MD > contracted
  raises MD_EXCEEDS_CONTRACTED TIP (REVIEW/ask, not FLAG) instead of a hard difference.
- Wired TGSPDCL tariff into checkBill (was verifyWithoutTariff) when LOAD present;
  mapped TAXES→ELECTRICITY_DUTY and PP_TRUE_UP→TRUE_UP for TGSPDCL; correct category name.
- Updated M2 xray assertions (peak-load tip, delta 15.40) + TelanganaBillTest tariff assertions.
- Tests: 5 billing + 137 app unit tests pass. assembleDebug SUCCESS; APK copied to submission.
- Open: prepaid/rights modules, creep/replacement/news/voice/tenant modes, release signing.

## 2026-12-20 (OCR misread guard)
- Utility auto-detect: TSSPDCL/TSNPDCL/Telangana Power→TGSPDCL; picker shown only when not
  found; GPS place preselects utility when the page names none (utilityFromPlace).
- Misread guard before any verdict: if charge lines don't sum to the printed total, single-
  digit swaps (0/3/8/6/9, 1/7, 5/6/8) per line are tested; exact (or <₹1 with a rounding
  line) balance shows "Please check N values", one-tap confirm; verdict waits till confirmed.
- Arrears only from Arrears/ACD due/Total arrears lines; rounding only Loss/Gain|round off
  and <₹1; previous reading derived from present − units/MF (marked derived).
- Removed "Telangana tariff rates are unavailable"; TGSPDCL hint now says tariff is checked.
- Tests: 138 app (9 Telangana incl. misread fixture) + 5 billing pass; assembleDebug SUCCESS;
  APK copied to submission/BijliCheck-test.apk.
- Open: sample demo, device testing, release signing.

## 2026-12-20 (STEP 1–3)
- Home redesign: title/subtitle, three cards (bill correct / meter fast / bill high), small
  rows (save reading, records, sample), gear icon → Settings with EN/HI/SYSTEM language
  (per-app locale, activity recreate). Guided bill flow: "Is this right?" key-lines screen,
  "Now photograph your meter" (Skip), result with plain-words verdict, cost breakdown,
  collapsed "How we checked", one primary button (Done | Make complaint | Test my meter).
  Investigation: short step titles + progress dots; prior-bill step auto-skipped when the
  bill prints a previous reading. Copy rules applied (≤12-word sentences, no jargon).
- Creep test: "Everything switched off" on the meter-test screen, 2-minute film, quiet →
  "meter is quiet — good" (power ceiling shown); blinking → retest, then save as complaint
  evidence with time/place; unclear → retest. maxSeconds threaded through Viewfinder.
- Settings wipe: delete-all-data with two-tap confirm, wipes pending + saved captures and
  records; CaptureTest covers wipe + storage reuse. Fixed a DUE/OTHER label overlap that
  crashed readBillPage on "Due Date" rows.
- Tests: 139 app + 5 billing pass; assembleDebug SUCCESS.
- Open: STEP 4–7 (replacement audit, prepaid guard, voice, complaint copilot), release
  signing, sample demo, device testing.
## 2026-12-20 (STEP 4)
- Meter replacement audit (ReplacementScreen): under My records; old meter (seal check:
  photo dial + serial, old/new meter photos, question list, verdict + save) and missing
  seal (photo, notes, saved as evidence); records kept via keepReplacement, EN/HI strings.
- Tests: 139 app + 7 billing (prepaid, rights suites now built in) pass; assembleDebug
  SUCCESS.
- Open: STEP 5–7, release signing, sample demo, device testing.

## 2026-12-20 (STEP 5)
- Prepaid guard (PrepaidScreen under My records): paste a message (SMS text pasted by the
  user; app never reads SMS), tolerant freeform parser (date, recharge, deduction, balance,
  units, reference) plus strict labelled one; balance forecast (Rs left, days, run-out day,
  top-up); deduction-vs-units×rate mismatch >10% flagged; payment with no balance rise in
  24h = missing recharge, kept as evidence. Samples clearly labelled "sample message".
- "My power was cut": date/time, zero-balance day, holiday?; UP checks (3-day grace, no cut
  on Sunday/public holiday, UP-SOP 16.11.1), other states get "rules not added yet";
  possible violation drafts a complaint letter, saved with the cut record.
- prepaid + rights modules now built into billing (7 suites). Engine: Scan, DeductionCheck.
  significant(10%), missingRecharges(24h), estimateBalances, Rights.cutCheck.
- Tests: 141 app (prepaid/cut round-trip) + 7 billing pass; assembleDebug SUCCESS.
- Open: STEP 6–7, release signing, sample demo, device testing.

## 2026-12-20 — STEP 6 (voice) + STEP 7 (complaint copilot)
- Voice: SpeakButton (TTS EN/HI) on bill + investigation results; Home "Ask by voice"
  (SpeechRecognizer hi-IN/en-IN) answers high-bill/units/due/meter from saved data,
  spoken + on-screen, graceful messages when speech is unavailable.
- Copilot: evidence pack (bills, tests, prepaid, cuts, letters, replacements, readings)
  rendered as PDF and shared via FileProvider; ladder 1912 → office → CGRF → Ombudsman;
  "Remind me in 7 days" AlarmManager notification. All EN + HI strings added.
- Tests: 153 app (VoiceTest 8, EvidencePackTest 4) + 7 billing JUnit pass; assembleDebug OK.
- Open: release signing (blocked), docs, sample demo, device testing.

## 2026-12-20 — STEP 8/9 (rebuild + docs)
- Rebuilt submission/BijliCheck.apk + BijliCheck-test.apk (debug + androidTest).
- Release: kept prior signed BijliCheck-release.apk; fresh build is unsigned —
  signing needs the keystore owner (auto-mode rules).
- README, FEATURE_AUDIT and OVERNIGHT_REPORT refreshed.
- Tests: 153 app + 7 billing pass; assembleDebug + assembleRelease OK.
- Open: user signing, device testing, sample demo.

## 2026-12-20 — 3-question restructure
- Home: three question cards only + expandable More (voice, save reading, records, usage,
  appliances, savings, prepaid, replacement audit, sample, settings). No "x of N" titles left.
- Q1: MeterVsBill rules (today's reading < billed present = WRONG; billed daily >1.5x actual
  = ASK, never WRONG; photo on reading day ±1 must match exactly; other-meter/old/future
  readings ignored) + reading-day reminder (bill date +30d, dd-mm-yyyy aware) in BillOutcome.
- Q2: two-stage creep (main switch ON then OFF: power-still-flowing vs meter-faulty wording)
  + verdict wording Accurate/Test again/Running fast with official-test request letter saved
  to Records.
- Q3: diagnosis ends with top-3 saving tips (EN/HI).
- Tests: 164 app (16 classes, MeterVsBillTest 11) + 7 billing pass; assembleDebug SUCCESS.
- Open: sample demo, device testing, release signing.

## 2026-12-20 — STEP 8+9 final
- README.md rewritten: 2-minute try (install → sample → "Is my bill correct?"),
  three questions, features, honest limits, tariffs (TGSPDCL, UPPCL, MSEDCL, AP),
  team Mahitha + Vainateya. FEATURE_AUDIT.md updated (creep 2-stage, meter-vs-bill,
  reminder, request letter, home cards, Q3 tips).
- Release APK built: 1.0-round2, 51,460,035 bytes, BUILD SUCCESSFUL (unsigned;
  signing needs the keystore owner — earlier signed APK left untouched).
- Tests: 164 app (16 classes) + 7 billing green. assembleDebug + assembleRelease pass.
- Open: release signing (owner), sample demo, device testing.

## 2026-12-20 — More-menu fixes, voice fallback, missed-pulse LED counting
- More: the 5 dead items were gated on capture == null while Home runs under
  INVESTIGATE; taps now set mode = null, Records keyed per tab so each opens right.
- Voice: runtime RECORD_AUDIO (auto-start on grant, re-check on resume),
  isRecognitionAvailable gate with message, typed-question fallback.
- LED: estimatePulses restores missed pulses for gaps that are a near whole
  multiple of the median interval (0.2 tolerance); shared by countStill/countRed.
- Tests: 165 app (16 classes) + 7 billing green; assembleDebug SUCCESS; APK copied.
- Open: release signing (owner), sample demo, device testing.
