# Health India 360 and SuperCore integration guide

Health India 360 integrates with SuperCore as a signed Android client. Health India 360 does not implement APK downloading, release metadata fetching, update installation, or PackageInstaller calls. SuperCore owns those operations.

## Components and responsibilities

| Component | Responsibility |
|---|---|
| Health India 360 | Bind to SuperCore, register its GitHub repository, report a new app session, receive status callbacks, and continue operating if SuperCore is unavailable. |
| SuperCore | Verify the Binder caller, persist the caller-to-repository mapping, fetch release metadata, evaluate update gates, download the APK, request installation, and report status. |
| AIDL contract | Defines the Binder calls shared by both applications. |
| GitHub release metadata | Describes the Health India 360 APK and the minimum Android SDK required to install it. |
| Shared release certificate | Allows the SuperCore signature permission and Android update continuity checks to work. |

This separation keeps update authority in SuperCore. The Health India 360 process never needs `REQUEST_INSTALL_PACKAGES`, a download cache, or a PackageInstaller session for SuperCore-managed updates.

## Binder contract

The shared AIDL files are under `app/src/main/aidl/com/supercore/service/pkg/` in Health India 360 and contain the same package and method signatures exported by SuperCore.

`ISuperCoreConnector` exposes:

```aidl
interface ISuperCoreConnector {
    void registerAndCheckUpdate(String githubRepoUrl, IUpdateStatusCallback callback);
    void onAppSessionStart();
    void unregisterApp();
}
```

`IUpdateStatusCallback` is a one-way callback:

```aidl
oneway interface IUpdateStatusCallback {
    void onStatus(String packageName, String state, String detail);
}
```

The AIDL package is `com.supercore.service.pkg`. It must remain identical in both applications. A package rename or a hand-edited contract causes Binder incompatibility.

## Client implementation in Health India 360

`app/src/main/java/com/healthindia360/app/supercore/SuperCoreClient.kt` is the only client-side integration class.

The client uses the SuperCore package name `com.supercore.service.package` and the explicit bind action:

```text
com.supercore.service.package.ACTION_BIND_CORE
```

`start()` creates an explicit package-scoped intent and calls `bindService()` with `BIND_AUTO_CREATE`. It does nothing if the client is already bound. A `SecurityException` is converted into a quiet `ERROR` status so the health application remains usable when SuperCore is missing, disabled, or signed with an incompatible certificate.

When `onServiceConnected()` runs, the client converts the returned binder with `ISuperCoreConnector.Stub.asInterface()`. It then performs two calls in order:

1. `registerAndCheckUpdate(HEALTH_REPOSITORY_URL, callback)`
2. `onAppSessionStart()`

The registered repository is:

```text
https://github.com/adsky165ytgamer/Champion-Project
```

The callback records the package name, state, and detail supplied by SuperCore. It does not run installer logic in the Health India 360 process.

`stop()` calls `unregisterApp()`, clears the local binder reference, unbinds the service, and resets the local bound flag. Binder failures are contained with `runCatching`, so an update-service failure cannot crash the health app.

## Activity lifecycle

`MainActivity` owns one lazy `SuperCoreClient` instance. The lifecycle is:

```text
onStart() -> superCoreClient.start()
onStop()  -> superCoreClient.stop()
```

The app also refreshes its health repositories in `onResume()`. This is separate from SuperCore update checking. A health-data refresh does not download an APK or invoke PackageInstaller.

A cold launch therefore follows this sequence:

```text
Application starts
  -> MainActivity.onCreate()
  -> UI is created
  -> MainActivity.onStart()
  -> explicit bind to SuperCore
  -> SuperCore resolves Binder.getCallingUid()
  -> SuperCore registers the verified caller package
  -> SuperCore checks the registered repository
  -> Health India 360 receives a status callback
  -> SuperCore receives onAppSessionStart()
```

## Manifest requirements

Health India 360 declares the SuperCore signature permission:

```xml
<uses-permission
    android:name="com.supercore.service.package.permission.BIND_CORE" />
```

It declares package visibility for Android 11 and later:

```xml
<queries>
    <package android:name="com.supercore.service.package" />
</queries>
```

The app does not declare `QUERY_ALL_PACKAGES`. The explicit package query is enough for the SuperCore bind attempt.

The SuperCore service protects its exported service with the same signature permission. Both APKs therefore need the same release certificate. The Android package names remain different:

```text
SuperCore:       com.supercore.service.package
Health India 360: com.healthindia360.app
```

## Caller verification inside SuperCore

SuperCore does not trust a package name sent by Health India 360. In `SuperCoreService`, the Binder implementation obtains:

```kotlin
val callingUid = Binder.getCallingUid()
```

It resolves the packages belonging to that UID through `PackageManager`. The resolved package is used for registration, status delivery, and registry persistence.

The `registerAndCheckUpdate()` path is:

1. Resolve the verified caller package from the Binder UID.
2. Mark the SuperCore heartbeat.
3. Record the binding and callback.
4. Validate the GitHub repository URL.
5. Save the caller package and repository URL in `AppRegistry`.
6. Link the package to the local device registry.
7. Check the SuperCore enabled state.
8. Run the update check when the legacy updater is enabled, or return the current manual-relay status when it is disabled.

`onAppSessionStart()` repeats caller verification, touches the binding record, clears the package-level prompt suppression policy, rotates the session epoch, and synchronizes the current device snapshot when Firebase authentication is available.

## Update metadata contract

Each Health India 360 release must publish `supercore_app_update_metadata.json` with this structure:

```json
{
  "packageName": "com.healthindia360.app",
  "versionCode": 3,
  "minSdk": 26,
  "apkUrl": "https://github.com/adsky165ytgamer/Champion-Project/releases/download/v3/HealthIndia360-release.apk"
}
```

The update gate is evaluated by SuperCore. The candidate is eligible only when:

1. `packageName` equals `com.healthindia360.app`.
2. `minSdk` is less than or equal to the Android SDK running on the device.
3. The remote `versionCode` is strictly greater than the installed version code.

The version code must increase as an integer. A new display name alone does not trigger an update.

The APK URL must be HTTPS and must point to the release asset that matches the metadata. The release asset must be publicly downloadable by the SuperCore process.

## Signing requirements

Both applications use the same release certificate. This supports:

- The `BIND_CORE` signature permission.
- Android package update continuity.
- SuperCore's release-certificate checks.
- Consistent installation behavior when Health India 360 is updated through SuperCore.

The established SuperCore V3 key is:

```text
keystore: supercore-local-release.jks
alias:    supercore
```

Passwords and keystore files are build inputs only. They must not be committed to either repository.

The Gradle release properties are:

```text
suiteKeystoreFile
suiteKeystorePassword
suiteKeyAlias
suiteKeyPassword
```

A release build must pass all four values. A debug-signed APK is not a valid substitute for an installed release pair.

## End-to-end update sequence

When a user opens Health India 360, the client binds to SuperCore and registers the repository. SuperCore stores the mapping using the verified Binder caller package.

SuperCore fetches the repository's latest metadata over HTTPS. It applies the package, minimum SDK, and strictly-greater version-code gates. If no update is eligible, the callback reports an up-to-date or manual-relay status.

If an update is eligible, SuperCore owns the rest of the operation:

1. Download the APK into SuperCore's private update cache.
2. Validate the downloaded file and metadata.
3. Create a PackageInstaller session.
4. Show the foreground update flow or post the background update notification.
5. Handle pending user action when Android requires confirmation.
6. Report success or a specific failure state through `IUpdateStatusCallback`.

Health India 360 remains responsible only for displaying the status if its UI chooses to surface it.

## Firebase and web-panel relationship

The web panel is hosted at:

```text
https://gen-lang-client-0675781359.web.app
```

The Android SuperCore build is configured with the Firebase project configuration for `gen-lang-client-0675781359` and the relay base URL:

```text
https://asia-south1-gen-lang-client-0675781359.cloudfunctions.net
```

The Android `google-services.json` is local build configuration and is not a service-account credential. Firebase Hosting is deployed. The Functions relay source is implemented under the SuperCore web repository, but the current Firebase service account still needs the `roles/serviceusage.serviceUsageConsumer` IAM role before Functions, Firestore rules, and Storage rules can be deployed.

This means the Binder integration is real and buildable. Live web-panel-to-Android RPC requires the Firebase Functions deployment to complete.

## Verification checklist

### Static checks

- [x] AIDL package is `com.supercore.service.pkg` in both applications.
- [x] Health India 360 declares `BIND_CORE`.
- [x] Health India 360 queries the SuperCore package.
- [x] Health India 360 does not declare `QUERY_ALL_PACKAGES`.
- [x] `SuperCoreClient` uses an explicit package-scoped bind.
- [x] SuperCore resolves the caller from `Binder.getCallingUid()`.
- [x] The repository URL is registered through the AIDL call.
- [x] The metadata package name matches `com.healthindia360.app`.
- [x] The APK version code is an integer and can be increased for future releases.
- [x] The release pair uses the established shared certificate.

### Device checks

Install both release APKs on the same device. Confirm that SuperCore is enabled and that Health India 360 can bind without a `SecurityException`. Open Health India 360 and filter logcat for `SuperCoreClient` and `SuperCoreService`. A successful session should show a connection, registration, caller resolution, and a status callback.

A missing SuperCore installation, a disabled service, a certificate mismatch, or an invalid repository URL should produce a controlled error status. It should not crash Health India 360.

### Release checks

Before publishing a Health India 360 release:

1. Increment `versionCode`.
2. Build with the shared release keystore.
3. Verify the APK package and certificate.
4. Update `supercore_app_update_metadata.json`.
5. Upload the APK and metadata to the expected GitHub release.
6. Install the release on a test device with SuperCore already installed.
7. Open Health India 360 and confirm the callback state.
8. Test the update only when the remote version code is greater than the installed version code.

## Build result for the current integration

The current Health India 360 source already contained the SuperCore integration described above. No duplicate update client or installer path was added.

The release APK was built with the established SuperCore V3 keystore and alias `supercore`.

```text
package:     com.healthindia360.app
versionCode: 3
versionName: 3
minSdk:      26
targetSdk:   35
size:        122180748 bytes
sha256:      d4342a6fd734496238193bb80109b705b8f3e42c37b8c7bcc0741c1f9d13ad6e
```

The APK signature matches SuperCore:

```text
certificate SHA-1:   2506746057ffafc09ca4ed27260c886d2a2bd278
certificate SHA-256: 2d3350ea9a4b6aa799f642386f9a199e7f8b90ecb01e8ae21a2ed238bb8d8471
```

The release Gradle build completed successfully. The host unit-test task was also run, but its twelve failures came from `UnsatisfiedLinkError` while loading the embedded Chaquopy/Python runtime in the JVM test process. The sandbox has Python 3.12 while the project embeds Python 3.11. The release APK was built separately after that host-only test failure and completed successfully.
