# Physical phone test record

**Status at handoff — unrun.** Use the exact [reported APK](FINAL_INTEGRATION_REPORT.md). Leave boxes empty until observed. Record phone, Android version, storage free, screen size, font size, locale, APK hash, tester and time. Use a test profile and consented local fixtures. Protect existing records. Do not clear another person's app data.

## Blocking checks before demonstration

- [ ] Check the [signed release](APK_SECURITY_AUDIT.md) and test submission/BijliCheck-release.apk on a clean phone with normal protections enabled. Stop and record any warning. Verify launcher name, meter icon, portrait home, no immediate camera prompt. Record cold start time.
- [ ] Disable Wi-Fi and mobile data. On a profile with no records, complete **Try a sample investigation**. Check the fictional banner, 240/30 → 324/36, 8 → 9 per day, +48 and +36, total +84. Confirm a seven-day action. Return home. Records unchanged, no sample complaint.
- [ ] Repeat after altering the heater hours. Verify the estimate changes and the bill totals stay fixed. Check Back from each step. Recreate the activity, then continue. A force-stop can discard the session.
- [ ] Open **Investigate high bill** on empty history. Exercise current bill camera, deny permission, cancel picker, re-enter, use gallery, grant camera through settings. Check torch and retake. No crash or invented OCR.
- [ ] Compare a real bill line by line. Correct dates, meter, load, multiplier, units, actual/estimated indicator and charges. Reject reversed dates. Check the image while typing. **Check bill → Change details → Check bill → Save bill**. Confirm selection.
- [ ] Check a partial match. The header and counts must show incomplete checks. Try UP, Andhra and a Maharashtra disputed slab. No provisional charge certified, no unsupported rupee projection.
- [ ] Omit previous bill, readings and household changes. Confirm missing evidence and a practical next action. Then add an earlier same-meter bill, reject a different account and confirm the right account. Different serial, missing serial, utility mismatch and overlapping dates must not join.
- [ ] Use a meter photo with a known decimal. Test dim lighting, glare, clear and unclear seven-segment digits, gallery dates present and absent. Reject invalid kWh and future dates. Check **Save meter**. Confirm a different meter stays out of this investigation.
- [ ] Add a manual observation, restart and check **Records**. Re-select it in a matching investigation. Verify it cannot appear as a photo attachment or alter timestamp-based forecasts. Try two conflicting readings for a day.
- [ ] On a real case save one valid appliance change. Relaunch, explicitly reuse the details on the same meter, confirm earlier hours and supply new hours and days. Replace, reopen and delete. No other utility, meter or sample should see it. Confirm the longer period alone offers no guided complaint.
- [ ] Enter appliance changes and impossible hours. Check correction, clear and unsure actions. Inspect multiple simultaneous findings, evidence, limitations, priorities and the effect of arrears.
- [ ] Use a qualifying case. **See what to do → Complaint letter** must open the current bill with only relevant issues. Check that points and proof require selection. Exclude wrong-meter, out-of-period and uncertain tests. Switch bills in Records and check selections reset.
- [ ] Edit an English and a Hindi letter. Preview chosen photos, confirm videos are references, save and reopen. Test print to PDF and cancel Android text sharing. Check reminders, reference, calendar and solved options without contacting anyone.
- [ ] Test LED screening with permitted same-day baseline and load clips. Check safety text, pulse constant, main switch choice, rated watts, voltage and repeat prompts. Shaky, short, dark, conflicting or uncertain footage must never create confirmed idle blinking. Check opt-in location denial and saving. Never operate equipment that could endanger occupants.

## Additional verification

- [ ] On a test phone run `.\gradlew.bat --offline :app:connectedDebugAndroidTest` using the documented JDK and SDK. Preserve the report and distinguish generated media from field footage. Run this separately from the judge installation.
- [ ] Exercise every home shortcut and tab, system Back, app switching, interrupted capture, rapid taps and low storage. Check oversized imports above 200 MiB, corrupt files, videos longer than two minutes and flagged slow motion.
- [ ] Verify **Units used**, exclude and restore an outlier, check different-meter bills have no effect. In **Save units**, add, edit and remove appliances. Verify conditional combined estimates and units-only fallback.
- [ ] Repeat all six steps, camera review and letter in Hindi. Check long labels, small screens, enlarged system font, on-screen keyboard and TalkBack focus, selection and error feedback.
- [ ] Record cold and warm launch, OCR and video processing times, hangs, lost state and any evidence leaks. Test offline using files actually stored on the device.
- [ ] Match SHA-256 with the report. Rehearse three times. Inspect the recording for addresses, serials, GPS and notifications.

## Results to fill after testing

| Case / build | Device and locale | Expected | Observed | Pass, fail or blocked | Retest |
|---|---|---|---|---|---|
| Pending | | | | | |

Stop the submission if a crash, wrong household, false evidence, privacy leak or broken demo path is reproducible. Record steps and redacted evidence.
