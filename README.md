# Klyvopkg

**Klyvopkg** は、Android 7.0 (API 24) 以降の端末向けに設計された、多機能パッケージ解析・編集・再構築ツール、ファイル / SFTP / FTP マネージャー、ローカル Web サーバー、ハードウェア情報アナライザー、マルチサブシステム・ベンチマーク、プラグイン対応ブラウザを統合した Android アプリケーションです。

- **制作者 / Author**: Hikaproj
- **ライセンス / License**: MIT License ([`LICENSE`](./LICENSE))
- **デフォルトバンドルID / Bundle ID**: `com.hikaproj.app.klyvopkg`
- **対応 Android バージョン**: Android 7.0 (API 24) 〜 Android 16+ (API 37)

---

## 主な機能 / Features

### 1. 6形式パッケージ解析・マニフェスト編集・再構築・署名・抽出
対応フォーマット: **APK / Multi-APK / AAB / APKS / XAPK / APKM**

| 形式 | コンテナ構造 | マニフェスト形式 | 分割 (Split) / OBB 対応 |
|---|---|---|---|
| **APK** | 単一 ZIP (`AndroidManifest.xml`, `classes*.dex`, `resources.arsc`, `lib/`, `META-INF/`) | Binary AXML (`ResXMLTree`) | ユニバーサルまたは単一構成 |
| **Multi-APK** | `base.apk` + `split_config.*.apk` 群 | 各 APK に Binary AXML | ABI / DPI / ロケール分割 |
| **AAB** | `BundleConfig.pb`, `base/manifest/AndroidManifest.xml`, `base/dex/`, `base/resources.pb` | Protocol Buffers (`aapt.pb.XmlNode`) | 動的モジュール & Play Asset Delivery |
| **APKS** | `bundletool` 生成アーカイブ (`splits/*.apk`, `toc.pb`) | Split ごとに Binary AXML + `toc.pb` | ABI / 密度 / 言語 Split |
| **XAPK** | `manifest.json` + Split APK + `Android/obb/<pkg>/*.obb` | `manifest.json` + Binary AXML | Split APK + OBB 拡張データ |
| **APKM** | `info.json` + `base.apk` + `split_config.*.apk` | `info.json` + Binary AXML | Split APK 構成情報付き |

- **バイナリ AXML 直接書き換え**: パッケージ名 (バンドル ID)、`versionCode`、`versionName`、アプリ名 (`android:label`)、`minSdkVersion` / `targetSdkVersion`、`debuggable` / `allowBackup` / `testOnly` フラグ、権限 (`uses-permission`) の追加・削除、`<meta-data>` 追加を実装。
- **全 Android バージョン対応カテゴリ一覧 (内蔵 + URL 取得)**: API 26+ `android:appCategory` (`game`, `audio`, `video`, `image`, `social`, `news`, `maps`, `productivity`, `accessibility`) に加え、ゲーム/アプリ詳細サブカテゴリやカスタム分類タグを内蔵し、外部 JSON URL からの追加取得・カスタム登録にも対応。
- **オンデバイス署名 (JAR v1 + APK Signature Scheme v2)**: BouncyCastle で生成・保持した RSA-2048 鍵ペアにより再構築後の APK / Split 群に署名します。
- **URL からの直接取得 & 導入済みアプリ管理 / 6形式抽出**: 導入済みアプリの一覧表示・詳細解析・メタデータ変更クローン作成、および全 6 形式でのパッケージ抽出が可能です。Root 権限 (`su`) が利用可能な端末では `pm install` / `pm install-create` セッションによる直接インストール・アンインストールにも対応しています。

### 2. フル機能ファイルマネージャー & SFTP / FTP & Web サーバー
- **デュアルペイン・ファイルエクスプローラー**: 分割表示 (Pane A / B)、`/` や `/system`・`/proc`・`/sys` へのクイックジャンプ、SAF ツリーマウント、Root (`su`) モードでの一覧・コピー・移動・リネーム・削除・`chmod`、ブックマーク、MD5 / SHA-1 / SHA-256 / CRC32 チェックサム計算、テキスト/HEX ビューア、ZIP 圧縮・展開、パッケージファイルの直接インスペクタ連携を搭載。
- **SFTP / FTP / FTPS クライアント**: JSch (SFTP) と Apache Commons Net (FTP/FTPS) による接続。接続プリセットとお気に入りパスの保存に対応し、**Windows OpenSSH SFTP サーバー接続時のドライブレター切替バー (`/C:/`, `/D:/`, ...)** を備えています。
- **内蔵 Web サーバー (NanoHTTPD + Foreground Service)**: バインド対象 (`0.0.0.0`、`127.0.0.1`、端末の LAN IP)、ポート番号、共有ディレクトリ範囲、オプション PIN、各機能権限 (ファイル閲覧 / アップロード / リモートパッケージ送信 / 双方向テキスト転送 / アプリ一覧・APK 取得) を細かく設定し、PC や別端末のブラウザから操作できます。

### 3. CPU-Z 相当ハードウェア情報 & メーカーロゴ & 5種ベンチマーク
- **CPU-Z ハードウェア詳細**: SoC 名・メーカー、CPU コア別リアルタイム周波数 (`cpufreq`)・ガバナー・ISA 機能・BogoMIPS、メーカー/SoC ベクターロゴバッジ、EGL/OpenGL ES GPU 情報、ディスプレイ解像度・リフレッシュレート・HDR/広色域、RAM/Swap・ストレージ、バッテリー電圧/電流/温度・サーマルゾーン、カーネル情報、全センサー一覧とライブモニター。
- **ベンチマークスイート**:
  1. **CPU**: シングル & マルチスレッド (SHA-256・素数判定・三角関数演算)
  2. **GPU**: OpenGL ES 2.0 オフスクリーン 1080×1080 シェーダー・トライアングル負荷テスト
  3. **ストレージ**: 32 MB `fsync` 順次読み書き速度 (MB/s) & 4K ランダム書込 IOPS
  4. **ディスプレイ**: Choreographer 90 フレーム VSync 計測・P99 フレーム時間・カラーグラデーション表示テスト
  5. **カメラ**: Camera2 API センサー解像度・ハードウェアレベル・FPS 範囲・RAW 対応計測

### 4. プラグイン対応 WebView ブラウザ
- マルチタブ / シークレットタブ、検索エンジン切替 (DuckDuckGo, Google, Bing, Brave, Startpage, Wikipedia)、ブックマーク、履歴、ページ内検索、デスクトップ表示、強制ダークモード。
- `.apk` / `.apks` / `.xapk` / `.apkm` / `.aab` のダウンロードを自動検出し、ワンタップで Klyvopkg インスペクタへ読み込み可能。
- **JS/CSS プラグイン・ユーザースクリプトエンジン**: ダーク CSS 注入、バナー除去、パッケージリンク強調、リーダー整形などの内蔵プラグインと、URL マッチ条件付きカスタム JS プラグインの追加・切替に対応。

### 5. 115 言語以上対応 & 依存関係安全なデータ管理
- **多言語システム**: 日本語を中心に世界 115 言語以上を内蔵 (RTL 言語レイアウト自動切替対応)。複数 URL からの外部 JSON 言語パック取り込みも可能。
- **依存関係グラフ付きデータ管理・バックアップ・選択削除**: 署名鍵とパッケージ作業領域、SFTP プリセットとお気に入り等の依存関係を厳密に管理し、不整合を起こさずに個別バックアップ・復元・カスケード安全削除を行えます。

---

## GitHub Actions & ビルド設定

| ワークフロー | トリガー | 出力・挙動 |
|---|---|---|
| [`.github/workflows/release.yml`](./.github/workflows/release.yml) | タグ (`v*`) / 手動 | バンドル ID `com.hikaproj.app.klyvopkg`、バージョン番号入り APK (`Klyvopkg-v<ver>-<code>.apk`) を生成し **GitHub Release 下書き (Draft)** を作成 |
| [`.github/workflows/custom-build.yml`](./.github/workflows/custom-build.yml) | 手動 (`workflow_dispatch`) | バンドル ID (`com.hikaproj.app.klyvopkg` または `com.hikaproj.app.klyvopkg.<suffix>`)、各機能の ON/OFF、含める言語リスト、複数カスタム言語 JSON URL を詳細指定してビルド |
| [`.github/workflows/nightly.yml`](./.github/workflows/nightly.yml) | 全コミット (`push`) / 手動 | **JST (`Asia/Tokyo`) の年月日時分秒 (`YYYYMMDDHHmmss`)** をバージョンに含め、バンドル ID `com.hikaproj.app.klyvopkg.nightly` でビルドし、`nightly` タグの **Pre-release** へ **過去のビルドを削除せず追記アップロード** |

### ローカル Gradle ビルドオプション例

```bash
./gradlew assembleRelease \
  -PappBundleId="com.hikaproj.app.klyvopkg" \
  -PappVersionName="1.0.0" \
  -PappVersionCode="10000" \
  -PincludedLanguages="ja,en,zh-Hans" \
  -PfeatureBrowser="true"
```

---

## ライセンス / License

本プロジェクトは **MIT License** のもとで公開されています。詳細は [`LICENSE`](./LICENSE) をご覧ください。
Copyright (c) 2026 Hikaproj.
