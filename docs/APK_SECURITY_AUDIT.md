# APK security audit | 19 December 2026

**Decision.** The non-debuggable release passes the host checks below. The phone warning remains unresolved. Keep Android and manufacturer protections enabled. If either identifies a threat, blocks installation or reports risk, stop and retain the exact alert, scanner name, detection identifier, device model and OS version for vendor review. Do not distribute a flagged artifact on the assumption that a signature is a safety certificate.

## Artifact identity

Both APKs use package bijlicheck.app, version 0.1 (1), minimum API 26, target API 35. Application source 7e4c7ac. The release uses the existing release variant. No app code, permissions or dependencies were changed for signing.

| Check | Original submission/BijliCheck.apk | New submission/BijliCheck-release.apk |
|---|---|---|
| Bytes | 54,457,279 | 51,209,782 |
| SHA-256 | 19FE4445BF675BBA544219BC54A37A69814A32439BA8B7575E1B419662FF7A00 | 68274DBD1046EC143CBA610D6377E62C114EE175E114B598828B25368168FB1B |
| Debuggable | True in packaged manifest | False by [Android default](https://developer.android.com/guide/topics/manifest/application-element#debug) with no debug flag in packaged manifest or badging |
| Signing identity | CN=Android Debug, O=Android, C=US | CN=BijliCheck Release, O=BijliCheck, C=IN |
| Certificate SHA-256 | 9711F9CC98644CC220031C0BC6AB55449982BFCF0962259585BE0345F725172E | 3041D521944CE4AE78058D197F22566C056E27936C1FA11C6E3F2E0E23A87BD3 |
| Key and schemes verified | RSA 2048, v2 | RSA 3072, v2 and v3, one signer |

The new self-signed certificate uses SHA256withRSA and runs from 19 December 2026 to 19 December 2056. It establishes continuity for future releases, not independent publisher vetting. A separate API 26-only verification passed v2 with a warning about a reference to newer scheme 3. API 35-only verification passed v3. Normal apksigner verification passed without warnings.

**Installation constraint.** The debug and release keys differ. [Android update signing](https://developer.android.com/studio/publish/app-signing) prevents an in-place replacement. Test on a different clean device if the debug build is installed. Do not uninstall a copy containing household records without preserving what you need. App-private data may be lost. A certificate conflict is separate from the reported risk categories.

## Installer alert

The reported device, privacy/account, system and data risk headings do not name a threat or the detecting product. Possible explanations include unfamiliar sideloaded software, an installer-source warning, a debug certificate or debug flag, or a scanner policy regarding sensitive capabilities. A genuine detection cannot be excluded. [Google Play Protect](https://support.google.com/googleplay/answer/2812853?hl=en) checks apps obtained outside Play as well. We cannot attribute this alert to Play Protect or a particular OEM without the original dialog. A new signature and checksum cannot guarantee acceptance.

## Manifest and permissions

Reviewed app/src/main/AndroidManifest.xml, Gradle merged release manifest and aapt binary manifest/badging from both APKs.

| Permission | Use and assessment |
|---|---|
| android.permission.CAMERA | Capture bills, meters, appliance labels and silent LED footage. CameraScreen.kt, CameraPermission.kt. Camera optional, local picker supported. |
| android.permission.ACCESS_COARSE_LOCATION | Approximate place on an optional saved screening. TruthScreen.kt → FindPlace.kt after Add place. |
| android.permission.ACCESS_FINE_LOCATION | Precise location for the same user-requested evidence. Optional for the core investigation. Retained for existing precision and GPS functionality. Use approximate location or decline if unnecessary. No background location. |
| bijlicheck.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION | App-specific signature permission for AndroidX receiver isolation. No broader device access. |

No internet, network-state, contacts, account, SMS, microphone, broad storage, package installation, overlay, accessibility service, device administrator or background location capability identified. Backup disabled. Release lint still recommends explicit data extraction rules for newer transfer behaviour. No test-only flag or shell profiling override observed.

**Exported components.** MainActivity handles MAIN/LAUNCHER. AndroidX ProfileInstallReceiver requires android.permission.DUMP. DUMP protects the receiver and is not requested by the app. No other exported component found.

**Private components.** CameraX MetadataHolderService, ML Kit discovery service and initialization provider, GoogleApiActivity, AndroidX InitializationProvider, Data Transport JobInfoSchedulerService and AlarmManagerSchedulerBroadcastReceiver. The job service also requires BIND_JOB_SERVICE. No exported evidence provider.

## Code and dependency inspection

- Release runtime graph from Gradle. AndroidX, Compose, CameraX 1.4.2, Coil 2.7.0, bundled ML Kit Latin recognition 16.0.1, Kotlin and the local billing module. Coil brings OkHttp 4.12.0 and Okio 3.9.0. Google libraries include Play Services, Firebase component registration and Data Transport 2.2.6. No unexplained ad SDK, application updater or third-party payload loader identified. The app removes transport backend discovery and internet access. This is not a full CVE or provenance audit.
- Searched production Kotlin for URL literals, explicit clients, sockets, web navigation, dynamic loading and process execution. No explicit external application endpoint found. SDK and documentation URL strings, including a Google APIs hostname, are present in compiled code. Strings do not prove connections. No packet capture or runtime network test was possible.
- LetterScreen.kt renders escaped local HTML and embedded image data via ComplaintHtml.kt. File access is disabled, JavaScript is not enabled. User actions can pass information to print, calendar or sharing apps. The picker and system location provider can involve other services. Private records may contain addresses, coordinates or image metadata. Do not assume app-level encryption.
- Scanned 78 source/build paths and all entries of both APKs for common API/token formats, private-key headers and credential assignments. No matching embedded credentials found. An exploratory scan that removed every zero byte from native code produced artificial long token-like strings. Raw and correctly framed UTF-16 scans were negative. No credential values were printed. Pattern scans cannot rule out every encoded secret.
- Release contains 562 entries, two DEX files, no duplicate names and a valid ZIP CRC. Original debug build contained 15 DEX files. All 16 release native libraries across four ABIs matched cached camera-core 1.4.2, graphics-path 1.0.1 and text-recognition-bundled-common 17.0.0 archives byte for byte. Gradle reported it could not strip these prebuilt libraries. This does not enable Android debugging. DebugProbesKt.bin is a Kotlin coroutines resource. No unexplained secondary APK, JAR, script, Windows executable or signing store identified. Cache matching does not independently authenticate upstream publishers.
- Signed payload comparison against the Gradle release found no changed or missing original entries. Only META-INF signing records were added. DEX inspection found guided cases, appliance details, meter display, pulses, letters and records. No preview stub. Functional equivalence on hardware remains unverified.

## Build, signing and validation

JDK 17, Gradle 8.9 and SDK 35. Warm cache, offline. Gradle completed successfully in 3m 56s.

```powershell
.\gradlew.bat --offline :app:assembleRelease :app:testReleaseUnitTest --rerun :app:testDebugUnitTest --rerun :billing:test --rerun :app:assembleDebugAndroidTest :app:lintRelease :app:dependencies --configuration releaseRuntimeClasspath --no-configuration-cache --continue
python -B docs/billing/reference/check.py
apksigner verify --verbose --print-certs submission\BijliCheck-release.apk
zipalign -c -P 16 4 submission\BijliCheck-release.apk
aapt dump badging submission\BijliCheck-release.apk
aapt dump xmltree submission\BijliCheck-release.apk AndroidManifest.xml
Get-FileHash submission\BijliCheck-release.apk -Algorithm SHA256
```

Release and debug each passed the same 124 unit tests. Billing passed 5 and reference checks passed 4. No failures or skips in Gradle XML. Release lint reported 0 errors and 32 warnings, including dependency, backup, target API and Exif guidance. Twelve instrumentation tests compiled for debug. No connected phone, so no device tests, runtime scans or warning reproduction.

Gradle produces an unsigned release. The separate local signing step used Build Tools 36 zipalign then Build Tools 34 apksigner. ZIP alignment passed. The encrypted PKCS12 key and Windows current-user DPAPI password file are in a restricted directory outside the repository. No passwords in source, Gradle settings or command-line arguments. Keep a protected recovery backup while the original Windows profile is available. Copying a DPAPI file alone does not establish recovery on another account. Never submit signing material. Reuse this same key for subsequent updates.
