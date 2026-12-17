# HealthIndia360 Firebase Cloud Sync

The Android client uses the Firebase project configuration in `app/google-services.json` and signs the existing Google credential into Firebase Authentication. It stores compressed snapshots at `users/{firebaseUid}/sync/payload.gz` in Cloud Storage and stores `versionTimestamp`/`sizeBytes` metadata at `users/{firebaseUid}/sync/meta` in Cloud Firestore.

The Android client never needs a Firebase Admin SDK service-account JSON. Admin credentials must stay outside the repository and are only required for trusted server-side tooling, rule deployment, or a future Cloud Function that sends FCM sync nudges. They must not be packaged into the APK.

Deploy the included `firestore.rules` and `storage.rules` through the Firebase Console or Firebase CLI after selecting the project `gen-lang-client-0410555856`. The rules allow only the authenticated Firebase user whose UID matches the requested account path.

The client FCM receiver accepts only data messages with `type=health_sync_nudge`; the message is a wake-up signal and carries no health records. The receiver then pulls the newer authenticated snapshot from Firestore and Storage.
