# BijliCheck — Physical Device Testing Checklist

**Date:** 19 December 2026  
**Purpose:** Validate the BijliCheck APK on a physical Android device before Builders Cup submission.  
**APK:** `app-debug.apk`, SHA-256: `c1ebdc4b...` (verify from FINAL_AUDIT.md)  

---

## Test Environment

Record these details before starting:

| Item | Value |
|---|---|
| Phone model | |
| Android version | |
| Screen size (inches) | |
| RAM | |
| Available storage | |
| Camera (back) resolution | |
| APK version tested | |
| Tester name | |
| Date & time | |

---

## 1. Installation & Launch

- [ ] **1.1 Fresh install:** Uninstall any previous BijliCheck. Install debug APK via `adb install` or file transfer. App installs without error.
- [ ] **1.2 First launch:** App opens to camera viewfinder (Meter Photo mode). No crash, no white screen, no ANR.
- [ ] **1.3 App icon:** Appears in launcher with name "BijliCheck." No generic Android icon placeholder.
- [ ] **1.4 Splash/loading:** App transitions from launch to ready state within 3 seconds.
- [ ] **1.5 Landscape lock:** Rotate phone — app stays in portrait. Does not rotate or crash.

**Notes:** _______________________________________________

---

## 2. Camera & Permissions

- [ ] **2.1 Camera permission prompt:** On first photo attempt, system permission dialog appears. Text matches app strings (English or Hindi per device language).
- [ ] **2.2 Camera granted:** Tap "Allow." Viewfinder appears. Back camera active. Image is clear, not black, not stretched.
- [ ] **2.3 Camera denied:** Deny permission. App shows "No usable back camera" screen with gallery button. Gallery button is visible and tappable.
- [ ] **2.4 Camera denied → Settings:** "Open settings" link works. Opens app settings. Grant camera permission. Return to app. Camera works.
- [ ] **2.5 Torch/flashlight:** In Meter Photo mode, tap "Turn light on." Light activates. Tap "Turn light off." Light deactivates.
- [ ] **2.6 Meter Test mode:** Switch to Meter Test tab. Camera switches to video mode (viewfinder shows video controls).
- [ ] **2.7 Record video:** Tap "Record 1 minute." Recording starts. Timer counts up. Wait 60 seconds. Recording stops automatically. Video saved.
- [ ] **2.8 Stop recording early:** Start recording. Tap "Stop" before 60 seconds. Recording stops. File saved.
- [ ] **2.9 Front camera:** Confirm app uses back camera only. No front camera toggle visible.

**Notes:** _______________________________________________

---

## 3. Gallery Import

- [ ] **3.1 Gallery photo picker:** Tap "Choose from gallery." System photo picker opens. Select a photo. Photo appears in review screen.
- [ ] **3.2 Gallery video picker:** In Meter Test mode, tap "Choose video from gallery." System video picker opens. Select a video. Video appears for review.
- [ ] **3.3 Gallery with EXIF date:** Import a photo with EXIF date. Date is auto-read and displayed. User is NOT asked to enter date.
- [ ] **3.4 Gallery without EXIF date:** Import a photo without EXIF/date metadata. App shows "Photo taken on" date entry field. Enter valid date. Date accepted.
- [ ] **3.5 Invalid date entry:** Enter "32-13-2026" or future date. App shows error "Write it as dd-mm-yyyy, not later than today." Save button is disabled.
- [ ] **3.6 Long video rejection:** Import a video >2 minutes. App shows "That video is over 2 minutes" error.
- [ ] **3.7 Corrupt file:** Import a non-image file with .jpg extension (rename a .txt to .jpg). App shows appropriate error, doesn't crash.

**Notes:** _______________________________________________

---

## 4. Meter Photo Capture & Review

- [ ] **4.1 Take meter photo:** In Meter Photo mode, take a photo of a meter (or any object). Photo captured. Review screen appears.
- [ ] **4.2 OCR attempt:** Review screen shows "Reading the label" with loading indicator. Within ~5 seconds, shows results or "Label not clear."
- [ ] **4.3 kWh field:** If OCR succeeded, kWh field is pre-filled. If "Label not clear," field is blank and user can type.
- [ ] **4.4 Edit fields:** Tap each field (Reading, Meter number, Pulses, Supply, Make) and modify text. Changes are accepted.
- [ ] **4.5 Invalid kWh:** Enter "abc" in kWh field. Save button is disabled. Error indicators shown.
- [ ] **4.6 Invalid pulse rate:** Enter "0.5" in Pulses field. Error shown: "This should be a whole number from 100 to 99999."
- [ ] **4.7 Phase toggle:** Tap 1-phase, then 3-phase. Selection toggles. Selected option highlighted in LCD green.
- [ ] **4.8 Save meter:** Fill all required fields correctly. Tap "Save meter." Toast: "Saved on this phone." Returns to viewfinder.
- [ ] **4.9 Retake:** Tap "Take again" on review screen. Returns to viewfinder. Previous photo discarded.
- [ ] **4.10 Duplicate save:** Attempt to save the same photo twice. App shows "You have already saved this photo."

**Notes:** _______________________________________________

---

## 5. Meter Test (LED Pulse Counting)

- [ ] **5.1 Test start:** Switch to Meter Test tab. "Is your meter counting right?" text visible. Pulse rate field and switch-off method toggles present.
- [ ] **5.2 Safety warnings:** "Do not open or touch the meter" and medical device warning visible.
- [ ] **5.3 Main switch vs. one-by-one:** Toggle between "Main switch" and "One by one." Help text changes accordingly.
- [ ] **5.4 Start test:** Enter valid pulse rate (e.g., 3200). Select main switch. Tap "Film with everything off." Video recording starts.
- [ ] **5.5 Off-film review:** After recording, counting progress shown. "Watched X%" updates. Count result appears.
- [ ] **5.6 Off result — QUIET:** If no pulses detected, shows "The light went quiet" with estimated max power.
- [ ] **5.7 Off result — BLINKING:** If pulses found with main switch, shows red warning + "Save this and stop" option.
- [ ] **5.8 Appliance step:** Tap "Next: one appliance." Appliance form appears.
- [ ] **5.9 Appliance label photo:** Tap "Read its label with the camera." Camera opens. Take photo of an appliance label.
- [ ] **5.10 Watts/volts entry:** Manually enter watts (e.g., "1500") and volts (e.g., "230"). Validation works.
- [ ] **5.11 Load film:** Tap "Film with it on." Records second video. Counting runs. Result appears.
- [ ] **5.12 Test result:** After both films, result screen shows: Meter counted (W), Expected range (low-high W), Label power, Off blinks, Detection sensitivity (catches X%).
- [ ] **5.13 Verdict:** NORMAL/SLIGHTLY_HIGH/SLIGHTLY_LOW/HIGH/LOW displayed with appropriate colour and note.
- [ ] **5.14 Save test:** Tap "Save test." Toast: "Saved on this phone."
- [ ] **5.15 Place (optional):** Tap "Add place." Grant location permission. Place is found. "Added, within X m" shown.
- [ ] **5.16 Place denied:** Deny location. "Could not find the place" shown. Test can still be saved.

**Notes:** _______________________________________________

---

## 6. Bill Capture, Review & Verification

- [ ] **6.1 Bill photo:** Switch to Bill tab. Take photo of a bill (or document). Review screen appears.
- [ ] **6.2 OCR reading:** Bill is being read. Results appear in form fields. Some fields may be blank/misread.
- [ ] **6.3 Utility selection:** Select "MSEDCL" from company list. Additional fields appear (phase, corporation area).
- [ ] **6.4 Supply category:** Select "Home" from supply options. Correct sub-options shown for each utility.
- [ ] **6.5 Required fields:** Leave a required field blank (e.g., FROM date, UNITS). Tap "Check bill." "Fill in or correct the lines in red" shown. Required fields highlighted.
- [ ] **6.6 Date fields:** Enter FROM > TO date. Error shown. Save button disabled.
- [ ] **6.7 All fields correct:** Fill all required fields. Select utility, supply, actual/estimated, every charge. Tap "Check bill."
- [ ] **6.8 Bill result:** Groups shown: "Does not match," "Ask about," "Matches," "Not checked." Values with currency formatted as ₹X.XX.
- [ ] **6.9 Result detail:** Tap through each group. Expand/collapse works. Line items show billed vs. expected values.
- [ ] **6.10 Save bill:** Tap "Save bill." Toast: "Saved on this phone."
- [ ] **6.11 Change details:** Tap "Change details" on result screen. Returns to form. Previously entered data is preserved.

**Notes:** _______________________________________________

---

## 7. Records Screen

- [ ] **7.1 Open Records:** Tap Records tab. "Your records" title shown. Links visible: "Why is my bill high?", "Units used," "Save units," "Complaint letter."
- [ ] **7.2 Saved letters:** If letters exist, they appear under "Your letters" with status (Sent/Unsent/Solved). Due letters shown in red.
- [ ] **7.3 Units used:** Tap "Units used." Shows per-day rate, week change, monthly forecast. Saved meter photos listed below.
- [ ] **7.4 Leave out reading:** Tap a meter photo. "Leave this reading out" appears. Tap it. Reading is crossed out. Per-day rate recalculates.
- [ ] **7.5 Restore reading:** Tap crossed-out reading. "Use this reading again" appears. Tap it. Reading is restored.
- [ ] **7.6 Save units:** Tap "Save units." Add an appliance. Enter name, watts, hours now, hours target. Appliance appears in ranked list.
- [ ] **7.7 Edit appliance:** Tap an appliance. Edit form opens. Modify values. Tap "Done."
- [ ] **7.8 Remove appliance:** Tap appliance, tap "Remove this appliance." It disappears.
- [ ] **7.9 Savings ranking:** Verify appliances are ranked by rupee savings (highest first). Verify "All together" sum.
- [ ] **7.10 Empty states:** Verify all empty states show helpful messages, not blank screens.

**Notes:** _______________________________________________

---

## 8. Complaint Letter Generation

- [ ] **8.1 New letter:** Tap "Complaint letter." "Tick what you want to raise" shown. Complaint points listed (if bill/test saved).
- [ ] **8.2 Language toggle:** Toggle between English and Hindi. Complaint points re-render in selected language.
- [ ] **8.3 Bill selection:** If multiple bills saved, "Which bill" dropdown works. Switching bill refreshes points.
- [ ] **8.4 Select points:** Tick/untick complaint points. "Write letter" button enables when at least 1 point selected.
- [ ] **8.5 Edit letter:** Tap "Write letter." Pre-filled letter shown. Edit recipient, subject, body text. Fields are editable.
- [ ] **8.6 Proof selection:** Photos/videos listed under "Put in the letter." Bill photo defaults unticked (shows "Shows your name and address").
- [ ] **8.7 Consumer/name:** Enter consumer number and name. Fields accept text. No validation errors on empty.
- [ ] **8.8 Preview:** Tap "See letter." WebView renders letter with photos. Wait for loading ("Putting the letter together").
- [ ] **8.9 Letter content:** Scroll through letter. Verify photos appear. Verify Hindi/English text is correct. Verify formatting.
- [ ] **8.10 Save letter:** Tap "Save letter." Toast: "Saved on this phone." Letter appears in Records list.
- [ ] **8.11 Print/PDF:** Open saved letter. Tap "Print or save PDF." Android print dialog opens. Cancel.
- [ ] **8.12 Share text:** Tap "Send the text to an app." Share sheet opens. Text content is correct. Cancel.
- [ ] **8.13 Mark sent:** On saved letter screen, enter reference number. Tap "Mark as sent today." Status changes to "Sent on [date]."
- [ ] **8.14 Follow-up:** Set follow-up date (7/15/30 days). Date shown. Tap "Add to calendar." Calendar app opens.
- [ ] **8.15 Mark solved:** Tap "Mark as solved." Status changes to "Solved."
- [ ] **8.16 Escalation ladder:** "If there is no answer" section visible with 4-step escalation path.

**Notes:** _______________________________________________

---

## 9. Guided Investigation Workflow

- [ ] **9.1 Entry from Records:** In Records, tap "Why is my bill high?" Investigation opens at Step 1.
- [ ] **9.2 Entry from tab:** Tap "Investigate" tab. Investigation opens at Step 1.
- [ ] **9.3 Step 1 — Current Bill:** Saved bills listed. Tap a bill. Selected state shown (LCD green background). Bill summary visible.
- [ ] **9.4 No bills state:** Delete all saved bills. Open investigation. "No saved bills yet" message shown with guidance.
- [ ] **9.5 Step 2 — Prior Bill:** Eligible prior bills listed (same meter, earlier date). "No previous bill" option at top.
- [ ] **9.6 Prior bill "none":** Select "No previous bill." Tap Continue. Proceeds to readings step.
- [ ] **9.7 Step 3 — Readings:** Saved readings for the meter shown. Select readings by tapping. LCD green when selected.
- [ ] **9.8 Take photo during investigation:** Tap "Take a meter photo now." Camera opens. Take photo. Review screen for meter. Save. Returns to readings with new reading added.
- [ ] **9.9 Manual reading entry:** Tap "Enter a reading manually." kWh field and date field shown. Enter valid values. Tap "Add reading."
- [ ] **9.10 Manual validation:** Enter invalid kWh (e.g., "abc"). "Add reading" button disabled. Error shown.
- [ ] **9.11 Step 4 — Changes:** "More people?" "New appliance?" "More hours?" toggles shown. Tap each. Yes/No/Not sure options.
- [ ] **9.12 New appliance name:** Select "Yes" for new appliance. Text field appears. Type appliance name.
- [ ] **9.13 Nothing changed:** Tap "Nothing changed — usage is the same." All other answers reset to defaults.
- [ ] **9.14 Not sure:** Tap "Not sure." All answers reset to null. "Recorded: unsure" message.
- [ ] **9.15 Clear answers:** Tap "Clear answers." All answers reset. Message disappears.
- [ ] **9.16 Step 5 — Diagnosis:** Tap "See diagnosis." "Working this out" shown briefly. Diagnosis appears.
- [ ] **9.17 Diagnosis content:** Verify days breakdown, daily rates, findings list, confidence indicator.
- [ ] **9.18 Finding cards:** Each finding has cause label, evidence text, limitation text. Cause labels coloured correctly (BILL_DISCREPANCY/METER_SCREENING in red).
- [ ] **9.19 No prior bill diagnosis:** Run with "No previous bill." Diagnosis shows insufficient evidence finding + advice to add prior bill.
- [ ] **9.20 Step 6 — Action:** Tap "See what to do." Primary action shown prominently. Secondary actions listed below.
- [ ] **9.21 Start again:** Tap "Start again." All state cleared. Returns to Step 1 with empty selections.
- [ ] **9.22 Back navigation:** At each step (2-6), tap Back. Returns to previous step. State is preserved.
- [ ] **9.23 Deep back:** At Step 6, tap Back 5 times. Returns through all steps to Step 1. Then Back returns to Records/tabs.

**Notes:** _______________________________________________

---

## 10. Navigation & Back Handling

- [ ] **10.1 Tab navigation:** Cycle through all tabs: Investigate → Meter Photo → Meter Test → Bill → Records. Each tab shows correct content.
- [ ] **10.2 Horizontal scroll:** On small screen (<5 inches), verify all 5 tabs are scrollable. Scrolling right reveals Records and Investigate tabs.
- [ ] **10.3 Back from Records:** In Records sub-screen (Usage/Savings/Letters), tap Back. Returns to Records list. Tap Back again. Returns to camera mode (not exits app).
- [ ] **10.4 Back from review:** During photo review, tap Back/Take again. Returns to viewfinder. No crash.
- [ ] **10.5 System back button:** Android system back button (gesture or hardware) works identically to in-app Back buttons.
- [ ] **10.6 App exit:** From camera viewfinder, press system back. App goes to background (Android home screen). Normal behavior.
- [ ] **10.7 Recents/overview:** Switch to another app. Return via Recents. App resumes at same screen. State preserved (Compose rememberSaveable).

**Notes:** _______________________________________________

---

## 11. Hindi Language (set device language to Hindi)

- [ ] **11.1 Tab labels:** All tab labels in Hindi: जाँच, मीटर फ़ोटो, मीटर जाँच, बिल, रिकॉर्ड.
- [ ] **11.2 Camera hints:** "मीटर का पूरा सामने का हिस्सा..." visible in Hindi.
- [ ] **11.3 Bill form:** All field labels and choices in Hindi. Company names, supply types, yes/no in Hindi.
- [ ] **11.4 Meter review:** "बिजली का मीटर" heading. Reading, मीटर नंबर, पल्स fields in Hindi.
- [ ] **11.5 Test workflow:** All test instructions in Hindi. Safety warning in Hindi. Results in Hindi.
- [ ] **11.6 Records:** "आपके रिकॉर्ड" heading. Sub-links in Hindi.
- [ ] **11.7 Letter:** Letter template in Hindi. Proof labels in Hindi. Escalation ladder in Hindi.
- [ ] **11.8 Investigation:** All 6 steps in Hindi. Cause labels, action labels, confidence labels in Hindi.
- [ ] **11.9 Hindi text length:** Check that longer Hindi strings don't overflow buttons or get clipped. Pay special attention to FlowRow choices and BlockButton.
- [ ] **11.10 Hindi keyboard:** With Hindi keyboard active, enter text in bill/meter fields. Devanagari input accepted.

**Notes:** _______________________________________________

---

## 12. Airplane Mode (Offline Operation)

- [ ] **12.1 Enable airplane mode:** Turn on airplane mode. Confirm no Wi-Fi, no mobile data.
- [ ] **12.2 Launch app:** App launches normally. No "no internet" errors.
- [ ] **12.3 All tabs:** Navigate through all tabs. All content accessible.
- [ ] **12.4 Bill OCR:** Take a bill photo. ML Kit OCR runs (bundled model). Text is recognized. No network error.
- [ ] **12.5 Meter OCR:** Take a meter photo. OCR runs. Result shown.
- [ ] **12.6 Meter test:** Record video, count pulses. No network dependency.
- [ ] **12.7 Bill check:** Verify a bill. Tariff calculations run locally.
- [ ] **12.8 Investigation:** Run full investigation. No network calls.
- [ ] **12.9 Letter generation:** Generate letter. Print/share options work. Share sheet opens (does not need internet to open).
- [ ] **12.10 Gallery:** Import from gallery. Works offline (uses system file access, not cloud).

**Notes:** _______________________________________________

---

## 13. Edge Cases & Error Recovery

- [ ] **13.1 App restart mid-capture:** During photo review (before saving), force-stop the app. Restart. Pending photo is lost (expected). App opens normally.
- [ ] **13.2 App restart mid-investigation:** At Step 4 of investigation, force-stop app. Restart. Investigation state is lost (expected — session-only). App opens normally. Investigation can be restarted.
- [ ] **13.3 Low storage:** If phone storage is critically low (<100MB free), attempt to save a photo. App should show error, not crash.
- [ ] **13.4 Rapid tapping:** Rapidly tap "Take photo" multiple times. Only one photo captured. No crash.
- [ ] **13.5 Rapid tab switching:** Rapidly tap between tabs. No crash. UI remains responsive.
- [ ] **13.6 Screen off during recording:** During 60-second recording, press power button to turn off screen. Recording may stop or continue (device-dependent). App should handle either case.
- [ ] **13.7 Incoming call during recording:** (Simulate if possible) During recording, receive a call. Recording stops. App handles interruption.
- [ ] **13.8 Rotation during recording:** Device locked to portrait — rotation should not occur.
- [ ] **13.9 Multiple saves:** Save 5 meter photos, 3 bills, 2 tests. Navigate Records. All items listed correctly. No performance degradation.
- [ ] **13.10 Delete evidence folder:** (Developer only) Manually delete the `files/evidence` folder. Restart app. App should show empty states, not crash.

**Notes:** _______________________________________________

---

## 14. Accessibility (Basic Checks)

- [ ] **14.1 TalkBack ON:** Enable TalkBack. Navigate through all tabs. Tab labels announced. Content descriptions present.
- [ ] **14.2 TalkBack — form fields:** In bill form, focus each field. Field name and current value announced.
- [ ] **14.3 TalkBack — choices:** Radio button choices (Yes/No, Supply type) announce "selected"/"not selected."
- [ ] **14.4 TalkBack — checkboxes:** Complaint letter point selection announces checked/unchecked state.
- [ ] **14.5 Font scaling:** Set system font size to largest. All text scales. No clipping, no overlapping. Scrollable areas still scroll.
- [ ] **14.6 Colour blindness:** Verify all error states use colour AND text/icons. Red warning messages also have distinct text labels (not colour alone).

**Notes:** _______________________________________________

---

## 15. Performance

- [ ] **15.1 Cold start:** Time from tapping app icon to camera ready: _____ seconds (target: <3s).
- [ ] **15.2 Warm start:** Time from Recents to ready: _____ seconds (target: <1s).
- [ ] **15.3 OCR time:** Time from photo taken to OCR result: _____ seconds (target: <5s for meter label).
- [ ] **15.4 Video counting time:** Time from video recorded to pulse count: _____ seconds (target: <10s for 60s HD video).
- [ ] **15.5 Memory:** After completing all test flows, check memory usage (Developer Options → Running services). Note peak memory: _____ MB.
- [ ] **15.6 Scroll smoothness:** Scroll through bill form (25+ fields). Smooth, no jank. Scroll through Records list. Smooth.
- [ ] **15.7 No ANRs:** App never shows "Application Not Responding" dialog during any test step.

**Notes:** _______________________________________________

---

## 16. APK Verification

- [ ] **16.1 Manifest check:** Run `aapt dump badging app-debug.apk`. Confirm: no INTERNET permission, no ACCESS_NETWORK_STATE, camera optional, location optional, minSdk 26, targetSdk 35.
- [ ] **16.2 Signature:** `apksigner verify app-debug.apk` passes.
- [ ] **16.3 Size:** APK size: _____ MB. If >55 MB, check if unexpected assets are bundled.
- [ ] **16.4 Package name:** `package: name='bijlicheck.app' versionCode='' versionName='0.1'`

**Notes:** _______________________________________________

---

## Test Results Summary

| Category | Passed | Failed | Skipped | Notes |
|---|---|---|---|---|
| 1. Installation & Launch | /5 | | | |
| 2. Camera & Permissions | /9 | | | |
| 3. Gallery Import | /7 | | | |
| 4. Meter Photo | /10 | | | |
| 5. Meter Test | /16 | | | |
| 6. Bill | /11 | | | |
| 7. Records | /10 | | | |
| 8. Complaint Letter | /16 | | | |
| 9. Investigation | /23 | | | |
| 10. Navigation | /7 | | | |
| 11. Hindi | /10 | | | |
| 12. Airplane Mode | /10 | | | |
| 13. Edge Cases | /10 | | | |
| 14. Accessibility | /6 | | | |
| 15. Performance | /7 | | | |
| 16. APK Verification | /4 | | | |
| **TOTAL** | **/161** | | | |

---

## Critical Issues Found

Use this space to document any crashes, incorrect results, broken UI, or unexpected behavior:

1. _______________________________________________
2. _______________________________________________
3. _______________________________________________
4. _______________________________________________
5. _______________________________________________

---

## Tester Sign-off

- **Tester:** _______________
- **Date:** _______________
- **Device:** _______________
- **APK SHA-256:** _______________