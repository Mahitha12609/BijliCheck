# Feature Audit

Status: WORKS end-to-end / PARTIAL / MISSING. Verified against the merged tree.

| # | Feature | Status | Main file | What's missing |
|---|---|---|---|---|
| 1 | Meter Truth Test | WORKS | app/src/main/kotlin/TruthScreen.kt | — |
| 1b | Creep test (slow meter drift) | MISSING | — | No creep logic anywhere |
| 2 | Meter Replacement Audit | MISSING | — | No replacement-audit flow implemented |
| 3 | Bill X-ray | WORKS | billing/xray/src/main/kotlin/BillXray.kt | — |
| 4 | Prepaid Guard | MISSING | billing/prepaid (not built) | Module not in billing build |
| 5 | Disconnection rights | MISSING | billing/rights (not built) | Module not in billing build |
| 6 | Complaint Copilot | WORKS | app/src/main/kotlin/GuidedCase.kt | — |
| 7 | Usage log + trends + slab alert | WORKS | app/src/main/kotlin/HomeUsage.kt | — |
| 8 | Appliance X-ray | WORKS | app/src/main/kotlin/ApplianceLabel.kt | — |
| 9 | Saving plan | WORKS | billing/savings (built-in) | — |
| 10 | News radar | MISSING | — | No news feed component |
| 11 | Voice assistant (HI/EN) | MISSING | — | No TTS/SpeechRecognizer |
| 12 | Tenant/Solar/Family + power-cut diary | MISSING | — | Only tariff/savings tags reference them |
| — | Hindi UI | WORKS | app/src/main/res/values-hi/strings.xml | — |
| — | 6-step investigation | WORKS | app/src/main/kotlin/InvestigationScreen.kt | — |
| — | Offline | PARTIAL | local storage, CameraScreen.kt | FindPlace needs network |
| — | Delete-all | MISSING | RecordsScreen.kt | Per-record remove only |
| — | Sample data | WORKS | CameraScreen.kt (try_sample) | Device check pending |
| — | Release build | PARTIAL | submission/BijliCheck-release.apk | Signing not re-verified |

## Dead / demo screens & buttons
- `Removed unused` — none found: investigation now runs the real engine, no stub.
- FindPlace (place lookup) requires network — degrades offline.
- Prepaid Guard, Disconnection rights, News radar, Voice assistant, and the
  Tenant/Solar/Family modes have no entry points, so there are no dead buttons
  pointing at them (they are simply absent).