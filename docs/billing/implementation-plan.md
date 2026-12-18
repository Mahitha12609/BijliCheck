# Billing implementation plan

The branch contains requirements and domestic reference data. Android integration is pending.

## Source and scope

The authoritative product specification is `BijliCheck FINAL.pdf` at the repository root. Relevant sections are Bill X-ray and Prepaid Guard (pages 5–6), rights checks and Complaint Copilot (page 6), usage and saving plans (page 6), Rules and News Radar (page 6), architecture and privacy (pages 11–13), and prototype validation and limits (pages 13–16).

This branch owns eight modules: Bill X-ray, the UPPCL/MSEDCL tariff engine, Prepaid Guard, Disconnection Rights Check, usage trends and forecasting, Personalised Saving Plan, Complaint Copilot/PDF export, and Rules and News Radar. Meter recognition, LED measurement, and appliance recognition are integration dependencies, not implementations owned here.

All feature implementation belongs on `feature/billing`. Do not create a separate Android application or change `main`. The shared Android architecture and interfaces will be supplied by the project owner. Model descriptions below are conceptual requirements, not a replacement for those interfaces.

## Completion rules

- Implement the behavior, exercise it with meaningful automated tests, and validate the integrated Android journey before marking a module complete.
- A document, mock screen, synthetic fixture, or language-model response does not establish working functionality.
- Use deterministic arithmetic and versioned rules for financial decisions. AI may extract or explain information, but must not invent charges or override calculated findings.
- Preserve unknown, incomplete, stale, unsupported, and conflicting inputs as explicit states. Do not turn them into a passing verification.
- A mismatch is evidence to investigate, not proof of wrongdoing. Show the exact compared values and their provenance.
- Begin with a verified domestic category for each utility, then explicitly track additional categories and exceptions. Do not label a utility fully supported while relevant rules remain unsupported.

## Ordered delivery milestones

| ID | Deliverable | Dependencies | Evidence required to finish |
| --- | --- | --- | --- |
| B01 | Requirements, acceptance catalog, sample-data inventory | Proposal | Every module mapped to observable behavior and negative cases |
| B02 | Official-source register and supported-rule coverage | Official tariff orders, regulations, clarifications | Sources reviewed; effective dates and category scope captured; unresolved interpretations documented |
| B03 | Shared-project integration contract | Common Android base and interfaces | Agreed ownership for storage, OCR, notifications, background work, navigation, evidence, and localisation |
| B04 | Tariff engine | B02, B03 | Independent expected totals, boundary tests, rule-selection tests, reproducible itemised calculations |
| B05 | Manual Bill X-ray vertical slice | B04 and shared storage/UI | Enter, verify, explain, save, and reopen a bill; all planted supported errors detected |
| B06 | Photo/PDF/message bill ingestion | B05 and extraction interfaces | Supported real documents parsed; uncertain values reviewed; provenance retained |
| B07 | Prepaid reconciliation and forecasts | B04, transaction input interfaces | Replayed transaction history reconciles; seeded mismatches detected without duplicate alerts |
| B08 | Disconnection rights checks | B02, account/event data | Dated jurisdictional cases produce source-backed findings or explicit inability to verify |
| B09 | Usage trends and forecasts | Validated readings, B04 | Missing/irregular data handled; historical forecast evaluation recorded |
| B10 | Personalised saving plans | B09, appliance inputs, B04 | Reproducible scenario savings with assumptions and applicable tariffs |
| B11 | Complaint drafts and PDFs | Findings/evidence interfaces | Editable bilingual drafts, selected evidence, readable export, reference/reminder lifecycle |
| B12 | Rules and News Radar | Approved source ingestion, background work | Relevant dated updates, deduplication, offline cache, reviewed rule activation |
| B13 | Integrated release validation | B04–B12 | Build/checks pass; device journeys exercised; supported scope and known limits documented |

B02 can proceed before the Android base exists. B03 is a real integration dependency; do not guess production package names, create a competing database, or scaffold another application to bypass it. B12 can share source-ingestion groundwork with B02 but must not silently change the active rule set.

## Shared information requirements

| Concept | Minimum information needed |
| --- | --- |
| Consumer account | Account ID, state, distribution utility/licensee, tariff category/subcategory, sanctioned load and unit, prepaid/postpaid type, meter identity, user-confirmed settings |
| Meter reading | Account/meter ID, timestamp and timezone, cumulative value and unit, import/export register, applicable multiplier, source evidence, extraction confidence and confirmation status |
| Bill | Account, billing interval, reading dates and values, actual/estimated indicator, billed units, itemised charges/credits, arrears/payments, payable total, document reference |
| Tariff version | Rule ID, jurisdiction/utility/category, effective interval, official source and relevant clause, structured parameters, rounding/proration policy, review/coverage status |
| Finding | Check ID, outcome, severity, observed/expected values, calculation/rule reference, evidence IDs, missing inputs, user-facing explanation |
| Prepaid transaction | Account, event time and received time, provider/reference ID where available, type, amount, balance if present, source, reconciliation state |
| Evidence | Local reference, type, capture/import time, associated account/event, integrity metadata, sharing selection |
| Forecast | As-of time, input interval, observed versus estimated inputs, method/version, assumptions, range and data sufficiency |
| Complaint | Editable content, selected evidence/findings, recipient route, draft/export state, reference number, dates and reminders |
| Radar item | Source URL/type, title, publication/fetch dates, affected jurisdiction/category, effective date if established, verified rule linkage |

Money requires exact decimal arithmetic or explicitly scaled integer amounts, never binary floating-point billing arithmetic. Rounding must follow each verified rule and be recorded at the correct calculation stage. Store timestamps with timezone information; billing dates must retain their local-calendar meaning. Avoid conflating kW, kVA, kWh, and currency.

## Integration decisions to resolve with the base project

1. Shared package/module structure, dependency injection, build versions, and test framework.
2. Ownership of account/reading storage, schema migrations, repositories, and deletion.
3. OCR/import contract: raw extraction, confidence, source location, correction, cancellation, and failure states.
4. Transaction input permissions and permitted notification/message ingestion; manual import must remain available.
5. Evidence storage, URI access lifetime, export/share mechanism, and retention.
6. Background scheduling, notification preferences, locale, and Hindi font support.
7. Network/source ingestion and optional model inference contracts. Personal documents remain local by default; optional remote processing must be explicit and consistent with the privacy specification.

## Definition of release readiness

- Supported utility/category/date coverage is visible and documented.
- Every critical acceptance case passes; real-bill calculations are independently checked.
- No test fixtures or sample rates can be selected as production tariffs.
- Offline manual entry, saved results, and cached calculations work; stale network-dependent information is labelled.
- Permission denial, cancellation, malformed documents, insufficient data, and unsupported rules have usable outcomes.
- Hindi/English results and multi-page PDFs are inspected on representative devices.
- No complaint is automatically sent. Users review content and evidence before sharing/submitting.
- Deletion removes associated local personal records/evidence and cancels associated work, according to the shared project's retention design.
- Build, unit/integration checks, device validation, known limitations, and sample-data provenance are recorded.

## Current progress

- B01: requirements and synthetic acceptance design prepared; real sample collection remains outstanding.
- B02 covers FY 2026–27 domestic reference rates and nonpayment checks for UP state distributors and MSEDCL. [Tariffs](reference/tariffs.json) and [rights](reference/rights.json) cite [source IDs](reference/sources.json). Run `python docs/billing/reference/check.py` from the repo root for offline checks.
- UP26 §12.1.2 requires publication evidence before assigning a start date. MH26 p. 95 lists ₹16.64/kWh for units 301–500 while energy and wheeling sum to ₹16.63. Hold affected totals pending clarification. Keep historical FAQs separate from binding rules.
- B03–B13 remain open. The checks cover reference data only. Full bills still need period adjustments, applicable taxes, verified examples and integration.
- No Android build exists in this checkout. Runtime success cannot yet be claimed.
