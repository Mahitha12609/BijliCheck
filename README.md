# BijliCheck

**Is my electricity bill correct, is my meter running fast, and why is my bill high?** A phone app that reads a bill photo and a meter, compares them with the tariff, and answers in plain English or Hindi — entirely offline.

## Try it in 2 minutes

1. **Install** `submission/BijliCheck-release.apk` on an Android 8.0+ phone (check the [APK audit and fingerprint](docs/APK_SECURITY_AUDIT.md) first; keep security protections enabled, and preserve app records if a debug build is installed — release and debug use different signing keys).
2. Open the app and tap **try a sample**.
3. On the Home screen tap **"Is my bill correct?"** and follow it through: the sample is a fictional bill and meter that produce a guided result, with a new question about the result's wording.

For your own case, photograph a real bill (the app auto-detects the utility, the units, readings, billing days and total — you edit only the fields it is unsure about), then photograph the meter. Everything stays on the phone.

## The three questions

1. **Is my bill correct?** Photo of a bill → "Is this right?" with only the unsure fields highlighted → photo of the meter (skippable). The result is one of: *wrong* (today's reading is below the billed closing reading — the bill counted units not yet used), *ask the utility* (the billed daily average is more than 1.5× your actual use — a question, never a verdict), or *agrees*. A reading-day reminder (bill date + 30 days) prompts you to photograph the meter so the next bill gets an exact ±1-day match.
2. **Is my meter running fast?** Point the camera at an appliance label (or type its watts), film the meter LED for 60 seconds, and the blink pace is turned into watts versus the label: **Accurate**, **Test again**, or **Running fast — request an official test** with a ready complaint letter. A two-stage creep test is the second option: with the main switch ON, blinks mean power is still flowing; with the main switch OFF, any blink means the meter itself is faulty.
3. **Why is my bill high?** This bill plus the previous one (or a saved bill): units per day in both months, cycle length, slab jump, tariff change and what changed at home, then a plain answer and the top three saving tips.

A small **More** menu keeps everything else: records and saved readings, units used, appliances, savings, prepaid guard, meter replacement audit, voice, settings and the sample.

## What else the app does

- **Meter test** films the LED with everything off, then with one known appliance on; the result says how far off the meter must be before the test would notice — a screening, not a certificate.
- **Bill X-ray** checks the charge sum, units against readings, and the domestic tariffs of **TGSPDCL, UPPCL, MSEDCL and the Andhra Pradesh companies**. Charges are compared with the tariff only when the bill covers exactly one month. Billed readings are compared with your saved meter photos.
- **Records** keeps meter photos (ML Kit reads the label; a seven-segment reader reads the kWh display), usage trends with an honest "no estimate" when a reading does not fit, and a per-meter appliance ledger.
- **Voice** reads results aloud and answers spoken questions from saved data (on-device speech recognition).
- **Complaint copilot** packs bills, meter tests and letters into one PDF and shows the escalation ladder (1912 → utility office → CGRF → Ombudsman) with a 7-day reminder.
- **Prepaid guard and disconnection rights** check pasted SMS history against the published rules.
- English and Hindi everywhere; no "Step x of N" headings; every result screen shows a big verdict, two or three plain lines, one primary button and collapsed details.

## Honest limits

- TGSPDCL, UPPCL, MSEDCL and AP are the supported tariffs; UP effective dates and Andhra rates remain provisional, so differences there are questions, never errors. Bill text is read in English only.
- The meter test and creep test are screening checks, not certificates; a request for an official test needs the utility.
- The reading-day reminder needs notification permission on Android 13+.
- Private photos and videos keep their location metadata; the app reads only what you photograph or choose from the gallery, and has no internet permission.
- On-device checks still pending: real OCR accuracy, pulse counting, screen layouts, printing, accessibility and a hardware sample run.

## Build, test and team

JDK 17, Android SDK 35, Gradle 8.9 wrapper. From the repository root on Windows:

```powershell
.\gradlew.bat :billing:test :app:testDebugUnitTest :app:assembleDebug
```

164 app unit tests (16 classes, including the meter-vs-bill rules) and 7 billing tests pass; lint reports 0 errors. Release is versionName 1.0-round2, built unsigned by Gradle and signed with a key stored outside this repository.

**Team:** Mahitha and Vainateya.

- [APK security audit](docs/APK_SECURITY_AUDIT.md) · [Feature audit](docs/FEATURE_AUDIT.md)
- [Final integration report](docs/FINAL_INTEGRATION_REPORT.md) · [Phone test checklist](docs/DEVICE_TEST_CHECKLIST.md)
- [Demo guide](docs/DEMO_GUIDE.md) · [Progress log](docs/PROGRESS_LOG.md) · [Contribution history](CONTRIBUTIONS.md)
