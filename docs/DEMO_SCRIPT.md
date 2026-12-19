# BijliCheck — Two-Minute Prototype Demonstration Script

**Time:** 120 seconds  
**Objective:** Show the end-to-end flow from "Why is my bill high?" to a diagnosis with next action, demonstrating the key differentiators: offline privacy, bilingual experience, meter evidence, and actionable results.  
**Setup:** Pre-loaded saved bill and meter photos on a physical Android phone. Airplane mode ON.

---

## Phase 0: Pre-Demo Preparation (before recording/live)

1. **Phone setup:**
   - Android 8.0+ device, airplane mode on.
   - BijliCheck APK installed (debug build from `feature/guided-investigation`).
   - Camera permission granted.
   - Hindi set as system language (or English — pick one for consistency).

2. **Pre-captured data stored on the phone:**
   - **Bill photo:** A real or synthetic MSEDCL residential electricity bill for meter XY-12345, period 1 Oct – 1 Nov 2026, 312 units, ₹1,240 payable. (Use MSEDCL — only state with confirmed rates.)
   - **Meter photo 1:** Photo of meter XY-12345 showing reading 15420 kWh, dated 15 Oct 2026.
   - **Meter photo 2:** Photo of meter XY-12345 showing reading 15700 kWh, dated 28 Oct 2026.
   - **Previous bill:** Same meter, period 1 Sep – 1 Oct 2026, 240 units, ₹890 payable.

3. **Test the flow end-to-end once before recording.**

---

## Script (120 seconds)

### [0:00 – 0:15] Opening — The Problem

> *(Show the phone screen. App is on the Records tab.)*

**Presenter:** "In India, when your electricity bill suddenly doubles, where do you start? You have a paper bill, a meter outside, and no one to explain what happened. BijliCheck puts the answers on your phone — no internet, no account, and your data never leaves this device."

> *(Point to airplane mode icon in status bar.)*

"This is working entirely offline."

---

### [0:15 – 0:35] The Investigation — Starting the Flow

> *(Tap "Why is my bill high?" from the Records list. The investigation opens at Step 1.)*

**Presenter:** "You start with one question: why is my bill high? The app guides you through six steps."

> *(Step 1: Current Bill. Show the list of saved bills. Tap the November bill.)*

"Step 1: pick the bill you want to understand. This is a real MSEDCL bill — 312 units, ₹1,240."

> *(Tap Continue. Step 2: Previous Bill.)*

"Step 2: the app finds a previous bill for the same meter. Earlier period, same connection."

> *(Select the October bill. Tap Continue. Step 3: Meter Readings.)*

"Step 3: your own meter photos — taken by you, on your phone — provide independent evidence."

> *(Tap two readings to select them. Tap Continue.)*

---

### [0:35 – 0:50] Household Context

> *(Step 4: What changed at home.)*

"Step 4: the app asks what changed at home. More people? New appliance? Longer hours? Or nothing changed. These answers help explain consumption changes — and nothing is shared."

> *(Tap "Nothing changed." Tap "See diagnosis.")*

---

### [0:50 – 1:10] The Diagnosis

> *(Step 5: Diagnosis appears.)*

**Presenter:** "Here's the diagnosis. The app breaks down the increase: 84 extra units total. 48 are from six extra billing days. 36 are from genuinely higher daily use — you went from 8.0 to 9.0 units per day."

> *(Scroll through findings.)*

"Each finding states its evidence and its limitations. Earlier daily average: 8.0 kWh. Current: 9.0 kWh. The bill uses actual readings, not estimates. But the app cannot tell you which appliance used the extra power — that needs your household knowledge."

> *(Point to the confidence indicator.)*

"The app tells you how confident it is. This finding has high confidence because it's based on confirmed records."

---

### [1:10 – 1:25] The Next Action

> *(Tap "See what to do." Step 6: Action.)*

**Presenter:** "Step 6: one clear action. The app suggests recording your daily use for the next seven days and comparing. No generic advice — a specific, actionable step based on what the evidence showed."

> *(Scroll to show secondary findings.)*

"If you want to file a complaint, the app can generate a bilingual letter with your evidence attached — but only when the evidence is reviewed and relevant. This is the Hindi version of the same screen."

> *(Optional: quickly switch to Hindi if pre-configured.)*

---

### [1:25 – 1:40] The Differentiators

> *(Return to the main Records screen.)*

**Presenter:** "Three things make BijliCheck different. One: it works entirely offline. Your meter photos, your bills, your usage data — nothing leaves this phone unless you choose to share a complaint letter. The app has no internet permission at all."

"Two: it speaks your language. Every screen, every diagnosis, and every complaint letter is in English and Hindi. The letter you generate is bilingual, with evidence photos embedded."

"Three: it doesn't just check one thing. It connects your bill to your meter readings to your household habits — and gives you one clear action. Not a generic tip, not a chatbot answer — a specific step you can take today."

---

### [1:40 – 1:55] What It Cannot Do (Honesty Slide)

**Presenter:** "We're honest about what the app cannot do. The meter test is a screening, not a certification. Tariff rates for Uttar Pradesh and Andhra Pradesh are provisional — we say so. If evidence is missing, the app tells you what's missing instead of guessing. And we never auto-send a complaint — you review everything first."

---

### [1:55 – 2:00] Closing

**Presenter:** "BijliCheck: understand your bill, with evidence you can trust, on a phone that keeps your data yours. Thank you."

---

## Backup Demo Paths (if time allows or judges ask)

### Path A: Meter Test (30 seconds extra)
"Would you like to see how the meter screening works?" → Show the Meter Test tab → Show the two-film process (explain, don't film live) → Show a pre-saved test result with verdict.

### Path B: Bill Check (30 seconds extra)
"Let me show you how the bill verification works." → Open a saved bill → Show the "Does not match / Ask about / Matches / Not checked" groups → Point out the provisional rate note for UP/AP.

### Path C: Complaint Letter (30 seconds extra)
"This is the letter the app can generate." → Open a pre-saved letter → Show the English/Hindi toggle → Scroll through evidence photos → Show print/share options.

---

## Demo Risk Mitigation

| Risk | Mitigation |
|---|---|
| App crashes during demo | Pre-test the exact flow 3 times. Have a second phone with the same setup as backup. |
| OCR fails on pre-captured photo | Use photos that were successfully OCR'd in testing. Don't rely on live OCR. |
| Pulse counting fails on video | Show pre-counted results. Don't film live during the demo. |
| Hindi rendering issues | Test with the exact phone/OS version beforehand. Have English fallback ready. |
| Judge interrupts with detailed question | Politely defer to Q&A: "That's a great question — I'll cover it in detail during Q&A. For now, let me show you the complete flow." |
| Timer runs over 120 seconds | Practice with a stopwatch. Cut the differentiators section if needed. The diagnosis + action is the must-show. |

---

## Pre-Recording Checklist (if submitting a video)

- [ ] Phone screen recorded at 1080p, landscape or portrait (match submission guidelines)
- [ ] No notifications visible (Do Not Disturb mode)
- [ ] Airplane mode icon visible throughout
- [ ] Screen brightness at maximum
- [ ] Dark/light background behind phone to reduce glare
- [ ] Audio clear (use external mic if possible)
- [ ] Cursor/tap indicator enabled (Android Developer Options → Show taps)
- [ ] Video trimmed to exactly 120 seconds
- [ ] Captions added (for accessibility and noisy environments)
- [ ] Submit in the format requested by the competition (MP4, YouTube link, etc.)
