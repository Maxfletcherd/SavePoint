# SavePoint for Android • 0.1 test
Transfer one game at a time between two awake Android handhelds. No account, VPN, cloud storage or server. Both must be on the same private IPv4 Wi-Fi with client isolation off. A separate phone hotspot can work if it allows devices to communicate.

## First run
Download SavePoint.apk from the same GitHub pre-release on both devices. Back up both games independently before testing. Start with a disposable save. Do not uninstall Peanuts Native.

1. Stop the game on both devices. On the source check the game's Saves area in Peanuts Native. Use an accessible backup folder containing just that game's save contents or a compatible ZIP. If your build offers a custom save location, check that it contains your progress before sharing. Do not choose an entire library, ROM folder or unrelated files. Android restricts the default Android/data path. SavePoint cannot access private files or extract them for you.
2. Tap Share save folder or Share ZIP. The folder option puts its contents at the ZIP root. Empty directories are omitted. The app does not locate or merge separate device saves, profiles or other users automatically. Use a complete compatible backup if needed.
3. On the second device enter the displayed IP and one-time code, then Fetch save. Keep both apps visible. Save the result to local Downloads, avoiding online providers. Received saves can be exported again from Received saves.
4. In Peanuts Native select the correct game and user, back up the existing progress and use Saves → Import save. Verify progress in game before discarding any backup. Reverse roles next time. Never import older progress over newer progress without a backup.

## Scope
This is a foreground handoff, with no background upload, conflict resolution or automatic import. Peanuts Native layouts vary. Test compatibility before relying on it. The receiver retains local ZIPs until app data is cleared. Export them before uninstalling. Android app backup is disabled. ZIPs are unencrypted on disk. Use trusted devices and a trusted network. No telemetry.
 
The sender binds TCP 45831 to a private wlan IPv4 address for one transfer, up to five attempts and a three-minute listening window. The 80-bit random code authenticates the receiver with HMAC-SHA256. A fresh challenge derives a separate AES-GCM key. Receipt confirms decryption only. Verify the receiver has saved the file. Limits are 32 MiB compressed and uncompressed, 2048 entries and 24 folder levels. No automatic retry after disconnect.

## Build
Linux, JDK 17, Android SDK platform 35 and build tools 35.0.0, zip and openssl. Set ANDROID_HOME, then run bash build.sh. Run javac -d /tmp/test Wire.java WireTest.java then java -cp /tmp/test uk.savepoint.local.WireTest for in-memory protocol tests.
GitHub Actions builds a pre-release for main. Each test build uses a new temporary signing key, so future builds require exporting your received files and reinstalling. For consistent local updates use SAVEPOINT_KEY pointing at your own keystore with SIGN_PASS set. Never commit keys or saves.
