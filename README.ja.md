<div align="center">

<img src="docs/showcase/app-icon.png" width="96" height="96" alt="Hikari App Icon" />

# 絵光 · Hikari

**ピュアで心地よい非公式 Pixiv Android クライアント**  
ネイティブ Jetpack Compose ＋ [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2`）で構築 · Material 3 非依存の純粋な COUI デザイン

<p>
  <a href="README.md">简体中文</a> ·
  <a href="README.en.md">English</a> ·
  <strong>日本語</strong> ·
  <a href="README.zh-HK.md">繁體中文（香港）</a>
</p>

<p>
  <a href="https://github.com/silorny/Hikari-Pixiv/releases"><img src="https://img.shields.io/github/v/release/silorny/Hikari-Pixiv?style=flat-square&label=Release&color=007AFF" alt="Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MPL--2.0-orange?style=flat-square" alt="MPL-2.0 License" /></a>
  <img src="https://img.shields.io/badge/Android-14%2B%20(API%2034%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 14+" />
  <img src="https://img.shields.io/badge/COUI--Kit-17.0.2--alpha2-5E5CE6?style=flat-square" alt="COUI-Kit 17.0.2-alpha2" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4.20" />
  <a href="https://github.com/silorny/Hikari-Pixiv"><img src="https://img.shields.io/github/stars/silorny/Hikari-Pixiv?style=flat-square" alt="GitHub Stars" /></a>
</p>

<p>
  <a href="https://hikari-pixiv-site.pages.dev/"><strong>Hikari 公式サイト</strong></a> ·
  <a href="https://github.com/silorny/Hikari-Pixiv/releases"><strong>APK をダウンロード</strong></a> ·
  <a href="#スクリーンショット">スクリーンショット</a> ·
  <a href="#主な特徴">主な特徴</a> ·
  <a href="#クイックスタート">クイックスタート</a> ·
  <a href="#技術仕様とビルド">ビルドとセキュリティ</a> ·
  <a href="#コミュニティと謝辞">コミュニティ</a>
</p>

</div>

---

## スクリーンショット

<div align="center">
<table>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/home_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/home_light.jpg" />
        <img src="docs/showcase/ja/home_light.jpg" width="240" alt="ホームフィードと Pixivision 特集" />
      </picture>
      <br /><sub><strong>ホームと Pixivision 特集</strong><br />おすすめ · ランキング · フォロー新着 · ブックマーク</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/detail_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/detail_light.jpg" />
        <img src="docs/showcase/ja/detail_light.jpg" width="240" alt="作品詳細とアクションバー" />
      </picture>
      <br /><sub><strong>作品詳細とフローティングバー</strong><br />複数ページ · タグ遷移 · クイック操作</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/search_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/search_light.jpg" />
        <img src="docs/showcase/ja/search_light.jpg" width="240" alt="検索とタグ探索" />
      </picture>
      <br /><sub><strong>検索とタグ探索</strong><br />複数タグ入力 · 除外タグ切替</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/author_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/author_light.jpg" />
        <img src="docs/showcase/ja/author_light.jpg" width="240" alt="クリエイターページ" />
      </picture>
      <br /><sub><strong>作者ページと外部リンク</strong><br />ヘッダー画像表示 · 各SNSリンクバッジ</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/reader_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/reader_light.jpg" />
        <img src="docs/showcase/ja/reader_light.jpg" width="240" alt="没入型小説リーダー" />
      </picture>
      <br /><sub><strong>没入型小説リーダー</strong><br />ルビ表示 · 挿絵埋め込み · 組版設定</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/ja/results_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/ja/results_light.jpg" />
        <img src="docs/showcase/ja/results_light.jpg" width="240" alt="カテゴリー別検索結果" />
      </picture>
      <br /><sub><strong>カテゴリー別検索結果</strong><br />イラスト/マンガ · 小説 · ユーザー</sub>
    </td>
  </tr>
</table>
</div>

---

## 主な特徴

| カテゴリ | 機能概要 |
| :--- | :--- |
| **🎨 純粋な COUI デザイン** | Material 3 に依存せず `COUI-Kit 17.0.2-alpha2` の視覚・モーション設計に完全準拠。ライト/ダーク切替、エッジグロウ効果の独立スイッチ、左利き向けフローティングバー配置に対応。 |
| **🏠 ホームとオフラインキャッシュ** | おすすめ・ランキング・フォロー新着・ブックマークの4セクションに加え Pixivision 特集を統合。未ログイン時のタグ補完、アカウント別のローカルキャッシュ、画質設定、R-18 / R-18G / AI フィルターを搭載。 |
| **🔎 多タグ検索と外部リンク連携** | イラスト・マンガ・小説・作者の4タブ検索、タグバブル入力と除外（`-`）切替、サジェスト、人気順、ブックマーク数（`100+`〜`10000+`）・AI・期間フィルターに対応。テキスト選択「絵光で開く」や Pixiv / Pixivision / `pixiv.me` リンクを直接ハンドリング。 |
| **🖼️ ビューアとダウンロード管理** | 全画面ビューアでの縦スクロール/横ページ切替、ダブルタップ多段階ズーム・ピンチズーム、アイコン/背景の全画面プレビューに対応。ダウンロード機能ではリアルタイム速度・一時停止/再開・カスタム命名・自動フォルダ分類・同時実行数制御、オフライン閲覧をサポート。 |
| **📖 没入型小説リーダー** | 公式シリーズ連続閲覧、目次、`[chapter:]` / `[newpage]` / `[[rb:]]` ルビ・挿絵表示に対応。スクロール/厳密ページング切替、全文検索、簡体字・繁体字変換、ルビ表示切替、フォント・行間・余白・音量キーめくり、進捗保存、TXT エクスポートを実装。 |
| **🌐 多言語とアカウント管理** | システムブラウザ / Chrome Custom Tabs 経由の公式 Pixiv OAuth2 PKCE 認証および Refresh Token インポートに対応。アプリ内で 简体中文・繁體中文（香港）・English・日本語・العربية を即時切替可能。 |

---

## クイックスタート

- **動作環境**：Android 14 以上（`minSdk = 34`、`targetSdk = 37`）
- **パッケージ名**：`moe.huiguang.pixiv`
- **現行バージョン**：`0.4.1`

1. [GitHub Releases](https://github.com/silorny/Hikari-Pixiv/releases) から最新の署名済み `app-release.apk` をダウンロードしてインストールします。
2. 初回起動時に利用規約およびプライバシーポリシーへ同意すると、通信機能とバックグラウンド通知ポーリングが有効になります。
3. 「マイページ」または「設定 → アカウント管理」から公式 Pixiv OAuth2 PKCE 認証（または Refresh Token インポート）でログインします。

---

## 技術仕様とビルド

<details>
<summary><strong>🔒 プライバシー・セキュリティとドメイン分離</strong></summary>

- **起動時プライバシーゲート**：初回起動時の同意確認が完了するまで、ネットワーク通信やバックグラウンド通知ポーリングは一切行われません。
- **トークンの暗号化とクラウドバックアップ無効化**：通常のログインはシステムブラウザ / Chrome Custom Tabs 上の Pixiv 公式 OAuth2 で行います。ホーム R-18 混在や Web おすすめソースのために任意の Web セッション連携を実行した場合のみ、画面保護（`FLAG_SECURE`）と HTTPS ドメインホワイトリスト付きの一時的なアプリ内 WebView で `accounts.pixiv.net` にアクセスします（`PHPSESSID` の手動貼り付けにも対応。パスワードは取得せず、終了時に Cookie/キャッシュ/ストレージを即時消去）。OAuth2 トークン、任意の `PHPSESSID`、アカウント識別子等は `AndroidKeyStore`（AES-256-GCM）で暗号化してプライベート領域に保存します。ログアウト時は該当アカウントの暗号化済み認証情報・アカウント別閲覧履歴・ローカルキャッシュ・画像/更新キャッシュを同期削除し（ゲスト閲覧履歴・ダウンロードキューは端末内に保持）、`allowBackup` および `dataExtractionRules` によるクラウド移行を無効化しています。
- **ドメイン境界分離とホワイトリスト検証**：Pixiv Web の `Cookie` は `pixiv.net` / `www.pixiv.net` / `touch.pixiv.net` のみに送信を制限し、OAuth リダイレクトを無効化。ターゲット外ホストやクロスサイト遷移時は機密ヘッダー（`Cookie`、`Authorization`、`Referer`、`Accept-Language`、`Origin`、`X-Csrf-Token`）を自動除去します。
- **ステートレスな更新確認**：「このアプリについて」や更新確認には独立したステートレス HTTP クライアントを使用し、Pixiv の `Referer` や Cookie、端末/言語識別ヘッダーを付与せずに GitHub へ匿名読み取り専用でアクセスします。
- **アプリ内ライセンス表示**：「設定 → このアプリについて → オープンソースライセンス」および [`NOTICE`](NOTICE) に、全ランタイム依存ライブラリのライセンス全文を収録しています。

</details>

<details>
<summary><strong>🛠️ 開発環境とデバッグビルド</strong></summary>

- **JDK**：17 以上（`JAVA_HOME` を有効な JDK 17+ パスに設定）
- **Android SDK**：Platform 37（`compileSdk = 37.1`）、Build-Tools 36
- **構成ベースライン**：Kotlin `2.4.20` · AGP `9.4.1` · Gradle `9.8.0` · Jetpack Compose BOM `2026.08.01`

リポジトリルートで実行（Windows PowerShell）：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"

# 1. 単体テストの実行
.\gradlew.bat :data:testDebugUnitTest :app:testDebugUnitTest

# 2. Release Lint チェックと Debug APK ビルド
.\gradlew.bat :app:lintRelease :app:assembleDebug
```

> 初回ビルド時は Gradle `9.8.0`・AGP・依存関係の取得にインターネット接続が必要です。キャッシュ完了後は `--offline` オプションでオフラインビルドが可能です。

</details>

<details>
<summary><strong>🔐 Release 署名と正式版 APK ビルド</strong></summary>

`app/build.gradle.kts` では `release` バリアントで R8 圧縮/難読化（`isMinifyEnabled = true`）とリソース縮小（`isShrinkResources = true`）を有効化しており、以下の2通りの署名設定に対応しています（いずれも [`.gitignore`](.gitignore) により Git 追跡対象外）。

**方法 1：`signing.properties`（ローカルリリース推奨）**

1. `keytool` でキーストアを作成：

```powershell
New-Item -ItemType Directory -Force -Path "signing" | Out-Null
keytool -genkeypair `
  -v `
  -storetype PKCS12 `
  -keystore "signing\huiguang-release.jks" `
  -alias huiguang `
  -keyalg RSA `
  -keysize 2048 `
  -validity 10000
```

2. [`signing.properties.example`](signing.properties.example) を `signing.properties` にコピーし、パスとパスワードを設定（Windows パスはスラッシュ `/` を使用）：

```properties
KEYSTORE_FILE=signing/huiguang-release.jks
KEYSTORE_PASSWORD=<your-keystore-password>
KEYSTORE_ALIAS=huiguang
KEYSTORE_ALIAS_PASSWORD=<your-key-password>
```

**方法 2：環境変数（CI 環境向け）**

`KEYSTORE_FILE`、`KEYSTORE_PASSWORD`、`KEYSTORE_ALIAS`、`KEYSTORE_ALIAS_PASSWORD` を設定します（環境変数が `signing.properties` より優先されます）。

**正式版 APK の生成**：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"
.\gradlew.bat :app:assembleRelease
```

出力先：
- 署名済み APK：`app/build/outputs/apk/release/app-release.apk`（署名未設定時は `app-release-unsigned.apk` を出力し、デバッグ署名にはフォールバックしません）
- R8 マッピング：`app/build/outputs/mapping/release/mapping.txt`

</details>

<details>
<summary><strong>📂 プロジェクト構成</strong></summary>

```text
Hikari-Pixiv/
├── app/                         # アプリ本体、Compose デザイン層および各画面（:app）
│   ├── src/main/assets/licenses # 同梱オープンソースライセンスおよび COUI-Kit NOTICE 原文
│   ├── src/main/java/moe/huiguang/pixiv/
│   │   ├── design/              # COUI ラッパーと共有デザインコンポーネント
│   │   ├── nav/                 # Activity ルーティング、ディープリンク、テキスト選択連携
│   │   └── ui/                  # ホーム / 検索 / 詳細 / ビューア / ダウンロード / リーダー / マイページ / 設定
│   └── proguard-rules.pro       # Release R8 保持ルールとログ削除設定
├── data/                        # 通信クライアント、パーサー、ダウンロードキュー、暗号化ストレージ（:data）
├── docs/
│   └── showcase/                # README 用スクリーンショット
├── LICENSE                      # Mozilla Public License 2.0
├── NOTICE                       # 著作権表記、免責事項およびサードパーティ一覧
├── signing.properties.example   # ローカル Release 署名テンプレート
└── app/build.gradle.kts         # バージョン設定、R8 最適化および署名読み込み
```

</details>

---

## コミュニティと謝辞

- **GitHub リポジトリ**：[silorny/Hikari-Pixiv](https://github.com/silorny/Hikari-Pixiv)
- **Telegram グループ**：[グループに参加](https://t.me/+PYSc-rhPaWs4Mjhl)
- **Telegram チャンネル**：[@Hikari_Pixiv](https://t.me/Hikari_Pixiv)
- **Discord サーバー**：[コミュニティに参加](https://discord.gg/KM2HwUMbNP)
- **謝辞**：UI フレームワークは [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2` · MPL-2.0）をベースに構築し、`Lucide Icons`、`Coil 3`、`OkHttp`、`JetBrains Compose` を利用しています。

---

## ライセンスと免責事項

- 本プロジェクトの独自ソースコードは [Mozilla Public License 2.0（MPL-2.0）](LICENSE) のもとで公開されています（第 3.2(a) 条に基づき対応するソースコードを上記公式リポジトリより入手可能です）。
- 本アプリは非公式のサードパーティ Pixiv クライアントであり、個人の学習および技術研究目的のみを想定しています。ご利用前に Pixiv 利用規約をご確認・遵守ください。
- サードパーティ製コンポーネントの著作権およびライセンス全文は [`NOTICE`](NOTICE) および [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/) をご参照ください。
