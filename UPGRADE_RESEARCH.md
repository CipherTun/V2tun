# Upgrade findings for the LibXray migration branch

**Author: Manus AI**  
Checked 9 December 2026.

## Android toolchain and dependencies

Google Play requires new apps and updates to target Android 16, API 36, from 31 August 2026 [1]. The project targets API 36 and compiles against API 37.2 because the selected AndroidX dependencies require the newer compile platform. Android's Android 17 setup guide documents the API 37 platform and the separate `compileSdk` and `targetSdk` settings [2].

The project uses AGP 9.4.1, Gradle 9.8.1, and Kotlin Compose plugin 2.5.0. Kotlin's published compatibility range fully supports AGP through 9.4.1 and Gradle through 9.8.1 [3] [4]. The app's AndroidX, Compose, Coroutines, OkHttp, and ZXing dependencies use the selected current stable releases recorded in `app/build.gradle.kts` [5] [6] [7] [8] [9] [10] [11] [12]. The native build uses Go 1.27.4, the current stable release listed by Go [13]. SSH transport is provided by the LibXray Go engine on this branch.

Material3's current exposed-dropdown API requires a typed menu anchor. The app uses `PrimaryNotEditable` for its read-only dropdown field [14] [15].

## Defects and protocol safeguards

The profile repository now reads through `AtomicFile.openRead()`, which recovers the backup from an interrupted write. Profile/settings mutations use an atomic recovery journal so a process restart can finish a partially persisted operation [16]. Backup restore rejects duplicate profile IDs and normalizes imported profiles and settings before saving.

Android's VPN guidance describes always-on VPN as system-managed [17]. V2-TUN blocks app-level disconnect, route switching, profile deletion, and backup replacement while Android manages the tunnel. The notification and Quick Settings tile explain that Android owns the connection. Startup failures and network changes retry with capped backoff, even when the app's optional auto-reconnect setting is off.

Android exposes `VpnService.isAlwaysOn()` on the VPN service instance and documents no general API for other app components to tell whether the system started that service [17] [20]. The service saves its last observed mode, and the app and tile restore their guards from that preference after process recreation. The cached value is updated when the service observes a start, revoke, or destruction event.

RFC 6455 requires a WebSocket client to mask every frame it sends, including control frames [18]. The libXray SSH payload bridge hardening applies this rule and serializes complete frame writes. URI query decoding also preserves literal `+` characters because Java's `URLDecoder` implements form decoding, where `+` means space [19].

## GitHub Actions build route

The branch workflow runs the libXray Python build-wrapper tests and Go tests, builds an API 24 Android AAR from commit `2c3c08deeb27b8c20e3fb558283b183294a9e2a0`, injects that AAR into the app, and runs the Android JVM tests before assembling an APK. The workflow pins the gomobile module version. It builds a signed release only when release-signing secrets are available; otherwise it builds debug. The exact steps are in [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml).

The local Linux build passed the libXray Go suite and all 9 Python wrapper tests. The matching Android debug route passed all 33 JVM tests and assembled a 47 MB APK. `apksigner` verified its v2 signature; the package contains `arm64-v8a` and `armeabi-v7a` native libraries. No Android device was attached, so runtime VPN and real-server handshakes were not exercised.

## Release R8 and signing

The release build uses AGP 9.4.1's `optimization { enable = true }` DSL for R8 code and resource optimization, with minification mapping and usage reports generated for the release variant [22]. The LibXray AAR keeps its generated `go` and `libXray` JNI classes. The app-specific release keep rule preserves native method names. R8 full mode is the default from AGP 8.0 onward, so runtime-sensitive reflection and native entry points need explicit keep rules [23].

The release build and all 33 Android JVM tests passed. The 25 MB release APK's v2 signature verified. The sandbox had no attached Android device, so the optimized APK was not launched on-device.

## References

[1]: https://developer.android.com/google/play/requirements/target-sdk "Google Play target API level requirement"
[2]: https://developer.android.com/about/versions/17/setup-sdk "Set up the Android 17 SDK"
[3]: https://developer.android.com/studio/releases/gradle-plugin "Android Gradle Plugin release notes"
[4]: https://kotlinlang.org/docs/gradle-configure-project.html "Kotlin Gradle project configuration and compatibility"
[5]: https://developer.android.com/jetpack/compose/bom/bom-mapping "Compose BOM mapping"
[6]: https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/maven-metadata.xml "AndroidX Core KTX Maven metadata"
[7]: https://dl.google.com/dl/android/maven2/androidx/activity/activity-compose/maven-metadata.xml "AndroidX Activity Compose Maven metadata"
[8]: https://dl.google.com/dl/android/maven2/androidx/lifecycle/lifecycle-runtime-ktx/maven-metadata.xml "AndroidX Lifecycle Maven metadata"
[9]: https://dl.google.com/dl/android/maven2/androidx/navigation/navigation-compose/maven-metadata.xml "AndroidX Navigation Compose Maven metadata"
[10]: https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-android/maven-metadata.xml "Kotlinx Coroutines Android Maven metadata"
[11]: https://repo.maven.apache.org/maven2/com/squareup/okhttp3/okhttp/maven-metadata.xml "OkHttp Maven metadata"
[12]: https://repo.maven.apache.org/maven2/com/google/zxing/core/maven-metadata.xml "ZXing Core Maven metadata"
[13]: https://go.dev/dl/?mode=json "Go stable download metadata"
[14]: https://developer.android.com/reference/kotlin/androidx/compose/material3/ExposedDropdownMenuBoxScope "Material3 exposed dropdown menu scope API"
[15]: https://developer.android.com/reference/kotlin/androidx/compose/material3/ExposedDropdownMenuAnchorType "Material3 exposed dropdown menu anchor types"
[16]: https://developer.android.com/reference/android/util/AtomicFile "Android AtomicFile API"
[17]: https://developer.android.com/develop/connectivity/vpn "Android VPN guide"
[18]: https://www.rfc-editor.org/rfc/rfc6455 "The WebSocket Protocol RFC 6455"
[19]: https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/net/URLDecoder.html "Java URLDecoder API"
[20]: https://developer.android.com/reference/android/net/VpnService "Android VpnService API"
[22]: https://developer.android.com/build/shrink-code "Enable app optimization with R8"
[23]: https://developer.android.com/topic/performance/app-optimization/full-mode "R8 full mode"
