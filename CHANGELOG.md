# Changelog

## 0.2.0-alpha.4 · 12 December 2026

- Both handhelds now have the wake confirmation, permission status, preview and settings link in Setup guide and Settings.

## 0.2.0-alpha.3 · 12 December 2026

- Smaller, translucent mint confirmation with a short fade and a Settings preview. The optional Android overlay is touch-through and never requests focus.

## 0.2.0-alpha.2 · 12 December 2026

- Promote a finished single handoff into ongoing two-way sync on both devices using the verified shared version.
- Stream hashes for unchanged files, check committed saves while games run and defer writes to a busy destination.
- Reconnect after package updates and schedule recovery after memory pressure.
- Show a verified receipt once on Odin wake or unlock with notifications enabled.

## 0.2.0-alpha.1 · 12 December 2026

- Added persistent two-device pairing with a six-digit comparison, Keystore protection, NSD discovery, LAN broadcast fallback and manual reconnect.
- Added a landscape dashboard, controller focus, setup guide with Android settings links, game names, transfer history, backup controls and an isolated practice save.
- Added a read-only test inbox, a single-save handoff and per-game opt-in two-way sync for compatible Peanuts default folders.
- Added verified local archives, ancestry-based conflict protection, staged recovery, persistent pending revisions and resumable ZIP transfers.
- Added a connected-device foreground service, file events, bounded CPU wake windows and boot handling.
- Retained the original manual folder and ZIP transfer flow. Updates now use a persistent local signing certificate. CI artifacts use disposable test keys.

## 0.1.0 · 11 December 2026

Initial private test release with a one-time encrypted manual transfer and received ZIP history.
