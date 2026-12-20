# Overnight Run Report — 2026-12-20

Plan: STEP 1,2,3 → 8,9 → 4,5,6,7 → repeat 8. Hard rules held: nothing
removed or hidden, real logic only, EN+HI strings everywhere, tests +
assembleDebug + PROGRESS_LOG + commit + push after every step.

| Step | Work | Result |
|---|---|---|
| 1 | Home redesign + guided bill flow | ✅ commit 583cb82 |
| 2 | Creep test (everything-off film) | ✅ 583cb82 |
| 3 | Settings delete-all-data | ✅ 583cb82 |
| 4 | Meter replacement audit | ✅ c15e091 |
| 5 | Prepaid guard + disconnection rights | ✅ 8b4b751 |
| 6 | Voice: Listen TTS + Ask-by-voice (EN/HI) | ✅ 4f18070 |
| 7 | Complaint copilot: PDF pack, ladder, 7-day reminder | ✅ 4f18070 |
| 8 | Rebuild submission APKs | ⚠️ see below |
| 9 | README, FEATURE_AUDIT, this report | ✅ |

## Tests (fresh full run, real exit code)
- App unit tests: 153 pass (15 classes, incl. VoiceTest 8 + EvidencePackTest 4)
- Billing JUnit: 7 pass; the 7 module check programs compile (they are `main`
  scripts, not JUnit — unchanged behaviour)
- `gradlew test assembleDebug` green; lint previously 0 errors

## Step 8 — release APK
- `submission/BijliCheck.apk` and `submission/BijliCheck-test.apk` rebuilt from
  everything (debug + instrumentation APK).
- `submission/BijliCheck-release.apk` **kept the earlier signed build**. The
  fresh `app-release-unsigned.apk` was NOT copied over it because re-signing
  needs the real keystore, which auto mode is not allowed to handle. The
  signed release therefore does not contain STEP 6–7; signing is the one step
  that needs a human.

## STEP 8–9 final (2026-12-20 evening)
- `README.md` rewritten: 2-minute try (install → sample → "Is my bill correct?"),
  the three questions, features, honest limits, tariffs (TGSPDCL, UPPCL, MSEDCL,
  AP), team (Mahitha, Vainateya). `docs/FEATURE_AUDIT.md` updated.
- Release APK built: `app/build/outputs/apk/release/app-release-unsigned.apk`,
  versionName 1.0-round2 (51,460,035 bytes, 2026-12-20 13:06, BUILD SUCCESSFUL).
- Signing still pending: the keystore + DPAPI password file live in a restricted
  directory outside the repo (see docs/APK_SECURITY_AUDIT.md), so the owner must
  run zipalign + apksigner and copy to submission/BijliCheck-release.apk. The
  earlier signed APK was left untouched.

## Open
- Sign the 1.0-round2 release (needs the keystore owner).
- Device testing (creep test, OCR, voice on real hardware) and sample demo.
