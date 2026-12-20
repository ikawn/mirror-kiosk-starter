# Mirror Kiosk Starter

Build a custom Android fitting station with the [iKawn Mirror Android SDK](https://github.com/ikawn/mirror-android-sdk). Browse two sample looks offline, then connect a store backend for live try-on. The [commercial Mirror Kiosk app](https://github.com/ikawn/mirror-kiosk) has a separate distribution channel.

![The tablet starter showing a denim jacket and two selectable looks](docs/preview.png)

## Run the catalogue

Install JDK 17, Android SDK 36, a device or emulator running Android 8.0 or later, curl and a POSIX shell. Set `ANDROID_HOME` and put Android platform-tools on your PATH. From the project root run

```sh
./scripts/prepare-sdk.sh
./gradlew assembleDebug
adb install -r build/outputs/apk/debug/mirror-kiosk-starter-debug.apk
adb shell am start -n com.ikawn.kioskstarter/.KioskActivity
```

The script verifies SHA-256 for SDK 1.0.0 and two catalogue JPEGs fetched from its pinned public commit. The first build needs network access. Subsequent catalogue previews run without an account, camera or credits. Tap **Rose tee** or **Denim jacket** to change the selection.

## Connect a live session

The sample has its own Android package, `com.ikawn.kioskstarter`. Replace the application ID and sample branding before distribution. Leave the Kotlin namespace intact unless you also move the classes. Use your own backend and Platform credentials. The starter never enrolls as an official kiosk or requests device credentials.

1. Run `node --test server/gateway.test.mjs` with Node 22 or later. These tests use a simulated upstream and spend no credits.
2. For an attended trial, use an API key with native session transport enabled. Set an appropriate credit limit and provide `IKAWN_API_KEY` to the **server process only** through your secret manager. Never pass it to Gradle, place it in the APK, or enter it on a tablet.
3. Run `node server/gateway.mjs` in a private terminal. The server binds to loopback port 8787 and shows a single-use operator code. Expose only `POST /sessions` through an HTTPS reverse proxy you control, with trusted TLS, request limits and body and authorization logging disabled. The code expires in five minutes. Restart the trial server for another shopper.
4. Build with your own HTTPS endpoint and install the new build.

```sh
./gradlew assembleDebug -PsessionEndpoint=https://your-store.example/sessions
adb install -r build/outputs/apk/debug/mirror-kiosk-starter-debug.apk
```

5. Tap **Start live try-on**, allow the front camera and enter the store server's code. Starting a real session uses Platform credits. Select another look after the stream is live. Tap **Stop** before handing over the tablet. If prompted, retry stopping and check the session in [Platform](https://platform.ikawn.com/).

The gateway allows a single request UUID per code, passes it as the idempotency key and returns the full successful session response, including queued sessions. It fixes the model to Mirror-1 and resolution to 720p. This is an attended example. For a fleet, replace operator codes with your own managed sign-in, persist idempotency bindings across restarts, reconcile session ends and enforce per-store spending and concurrency limits. Do not expose the sample server directly to the internet.

## Adapt and verify

- `KioskActivity.kt` owns catalogue selection, camera permission, look changes and stop on background. The sample leaves optional buyer signals off. Live use processes camera video. Explain the experience to the shopper and obtain appropriate permission before starting.
- `SessionGateway.kt` accepts only an HTTPS endpoint configured at build time. The one-use code stays in memory. Replace the example authentication when integrating with your backend.
- Replace the example images and product UUIDs with items you own. Use catalogue JPEGs up to 3 MB. The preparation script refreshes Denim.jpg and Rose.jpg.
- Run `./gradlew lintDebug assembleDebug`, test portrait and landscape and confirm that camera denial still allows browsing. Verify your own sessions on physical hardware before a store rollout. This example does not provision Android enterprise lock task mode.

## Licensing

The starter's original source is [MIT licensed](LICENSE). The [compiled SDK and sample assets](https://github.com/ikawn/mirror-android-sdk/blob/78ef581a77a37fb471608150685686a5a4eb09dd/LICENSE) and the [Gradle wrapper](https://github.com/gradle/gradle/blob/v8.14.5/LICENSE) retain their respective terms. The screenshot shows the SDK's sample catalogue. The licence grants no rights to commercial kiosk source, iKawn trademarks or free service usage.
