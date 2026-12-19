# Real-world test record | Round 2

**No field measurements supplied or performed in this audit.** Empty fields mean unmeasured. Copy a blank row per trial. Keep originals and consent separately on the team’s devices. Commit only anonymous summaries. [Device checklist](DEVICE_TEST_CHECKLIST.md) covers the fuller UI pass. [Readiness](TOP15_READINESS.md) identifies the APK.

| Build SHA-256 | Phone / Android | Locale | Date | Tester code | Offline verified | Consent recorded |
|---|---|---|---|---|---|---|
| | | | | | | |

## Efficient collection

1. Use two roles. A captures and operates the app. B independently transcribes ground truth before looking at the app. Use codes M01, B01, V01 and P01. Resolve disagreements from the original or document exclusion. Use the same approved local files for repeats.
2. Install the named APK on an Android 8+ test phone. Turn off Wi-Fi and mobile data before first launch. Run the sample and confirm 8 → 9 units/day, +48 and +36. Keep this smoke check separate from field totals.
3. In one visit per meter gather daylight, dim and enclosure views where safe, plus a steady LED clip. Schedule repeat visits for different times of day. Plan five distinct models and at least two independent shots per available lighting condition. Report missing combinations. Never open covers, touch wiring, disrupt essential equipment or attempt electrical measurements. Skip unsafe or inaccessible setups. Use ordinary permitted appliance operation and existing displayed voltage only.
4. In parallel review two adjacent consented bills per household and prepare deliberately altered copies or edited review fields. Preserve a clean control. Use the same cases for comprehension testing with consent. Record time, retries and failures, including rejected captures.
5. Before submission prioritise one complete real pair, a clean control, a planted error, one independent meter photo, one reviewed clip, a language check and the offline run. Label this a pilot if the full model and repeat targets are incomplete.

## A. Meter reading

Home → Meter photo. Compare the first suggestion before editing with the visible import kWh register, including decimal position. Record label serial separately. Count a blank on a human-readable display as a miss. Report unreadable ground truth separately. Exact rate = exact first reads / human-readable attempts. Also report blank rate and wrong nonblank rate. Proposal target ≥95% across 5+ models. Never use corrected entries as recognition successes.

| ID / model | Light / box / angle | Eye kWh | Raw app kWh | Serial correct | Exact / wrong / blank | Seconds / notes |
|---|---|---|---|---|---|---|
| | | | | | | |

## B. LED count and baseline

Meter test → record or import the original normal-speed clip. Count each pulse onset once by stepping through that same clip at reduced playback speed externally. Never import a retimed copy. Two observers reconcile counts. Record LED visibility, frame rate if known, motion, count and confidence. Try steady, handheld and no-visible-light conditions. For reference N > 0 compute 100 × abs(app − N) / N for each clip. Target ≤2%. Report maximum, count within target and abstentions over all clips. For N = 0 record false positives separately. A rejected clip is no numeric success. Uncertain footage must never lead to confirmed blinking.

| Clip / meter | LED visibility / motion | Seconds / fps | Reference | App / status | Error % or false pulses | Baseline message |
|---|---|---|---|---|---|---|
| | | | | | | |

## C. Known-load repeatability

Use the in-app safety instructions. Record meter imp/kWh, baseline and a stable heating load run with the same meter and appliance. Repeat morning, midday and evening, at least three valid pairs per combination. Include kettle, iron and heater only where safe and stable. Log cycling, voltage if displayed, unknown voltage, gaps and inconclusive attempts. Never bypass a thermostat. For an independent cross-check, W = 3,600,000 × (N − 1) / (imp per kWh × seconds between first and last onset), N ≥ 2. The nameplate is no calibrated reference.

| Pair / meter | Appliance / rated W,V | Time / displayed V | Constant / baseline | Load clip | App W / expected range | Verdict / rejection |
|---|---|---|---|---|---|---|
| | | | | | | |

Predeclared interpretation of “about 10%” is maximum absolute deviation from the group mean divided by that positive mean × 100. Report mean, deviation, range and valid/attempted. Separate varying loads and voltage conditions. Agreement with an authorised meter test is a different outcome.

## D. Bill extraction and discrepancy checks

Photograph or import a real bill. Before editing, compare dates, meter, utility, category, units, opening, closing, multiplier, load, charges and payable against a double-checked transcription. Normalise whitespace and equivalent dates or decimals only. Count missing required values as misses, record optional absent fields separately. Report correct / legible printed fields by field and utility plus bills with every required field correct. No promised OCR percentage for bills.

| Bill / utility / language | Field | Ground truth | First extraction | Correct / blank / wrong | Correction time |
|---|---|---|---|---|---|
| | | | | | |

Correct OCR first. Run the clean bill. On separate copies alter exactly one item each time, for example closing reading, billed units, payable total, category or arrears. Pre-register expected behaviour including questions for estimated bills, old dues or provisional tariffs. Keep manual edits distinct from OCR experiments. A hit must identify the intended discrepancy. Report detected / planted, missed cases and false accusations / clean controls. Proposal target every planted error caught. Record unsupported cases in the denominator and explain them.

| Case / control | Single edit | Expected issue / severity | Observed wording | Hit / miss / false alarm | Evidence ID |
|---|---|---|---|---|---|
| | | | | | |

## E. History and household information

Use matching adjacent periods, compute days and units/day independently, then test a different serial, absent serial, different utility, overlapping period and declined account confirmation. Try a conflicting reading, excluded photo, earlier meter test outside the dates and unclear baseline. Require zero unrelated comparisons or exhibits. Confirm no complaint prompt for a correct longer bill alone. Save one appliance, restart, reuse explicitly, change hours, replace and delete it. Verify a different meter never sees it. An estimated load must never be added again to observed use.

| Pair / variant | Expected daily rates / eligible evidence | Actual rates / exhibits | Household estimate | Action | Pass / defect |
|---|---|---|---|---|---|
| | | | | | |

## F. Understanding and offline operation

Give at least five non-engineers including older readers the Hindi flow. Ask without prompting “What changed?”, “What is still uncertain?” and “What would you do next?” Score each against a written answer key. A pass requires all three, no false certainty and no coaching. Record exact counts and assistance. Repeat in English separately. Do not count team members as participants.

| Participant code | Language / case | Cause | Uncertainty | Action | Help / minutes | Pass |
|---|---|---|---|---|---|---|
| | | | | | | |

With airplane mode on, verify cold start, local gallery, camera OCR, corrected bill, screening, investigation, saved records after restart, letter preview and local PDF. Cancel external sharing. Re-test denial, corrupt files, enlarged text and Hindi. Record every failed step. Use a separate profile for connected instrumentation.

| Device | Network state | Step | Expected | Actual | Time | Retest |
|---|---|---|---|---|---|---|
| | | | | | | |

## Decision record

| Metric | Numerator / denominator | Result | Limitations / reviewer |
|---|---|---|---|
| Meter exact and model coverage | | | |
| Pulse count within target / rejected | | | |
| Repeatability by appliance | | | |
| Extraction and planted errors / clean false alarms | | | |
| Unrelated evidence / attempted joins | | | |
| Hindi teach-back and offline tasks | | | |

Do not run the proposed month of prepaid messages in this APK. The module is excluded. For later impact work, separately track official-test agreement, documented refunds, measured savings adjusted for days and usage, comparable complaint resolution with and without evidence, and weekly returning households with consent. Never infer impact from a forecast.
