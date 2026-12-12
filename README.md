# SavePoint for Android

SavePoint pairs two handhelds over local Wi-Fi. It has no cloud account, relay, subscription, analytics or internet requirement for syncing. Start with **Setup guide** and a disposable practice save. The automatic Peanuts integration is an experimental preview.

## First launch

Open Setup guide on both devices. The optional Usage Access and Display over other apps permissions work together to show a translucent receipt when the emulator opens. Android exposes app activity to SavePoint with Usage Access. SavePoint checks locally while a receipt is waiting and the device is unlocked. It keeps no usage history. Notifications cover service status and conflicts. Battery settings may help while asleep.

## Pair once

1. Install the same signed release on both devices. The original 0.1 test APK used a different key. If Android refuses an update, stop and preserve received ZIPs and app data. Never uninstall Peanuts.
2. Open Devices on both. Choose **Show this device** on one and its address on the other. Compare all six digits on both screens and confirm only if they match. The code expires. A changed address is rediscovered locally. Use **Reconnect by IP** on networks that block discovery.
3. On one handheld select Games → Create practice progress. Check that both show Current and the same short hash. Repeat in reverse. The practice data lives inside SavePoint. The dashboard includes it in the counts.
4. In Setup guide, check notification and battery settings. The links open Android settings directly. Use the Thor's main display. Keep its lid open during initial pairing. The Odin's battery screen may call the option “Allow background usage”. Granting a battery exception is optional and can increase power use. No accessibility service, root, Shizuku or all-files permission is required by this build.

D-pad moves focus, A activates, B goes back, and L1/R1 change tabs. System dialogs follow Android's controller mappings. Touch works separately. To change partners, remove the trust record on both devices. Update both together from the private Releases page in Settings.

## Games and safety

Check the actual active save in Peanuts → game → Saves. Independently back up the correct profile on **both** devices before opting in. The default path is `Android/data/dev.nxnative.android.peanuts/files/saves/<title ID>`. Folder names are matched against an offline title index. You can edit a title locally.

**Apps → Peanuts Native → Enable all eligible games** includes existing and future first-user default folders with established locks. Enable on both handhelds. A game needs a local save on both sides. Only use this mode if every default folder is active. Different histories require a decision in Games. Stop adding new games leaves existing games enabled. Pause app suspends transfers. App settings override default retention and control launch messages.

**Apps → Add another emulator** uses Android’s folder picker. Choose the same app package and enter the same game name on both devices. Grant read access to a local folder containing one game’s saves. Automatic exchange uses private archives. To play a received version, export its ZIP from Games and import through the emulator. Preserve the original first. Restore and conflict choices update the private archive. Independent edits while a received version awaits import pause capture. Reconnect an unavailable folder by repeating setup with the same name. Live replacement requires an emulator-specific safe commit mechanism.

**Review** offers three paths.

- **Test** copies committed data from a read-only source to an app-private inbox on the other handheld. Neither live folder is a target. Choose complementary roles.
- **Send next save only / Receive next save only** takes verified starting snapshots. Wait for matching starting copies. The next stable changed version is sent once. For games containing progress.sav, a progress file must change. An autosave can qualify. The receiver must still match the original and be unlocked by the game. A completed handoff stays sealed. This is a single test per title and direction. End test hides the row and keeps the copies.
- **Live sync** is an explicit opt-in on each handheld, per title. This mode permits replacement of live progress. Start with disposable data. Stop the game on both handhelds to release the lock. A suspended game can keep it. Keep independent backups. Do not switch Peanuts profiles or folders after enabling a game. Pause the game in SavePoint before changing paths or restoring outside the app.

After a successful single handoff, choose Enable two-way sync on both devices to use the same verified version as the baseline. A pending verified receipt appears once when the corresponding app enters the foreground. If a peer is busy, keep the receiving game closed until transfer completes. A persisted Android job checks for service loss at a nominal 15-minute interval. Android may delay it. A process killed under memory pressure can miss immediate changes. Reopening SavePoint starts a scan.

Standard Android storage restrictions can prevent this integration. A visible directory does not prove write access. Picked save folders, legacy saves, additional profiles, removed users and separate variants are not automatically mapped. Do not enable a stale default copy. The app blocks additional profile siblings. Peanuts supports custom locations under Files → Folders → Save folder. For inaccessible locations, use a Peanuts backup with Dashboard → Manual transfers, then import through Peanuts. Android's folder picker and all-files settings cannot reliably grant cross-app access to Android/data. See [Android storage restrictions](https://developer.android.com/training/data-storage/shared/documents-files) and [Peanuts saves and users](https://github.com/igawa6/peanuts-native/blob/main/peanuts-docs/players/faq/saves-and-users.md).

### Versions and recovery

SavePoint watches opted-in folders and checks sizes, timestamps and SHA-256. The main and optional sibling device save are one revision. Working trees and recovery journals are never treated as game folders. Missing or emptied files, unsupported temp/cache paths and unfinished Peanuts transactions block automatic replacement. A game legitimately dropping files may need manual review. Limits per archive are 32 MiB compressed and uncompressed, 2,048 files and 24 path levels. Empty directories are omitted.

Version IDs carry ancestry and the last acknowledged ID is persisted. The latest queued version supersedes older unsent versions. Concurrent branches retain both ZIPs. Choose a version from Games to create a new descendant or postpone. A date alone never resolves a conflict. Long histories beyond 512 ancestors can require manual review. Backup retention defaults to 10 previous versions, configurable in Settings. Incoming data is authenticated, checked against its SHA-256 and staged before replacement. SavePoint uses a private intent record and a Peanuts-compatible restore set to finish an interrupted copy. If recovery is blocked, preserve the app and both save trees. Do not remove lock or journal files. Restore a known verified backup through Backups once the game is closed. Backups and partial transfers reside in app-private storage and disappear if the app is cleared or uninstalled. They have no extra at-rest encryption beyond Android's storage protection.

## Network and battery

One trusted peer at a time. Pairing uses commitments to ephemeral P-256 keys and a six-digit comparison on both devices. Android Keystore wraps the persistent shared secret. Each connection proves possession with HMAC-SHA256 and uses separate AES-GCM session keys and ordered nonces. A private IPv4 Wi-Fi interface is required. Discovery uses NSD and small UDP broadcasts, with TCP/UDP port 45832. Discovery hints are untrusted. An authenticated connection is required to exchange versions. A partial incoming ZIP resumes by content digest and byte offset in 256 KiB blocks. Manual one-off transfers retain the original port 45831 and 20-character code. Use trusted local networks. Hotspots can isolate clients.

An opt-in connected-device foreground service listens for the peer. FileObserver events schedule a short quiet period. Time-limited partial wake locks cover handoffs. Idle checks exchange flags, with periodic full checks for missed events. Reboot startup is requested after unlock where allowed. Force-stop, system power policy, Wi-Fi sleep and [Doze](https://developer.android.com/training/monitoring-device-state/doze-standby) can delay transfers. Both devices must be reachable together. Check Current and the same hash before playing on a second handheld. Pausing automatic sync stops unsolicited sessions. A manual transfer needs the other peer listening.

## Build and update

Use JDK 17 and Android platform 35 with build-tools 35.0.0. Set ANDROID_HOME and put the JDK on PATH. Run `bash test.sh` then `bash build.sh`. Unconfigured builds get disposable keys for CI only. The GitHub Actions verification workflow has read-only permissions. Do not install its artifacts over the release.

Production signing is local. On a new signing identity only, `bash sign-local.sh --init` provisions a macOS Keychain password and a keystore outside the checkout. For existing installs use the original key and `bash sign-local.sh`. Keep a separate secure backup of the key and password. Never include them in Git or upload them to a service. Increment versionCode and versionName, update RELEASE.md and CHANGELOG.md, push and verify CI, then run `bash release.sh` on the signing Mac. The script verifies the repository, passing build, revision, signing fingerprint and checksum before publishing. The release certificate SHA-256 is `6f34e506ee4bf6cbedd30042234580f386b8be6c553e91047fbeee2f477928de`.

The offline index contains public title IDs and names from the [Peanuts Native 0.2.0 catalogue](https://github.com/igawa6/peanuts-native/blob/0aa7a8dbda9d9314033239b3be1ef3b5f0c78775/README.md). No ROMs, artwork, firmware, console keys, user libraries or player files are packaged.
