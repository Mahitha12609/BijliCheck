# BijliCheck

**Why is my electricity bill so high, and what should I do about it?** Indian households can compare two electricity bills against dated meter readings and changes at home. The app separates extra billing days from a change in daily use, checks the charges it can verify and suggests a next step for each finding.

## Try it on an Android phone

Requires Android 8.0 or later. The submission candidate is `submission/BijliCheck-release.apk`. Check the [APK audit and fingerprint](docs/APK_SECURITY_AUDIT.md) before installation. Keep security protections enabled. Stop if the phone flags it. A different signing key prevents installing over the earlier debug package. Preserve local records.

Open **BijliCheck → Try a sample investigation**. Tap **Continue** three times, review the heater hours, then choose **See diagnosis → See what to do**. The fictional bills go from 240 units in 30 days to 324 in 36. At the old daily rate, six extra days add 48 units. One extra unit per day for 36 days adds 36 more. The heater could explain the latter. Its actual consumption was never measured. This example stays in memory and supplies no camera, OCR or screening results.

For your own case choose **Investigate high bill**. Check the numbers after capture, select a comparable earlier bill only if the consumer account matches, add dated readings and describe changes at home. You can skip history, readings and household estimates. A reviewed current bill is required. Typed readings are saved separately and can be reselected for the same meter. An optional saved appliance stores name, watts and current hours per meter and utility. Use, edit or delete it in step four. Other answers and findings are temporary. Save photos for lasting evidence. See the [demo guide](docs/DEMO_GUIDE.md).

## Build and architecture

Use JDK 17, Android SDK platform 35 and the Gradle 8.9 wrapper. Set ANDROID_HOME or local.properties to the SDK. From the repository root on Windows run

```powershell
.\gradlew.bat :billing:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

After dependencies are cached add `--offline`. The debug output is `app/build/outputs/apk/debug/app-debug.apk`. Submission copies are separate from Git.

Kotlin 2.0.21 and Compose Foundation render the Android app. CameraX, the Android picker and on-device ML Kit provide evidence. App-private files pair images and videos with structured records. GuidedCase filters selected records before BillInvestigation compares periods and evaluates potential causes. The Kotlin billing module handles charge and tariff checks. The same calculations serve the English and Hindi interface, including the isolated sample. Investigation runs offline. A phone supplies the camera, time-stamped evidence, processing and local storage.

## Working with evidence

Camera code is in `app/src/main/kotlin`. **Meter test** checks whether the meter counts correctly. The user films its LED with everything off, then with one heating appliance of known power. `TruthTest.kt` turns the pace of the blinks into watts and compares that with what the appliance could really use: the label, the voltage at the meter if known, the 10% less or 5% more that a heating appliance is allowed, the meter's own tolerance, and whatever was still on in the first film. The result says how far off a meter must be before the test would notice. It is a screening test, not a certificate.

The appliance's power and voltage are read from a photo of its label, or typed in. A label with two settings is left for the user to choose. Both films, the label photo and one `test-*.properties` record are saved together. The place is added only if the user taps **Add place**; location permission is asked for at that moment.

Films are up to one minute long, without sound, at the fastest steady frame rate CameraX reports for the back camera. Saved captures go to the app's private `files/evidence` folder, named by UTC time.

The app counts the blinks in each film. It finds the light near the middle of the picture, compares it with its surroundings in every frame, and reports a count as sure only if the blinks are evenly spaced throughout. Very fast blinking, gaps in the video, or two lights blinking at different rates are reported as unsure. That way needs a still phone, so `RedFlashes.kt` also looks for a red light that is brighter than anything near it just before and just after, which works while the phone moves. If the phone moved and no red blink is found, the app says it cannot tell, so movement never counts as a meter blinking with the power off.

Every photo and video can also be chosen from the gallery, so the app works without a camera or camera permission. It uses Android's own picker, which hands over only the file the user taps, and works on a copy. `Gallery.kt` handles what is different about these files:

- A meter photo is filed under the day it was taken, read from the photo. Forwarded and edited photos often lose their date, so the user is then asked for it. The same goes for test videos, and both videos of a test must be from the same day.
- Videos over two minutes are refused, and so are slow motion and time-lapse ones that say so in the file. One that has lost those details cannot be detected.
- The light is searched for across nearly the whole width of the video, as it was filmed without guide marks.
- The saved record notes that the file came from the gallery and whether its date came from the file or the user.

**Meter photo** reads the printed label with ML Kit's bundled text model and suggests the meter number, pulse rate, phase and make. The user checks these before saving. A `.properties` file beside the photo keeps both the suggested and the confirmed values.

The kWh number on the display is read by `SegmentDisplay.kt`, because text models misread seven-segment digits and drop the decimal point. It fills in a number only if every digit is clear and a kWh sign is beside it. Otherwise the line stays blank for the user to type.

**Bill** reads a photo of a bill, lets the user correct every line, then checks it with the code in `billing`: the sum of the charges, the units against the readings, and the domestic tariffs of MSEDCL, the UP companies and the Andhra Pradesh companies. UP effective dates and Andhra rates remain provisional, so a difference from them is a question, never an error. Andhra bills print the energy charge at full cost and take a government subsidy off it, so the two are compared together. Billed readings are compared with the user's own saved meter photos. Results are split into what does not match, what to ask about, what matches and what could not be checked. Charges are compared with the tariff only when the bill covers exactly one month. Bill text is read in English only.

**Records** works from what is already saved on the phone and needs no camera:

- **Units used** shows the use between meter photos, the pace per day and a month ahead. The month starts at the last bill's reading date. If one reading does not fit the others, no estimate is given until the user leaves the wrong one out. Its photo is kept.
- **Save units** ranks what running an appliance less would save. It uses the forecast for this billing month if there is one, then the last bill, and otherwise counts units only. Rupees are before taxes and fuel charges, which the app cannot know ahead of a bill.
- **Complaint letter** collects what did not match on a saved bill, and meter tests that came out high or kept blinking with the main switch off. The user picks the points, edits the English or Hindi letter, and chooses the photos. Select complaint points and attachments explicitly. A bill photo may reveal a name and address. The letter can be printed, saved as a PDF or sent as text through another app. The app never sends it by itself. A reference number and follow-up date can be kept with it.

The app reads the photos and videos the user takes or chooses, and nothing else: no messages, notifications or other personal records. `billing/prepaid` and `billing/rights` need those, so they are not part of the app build.

**Voice**. A Listen button reads the bill result or the investigation's primary action aloud in English or Hindi (on-device TextToSpeech). On the Home screen, **Ask by voice** answers from saved data: why my bill is high, how many units, when it is due, is my meter OK. The answer is spoken and shown on screen. Speech recognition stays on the phone; a polite note appears where it is unavailable.

**Complaint copilot** packs everything saved — bills, meter tests, prepaid records, cut records, letters, replacements and readings — into one PDF shared through the Android share sheet, and lists the escalation ladder: 1912 helpline → utility office → CGRF → Ombudsman. **Remind me in 7 days** schedules a local follow-up notification.

The app has no internet permission, and ML Kit's usage reporting is removed in the manifest.


## Round 2 validation and limits

The offline debug build passes 153 app and 7 billing JUnit tests. Android lint reported 0 errors. The instrumentation APK compiles; no connected phone was available to run it. Real OCR accuracy, pulse counting, screen layouts, printing and accessibility still need device checks.

Use local media up to 200 MiB. Typed readings are excluded from photo forecasts and complaint proof. Consumer accounts are confirmed by the user. UP effective dates, Andhra rates and a Maharashtra rate conflict limit pricing. UP power-cut rules follow the published SOP; a cut on Sunday, a holiday or within the 3-day grace is flagged. The 7-day reminder needs notification permission on Android 13+. It relies on the Android device lock. Private media can retain location metadata. Only share reviewed letters and attachments.

- [Final report and APK checksum](docs/FINAL_INTEGRATION_REPORT.md)
- [Review dispositions](docs/FINAL_UI_REVIEW.md) and [phone test record](docs/DEVICE_TEST_CHECKLIST.md)
- [Judge demo](docs/DEMO_SCRIPT.md), [team pitch](docs/TEAM_PITCH.md) and [questions](docs/JUDGE_QA.md)
- [Contribution history](CONTRIBUTIONS.md)


[Top 15 readiness](docs/TOP15_READINESS.md) · [Proposal compliance](docs/PROPOSAL_COMPLIANCE.md) · [Field worksheets](docs/REAL_WORLD_TEST_RESULTS.md) · [Business viability](docs/BUSINESS_VIABILITY.md)
