# BijliCheck
Mobile-first electricity meter and bill verification app

## Android app

Open the folder in Android Studio, or build with JDK 17 and the Android SDK (platform 35):

```sh
./gradlew testDebugUnitTest :billing:test lintDebug assembleDebug
```

Requires Android 8.0 or later. On Windows, clone to a short path such as `C:\dev\BijliCheck`.

Camera code is in `app/src/main/kotlin`. **Blinking light** records the meter's LED for up to one minute, without sound, at the fastest steady frame rate CameraX reports for the back camera. Saved captures go to the app's private `files/evidence` folder, named by UTC time.

The app then counts the blinks in that video. It finds the light near the middle of the picture, compares it with its surroundings in every frame, and reports a count as sure only if the blinks are evenly spaced throughout. Very fast blinking, gaps in the video, or two lights blinking at different rates are reported as unsure.

**Meter photo** reads the printed label with ML Kit's bundled text model and suggests the meter number, pulse rate, phase and make. The user checks these before saving. A `.properties` file beside the photo keeps both the suggested and the confirmed values.

The kWh number on the display is read by `SegmentDisplay.kt`, because text models misread seven-segment digits and drop the decimal point. It fills in a number only if every digit is clear and a kWh sign is beside it. Otherwise the line stays blank for the user to type.

**Bill** reads a photo of a bill, lets the user correct every line, then checks it with the code in `billing`: the sum of the charges, the units against the readings, and the domestic tariffs of MSEDCL and the UP companies. Billed readings are compared with the user's own saved meter photos. Results are split into what does not match, what to ask about, what matches and what could not be checked. Charges are compared with the tariff only when the bill covers exactly one month. Bill text is read in English only.

The app reads photos the user takes and nothing else: no messages, notifications or other records. `billing/prepaid` and `billing/rights` need those, so they are not part of the app build.

The app has no internet permission, and ML Kit's usage reporting is removed in the manifest.
