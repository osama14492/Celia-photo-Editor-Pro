# CELIA PHOTO EDITOR PRO — V1.8.0

Android photo editor built with Kotlin + Jetpack Compose. Core editor and project storage are local/offline. `versionCode=18`, `versionName=1.8.0`, `minSdk=26`, `targetSdk=35`.

## Included
- Redesigned CELIA Studio home dashboard with a clear new-project action, quick-tool overview, and recent saved projects.
- Android Photo Picker import.
- Independent text and sticker layers: selection, visibility, resize, position, rotation, reorder, delete.
- Save/reopen/delete projects in app-private storage.
- Flatten layers and export to `Pictures/CeliaPhotoEditorPro` on Android 10+.
- Arabic/English interface.
- Brush-based multi-stroke selection masks for targeting precise image regions.
- Prompt-based generative replacement / inpainting through the secure CELIA Worker endpoint, powered by FLUX.1 Fill Pro. The user paints the area, describes the replacement, previews the returned image in the editor, and can continue editing.
- Legacy background-removal endpoint remains in the Worker for compatibility, but it is not the primary editing workflow. Provider API keys must remain on the server and must never be placed in the APK.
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

## CELIA AI generative editing backend

A Cloudflare Worker is included in `ai-worker/`. It accepts an image plus a black/white selection mask and a text prompt at `/edit-image`, calls Black Forest Labs FLUX.1 Fill Pro through Cloudflare Workers AI, downloads the generated image, and returns image bytes directly to the Android app. The legacy `/remove-background` route remains available. It does not store uploaded images. It enforces JPG/PNG/WEBP input, a 12 MB upload limit, HTTPS output, and a basic per-IP rate limit of 6 requests per minute.

### Deploy from Cloudflare
1. In Cloudflare, open **Workers & Pages** and create a Worker connected to this GitHub repository.
2. Set the repository root/build directory to `ai-worker`, and the deploy command to `npm install && npx wrangler deploy`.
3. Keep the `wrangler.jsonc` configuration in that directory. It declares the Workers AI binding and rate-limit binding.
4. Deploy. Open the Worker URL with `/health`; it should return `{"service":"CELIA AI","status":"ok"}`.
5. Copy the Worker HTTPS URL (without `/health`) and add it as the GitHub Actions repository secret `CELIA_AI_REMOVE_BG_URL`.
6. Run **Actions → Build CELIA PHOTO EDITOR PRO → Run workflow**. Install the new `CELIA-SIGNED-RELEASE-APK` so the app contains the endpoint.

### Cost and privacy
The primary generative replacement model, FLUX.1 Fill [pro], is listed by Cloudflare at **US$0.05 per image** (about $5 per 100 images), separate from any applicable Cloudflare plan charges. The legacy Bria background-removal route remains available for compatibility but is not the main editing workflow. Images are sent to the AI provider for processing; the Worker itself does not persist them. Do not publish the endpoint broadly without reviewing account billing and abuse limits.

Provider documentation: https://developers.cloudflare.com/ai/models/black-forest-labs/flux-fill-pro/

## Validation status
The repository includes a JSON project round-trip unit test. GitHub Actions runs the Android unit tests, builds and verifies debug and signed release APKs, and validates the Cloudflare Worker bundle. A successful CI run verifies compilation and APK signing, but a real-phone test and a live Worker inference test are still required before public release.

## Offline and data notes
Project JSON and source images are stored in app-private storage. Uninstalling the app removes that data; export/backup projects before uninstalling. AI requests require internet; all local editing/project functions are designed to work offline.


## CELIA branding update
The Android app uses the CELIA logo from `app/src/main/res/drawable/celia_logo.png` for the launcher icon and editor header.
