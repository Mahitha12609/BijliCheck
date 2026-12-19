# BijliCheck — 90-Second Team Presentation Script (Two Members)

**Time:** 90 seconds  
**Format:** Two presenters alternating, standing, with phone screen optionally mirrored to a display.  
**Tone:** Confident, honest, problem-first.

---

## Member 1 (45 seconds) — The Problem & What We Built

**Member 1:** *(Holds up a printed electricity bill.)*

"Last month, 300 million Indian homes received one of these. For millions, the number at the bottom was a shock — double or triple what they expected. And when they called the helpline, they got a recording. When they visited the office, they got a queue. When they asked 'why,' they got no answer."

*(Puts the bill down. Picks up the phone.)*

"We built BijliCheck — an Android app that answers that question. You photograph your bill and your meter, and the app checks the tariff, compares readings, screens the meter, and tells you exactly why your bill went up. No internet. No account. Your data stays on this phone. It speaks Hindi and English. And it's free."

*(Gestures to Member 2.)*

---

## Member 2 (45 seconds) — How It Works & Why It Matters

**Member 2:** *(Takes the phone. Shows the investigation flow.)*

"You start by asking: why is my bill high? The app guides you through a six-step investigation. It compares your current and previous bills, checks them against published tariffs — we've implemented rates for Maharashtra, UP, and Andhra Pradesh — and validates billed readings against your own meter photos."

*(Scrolls to the diagnosis.)*

"The result is not generic advice. It's a specific, evidence-backed diagnosis: 48 units from extra billing days, 36 from higher daily use. One clear next action. If there's a discrepancy, the app generates a bilingual complaint letter with your evidence attached — that you review before sharing."

*(Looks up at the judges.)*

"We've tested our tariff engine against real DISCOM rate orders. We've verified our meter-OCR against photographed labels. Our pulse-counting algorithm handles the shake of a handheld phone. And we've built all of this without a single network permission. BijliCheck proves that meaningful consumer protection technology can be private, offline, and accessible to every Indian household."

---

## Combined Team Statement (Optional — if time permits)

**Member 1:** "We're not replacing the electricity ombudsman."

**Member 2:** "We're giving every household the evidence to walk into their office and ask the right question."

---

## Presentation Tips

### For Member 1 (Problem + Overview)
- **Open with the prop:** The physical paper bill makes the problem tangible. Hold it up. Let the judges see it.
- **Numbers matter:** "300 million homes" anchors the scale. "Double or triple" anchors the pain.
- **Three features only:** Name only three: tariff check, meter evidence, offline privacy. Don't list every feature.
- **Handoff smoothly:** Physically hand the phone to Member 2. It creates a visual transition.

### For Member 2 (Technical Depth + Impact)
- **Show, don't tell:** Have the investigation flow pre-loaded and ready. Don't demo live — show the result screen.
- **Name the states:** "Maharashtra, UP, and Andhra Pradesh" shows research depth, not a generic calculator.
- **Honesty close:** If time, acknowledge one limitation: "We tell users when rates are provisional or evidence is missing." Judges respect intellectual honesty.
- **End on the user benefit:** "Every household" — not technical specs, but impact.

### For Both
- **Rehearse handoffs:** The phone pass, the eye contact shift, the verbal transition.
- **Dress professionally but accessibly:** This is a consumer app. Business casual, not suits.
- **Know your numbers:** Be ready to answer: How many DISCOMs? What OCR accuracy? What test coverage? How many team members? Timeline? Technologies used?
- **Stay under 90 seconds:** Practice with a stopwatch. The script above is ~85 seconds at normal pace. Leave 5 seconds for the combined closer.

---

## Key Phrases to Emphasize (in delivery)

| Phrase | Why |
|---|---|
| "No internet. No account." | Core differentiator. Judges hear "privacy" from everyone. This is concrete. |
| "Your data stays on this phone." | Privacy claim with specific, verifiable meaning (manifest has no INTERNET permission). |
| "Published tariffs — not estimates." | Credibility claim. They know MSEDCL's rate order was verified against the official PDF. |
| "Evidence-backed, not generic." | Contrasts with chatbot/LLM approaches that may hallucinate. |
| "Hindi and English." | Accessibility + scale. India's two most common languages for bill-related communication. |
| "Free." | Removes the business model question. This is a public-good project. |

---

## Anticipated Judge Interruptions During Pitch

| If a judge asks... | Quick pivot |
|---|---|
| "How accurate is the meter test?" | "It's a screening test — we clearly label it as not a certification. We explain the assumptions. But it catches meters running 10% or more fast." |
| "Have you tested this on real devices?" | "Our test suite has 93 unit tests passing. We're in the process of physical device validation — and we've designed for it with gallery fallback so no camera dependency blocks testing." |
| "What about other states?" | "We have the tariff framework in place. Adding a new state is a matter of coding its rate schedule — about 200 lines per DISCOM. We've proven the pattern with three." |
| "Why not a web app?" | "Meter boxes don't have Wi-Fi. Rural homes have intermittent connectivity. The problem lives offline — so does our solution." |

---

*Note: This script assumes a working investigation flow. If the BillInvestigation.kt merge is not complete, replace the diagnosis demonstration with the bill verification flow (Bill tab → Check bill → Results) and pivot the narrative to "understanding each charge on your bill" rather than the full six-step investigation.*