# BijliCheck · Round 2 playbook

Written Sat 19 Dec, 22:00. Plan assumes the form closes on **20 Dec**, since the repo has to be shared by Dec 20. If the deadline is later, keep the order and stretch the blocks.

## Ground rules (read once)

1. **Scope is the PDF's own "Prototype week" list, not all 12 features.** The PDF promises the 3 core features end to end plus Prepaid Guard, Complaint Copilot, Hindi and the usage log. Radar, the voice assistant, Tenant/Solar/Family modes and the power-cut diary are roadmap slides. They should not be half-working buttons.
2. **No dead buttons.** Hide or remove every screen that is not wired to the real engine. A "Coming soon" card on one roadmap screen is fine. A crash or a fake result is not.
3. **Judges won't have your meter.** The APK needs a clearly labelled **"Try with a sample bill"** path (Meter 2 data) that works offline on first launch.
4. **Real numbers beat claims.** Your 3 TGSPDCL bills and meters are the evidence. Put the measured accuracy in the deck and the form.

## Who does what (to save limits)

| Tool | Use it for | Don't use it for |
|---|---|---|
| Terminal (in `D:\BijliCheck-UI`) | All code edits, builds and tests | Writing pitch text or re-reading the 23 KB docs |
| This chat | Plan, prompts, bill maths, deck, demo script, form text, judge Q&A | Pasting whole source files (paste errors and ≤20-line summaries) |
| Review tool (once the limit resets) | Independent review: "review `git diff main` for bugs, list only real defects" | Editing the same files the terminal is editing |

**Terminal habits that stop limit burn:**
- Your terminal shows **10% until auto-compact**. Run `/clear` now. The 5 docs are saved, so nothing is lost.
- `/clear` after every prompt below. Each prompt is self-contained.
- Name exact files and put "report in ≤10 lines" at the end of each prompt. That cuts output tokens.
- Commit after each green prompt: `git add -A && git commit -m "..."`, so a bad step is one `git reset` away.

## Timeline

| When | Block | Done when |
|---|---|---|
| Tonight 22:15–22:45 | Setup: `/clear`, Prompt 0, copy fixture JSON into repo, **share repo with organisers / make public** | CLAUDE.md committed |
| Tonight 22:45–02:00 | Prompts 1-3 (integration, TGSPDCL, P0 regressions) | Tests green, debug APK on phone |
| Sun 08:00–11:00 | **Phone testing with 3 meters and bills** (protocol below) | Results sheet filled, bug list |
| Sun 11:00–14:00 | Prompt 4 (sample mode), Prompt 7 (bug batch), Hindi check | Fresh install passes the critical checklist |
| Sun 14:00–16:00 | Prompt 6 (release APK), Prompt 8 (README) | Signed APK on GitHub Release and Drive |
| Sun 16:00–19:00 | Record demo video, team video, finish deck | 3 links working in incognito |
| Sun 19:00 | **Submit.** Keep ≥2 h buffer before the deadline | Confirmation screenshot |

---

## Build prompts (paste one at a time, `/clear` between)

### Prompt 0 — project memory
```
Create or update CLAUDE.md at the repo root, max 60 lines: module map (engine vs UI, where the preview stub lives), exact build and test commands for Windows, the current status table below, and these rules: don't read docs/*.md unless asked; summaries ≤10 lines; never weaken a verdict threshold to make a test pass.
Status: original features retained; 3 critical defects fixed; investigation engine + 6-step workflow + EN/HI UI done; 111 backend + 93 UI tests pass; PENDING: real engine↔UI integration, TGSPDCL tariff, sample demo, device testing, release APK.
Don't change any code. Report in ≤5 lines.
```

### Prompt 1 — real engine into the investigation UI (Opus, plan mode)
```
InvestigationScreen.kt and InvestigationPreview.kt currently run on a preview stub, not the real diagnosis engine. Wire the real engine in.
Constraints: no visual redesign; keep the stub only for @Preview; the ViewModel owns engine calls off the main thread; every step shows loading / result / error with a user-readable message (EN + HI) and no stack traces; if an input is missing (no LED test yet), the step says what to do next instead of failing.
Add an integration test that feeds the M2 bill from tgspdcl_ground_truth.json through engine → ViewModel and asserts all 6 steps reach a real result.
Run all unit tests and assembleDebug. Report in ≤10 lines: files changed, tests passed/failed.
```

### Prompt 2 — TGSPDCL tariff + Bill X-ray golden tests
```
Our real test bills are Telangana TGSPDCL, not UPPCL/MSEDCL. Read tgspdcl_ground_truth.json (repo root). Add a TGSPDCL LT-I domestic tariff to the tariff engine using its "tariff_TGSPDCL_LT_I_domestic" block (keep UPPCL/MSEDCL). Bill X-ray must output, per line, PASS / FLAG / CANNOT_VERIFY with a one-line EN and HI explanation showing the maths (e.g. "100×3.40 + 58×4.80 = 618.40").
Rules: true-up is always CANNOT_VERIFY; M2's fixed charge is a FLAG worded as "ask the utility", never "error"; totals compare after rounding to the rupee.
Add parameterised tests for the 3 bills' expected_checks and the 4 planted_error_cases. Run tests. Report in ≤10 lines.
```

### Prompt 3 — lock the P0 fixes
```
Add regression tests (fix the code only if a test fails):
1. TruthTest.kt: if the pulse count is uncertain (low confidence, irregular intervals or < 10 pulses), the verdict can never be "strong evidence" / "likely running fast". It must say "retest".
2. Letter.kt: a complaint letter only contains data for the meter it was generated for. Test with M2 and M3 both stored; M2's letter must not contain 6301664 or 2735.
3. Creep test: 0 pulses in 2 minutes = PASS; ≥1 steady pulse = FLAG.
Run tests. Report in ≤8 lines.
```

### Prompt 4 — sample mode for judges
```
Add "Try with a sample bill" on the first screen. It loads the M2 sample (bill image + meter photo in assets; I will drop them in app/src/main/assets/sample/) and runs the real engine on it, offline. Every sample screen shows a small "Sample data" chip. One tap clears the sample. It must not mix with the user's own data or appear in their history.
Run tests and assembleDebug. Report in ≤8 lines.
```

### Prompt 5 — Prepaid Guard replay (only if the feature already exists)
```
Add a debug-only "Replay sample messages" action that feeds app/src/main/assets/sample/prepaid_sms.txt (I'll provide it: 30 days of recharge/deduction SMS, with 2 planted mismatches and 1 missing recharge) through the real SMS parser and Prepaid Guard. Add a unit test asserting exactly those 3 are flagged. Report in ≤8 lines.
```

### Prompt 6 — release build
```
Produce a signed release APK (versionName "1.0-round2"). Generate a keystore outside the repo and tell me where it is; don't commit it. Keep R8 minify OFF unless already on and tested. Strip debug-only menus, toasts and log noise from release. Check: app name/icon, cold start offline, airplane mode, permission denial paths (camera, SMS, location) show a friendly message. Report the APK path and size in ≤6 lines.
```

### Prompt 7 — bug batch (after phone testing)
```
Fix these device-test failures, smallest change each, one commit per bug, add a test where possible:
<paste the FAIL rows from the results sheet: id | steps | expected | actual>
Report in ≤10 lines.
```

### Prompt 8 — README for judges
```
Rewrite README.md for judges (≤120 lines): one-line pitch, a "Try it in 2 minutes" path (install APK → sample bill), the features that work end to end, measured results table (I'll paste numbers), honest limits, build steps, team. No claims about features that aren't wired.
```

---

## Phone testing protocol (Sunday morning)

Make one sheet with columns: `test | meter | run | expected | app result | PASS/FAIL | note`.

**A. Bill X-ray OCR (9 runs).** For each of the 3 bills: flat in daylight, 20° angle, indoor dim light. Compare every field the app extracts with the ground-truth JSON. Metric: % of fields correct. PDF target: every planted error caught.

**B. Meter display reading (9 runs).** Photograph each meter 3× (daylight, dark box with flash, angle). Write down what *you* read on the display. Today's reading should be **higher than the billed reading** (bill was 6 Dec), so the app should show "consistent with bill". PDF target: ≥95% correct.

**C. LED pulse counting — accuracy (use the Meter 2 video you have).** Run it through the app. Count pulses yourself in slow motion. Metric: |app − manual| / manual. PDF target: within 2%.

**D. Meter Truth Test — known load (record new, the household on that meter must agree).**
1. Read the meter label's pulse rate (e.g. 3200 imp/kWh).
2. Switch off everything except one kettle or iron. Note its rated watts.
3. Film the LED 60 s, phone steady, no touching the meter or box.
4. Expected pulses per minute = watts × imp/kWh ÷ 60,000. Example: 1000 W × 3200 ÷ 60,000 ≈ 53.
5. Repeat 3× across the day. PDF target: repeatable within ~10%.
6. **Creep test:** everything off, film 2 min, expect 0 pulses.

**E. Critical path on a fresh install (~30 items, not all 161).** Install → permissions → sample bill → own bill → meter photo → LED test → investigation 6 steps → complaint letter → switch to Hindi → airplane mode → kill and reopen app. Any crash = P0.

---

## Submission form (from your screenshot)

| Field | What to put |
|---|---|
| Prototype | GitHub Release link to the APK, plus a Drive copy with "Anyone with link" |
| Demo video (≤3 min, YouTube unlisted) | Real phone, real Meter 2: sample bill → own bill X-ray → LED test → investigation → Hindi letter. Screen-record the phone and overlay a phone-camera clip of the meter. Cut every retake |
| Team video, 60–120 s | Both of you on camera; use docs/TEAM_PITCH.md |
| Code repository | Public, or organisers added **by Dec 20** |
| Pitch deck | Drive PDF, "Anyone with link" |
| Anything else | Draft below; fill in the [ ] numbers |

**Draft for "Anything else" (≤1000 chars):**
```
No login needed. Install the APK, tap "Try with a sample bill" to see a real TGSPDCL bill checked line by line, offline.
Tested on 3 real meters and their bills (Telangana, Dec 2026). Bill X-ray recomputed every line against the TGSPDCL tariff: all 3 totals matched to the rupee, and it flagged one real item to ask the utility about (a fixed charge above the contracted load). OCR field accuracy: [ ]%. Meter display reading: [ ]/9. LED pulse count vs manual slow-motion count: [ ]% error. Truth Test with a [ ] W kettle: meter read [ ] W.
Works end to end: Bill X-ray, Meter Truth Test + creep test, 6-step high-bill investigation, complaint letter, English/Hindi. [ ] unit tests pass.
Not yet: voice assistant, news radar, tenant/solar modes (roadmap in deck). Tariffs: TGSPDCL, UPPCL, MSEDCL.
```

## Safety
Never open a sealed meter box or touch a meter. Look and film only. Only run the kettle test on a meter whose household agrees.
