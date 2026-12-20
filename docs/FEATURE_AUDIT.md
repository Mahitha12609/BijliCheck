# Feature Audit

Status: WORKS end-to-end / PARTIAL / MISSING. Verified against the merged tree.

| # | Feature | Status | Main file | What's missing |
|---|---|---|---|---|
| 1 | Meter Truth Test | WORKS | app/src/main/kotlin/TruthScreen.kt | — |
| 1b | Creep test (two-stage: main ON then OFF) | WORKS | app/src/main/kotlin/TruthScreen.kt | Device check pending |
| 1c | Meter-vs-bill rules (WRONG/ASK/AGREE) | WORKS | app/src/main/kotlin/MeterVsBill.kt | 11 unit tests; device check pending |
| 1d | Reading-day reminder (bill + 30 days) | WORKS | app/src/main/kotlin/EvidencePack.kt | Notification permission on 13+ |
| 1e | Official-test request letter | WORKS | app/src/main/kotlin/TruthScreen.kt → Records | — |
| 2 | Meter Replacement Audit | WORKS | app/src/main/kotlin/ReplacementScreen.kt | — |
| 3 | Bill X-ray | WORKS | billing/xray/src/main/kotlin/BillXray.kt | — |
| 4 | Prepaid Guard | WORKS | app/src/main/kotlin/PrepaidScreen.kt | Pasted SMS only (no READ_SMS) |
| 5 | Disconnection rights | WORKS | billing/rights/src/main/kotlin/Rights.kt | UP licensees only |
| 6 | Complaint Copilot | WORKS | app/src/main/kotlin/CopilotScreen.kt | — |
| 7 | Usage log + trends + slab alert | WORKS | app/src/main/kotlin/HomeUsage.kt | — |
| 8 | Appliance X-ray | WORKS | app/src/main/kotlin/ApplianceLabel.kt | — |
| 9 | Saving plan | WORKS | billing/savings (built-in) | — |
| 10 | News radar | MISSING | — | Dropped: needs network |
| 11 | Voice assistant (HI/EN) | WORKS | app/src/main/kotlin/Voice.kt | On-device only |
| 12 | Tenant/Solar/Family + power-cut diary | PARTIAL | app/src/main/kotlin/PrepaidScreen.kt | Cut diary done; tenant/solar/family not built |
| — | Hindi UI | WORKS | app/src/main/res/values-hi/strings.xml | — |
| — | 6-step investigation | WORKS | app/src/main/kotlin/InvestigationScreen.kt | — |
| — | Home: 3 question cards + More menu | WORKS | app/src/main/kotlin/CameraScreen.kt | — |
| — | Q3 top-3 saving tips | WORKS | app/src/main/kotlin/InvestigationScreen.kt | — |
| — | Offline | PARTIAL | local storage, CameraScreen.kt | FindPlace needs network |
| — | Delete-all | WORKS | Settings (wipe all app data) | — |
| — | Sample data | WORKS | CameraScreen.kt (try_sample) | Device check pending |
| — | Release build | PARTIAL | submission/BijliCheck-release.apk | Signed by user; unsigned rebuild only |

## Notes
- Prepaid Guard and Disconnection rights are built into the billing module and wired in the app.
- Speech (TTS + recognizer) runs entirely on the device; a graceful note shows where it is unavailable.
- The evidence-pack PDF is written to the app's cache and shared only with the app the user picks.
- Tenant, solar and family modes remain unbuilt; there are no dead buttons pointing at them.
