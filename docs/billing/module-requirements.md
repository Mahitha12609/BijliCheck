# Module behavior requirements

Source: original `BijliCheck FINAL.pdf`. Implementation details here operationalise the proposal; official tariffs and legal rules must be verified separately. Numerical examples in the proposal are illustrations, not production parameters.

## 1. Bill X-ray and discrepancy detection

Inputs: confirmed account settings, bill image/PDF or supported message text, extracted/entered line items, and independent readings where available.

Required behavior:
- Start with manual entry and correction, then add extraction adapters; never require working OCR to verify a manually entered bill.
- Explain units, energy charges, fixed charges, duties, arrears, credits and totals in English/Hindi.
- Check reading arithmetic, multiplier, billed consumption, tariff/category compatibility, bill period, supported charge lines, totals and prior dues when evidence exists.
- Compare an independent photo reading only when meter/register and timing support a valid comparison. A different-date reading cannot be treated as an exact contradiction.
- Expose estimated/average billing and uncertain fields. Do not classify all estimates or arrears as erroneous.
- Save the reviewed inputs, result, tariff version and evidence so a historical result is reproducible.

Output: itemised expected/observed comparison and findings with verified, discrepancy, needs-review, or unsupported outcomes. Avoid a global 'bill correct' result if material checks could not run.

## 2. Tariff engine: UPPCL and MSEDCL

Inputs: licensee/category, load and unit, service type, billing interval, consumption/registers, applicable account attributes and verified tariff rules.

Required behavior:
- Resolve rules by actual jurisdiction/licensee/category and effective date; do not assume a state-wide brand identifies every applicable tariff.
- Support slab structure, fixed/demand charges, applicable adjustments, duties, rebates/subsidies, minimum charges and rounding as dictated by the verified supported tariff.
- Treat proration, category thresholds and tariff changes inside a bill period according to official rules. If the rule or required interval data is missing, return an incomplete calculation.
- Keep account arrears, payments, late fees and current-period charges distinguishable.
- Return a trace explaining inputs, rate selections, intermediate quantities, rounding, rule citations and totals.
- Version tariff data; new rules must not silently rewrite a historical verification.

Output: reproducible itemised calculation plus coverage/unsupported conditions. Use no guessed live rates.

## 3. Prepaid Guard

Inputs: opening balance, dated recharges and deductions, credit confirmations, readings, account/rules and source evidence.

Required behavior:
- Ingest supported notifications/messages through the common app contract, with manual entry/import fallback.
- Separate recharge payment evidence from utility credit confirmation. Track pending credit without immediately claiming a failed recharge.
- Reconcile opening balance + credits - deductions = closing balance for a matched interval.
- Deduplicate repeated source events without collapsing distinct same-amount transactions.
- Compare deductions to expected consumption charges only when timing, tariff and non-energy charges are sufficiently known.
- Forecast time to balance exhaustion using adequate history and show uncertainty and data freshness.
- Maintain actionable pending/matched/disputed states and avoid repeated alerts for the same unresolved event.

## 4. Disconnection Rights Check

Inputs: utility/state, account type, event timestamp, balance where relevant, notices, relevant calendar and verified rules.

Required behavior:
- Evaluate only published, reviewed rules applicable to the event date and account.
- Handle grace periods, notices and protected dates/times only where verified rules establish them.
- Distinguish a reported disconnection from a probable general outage; charging-state loss alone does not establish utility disconnection.
- Return possible violation, no violation identified under evaluated rules, or unable to verify, with reasoning and source clauses.
- Offer findings/evidence to Complaint Copilot. Do not hardcode the proposal's illustrative state protections as current law.

## 5. Usage trends and forecasting

Inputs: timestamped readings with meter/register identity and replacement/reset events.

Required behavior:
- Calculate interval usage and average daily usage for irregular reading intervals.
- Separate measured interval totals from estimated allocation to calendar days/weeks/months.
- Handle duplicate timestamps, corrections, resets, replacement, missing values and implausible decreases.
- Show daily/weekly/monthly trends and comparisons only when available data supports them.
- Forecast month-end consumption/cost and applicable slab transitions with an explicit method, horizon and uncertainty.
- Validate forecasts using withheld historical data; document error and minimum data requirements before claiming reliability.

## 6. Personalised Saving Plan

Inputs: valid usage history, supported tariff, household/appliance ratings and runtime entered by the user or provided by another module.

Required behavior:
- Rank actionable scenarios by estimated savings, identifying assumptions and input confidence.
- Compute monetary savings as a baseline-versus-scenario tariff calculation, including nonlinear slab effects.
- Avoid attributing whole-home consumption to individual appliances without supporting measurements/inputs.
- Only recommend time shifts when time-of-day rules and relevant data exist; moving use does not automatically save energy.
- Avoid double-counting overlapping recommendations or presenting their simple sum as guaranteed savings.
- Support missing appliance/history data with an explicit insufficient-data state rather than fabricated personalisation.

## 7. Complaint Copilot and PDF export

Inputs: user-reviewed findings, selected evidence, account/recipient details, language and applicable escalation information.

Required behavior:
- Generate editable factual drafts; templates can provide a working baseline before optional model integration.
- Include the issue, relevant dates/amounts, requested correction and evidence references without invented events or legal claims.
- Let the user exclude personal details/evidence, preview, edit and export before sharing.
- Produce readable multi-page English/Hindi PDFs with itemised comparisons and selected attachments or an explicit attachment manifest.
- Track reference numbers, status and appropriate deadlines/reminders without implying an exported PDF was submitted.
- Verify escalation contacts/rules before using them. Submission requires deliberate user action.

## 8. Rules and News Radar

Inputs: reviewed source list, account jurisdiction/category, official publications and selected news feeds/pages.

Required behavior:
- Display relevant tariff changes, schemes and consumer-rule updates with publication/fetch dates and direct source links.
- Distinguish official rules, reported news and unverified interpretations; preserve effective dates separately from publication dates.
- Deduplicate syndicated/repeated items and flag corrections or superseded rules.
- Cache results, show last successful refresh and tolerate source/network failure without presenting old data as current.
- Summaries must preserve scope, exceptions and uncertainty; no invented updates when sources are unavailable.
- Stage candidate tariff/rule updates for validation and tests before activation. News text must never directly mutate billing calculations.
