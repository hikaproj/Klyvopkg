# Changelog

All notable changes to **Klyvopkg** are documented in this file.

## [1.1.0] - 2026-12-18

### Added
- **Klyvo Container**: Multi-container virtual sandbox management (`create`, `clone`, `delete`, stage/install, keep-data reinstall, freeze/unfreeze, sandbox data wipe, file browser, archive export).
- **Clipboard Quick-Load Integration**: Read package URLs (`http(s)://`), local paths, `content://` URIs, or bundle IDs directly from the Android clipboard; 1-tap clipboard push and URL inspection inside the WebUI tab; Paste & Go in the browser omnibox.
- **Documentation Suite**: Added `CHANGELOG.md`, `CONTRIBUTING.md`, `docs/PLUGIN_API.md`, and `docs/FORMATS_AND_CONTAINER.md`.

### Changed
- **Editorial Design System**: Replaced uniform translucent cards and blurred glass effects with an editorial paper-and-ink Material 3 palette (`Light`, `Dark`, `Auto` + optional Dynamic Color), hairline structural dividers, architectural tab strips, and asymmetric workbench rows.
- **WebUI Console Overhaul**: Rebuilt the served NanoHTTPD dashboard without glassmorphism or blur, adding a **20-language** switcher (including RTL support), clickable directory breadcrumbs, live clipboard tools, and container inspection.
- **Expanded Localization**: Added full built-in UI translation dictionaries across 20 major languages (`ja`, `en`, `zh-Hans`, `zh-Hant`, `ko`, `es`, `fr`, `de`, `pt`, `ru`, `it`, `nl`, `pl`, `tr`, `vi`, `th`, `id`, `uk`, `hi`, `ar`) alongside the 115+ language catalog.
- **Hardware Telemetry Naming**: Renamed hardware inspection modules and build properties (`FEATURE_HARDWARE`) to remove third-party product references.
- **Nightly CI Workflow**: Fixed JST `versionCode` generation to stay strictly within Android's 32-bit signed integer limit (`<= 2147483647`), added workflow concurrency protection, and separated tag filters cleanly while preserving all prior Nightly pre-release assets.

## [1.0.0] - 2026-12-17

### Added
- Initial release with 6-format package parsing/repacking (APK, Multi-APK, AAB, APKS, XAPK, APKM), BouncyCastle APK signer, dual-pane file manager, SFTP/FTP client with Windows drive switcher, NanoHTTPD Web server, hardware/benchmark suite, WebView plugin browser, and dependency-safe backup manager.
