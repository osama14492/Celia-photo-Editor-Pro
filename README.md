# CELIA PHOTO EDITOR PRO — V1.6.0

Android photo editor built with Kotlin + Jetpack Compose. Core editor and project storage are local/offline. `versionCode=16`, `versionName=1.6.0`, `minSdk=26`, `targetSdk=35`.

## Included
- Redesigned CELIA Studio home dashboard with a clear new-project action, quick-tool overview, and recent saved projects.
- Android Photo Picker import.
- Independent text and sticker layers: selection, visibility, resize, position, rotation, reorder, delete.
- Save/reopen/delete projects in app-private storage.
- Flatten layers and export to `Pictures/CeliaPhotoEditorPro` on Android 10+.
- Arabic/English interface.
- CELIA AI background-removal client bridge. It is intentionally inactive until a secure HTTPS backend URL is configured. Provider API keys must remain on the server and must never be placed in the APK.
- GitHub Actions workflow: unit tests, debug APK build, APK alignment check, and optional signed release build.

## Build debug APK with GitHub Actions
1. Upload this project folder's contents to a GitHub repository (the Gradle files must be in the repository root).
2. Open **Actions** → **Build CELIA PHOTO EDITOR PRO** → **Run workflow**.
3. Wait for the run to finish. Download `CELIA-DEBUG-APK` from the run's Artifacts.
4. This debug APK is for installation/testing, not a public release. It is not signed with your permanent release key.

## Configure permanent release signing
Create a keystore once and keep a secure backup. Never regenerate it for app updates. Example on a computer with JDK 17:

```bash
keytool -genkeypair -v -keystore celia-release.jks -alias celia -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 celia-release.jks
```

Add these GitHub repository **Actions secrets**:
- `CELIA_KEYSTORE_BASE64`: the full base64 output above.
- `CELIA_KEYSTORE_PASSWORD`: keystore password.
- `CELIA_KEY_ALIAS`: `celia` (or the alias you selected).
- `CELIA_KEY_PASSWORD`: key password.

Run the workflow again. It will additionally create and verify `CELIA-SIGNED-RELEASE-APK`. Keep the keystore and passwords private. Losing the keystore can prevent publishing compatible updates.

## Configure CELIA AI background removal
The app does not call an AI provider directly. Deploy a private backend/proxy that:
- accepts `POST multipart/form-data` at an HTTPS URL;
- accepts the uploaded image in the `image` field;
- calls your chosen image-background-removal provider using a server-side secret;
- responds with the resulting PNG or JPEG image bytes.

Add the full HTTPS endpoint as GitHub Actions secret `CELIA_AI_REMOVE_BG_URL`, then run the workflow again. The URL is compiled into the app; the provider API key is not. Add authentication, quotas, abuse protection, and privacy/retention controls to the backend before public use. Without this endpoint the AI button explains that setup is required; offline editing continues to work.

## Validation status
The repository includes a JSON project round-trip unit test. The GitHub workflow is the intended Android SDK build environment. This source archive itself is **not** proof of a successful Android build or device test. A successful Actions run and installation test on a real phone are still required. No signed APK is included in this archive.

## Offline and data notes
Project JSON and source images are stored in app-private storage. Uninstalling the app removes that data; export/backup projects before uninstalling. AI requests require internet; all local editing/project functions are designed to work offline.
