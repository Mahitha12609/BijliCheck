# BijliCheck — Likely Judge Questions with Technically Accurate Answers

**Context:** Builders Cup Round 2 evaluation. Judges may include technical architects, UX designers, domain experts (energy sector), and generalist evaluators.

---

## Architecture & Technical Decisions

### Q1: "Why did you choose native Android instead of a cross-platform framework or a PWA?"

**Answer:** We needed direct access to CameraX for high frame-rate video capture (LED pulse counting uses 60fps HD video with brightness frame analysis), bundled ML Kit without cloud dependency, and Android's print framework for complaint letter PDF generation. A cross-platform framework would have added abstraction layers over these hardware APIs and potentially blocked offline ML Kit bundling. We also deliberately avoided web technologies because the target user may have no internet connectivity — and a PWA implies a server.

**Technical detail:** CameraX's `LifecycleCameraController` gives us frame-rate-range selection critical for pulse detection. We use `QualitySelector.fromOrderedList(listOf(Quality.HD, Quality.FHD, Quality.SD))` to prioritize frame rate over resolution. Our `ledFrameRate()` function selects the camera's fastest supported range with the highest floor to prevent frame-rate drop in dark meter boxes.

---

### Q2: "How do you read a seven-segment LCD display that off-the-shelf OCR gets wrong?"

**Answer:** Standard OCR models treat digits individually and often misread seven-segment displays because of segment gaps, missing decimal points, and non-standard fonts. We built a custom reader in `SegmentDisplay.kt` that:
1. Converts the image to grayscale and searches for bright digit-shaped regions.
2. Groups pixels by polarity and shape.
3. Fits digit bars and checks for slants.
4. Reads segments as a group, not individual digits.
5. Validates by requiring a visible "kWh" label adjacent to the digits.

If no segment candidate is found, we also accept an adjacent plain decimal number (for dot-matrix displays). If two conflicting answers are detected, both are rejected and the field stays blank for manual entry.

**Limitation:** Accuracy on real meter models under glare, dim lighting, and physical wear is unverified. We flag this as a known limitation.

---

### Q3: "How does the pulse counting work? What about a shaky hand?"

**Answer:** We use two complementary methods:

1. **Steady-counting** (`PulseCounter.kt`): Finds a bright region near the center of the frame. Compares it with surrounding pixels in every frame. Reports a count as SURE only if blinks are evenly spaced throughout.

2. **Red-flash detection** (`RedFlashes.kt`): Specifically looks for a red light that is brighter than anything near it just before and just after each pulse. This works when the phone moves. Movement alone never counts as a blink.

The result is classified as `STEADY`, `UNSURE`, `SHAKY`, or `NONE`. Only `STEADY` counts with even spacing proceed to a confident verdict. Movement without a detectable red flash returns "cannot tell" — we never let movement appear as the meter blinking with power off.

**Technical detail:** MediaExtractor + MediaCodec decode YUV frames with presentation timestamps. The steady counter checks temporal correlation across the full film duration. The red flash detector uses local contrast thresholds with a 2-frame window before and after.

---

### Q4: "What's your architecture? How do you persist data?"

**Answer:** We use a file-based persistence model with no database:
- Each capture (photo, video) and its metadata live as file pairs: `{prefix}-{UTC-timestamp}.{ext}` + `{prefix}-{UTC-timestamp}.properties`.
- `SavedRecords.kt` enumerates these files, parses properties, and returns typed data classes.
- `CaptureStore.kt` manages a two-stage pipeline: pending captures in `cache/pending`, approved captures in `files/evidence`.
- No Room, no SQLite, no ContentProvider. This was a deliberate choice for simplicity, transparency (users can see their files), and zero migration risk at the hackathon stage.

**Trade-off acknowledged:** File-based enumeration doesn't scale to thousands of records. For production, we would add an indexed database layer while keeping the file evidence store.

---

### Q5: "How do you ensure the app works offline? What about the ML Kit dependency?"

**Answer:** We use the **bundled** variant of ML Kit Text Recognition (v16.0.1). The model is included in the APK — the 52 MB APK size is primarily the bundled ML model. We explicitly removed the `INTERNET` and `ACCESS_NETWORK_STATE` permissions from the manifest using `tools:node="remove"`. We also stripped ML Kit's usage-reporting backend service (`TransportBackendDiscovery`). We verified offline rebuild with `--offline` flag — the warm-cache build completes in 63 seconds.

**Verification:** The manifest has no INTERNET permission. ML Kit's telemetry is removed. Cloud backup is disabled. All calculations (tariff, usage, savings) are pure Kotlin/JVM with no network calls.

---

## Domain & Accuracy

### Q6: "Where do your tariff rates come from? How do you verify them?"

**Answer:** We use three sources with different confidence levels:

| State | Source | Confidence |
|---|---|---|
| **Maharashtra (MSEDCL)** | [MERC Case 75/2025 Annexure II](https://www.mahadiscom.in/wp-content/uploads/2026/12/Rates-Order_75-of-2025_25032026.pdf#page=2), effective 1 April 2026. SHA-256 verified against reference. | **Published.** One known conflict: printed 301-500 total 16.64 differs from calculated 15.03 + 1.60 = 16.63. We flag usage above 300 units. |
| **Uttar Pradesh** | [UPERC Order 2 July 2026](https://www.uperc.org/App_File/UPPCLTariffOrder-pdf72202630151PM.pdf#page=407) §12.1.2 and [UPPCL notice](https://uppcl.org/uploads/file-manager/general/2026/07/pT8ylQNvBFgDz6m5OjNKL96XZ4UxwM72eHdVvLq4.pdf#page=6). | **Provisional.** Order requires 7 days after newspaper publication. No confirmed publication date in our reference. We label results as `UP_START_UNCONFIRMED`. |
| **Andhra Pradesh** | Unofficial websites + one September bill. No traceable official slab source. APERC FY 2026-27 release notice found but actual schedule not verified. | **Provisional.** We label results as `AP_RATES_UNCONFIRMED`. |

For provisional rates, the app: (a) suppresses rupee savings estimates (shows units only), and (b) shows differences as questions ("ask about"), never as confirmed errors ("wrong").

---

### Q7: "How accurate is the meter screening test? What's your error margin?"

**Answer:** The test is a **screening**, not a certification. We report:

- **Detection threshold:** The test notices a meter running about X% fast or more (calculated per test based on appliance rating, voltage, and timing error).
- **Error sources modeled:** Appliance tolerance (±10% low, +5% high per IEC 60335-1 for heating elements), meter tolerance (±2.5%), timing error (2 frames at 30fps), and voltage variation (±1.5% if typed, wider if unknown).
- **Voltage squared effect:** Heating elements are resistive — power follows V². We model this explicitly: `w × (supply_V / rated_V)²`.
- **Background draw from off-film:** Whatever was still on in the first film is added to the upper bound of the expected range.

**What we don't claim:** 10% repeatability. We haven't run multi-trial tests across different times of day to prove repeatability. We don't correct for thermostat cycling (which is why we require heating appliances, not AC/fridge). We don't account for wrong indicator lights being mistaken for the kWh pulse LED.

**What we say in the app:** "This is a screening test. Only the electricity company or an approved lab can certify a meter." — shown on every result screen.

---

### Q8: "How does the bill verification work? What can and can't it check?"

**Answer:** The bill verification (`BillCheck.kt` + `billing/xray/BillXray.kt`) performs:

**What it checks:**
- Arithmetic: sum of charges vs. amount payable.
- Readings: opening/closing readings produce the billed units (considering multiplier).
- Tariff: energy charges, fixed charges, wheeling charges against published rate schedules.
- Category: whether the bill uses the correct category for the declared supply type.
- Meter comparison: billed readings against the user's own meter photos (monotonicity check — meter only counts up).
- Period: flags billing periods longer than one month (which affect slab application).
- Arrears: flags old dues for verification.

**What it doesn't check:**
- Fuel adjustment charges (no independent data).
- Taxes and electricity duty (DISCOM-specific, published separately).
- Other/ miscellaneous charges (no reference).
- Prior period rounding.
- Whether a specific adjustment or rebate is correct.

**What the app says:** Results are explicitly grouped into "Does not match" (wrong), "Ask about" (question), "Matches" (right), and "Not checked" (unchecked). Users see all four groups.

---

## Privacy & Ethics

### Q9: "What user data leaves the phone? How do you handle privacy?"

**Answer:** By design, **nothing leaves the phone unless the user explicitly shares it**. Specifically:

1. **No network permission** — the manifest explicitly removes INTERNET and ACCESS_NETWORK_STATE. Verified in the built APK via `aapt`.
2. **ML Kit offline** — the text recognition model is bundled in the APK. Usage reporting is removed.
3. **Cloud backup disabled** — `android:allowBackup="false"`.
4. **Private app storage** — all data in `files/evidence`, accessible only to the app.
5. **Explicit sharing only** — the complaint letter uses Android's share sheet (ACTION_SEND). The user chooses the destination app. The letter preview shows exactly what will be shared.
6. **Bill photo default-off** — in complaint letters, the bill photo (showing name and address) starts unticked.
7. **Optional location** — GPS coordinates are captured only when the user taps "Add place." Not automatic.

**What we disclose to users:** "Photos and videos stay on this phone." "Nothing is uploaded." "The app does not send it for you." These phrases are in the UI strings.

**Known limitation:** Photos retain EXIF data including GPS if the camera embeds it. We don't currently strip EXIF — this is noted for a future update.

---

### Q10: "What happens if someone else gets access to the phone?"

**Answer:** Currently, the app has no authentication layer — it relies on Android's device-level lock screen. This is a known limitation. Our rationale at this stage: (a) adding authentication would create a barrier to the primary use case (any household member should be able to check a bill), and (b) the data is in the app's private storage, so casual access requires either unlocking the phone or using developer tools.

For production: we would add optional app-level PIN/fingerprint lock and an in-app data erasure function.

---

## Competition & Market

### Q11: "Aren't there already apps that do this? What makes BijliCheck different?"

**Answer:** Several electricity-related apps exist in India, but they fall into different categories:

- **DISCOM official apps** (MSEDCL, UPPCL, etc.): Require internet, require a consumer number, show only your bill — no independent verification, no meter testing, no cross-checking. Many require OTP login.
- **Bill payment apps** (Paytm, PhonePe, Google Pay): Let you view and pay bills. No independent verification. No meter evidence. Data goes to the payment provider's servers.
- **Energy monitors** (Sense, Emporia): Require hardware installation at the meter/panel. Expensive. Not available for Indian meters. Require Wi-Fi.
- **General complaint platforms** (consumer forums, Twitter): Not structured, no evidence bundling.

**BijliCheck's differentiation:**
1. **Offline-first** — works without internet. Unique in this category.
2. **Evidence-based** — compares the bill against your own meter photos and published tariffs, not just the DISCOM's claim.
3. **Multi-evidence** — connects bill, meter readings, and household context in one diagnosis.
4. **Bilingual complaint generation** — structured letter with evidence, user-reviewed before sharing.
5. **Privacy by architecture** — no server, no account, no data collection.

---

### Q12: "How do you plan to scale this to all Indian states and DISCOMs?"

**Answer:** The tariff framework is modular. Adding a new DISCOM requires:
1. Adding a Kotlin class in `billing/tariff/src/main/kotlin/` implementing the rate schedule (~200 lines per DISCOM).
2. Adding test fixtures for that DISCOM's rates (~50 lines).
3. Verifying against the official tariff order and at least one real bill.

The pattern is proven with three DISCOMs across three different rate structures:
- MSEDCL: Monthly slabs with wheeling charge, BPL category, urban surcharge.
- UP: Rural/city/lifeline categories with fixed charges.
- AP: Energy charge with government subsidy netted out.

**Limitations we acknowledge:**
- Each DISCOM's rate order must be tracked manually — there's no central API for Indian electricity tariffs.
- Rate amendments happen mid-year — our static code model requires updates.
- Some DISCOMs (BEST Mumbai, TSSPDCL, etc.) have complex TOD (Time of Day) metering that our current model doesn't handle.

---

## Implementation & Quality

### Q13: "What's your test coverage? Have you tested on physical devices?"

**Answer:** 

- **Unit tests:** 93 app tests + 5 billing module tests — all passing, zero failures.
- **Categories tested:** Bill verification (17 tests), capture (9), gallery (8), meter label OCR (11), segment display (8), pulse counting (9), red flash detection (3), records persistence (15), truth test (13).
- **Instrumented tests:** 1 test class (`VisionOnPhoneTest.kt`) with 11 methods — compiled but not executed (no device connected during our build verification).
- **Physical device testing:** In progress. Our testing checklist covers fresh install, camera denial, gallery picker, manual correction, Hindi UI, back navigation, TalkBack, airplane mode, and app restart.

**What we can demonstrate right now:** The app compiles, all unit tests pass, the APK is built and verified. We have not yet validated OCR accuracy on real meter models or LED pulse counting against manual counts on real videos.

**Our honest answer:** We prioritized building a correct implementation with passing tests over physical device testing. The device testing is our next step and will be completed before the final submission deadline.

---

### Q14: "The APK is 52 MB. Why is it so large?"

**Answer:** The bundled ML Kit text recognition model accounts for most of the size. We bundle it to enable fully offline bill and meter OCR without requiring a model download on first use (which would need internet). The alternative — Google Play Services' thin ML Kit — is smaller but requires Google Play Services and a network download on first recognition.

We accept the size trade-off because:
- Most target phones have 64-128 GB storage.
- The app is installed once, not updated frequently.
- The offline capability is core to our value proposition.

For a production release, we'd offer an Android App Bundle (.aab) that delivers only the required ML model variant per device configuration.

---

### Q15: "What technologies did you use to build this?"

**Answer:**

| Layer | Technology |
|---|---|
| **Language** | Kotlin 2.0.21 |
| **UI Framework** | Jetpack Compose (Foundation), BOM 2024.12.01 |
| **Camera** | CameraX 1.4.2 (image capture + video recording) |
| **OCR** | ML Kit Text Recognition v16.0.1 (bundled, Latin script) |
| **Image Loading** | Coil 2.7.0 (Compose integration) |
| **Build System** | Gradle 8.9, AGP 8.7.3 |
| **Min SDK** | Android 8.0 (API 26) — covers ~95% of active Indian Android devices |
| **Target SDK** | 35 |
| **Persistence** | File-based (Java Properties + file naming conventions) |
| **Testing** | JUnit (unit), Espresso + Compose testing (instrumented) |
| **Version Control** | Git (GitHub), feature branch workflow |
| **Platform** | Windows 11, JDK 17 |

**What we didn't use (deliberately):** Room, Retrofit, Firebase, Material 3, Compose Navigation, ViewModels, Hilt/Dagger, any cloud service.

---

## User Experience & Accessibility

### Q16: "How did you test with actual users?"

**Answer:** We have not yet conducted formal user testing with non-engineers. This is a known gap. Our design assumptions are based on:
- Domain knowledge of Indian electricity billing (team members have family experience with DISCOM complaints).
- Hindi translations reviewed by native speakers.
- Accessibility basics (content descriptions, minimum touch targets of 48-56dp, colour contrast using our design system).

We intend to test with five non-engineer users (including older readers) after the physical device validation is complete, specifically:
- Can they navigate from "Why is my bill high?" to a diagnosis?
- Can they restate the Hindi conclusion in their own words?
- Do they understand which evidence is included in a complaint letter?

---

### Q17: "How do you handle devices without a camera or with camera denied?"

**Answer:** The app has a gallery fallback for every capture mode:
- Meter photos: can be chosen from gallery. EXIF date is read; if missing, the user types the date.
- Bill photos: same gallery fallback.
- LED test videos: can be chosen from gallery. The app validates film speed (rejects slow-motion/time-lapse), duration (rejects >2 minutes), and reads metadata for the date.
- Camera permission denied: the app shows a "No camera" screen with the gallery button prominent. The meter test and LED counting still work with pre-recorded videos.

This was a deliberate design choice — about 15-20% of budget Android phones in India have non-functional or poor-quality rear cameras.

---

### Q18: "What about users who can't read Hindi or English?"

**Answer:** This is a genuine limitation. The app currently supports English and Hindi text. Users who are not literate in either language cannot use the app independently. Adding voice guidance (Android TTS for Hindi) and regional language translations (Marathi, Telugu, Tamil, Bengali) would address this. The proposal mentions voice capabilities; these are in our roadmap but not implemented in the current build.

---

## Future & Sustainability

### Q19: "What's your business model? How will you sustain this?"

**Answer:** BijliCheck is designed as a public-good application. Our current model is:
- **Free for all users** — no ads, no in-app purchases, no data monetization.
- **Open-source friendly** — the architecture supports community contributions (new DISCOM tariffs, regional translations, bug fixes).

For sustainability, we would consider:
- Grants from consumer protection organizations or energy regulators.
- Partnerships with DISCOMs (white-label complaint management).
- A paid "pro" version for electricians and energy auditors with advanced features.

We are not pursuing a venture-funded, data-monetization model — it would conflict with our privacy-first architecture.

---

### Q20: "What's next for BijliCheck after the hackathon?"

**Answer:** Our immediate priorities:
1. Complete the diagnosis engine merge and physical device validation (this week).
2. Add confirmed tariff rates for UP and AP by verifying the official gazette publication dates.
3. Conduct user testing with five non-engineer households.
4. Publish on an open-source platform with contribution guidelines for adding new DISCOMs.

Longer term:
5. Regional language support (Marathi, Telugu, Tamil).
6. Voice-based Hindi guidance for low-literacy users.
7. PDF bill import (not just camera/gallery).
8. Prepaid meter support (the module exists but needs SMS/input integration).
9. A web dashboard for energy auditors managing multiple households.

---

## Edge Cases & Tough Questions

### Q21: "What if the user's meter is inside a dark box and the photo is unreadable?"

**Answer:** The app handles this gracefully:
- The meter OCR returns `Subject.UNCLEAR` and tells the user: "Go closer or turn the light on and take it again. You can also type the details in."
- All fields (meter number, pulse rate, kWh reading) are manually editable.
- The torch/flashlight can be toggled from the camera viewfinder.
- The gallery fallback means they can use a photo taken with a different phone or a friend's camera.

The seven-segment reader specifically handles dark backgrounds (it searches for bright digit regions against dark surroundings, as LCD digits are lighter than the meter body).

---

### Q22: "What if the bill is in a regional language besides Hindi or English?"

**Answer:** The ML Kit model we bundle is the Latin-script model only. It cannot read Devanagari, Tamil, Telugu, Kannada, or other Indic scripts. If a bill is printed in a regional language:
- The OCR will fail or produce garbage.
- The user can still manually type all bill fields — the bill form accepts manual entry for every field.
- The comparison and verification logic works regardless of the bill's printed language, as it operates on the user-confirmed numbers.

Adding Indic-script OCR would require either Google Play Services' ML Kit (which supports Devanagari in the cloud) or a separate model bundle — both would increase app size and potentially require network access.

---

### Q23: "What about three-phase meters? Multiplier factors? CT-operated meters?"

**Answer:** 
- **Three-phase**: The bill form asks whether the supply is 1-phase or 3-phase (MSEDCL only — the category affects fixed charges). The meter label reader can detect phase count from the printed label.
- **Multiplier factor (MF):** The bill form includes a "Multiplying factor" field. When present, billed units = (closing − opening) × MF. Our history builder in `HomeUsage.kt` applies the multiplier to readings: `factor ?: BigDecimal.ONE`.
- **CT-operated meters:** Not explicitly handled. CT meters typically have imp/kWh rates different from direct-connected meters. Our pulse counter uses whatever imp/kWh the user confirms. CT meters with very low pulse rates (e.g., 0.1 imp/kWh) would produce too few pulses for a reliable count in one minute.

---

### Q24: "Can the app detect tampered meters or electricity theft?"

**Answer:** No. The app cannot detect:
- Meter bypass (wiring that routes power around the meter).
- Tampered seals or internal modifications.
- Magnetic interference with the meter.
- Unauthorized load enhancement.

Our meter screening can detect a meter running faster than expected, but it cannot determine whether the cause is a fault, tampering, or external factors. We explicitly avoid claiming theft detection — this is a legal matter for the electricity company and law enforcement, not a consumer app.

---

*These answers are based on the current state of the codebase. No capabilities are claimed that cannot be demonstrated in the current build.*
