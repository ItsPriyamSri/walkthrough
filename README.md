<img src="assets/branding/walkthrough.svg" alt="Walkthrough" width="480">

Walkthrough is an Android app for documenting personal property during a site visit. Take photos room by room, review the suggested descriptions, and turn the cards you keep into an editable workfile and a PDF.

Image descriptions run on the phone through llama.cpp. Gemini or another OpenAI-compatible vision provider can handle requests the local model cannot finish, but only with permission. The app records descriptions, not monetary valuations.

## Screenshots

<table>
  <tr>
    <td valign="top"><img src="docs/screenshots/sign-up.png" alt="Email and password account creation" width="240"></td>
    <td valign="top"><img src="docs/screenshots/new-visit.png" alt="New visit with purpose selection and optional client details" width="240"></td>
    <td valign="top"><img src="docs/screenshots/local-ai.png" alt="Downloaded local model ready to use, with cloud fallback off" width="240"></td>
  </tr>
  <tr>
    <td>Create an account</td>
    <td>Start a visit</td>
    <td>Set up local AI</td>
  </tr>
</table>

Captured on a physical Android phone with sample data. System bars are cropped out.

## Using the app

Create an account or sign in, then download the model from **More → AI settings**. The download is about 520 MiB and needs 552 MiB of free storage. Keep the app open until setup finishes; an interrupted download can be retried.

Start a visit, add a room, and photograph an object or choose an image from the gallery. Add any details the photo misses. Review the generated card, make corrections, and tap **Keep**. At the end of the visit, generate the workfile, edit it, and share the PDF.

Sign-in is remembered across app restarts. Signing out ends that session. Photos and optional client details stay on the device, so signing into another phone does not transfer them.

## Build it

You need Android Studio or the Android command-line tools, JDK 17 or later, and an ARM64 Android phone running Android 8.0 or later. The project uses SDK 35, NDK `28.2.13676358`, and CMake `3.22.1`. The first build downloads dependencies and the pinned llama.cpp source.

### Firebase setup

1. Create a Firebase project and register an Android app with package name `app.walkthrough`.
2. Download `google-services.json` into `app/`. This file is ignored by Git.
3. Enable **Email/Password** in Firebase Authentication and create a Firestore database.
4. Configure App Check for your project. Debug builds use the debug provider; register the development token in the Firebase console. Release builds use Play Integrity.
5. Deploy the included owner-only Firestore rules to your project:

```sh
firebase deploy --project YOUR_FIREBASE_PROJECT_ID --only firestore:rules
```

The app uses Firebase for accounts and text-record sync, not for AI inference. You do not need Firebase AI Logic, Remote Config, or Firebase Storage.

### Build and install

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew installDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Model files are downloaded in the app rather than bundled with it. `assembleRelease` produces an unsigned APK until you configure signing.

## Optional cloud fallback

Local AI works without a provider key. To enable fallback, copy `.env.example` to `.env`, set your provider details, and rebuild:

```dotenv
AI_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai/
AI_MODEL=your-vision-model
AI_API_KEY=your-key
AI_RESPONSE_FORMAT=json_object
AI_TOKEN_PARAMETER=max_tokens
```

Choose a model available to your provider account. To switch providers, change the base URL, model, and key. The client appends `/chat/completions`, so leave that suffix out of the base URL. The provider must accept HTTPS and OpenAI-style image input.

These are build-time settings. Shell environment variables override `.env`.

- `AI_CLOUD_ENABLED=false` disables cloud requests even when a key is present.
- `AI_RESPONSE_FORMAT=none` supports providers without JSON mode. Output is still validated.
- `AI_TOKEN_PARAMETER=max_completion_tokens` supports providers that require that field.

**A key compiled into an APK can be extracted.** Direct keys are for personal or development builds. For distribution, use an authenticated backend proxy that keeps provider credentials on the server; this repository does not include one.

## How the local model works

The app embeds llama.cpp and libmtmd through JNI and runs **SmolVLM-500M-Instruct Q8_0** with its Q8 vision projector on the CPU. No separate server is needed.

Both model files have pinned revisions, sizes, and SHA-256 checks. A download becomes usable only after verification. Files live in app-private storage and are excluded from backups.

Card output follows a JSON grammar. Workfiles use a request-specific grammar that fixes the room IDs, card IDs, grouping, and item counts, leaving the model to write the descriptions. The decoder rejects missing or misplaced cards. Local inference is serialized, cancellable, and limited to a 4,096-token context with at most 1,024 output tokens.

This is a small model. It can miss details, repeat input, or produce incorrect descriptions. Larger workfiles may exceed its limits. Review the draft before keeping or sharing it; a failed local request offers cloud fallback only when a provider is configured and the upload is approved.

## Data and privacy

- Firebase Auth stores accounts. Firestore stores visit, room, card, and workfile text under the signed-in user's ID.
- Photos and client name/address fields stay on the phone. Client identity fields are used in the PDF header, not AI prompts.
- Cloud photo fallback sends the selected photo and note to the configured provider after per-visit consent. That consent is scoped to the provider and model.
- Workfile fallback separately asks before sending kept text and room names. It does not send photos.
- Provider retention and training terms still apply. Avoid putting sensitive identities in notes or room names.

Local inference does not make the whole app offline-only: initial authentication and text synchronization use Firebase. There is no photo backup or cross-device photo sync.

## Tests

```sh
./gradlew testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest
```

For a connected ARM64 phone:

```sh
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.modelDownload=true \
  -Pandroid.testInstrumentationRunnerArguments.authSignup=true
```

The opt-in flags allow a model download and a real Firebase signup test. The signup test creates and deletes a temporary account through a separate Firebase app instance, leaving the phone's main account signed in. Omit the flags to skip those network-dependent tests.

Last checked on a physical I2304 phone: **57 JVM tests and 15 device tests passed**, with debug and release lint passing. Device coverage includes signup validation, real account creation and sign-in, saved-session restoration, light/dark layouts, large text, landscape, local image recognition, multi-room workfiles, and inference cancellation. Live cloud inference has not been verified; its transport and response handling are covered by mock-server tests.

## Code map

- `app/src/main/java/app/walkthrough/ui/` — Compose screens and shared controls
- `app/src/main/java/app/walkthrough/ai/` — model setup, routing, prompts, and output validation
- `app/src/main/cpp/` — pinned llama.cpp build and JNI bridge
- `app/src/main/java/app/walkthrough/data/` — Firestore records and device-local files
- `app/src/main/java/app/walkthrough/pdf/` — PDF generation
- `app/src/androidTest/` — physical-device UI and integration tests

## License

The app is licensed under [Apache 2.0](LICENSE). [llama.cpp](https://github.com/ggml-org/llama.cpp) uses the MIT license; [SmolVLM](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF) uses Apache 2.0. Google Sans Flex is distributed under the [SIL Open Font License](app/src/main/assets/GoogleSansFlex-OFL.txt).
