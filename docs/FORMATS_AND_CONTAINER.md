# Package Specifications & Klyvo Container Architecture

## 1. Supported Package Formats

| Format | Archive Layout | Manifest Encoding | Split / OBB / Output Handling |
|---|---|---|---|
| **APK** | Single ZIP (`AndroidManifest.xml`, `classes*.dex`, `resources.arsc`, `lib/`, `META-INF/`) | Binary AXML (`ResXMLTree`) | Direct AXML string pool & attribute patching + JAR v1 & APK v2 signing |
| **Multi-APK** | `base.apk` + `split_config.<abi\|dpi\|lang>.apk` | Binary AXML per APK | Combined inspection, base manifest patching, re-signed split bundle |
| **AAB** | `BundleConfig.pb`, `base/manifest/AndroidManifest.xml`, `base/dex/`, `base/resources.pb` | Protocol Buffers (`aapt.pb.XmlNode`) | Structural inspection and metadata extraction/repacking |
| **APKS** | Bundletool output (`splits/*.apk`, `toc.pb`) | Binary AXML + `toc.pb` | Split classification (`base`, `abi`, `dpi`, `lang`) and repackaging |
| **XAPK** | `manifest.json` + Split APKs + `Android/obb/<pkg>/*.obb` | `manifest.json` + Binary AXML | Extracts & updates `manifest.json` alongside split APKs and OBB data |
| **APKM** | `info.json` + `base.apk` + `split_config.*.apk` | `info.json` + Binary AXML | Updates `info.json` fields alongside split APKs |

## 2. Manifest & Category Capabilities

- **Core Android Categories (`android:appCategory`, API 26+)**: `game` (0), `audio` (1), `video` (2), `image` (3), `social` (4), `news` (5), `maps` (6), `productivity` (7), `accessibility` (8).
- **Extended Sub-Categories**: Built-in catalog of 30+ sub-classifications stored via `<meta-data android:name="klyvopkg.app.sub_category" .../>`, plus custom entry creation and remote JSON URL import.

## 3. Klyvo Container Architecture

Containers reside under app-private storage (`filesDir/containers/<containerId>/`) and maintain:
- `container.json`: Container metadata and staged app index (`ContainerAppRecord`).
- `apps/<packageName>/`:
  - `binaries/`: Staged APK / split / archive binaries.
  - `sandbox_data/sandbox_env.json`: Isolated environment variables and state persisted across in-container reinstalls.

Supported container lifecycle operations:
1. **Install / Stage**: Import parsed packages (any of the 6 formats), WebUI inbox uploads, or copies of installed apps.
2. **Reinstall (Keep Data)**: Replaces staged binaries and bumps `reinstallCount` while preserving `sandbox_data/`.
3. **Freeze / Unfreeze**: Marks staged records inactive inside the container without removing binaries or data.
4. **Wipe Sandbox Data**: Resets `sandbox_data/` cleanly.
5. **Export Archive**: Packages the staged app back to `pkg_outputs/` for sharing or SAF export.
