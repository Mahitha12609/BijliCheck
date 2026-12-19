# Questions for the team

**What problem does it solve?** A household can separate extra billing days, a higher usage rate, old dues and possible discrepancies. The next step may be checking a receipt, verifying a reading or measuring daily usage. There is no need to log in or pay through the app.

**Is the sample scripted?** The dates, readings, amounts and heater inputs are fictional. The production engine computes 6 × 8 + 36 × (9 − 8) = 84 kWh. A regression test changes the current units to 288 and verifies the rate effect falls to zero. The heater is one plausible explanation. Its rated watts and runtime cannot prove actual consumption.

**Why Android?** CameraX captures images and silent video. Bundled Latin ML Kit reads labels and bill text. A separate segment reader checks digit geometry and the kWh indicator. The Android picker supports local media. No additional sensor, server or cloud model is required.

**What if recognition fails?** Check suggestions against the source. Retake, import a clearer file or type confirmed values. A reading entered by hand is stored separately. It can inform an investigation but cannot become a photograph, forecast input or automatic complaint exhibit. We have no field accuracy percentage.

**What about a moving phone?** The code compares brightness over time and separately searches for short red flashes. Gaps, motion or inconsistent timing can defeat detection. A baseline needs reliable timing to support blinking. Compare the loaded film with the expected power range accounting for background draw, voltage and appliance tolerance. The test cannot prove theft, tampering or certified accuracy.

**Can it check any bill?** It checks supported domestic bills, meter arithmetic, item totals where details allow, and selected charges for eligible periods. Maharashtra includes a published-rate conflict for the 301–500 range. UP effective dates and Andhra rates remain provisional. Ask the utility to confirm. This build does not independently validate every tax, adjustment or subsidy. See [billing research](billing/). New regions require dated official orders, category mapping and validated fixtures.

**How do you keep accounts separate?** The guided comparison requires a known matching serial, utility, non-overlapping dates and user confirmation of the consumer account. There is no independent account lookup. Avoid replacement meters, register changes and unknown multipliers. Tests must match the bill serial and period. Missing evidence limits the conclusions.

**What is saved?** Private files store approved media and records. Typed observations appear in Records. An optional saved appliance stores name, watts and current hours per meter and utility. Use, edit or delete it in step four. Other answers and findings are temporary. Reopen saved inputs to recalculate. The app requests no internet access. Android backup is disabled. There is no separate PIN or app-level encryption. Media can contain metadata. Location on tests is optional. Protect the phone and review any evidence before printing or sharing.

**Can it file my case?** You choose points and photos, edit the letter and use Android printing for PDF. Videos can be referenced. Text sharing opens another app. The utility receives nothing automatically.

**Does Hindi support include OCR?** The interface, findings and letter options include Hindi. Recognition targets Latin text. Confirm printed values manually. There is no voice assistant or general regional-script OCR.

**How was this verified?** See the [build report](FINAL_INTEGRATION_REPORT.md) for the exact APK and counts. Automated fixtures exercise calculations and failure cases. Device tests compiled. No physical run, formal usability trial or representative accuracy benchmark is established here.

**Why this APK size?** This is a debug build with bundled recognition and native libraries. Offline operation is the reason for bundling. No size or speed claims about a future release build.

**What comes next?** Validate on diverse phones, bills and meters, test with Hindi and English readers, and verify rate changes against official effective dates. Pricing, partnerships and national coverage are undecided.
