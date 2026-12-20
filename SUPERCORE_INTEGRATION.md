# SuperCore integration

Health India 360 is a thin SuperCore client. It does not download release metadata, download APKs, or invoke `PackageInstaller` itself.

## Runtime contract

`app/src/main/aidl/com/supercore/service/pkg/` contains the exact contracts exported by SuperCore:

- `ISuperCoreConnector.registerAndCheckUpdate(String githubRepoUrl, IUpdateStatusCallback callback)`
- `ISuperCoreConnector.unregisterApp()`
- `IUpdateStatusCallback.onStatus(String packageName, String state, String detail)`

`SuperCoreClient` binds to `com.supercore.service.package` using the action `com.supercore.service.package.ACTION_BIND_CORE`, registers `https://github.com/adsky165ytgamer/Champion-Project`, and unregisters when the activity stops. If SuperCore is not installed or the signature permission rejects the caller, the app continues normally and records a quiet error status.

## Release metadata

Each Health India 360 release must attach `supercore_app_update_metadata.json` with this schema:

```json
{
  "packageName": "com.healthindia360.app",
  "versionCode": 2,
  "minSdk": 26,
  "apkUrl": "https://github.com/adsky165ytgamer/Champion-Project/releases/download/v1.1.0/HealthIndia360-release.apk"
}
```

The `versionCode` must increase strictly. The APK and SuperCore must be signed with the same release certificate so Android's signature permission and PackageInstaller continuity checks succeed.

## Signing

The release build accepts the shared keystore through Gradle properties or environment variables:

- `suiteKeystoreFile`
- `suiteKeystorePassword`
- `suiteKeyAlias`
- `suiteKeyPassword`

Credentials are intentionally not committed to this repository.
