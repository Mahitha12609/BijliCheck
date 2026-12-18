# BijliCheck
Mobile-first electricity meter and bill verification app

## Android app

Open the folder in Android Studio, or build with JDK 17 and the Android SDK (platform 35):

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Requires Android 8.0 or later. On Windows, clone to a short path such as `C:\dev\BijliCheck`.

Camera code is in `app/src/main/kotlin`. **Meter photo** takes a still of the display. **LED video** records up to one minute, without sound, at the fastest steady frame rate CameraX reports for the back camera. Kept captures are stored in the app's private `files/evidence` folder, named by UTC time.
