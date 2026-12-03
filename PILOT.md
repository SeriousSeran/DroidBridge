# Pixel 6 pilot

The fork starts at `e070a70fa810bfbd7cf8eeba211aafe706844a53`. The pilot branch is `codex/nexus-halo-doorbell`. At `33c7874` the debug build and all 130 standalone unit tests passed, including seven Doorbell tests. This revision is for development. The notification listener and mail transport still need integration.

## Build and install

1. Install the JDK, SDK, NDK and Rust versions in CONTRIBUTING.md. Use the Gradle wrapper. Run the commands below from the repository root.
2. Connect the development phone over authorized ADB and check the serial with `adb devices -l`. Select that serial with `ANDROID_SERIAL` if several devices are listed.
3. Install the debug APK alongside the release app. If installation reports a signing conflict, check which build owns the debug package before changing anything.

```sh
./gradlew :standalone:assembleDebug :standalone:testDebugUnitTest
adb install -r standalone/build/outputs/apk/debug/standalone-debug.apk
adb shell pm path com.droidbridge.standalone.debug
adb shell pm path com.droidbridge.standalone
```

Open **DroidBridge (Debug)**. Enable the necessary permissions for that package. Configure its own token or dedicated tunnel. For Local MCP the default debug port is 18765. Use the endpoint shown in Agent Connection. Run a read-only status request on that connection before testing actions.

## Debug APK evidence

Gradle completed both tasks in the build command above for code commit `33c7874`. The XML results contain 130 tests, zero failures, zero errors and zero skipped tests. Android Build Tools 36.0.0 verified the APK signature. The packaged manifest declares application ID `com.droidbridge.standalone.debug`, version 0.5.9 (5009), ARM64 and x86-64. The SHA-256 of this build is `fcb6b1c0b51cc8b4593d783f1e2ac0cbb674fb05038a527d754a15fa99ea026f`.

In the debug app, open **Agent Connection → Test local MCP connection** to query the runtime for its listener state and endpoint. To preview a rule with synthetic input, tap **Simulate proximity change** twice and check the near and far explanations. For a physical measurement, tap **Try proximity sensor**, cover and uncover the sensor, and tap **Stop sensor preview**. The preview registers a foreground listener and releases it when the screen pauses. Physical readings and external client connectivity still need verification on the debug build.

## Verification record

- [x] Source confirms separate debug identity, app-private settings directory and default port. The release app uses 8765.
- [x] Seven synthetic Doorbell admission tests passed using Kotlin 2.4.10, JDK 17 and JUnit 4.13.2. Tests cover disarming, expiry, reboot, filter rejection, replay across two chats, uncertain delivery after simulated process restart and a failed journal write. The disk-journal case reopens the file between claim, recovery and review.
- [ ] Unmodified baseline APK and unit suite. The original wrapper lacked its executable bit. Running the pinned distribution then exposed missing dependency checksums. The branch corrects the wrapper mode and pins the verified artifacts.
- [ ] Side-by-side device operation. ADB returned an empty device list. The Pixel MCP status confirmed a ready ARM64 SDK 37 runtime, but did not identify it as this debug APK. On the debug connection, observe a benign screen, open Settings, schedule and cancel a harmless action, and reopen the release app.
- [ ] Halo. Implement native dispatch and cancellation, then verify the indicator appears before a harmless effect. Exercise Stop during a running process, check settlement, attempt another action, restart the app and test the lock screen. Record a cancellation as unconfirmed if the process can still run.
- [ ] Doorbell. Connect the file-backed journal to local enrollment, listener admission and authenticated transport. Privately enter test credentials on the phone. Arm for ten minutes, receive one direct message from an enrolled contact, and record status and timing. Repeat while locked after first unlock, offline, in Doze, after restart and after revoking listener access.
- [ ] Private Dot. The owner confirmed a previous manual Gmail signal produced **Doorbell received**. In the private Dot, verify the dedicated sender and case-sensitive subject `MOCHI_WAKE_TEST`, preserve the 30-minute schedule and arm the private task. Record one signal, acknowledgment, fresh WhatsApp Web message and zero outbound replies for both screen-on and locked runs.
- [ ] Context engine. After Halo and Doorbell interface tests, simulate duplicate sensor events and permission loss. Check bounded dashboard history and individual local opt-ins. Verify physical readings against the device separately.

## Rollback

Disarm any active pilot rules, disable the debug tunnel or Local MCP listener, and revoke Accessibility and notification access for **DroidBridge (Debug)** in Android Settings. Remove any test-only ADB forwarding with `adb forward --remove tcp:18765` and open the release app. Production credentials and data live under the release package.

## Future reply mode

Keep replies disabled through the pilot. Before adding a local reply opt-in, both polling and Doorbell runs must atomically claim the same reliable incoming message identity in a shared durable ledger. Verify the sender and the existing one-minute follow-up rule. Simulate concurrent runs and a crash after submission. An ambiguous outcome must require review before another send.
