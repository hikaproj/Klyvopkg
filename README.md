# Klyvopkg

**Klyvopkg** is a modular Android package workstation designed for Android 7.0 (API 24) and newer devices. It combines a 6-format package inspector and manifest patcher, isolated Klyvo Container sandboxes, a dual-pane file and SFTP/FTP manager, an embedded LAN WebUI server, a hardware telemetry analyzer with multi-subsystem benchmarks, and a plugin-enabled browser.

- **Author**: Hikaproj
- **License**: MIT License ([`LICENSE`](./LICENSE))
- **Default Application ID**: `com.hikaproj.app.klyvopkg`
- **Minimum / Target Android**: Android 7.0 (API 24) — Android 16+ (API 37)

---

## Documentation Index

| Document | Description |
|---|---|
| [`README.md`](./README.md) | Overview, feature reference, and build workflows |
| [`docs/FORMATS_AND_CONTAINER.md`](./docs/FORMATS_AND_CONTAINER.md) | Detailed breakdown of 6 package specifications & Klyvo Container architecture |
| [`docs/PLUGIN_API.md`](./docs/PLUGIN_API.md) | Browser `window.klyvo` plugin SDK, permissions, and JSON schema |
| [`CONTRIBUTING.md`](./CONTRIBUTING.md) | Development setup, build flags, and custom language pack schema |
| [`CHANGELOG.md`](./CHANGELOG.md) | Release and build channel history |

---

## Core Capabilities

### 1. Six-Format Package Inspector, Manifest Patcher & Klyvo Container
Supports **APK, Multi-APK, AAB, APKS, XAPK, and APKM**.

- **Input Sources**: File picker (single or multi-APK), direct HTTP/HTTPS URL fetch, LAN WebUI Inbox, **Android Clipboard** (`http(s)://` URL, local file path, `content://` URI, or installed package ID), and installed device apps.
- **Direct Binary AXML & Container Rewriting**: Edit bundle ID (`package`), `versionCode`, `versionName`, app label (`android:label`), `minSdkVersion` / `targetSdkVersion`, `android:appCategory` across all Android versions + custom sub-categories (built-in + URL JSON import), application flags (`debuggable`, `allowBackup`, `testOnly`), permissions, and `<meta-data>`.
- **On-Device Signing & 6-Format Extraction**: Generates and stores an RSA-2048 signing keystore using BouncyCastle (JAR v1 + APK Signature Scheme v2). Installed apps can be extracted back into any of the 6 formats.
- **Klyvo Container (Isolated Virtual Sandbox)**: Create, clone, and delete isolated container profiles under app-private storage (`filesDir/containers/`). Stage packages directly into a container, run in-container reinstalls while keeping sandbox data, freeze/unfreeze staged apps, wipe sandbox data, inspect staged files, and export archives.
- **Device App Actions**: Standard OS uninstall flow (`ACTION_DELETE`), Store link, Android App Info shortcut, and Root (`su`) single/split APK install, reinstall, and uninstall.

### 2. Dual-Pane File Manager, SFTP/FTP & WebUI Console
- **Dual-Pane File Explorer**: Side-by-side Pane A/B view, quick mounts (`/`, `/sdcard`, `/system`, `/proc`, `/sys`), SAF tree access, Root (`su`) operations (`cp`, `mv`, `rm`, `chmod`), bookmarks, MD5/SHA-1/SHA-256/CRC32 checksums, text & hex viewer, ZIP pack/unpack, and direct package loading.
- **SFTP / FTP / FTPS Client**: Built on JSch and Apache Commons Net with saved connection presets, remote favorites, and a **Windows OpenSSH SFTP drive switcher (`/C:/`, `/D:/`, ...)**.
- **Embedded WebUI Server (NanoHTTPD + Foreground Service)**: Configurable bind interface (`0.0.0.0`, `127.0.0.1`, LAN IPv4), port, shared directory scope, optional access PIN, and per-endpoint toggles. Serves a crisp editorial console supporting **20+ languages**, drag-and-drop uploads with progress, directory breadcrumbs, live clipboard transfer, container status, and installed app APK pull.

### 3. Hardware Telemetry Analyzer & Benchmarks
- **Hardware & SoC Inspector**: Real-time SoC vendor and model, per-core `cpufreq` clocks and governors, ISA flags, BogoMIPS, vector manufacturer/SoC emblems, OpenGL ES / EGL GPU telemetry, display resolution and refresh modes, RAM/Swap/mount table, battery voltage/current/thermal zones, kernel details, and live sensor streaming.
- **5-Subsystem Benchmark Suite**: CPU (single & multi-thread SHA-256/matrix/primes), GPU (OpenGL ES 2.0 1080×1080 offscreen shader pass), Storage (32 MB `fsync` sequential R/W & 4K random IOPS), Display (90-frame Choreographer VSync pacing + color gradient test), and Camera2 capability inspection.

### 4. Plugin-Enabled WebView Browser
- Defaults to Google Search, with multi-tab management, incognito tabs, selectable search engines, bookmarks, history, find-in-page, desktop UA mode, force dark rendering, and clipboard URL paste-and-go.
- Automatically intercepts `.apk`, `.apks`, `.xapk`, `.apkm`, and `.aab` downloads for one-tap loading into the Package Inspector.
- Supports custom JS/CSS plugins via the `window.klyvo` SDK (see [`docs/PLUGIN_API.md`](./docs/PLUGIN_API.md)).

### 5. Multilingual Localization (115+ Catalog / 20 Full UI Packs) & Dependency-Safe Backup
- Includes 115+ languages in the language selector with RTL layout direction support, system auto-detection, **20 built-in full UI translations** across both the Android app and WebUI, and custom JSON URL pack import.
- Dependency graph engine tracks relationships (e.g., `CONTAINERS` → `PKG_WORKSPACE` → `SIGNING_KEYS`, `SFTP_FAVORITES` → `SFTP_PRESETS`) to prevent broken partial deletions or restores.

---

## GitHub Actions & Build Configuration

| Workflow | Trigger | Behavior |
|---|---|---|
| [`.github/workflows/release.yml`](./.github/workflows/release.yml) | Tag `v*` or manual dispatch | Builds `com.hikaproj.app.klyvopkg`, produces `Klyvopkg-v<versionName>-<versionCode>.apk` + `.sha256`, and creates/updates a **GitHub Release Draft**. |
| [`.github/workflows/nightly.yml`](./.github/workflows/nightly.yml) | Every branch commit or manual dispatch | Uses **JST (`Asia/Tokyo`) `YYYYMMDDHHmmss`** in `versionName` and monotonic 32-bit JST `versionCode` with bundle ID `com.hikaproj.app.klyvopkg.nightly`. Appends timestamped APKs to the `nightly` **Pre-release** without deleting prior builds. |
| [`.github/workflows/custom-build.yml`](./.github/workflows/custom-build.yml) | Manual dispatch | Configures bundle suffix (`com.hikaproj.app.klyvopkg.<suffix>`), granular feature flags, included languages, and custom language pack URLs. |

### Local Gradle Build Example

```bash
./gradlew assembleRelease \
  -PappBundleId="com.hikaproj.app.klyvopkg" \
  -PappVersionName="1.0.0" \
  -PappVersionCode="10000" \
  -PincludedLanguages="all" \
  -PfeatureHardware="true" \
  -PfeatureBrowser="true"
```

---

## License

Released under the **MIT License**. Copyright (c) 2026 Hikaproj. See [`LICENSE`](./LICENSE).
