# Acceptance catalog and sample-data inventory

Status: test specifications, not executable tests or passing results. All cases below are NOT RUN. Bind these IDs to tests after the shared project/framework is provided.

## Synthetic calculation fixture S1

This deliberately invented tariff exists only for arithmetic tests. It is neither UPPCL nor MSEDCL and must never be shipped as a selectable production tariff.

- Currency: INR; progressive slabs for one complete test period.
- First 100 kWh at 2.00/kWh; next 100 kWh at 3.00/kWh; remaining kWh at 5.00/kWh.
- Fixed charge: 50.00. Duty: 5% of energy charge only.
- No proration, subsidy, adjustment, minimum charge, or intermediate rounding. Round final amount half-up to two decimal places.

Independent expected values:

| Usage kWh | Energy | Fixed | Duty | Total |
| ---: | ---: | ---: | ---: | ---: |
| 0 | 0.00 | 50.00 | 0.00 | 50.00 |
| 100 | 200.00 | 50.00 | 10.00 | 260.00 |
| 150 | 350.00 | 50.00 | 17.50 | 417.50 |
| 200 | 500.00 | 50.00 | 25.00 | 575.00 |
| 250 | 750.00 | 50.00 | 37.50 | 837.50 |

## Tariff engine

| ID | Scenario | Required outcome |
| --- | --- | --- |
| TAR-01 | S1 at each listed usage | Exact listed components and totals |
| TAR-02 | Just below/at/above each slab threshold | Correct marginal rate, no discontinuous whole-bill repricing |
| TAR-03 | Negative consumption or incompatible load unit | Validation error; no plausible-looking total |
| TAR-04 | Unknown category/date or unreviewed rule | Unsupported result; no fallback to an unrelated tariff |
| TAR-05 | Period crosses a rule change with insufficient allocation data | Incomplete result, stating what data/rule is missing |
| TAR-06 | Independently verified real UPPCL and MSEDCL examples | Exact results within documented official rounding rules |
| TAR-07 | Reopen an old bill after a tariff update | Original result/rule version retained; explicit recheck creates a distinguishable result |
| TAR-08 | Missing required duty/adjustment/subsidy applicability | Partial result; never a fully verified final amount |

## Bill X-ray

| ID | Scenario | Required outcome |
| --- | --- | --- |
| BILL-01 | S1 readings 1000→1150, multiplier 1, total 417.50 | 150 kWh and no discrepancy for supported fixture checks |
| BILL-02 | Same readings but 180 billed kWh | Reading-derived discrepancy of 30 kWh |
| BILL-03 | 150 kWh but energy line 400.00 instead of 350.00 | Energy-charge difference 50.00; separate tax/total effects |
| BILL-04 | Low-confidence extracted digit subsequently corrected | Review required; calculations use confirmed value and retain source/correction |
| BILL-05 | Independent reading is from another date/meter/register | No exact-reading mismatch assertion |
| BILL-06 | Estimated bill or arrears without supporting ledger | Clearly explained status; no automatic accusation of an error |
| BILL-07 | Corrupt/password-protected PDF or cancelled import | Recoverable failure; manual entry remains available |
| BILL-08 | Long billing period, wrong confirmed category or multiplier | Correct applicable rule/check, or explicit unsupported state |

## Prepaid Guard

| ID | Scenario | Required outcome |
| --- | --- | --- |
| PRE-01 | Opening 500, credit 200, deduction 120, closing 580 | Reconciled |
| PRE-02 | Same events, reported closing 550 | Unexplained balance difference of 30 |
| PRE-03 | Duplicate delivery of same referenced credit | Count once; two distinct references of same amount count twice |
| PRE-04 | Bank payment present, utility credit absent | Pending/unconfirmed recharge with evidence; late credit resolves it |
| PRE-05 | Deduction includes an identified fixed charge | Separate charge components; do not label the entire deduction excess energy cost |
| PRE-06 | Missing/out-of-order messages or period mismatch | Incomplete reconciliation until evidence supports matching |
| PRE-07 | Stable observed spend 20/day, balance 100 | Central forecast about 5 days, with stated assumptions; zero/insufficient spend handled explicitly |

## Disconnection rights

| ID | Scenario | Required outcome |
| --- | --- | --- |
| RIGHTS-01 | Verified applicable rule and independently authored violating/nonviolating events | Expected source-backed outcome for each event |
| RIGHTS-02 | Unknown state/category, expired rule, or missing notice information | Unable to verify affected checks |
| RIGHTS-03 | Event around midnight, holiday boundary or rule effective-date boundary | Evaluate correct local date and rule version |
| RIGHTS-04 | Only charger disconnect or probable area outage recorded | Do not assert an unlawful utility disconnection |

## Usage and forecasting

| ID | Scenario | Required outcome |
| --- | --- | --- |
| USE-01 | Readings 1000 and 1060 exactly 3 days apart | Measured interval 60 kWh; average 20 kWh/day, not measured daily values |
| USE-02 | Counter falls after replacement/reset | No negative consumption; require valid transition evidence |
| USE-03 | Duplicate/conflicting readings or long gaps | Resolve/flag conflicts and label estimated allocations |
| USE-04 | Insufficient history or changed usage pattern | No false precision; visible limitation/uncertainty |
| USE-05 | Historical forecast backtest | Record prediction error and baseline comparison; no future-data leakage |

## Personalised saving plan

| ID | Scenario | Required outcome |
| --- | --- | --- |
| SAVE-01 | S1 baseline 150 kWh, scenario 140 kWh | Baseline 417.50, scenario 386.00, saving 31.50 |
| SAVE-02 | Runtime/rating absent | No fabricated appliance consumption or rupee saving |
| SAVE-03 | Shift usage under flat-rate tariff | No tariff-based savings claimed merely from shifting time |
| SAVE-04 | Two recommendations reduce the same appliance runtime | Combined estimate recalculated; overlapping savings not simply added |

## Complaint/PDF

| ID | Scenario | Required outcome |
| --- | --- | --- |
| COMP-01 | Draft from BILL-02 and selected evidence | Correct dates/values and requested action; no invented facts |
| COMP-02 | User edits draft and removes an attachment | Preview and export reflect edits and selection |
| COMP-03 | Long English/Hindi complaint, tables, images | Readable multi-page PDF, proper glyphs, no clipped or missing content |
| COMP-04 | Export without submission | Status remains exported/draft; no message sent or submission reference invented |
| COMP-05 | Actual reference entered, reminder changed/cancelled | Persist correct lifecycle; no stale reminders |

## Rules/news and cross-module checks

| ID | Scenario | Required outcome |
| --- | --- | --- |
| RADAR-01 | Same story from multiple sources | Deduplicated presentation with preserved sources |
| RADAR-02 | News reports an unverified tariff change | Display as reporting; active calculator rules unchanged |
| RADAR-03 | Network failure or cached old results | Cached content labelled with last refresh; no invented freshness |
| RADAR-04 | Superseded rule or irrelevant utility/category | Correct scope/supersession filtering |
| INT-01 | Offline bill entry → verify → save → reopen → PDF | Complete journey with available reviewed local tariff data |
| INT-02 | Permission denied for notifications/camera | Manual workflow remains usable |
| INT-03 | Delete account and its associated local data | Associated records/evidence/work removed according to shared ownership contract |
| INT-04 | Switch accounts while analysing/importing | No cross-account data or evidence contamination |

## Real-data inventory still required

| Dataset | Required coverage | Handling |
| --- | --- | --- |
| UPPCL and MSEDCL bills | Selected domestic categories, slab boundaries, long periods, adjustments, arrears, estimated readings | Obtain consent; redact identity/account/address/payment data from development fixtures |
| Official tariff sources | Relevant orders, schedules, amendments and effective dates | Store source URL, issuer, clause/page, retrieval date, version and review state |
| Prepaid history | A replayable month of recharges, credits, deductions, balances; delays and duplicates | Redact sender/account/transaction identifiers consistently so reconciliation remains testable |
| Independent readings | Timestamped records including gaps and meter replacement | Preserve units/register identity and test provenance |
| Rights sources | Applicable disconnection/noticing rules and necessary calendars | Verify jurisdiction/date; do not substitute news summaries for rules |
| Complaint evidence | Redacted bills, findings and image attachments | Use synthetic identities; validate Hindi and English export |

Keep private household documents out of Git. Use redacted or synthetic committed fixtures. The proposal's goals of catching every planted bill error and every replayed mismatch are test-set acceptance goals, not evidence of universal detection accuracy.
