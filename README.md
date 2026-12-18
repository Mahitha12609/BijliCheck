# BijliCheck
Mobile-first electricity meter and bill verification app

## Android app

Open the folder in Android Studio, or build with JDK 17 and the Android SDK (platform 35):

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Requires Android 8.0 or later. On Windows, clone to a short path such as `C:\dev\BijliCheck`.

Camera code is in `app/src/main/kotlin`. **Blinking light** records the meter's LED for up to one minute, without sound, at the fastest steady frame rate CameraX reports for the back camera. Saved captures go to the app's private `files/evidence` folder, named by UTC time.

The app then counts the blinks in that video. It finds the light near the middle of the picture, compares it with its surroundings in every frame, and reports a count as sure only if the blinks are evenly spaced throughout. Very fast blinking, gaps in the video, or two lights blinking at different rates are reported as unsure.

**Meter photo** reads the printed label with ML Kit's bundled text model and suggests the meter number, pulse rate, phase and make. The user checks these before saving. A `.properties` file beside the photo keeps both the suggested and the confirmed values. The kWh reading on the display is not read yet.

The app has no internet permission, and ML Kit's usage reporting is removed in the manifest.
