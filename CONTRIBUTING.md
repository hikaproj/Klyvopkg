# Contributing to Klyvopkg

Klyvopkg is licensed under the MIT License by **Hikaproj**. Contributions are welcome.

## Development Environment

- **JDK**: 17
- **Language**: Kotlin + Jetpack Compose (Material 3)
- **Gradle Properties** (for custom or local builds):
  - `-PappBundleId="com.hikaproj.app.klyvopkg.<suffix>"`
  - `-PappVersionName="1.0.0"`
  - `-PappVersionCode="10000"`
  - `-PincludedLanguages="ja,en,ko"` or `"all"`
  - Feature toggles: `-PfeatureInstaller`, `-PfeatureAppManager`, `-PfeatureWebServer`, `-PfeatureRootTools`, `-PfeatureFileManager`, `-PfeatureSftpFtp`, `-PfeatureHardware`, `-PfeatureBenchmark`, `-PfeatureBrowser`, `-PfeatureBrowserPlugins`, `-PfeatureDataBackup`

## Running JVM Unit Tests

```bash
./gradlew :app:testDebugUnitTest --tests "com.example.KlyvoCoreUnitTest"
```

## Custom Language Pack JSON Format

Custom language packs can be imported at runtime via **Settings → Languages → Custom Language Pack URLs**, or baked in during a Custom GitHub Actions build.

```json
{
  "code": "tok",
  "name": "Toki Pona",
  "strings": {
    "nav_packages": "poki",
    "nav_webui": "ilo WebUI",
    "nav_tools": "ilo",
    "nav_settings": "nasin",
    "pkg_pick_file": "o open e lipu"
  }
}
```

Any omitted key automatically falls back to English (`en`).

## Pull Request Checklist

1. Keep UI strings parameterized through `LocalizationEngine` (`vm.t("key")`) with matching entries in `ja` and `en` (verified by `KlyvoCoreUnitTest`).
2. Avoid adding third-party trademarks or promotional buzzwords.
3. Preserve all `signingConfigs` blocks in `app/build.gradle.kts`.
4. Ensure Nightly workflow changes maintain monotonically increasing 32-bit `versionCode` values (`<= 2147483647`).
