<div align="center">

<img src="docs/showcase/app-icon.png" width="96" height="96" alt="Hikari App Icon" />

# Hikari · 绘光

**A Pure, Tactile Third-Party Pixiv Client for Android**  
Built natively with Jetpack Compose & [COUI-Kit](https://github.com/ItosEO/COUI-Kit) (`17.0.2-alpha2`) · Pure COUI visual language without Material 3

<p>
  <a href="README.md">简体中文</a> ·
  <strong>English</strong> ·
  <a href="README.ja.md">日本語</a> ·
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
  <a href="https://hikari-pixiv-site.pages.dev/"><strong>Visit the Hikari website</strong></a> ·
  <a href="https://github.com/silorny/Hikari-Pixiv/releases"><strong>Download APK</strong></a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#highlights">Highlights</a> ·
  <a href="#quick-start">Quick Start</a> ·
  <a href="#technical-details">Build & Security</a> ·
  <a href="#community--credits">Community</a>
</p>

</div>

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/home_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/home_light.jpg" />
        <img src="docs/showcase/en/home_light.jpg" width="240" alt="Home Waterfall & Pixivision" />
      </picture>
      <br /><sub><strong>Home Feed & Pixivision</strong><br />For You · Ranking · Following · Bookmarks</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/detail_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/detail_light.jpg" />
        <img src="docs/showcase/en/detail_light.jpg" width="240" alt="Artwork Detail & Action Bar" />
      </picture>
      <br /><sub><strong>Artwork Detail & Floating Bar</strong><br />Multi-page · Tags · Quick Actions</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/search_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/search_light.jpg" />
        <img src="docs/showcase/en/search_light.jpg" width="240" alt="Search & Tag Discovery" />
      </picture>
      <br /><sub><strong>Search & Tag Discovery</strong><br />Tokenized Tags · Include / Exclude</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/author_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/author_light.jpg" />
        <img src="docs/showcase/en/author_light.jpg" width="240" alt="Author Profile & Link Pills" />
      </picture>
      <br /><sub><strong>Author Profile & Link Pills</strong><br />Banner Preview · Multi-platform Links</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/reader_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/reader_light.jpg" />
        <img src="docs/showcase/en/reader_light.jpg" width="240" alt="Immersive Novel Reader" />
      </picture>
      <br /><sub><strong>Immersive Novel Reader</strong><br />Ruby Furigana · Embedded Art · Typography</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/en/results_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/en/results_light.jpg" />
        <img src="docs/showcase/en/results_light.jpg" width="240" alt="Multi-tab Search Results" />
      </picture>
      <br /><sub><strong>Multi-tab Search Results</strong><br />Illust / Manga · Novel · Authors</sub>
    </td>
  </tr>
</table>
</div>

---

## Highlights

| Area | Capabilities |
| :--- | :--- |
| **🎨 Pure COUI Aesthetics** | Built without Material 3, adhering strictly to the `COUI-Kit 17.0.2-alpha2` design contract with System / Light / Dark appearance, an independent edge-glow toggle, and left-handed floating action bar adaptation. |
| **🏠 Home Feed & Offline Cache** | Four-section feed (For You, Ranking, Following, Bookmarks) with horizontal Pixivision spotlights, curated tag fallback when signed out, per-account isolated local feed cache, tiered image quality, and R-18 / R-18G / AI filters. |
| **🔎 Tokenized Search & Deep Links** | Four-category search (Illust, Manga, Novel, Authors) with multi-tag bubble input and include/exclude (`-`) toggling, autocomplete, popularity sorting, bookmark-count (`100+`–`10000+`), AI, and date-range filters; supports text-selection "Open with Hikari" and Pixiv / Pixivision / `pixiv.me` link handling. |
| **🖼️ Viewer & Download Manager** | Full-screen viewer with vertical continuous scroll and horizontal paging, multi-step double-tap and pinch zoom, plus full-screen avatar/banner previews; download queue supports live speed, pause/resume/retry, custom naming templates, auto-folder rules, concurrency control, and offline playback. |
| **📖 Immersive Novel Reader** | Supports official series navigation, chapter outline, `[chapter:]` / `[newpage]` / `[[rb:]]` ruby furigana and embedded illustrations, scroll & exact pagination modes, full-text search, Simplified/Traditional Chinese conversion, volume-key page turning, auto-saved progress, and TXT export. |
| **🌐 Localization & Accounts** | Official Pixiv OAuth2 PKCE authentication via system browser / Chrome Custom Tabs (plus Refresh Token import), cloud bookmark sync, and live in-app switching across Simplified Chinese, Traditional Chinese (HK), English, Japanese, and Arabic (العربية). |

---

## Quick Start

- **Requirements**: Android 14+ (`minSdk = 34`, `targetSdk = 37`)
- **Application ID**: `moe.huiguang.pixiv`
- **Current Version**: `0.4.1`

1. Download the signed `app-release.apk` from [GitHub Releases](https://github.com/silorny/Hikari-Pixiv/releases) and install it on your device.
2. On first launch, review and accept the User Agreement & Privacy Notice to enable network access and optional background notification polling.
3. Sign in via **Profile** or **Settings → Account Management** using official Pixiv OAuth2 PKCE (or import a Refresh Token).

---

## Technical Details

<details>
<summary><strong>🔒 Privacy, Security & Domain Isolation</strong></summary>

- **Startup Consent Gate**: Network loading and background polling stay blocked until the user explicitly accepts the User Agreement & Privacy Notice on first launch.
- **Encrypted Credentials & Zero Cloud Backup**: Primary sign-in uses system browser / Chrome Custom Tabs for official Pixiv OAuth2 PKCE. Only when you explicitly opt in to bind a supplemental Web session (for Home R-18 mixing or the Web recommendation source) does a temporary embedded WebView visit `accounts.pixiv.net` under `FLAG_SECURE` and an HTTPS domain allowlist (manual `PHPSESSID` paste is also supported) without reading form passwords, wiping cookies/cache/storage immediately on finish. OAuth2 tokens, optional `PHPSESSID`, and account identifiers are encrypted via `AndroidKeyStore` (AES-256-GCM) in private storage. Signing out clears the account's encrypted credentials, per-account browsing history, notification baselines, local favorites/following caches, account caches, and image/update caches (guest browsing history and download queue remain on-device). `allowBackup` and cross-device cloud extraction (`dataExtractionRules`) are disabled.
- **Strict Host Whitelisting & Header Stripping**: Pixiv Web `Cookie` headers are restricted to `pixiv.net`, `www.pixiv.net`, and `touch.pixiv.net`; OAuth/API tokens are bound to official Pixiv HTTPS endpoints with OAuth redirects disabled. Cross-site redirects or non-target hosts automatically strip `Cookie`, `Authorization`, `Referer`, `Accept-Language`, `Origin`, and `X-Csrf-Token`.
- **Stateless Public Update Checks**: Developer profile display, manual update checks, and background release checks use an isolated stateless HTTP client to read GitHub (`api.github.com` / `github.com` / `*.githubusercontent.com`) with zero Pixiv `Referer`, cookies, or device/language tracking headers.
- **In-App License Disclosures**: Full license texts (`MPL-2.0`, `Apache-2.0`, `BSD-3-Clause`, `ISC`, `MIT`, and `COUI-Kit NOTICE`) are bundled in `app/src/main/assets/licenses/` and viewable under **Settings → About → Open Source Licenses**, as well as in [`NOTICE`](NOTICE).

</details>

<details>
<summary><strong>🛠️ Build Requirements & Debug Verification</strong></summary>

- **JDK**: 17+ (`JAVA_HOME` pointing to a valid JDK 17+ installation)
- **Android SDK**: Platform 37 (`compileSdk = 37.1`), Build-Tools 36
- **Toolchain Baseline**: Kotlin `2.4.20` · AGP `9.4.1` · Gradle `9.8.0` · Jetpack Compose BOM `2026.08.01`

Run from the repository root (Windows PowerShell):

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"

# 1. Run unit tests
.\gradlew.bat :data:testDebugUnitTest :app:testDebugUnitTest

# 2. Run Release Android Lint & Debug build
.\gradlew.bat :app:lintRelease :app:assembleDebug
```

> Network access is required on first build to fetch Gradle `9.8.0`, AGP, and dependencies; subsequent builds can append `--offline`.

</details>

<details>
<summary><strong>🔐 Release Signing & APK Build</strong></summary>

`app/build.gradle.kts` enables R8 shrinking/obfuscation (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) for `release`, reading signing config from either method below (both ignored by [`.gitignore`](.gitignore)):

**Option 1: `signing.properties` (Recommended for local releases)**

1. Generate a keystore with `keytool`:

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

2. Copy [`signing.properties.example`](signing.properties.example) to `signing.properties` and fill in your credentials (use forward slashes `/` on Windows):

```properties
KEYSTORE_FILE=signing/huiguang-release.jks
KEYSTORE_PASSWORD=<your-keystore-password>
KEYSTORE_ALIAS=huiguang
KEYSTORE_ALIAS_PASSWORD=<your-key-password>
```

**Option 2: Environment Variables (Ideal for CI)**

Set `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEYSTORE_ALIAS`, and `KEYSTORE_ALIAS_PASSWORD` (environment variables take precedence over `signing.properties`).

**Build the Release APK**:

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"
.\gradlew.bat :app:assembleRelease
```

Outputs:
- Signed APK: `app/build/outputs/apk/release/app-release.apk` (produces `app-release-unsigned.apk` if unconfigured, never falling back to debug signing)
- R8 mapping: `app/build/outputs/mapping/release/mapping.txt`

</details>

<details>
<summary><strong>📂 Project Structure</strong></summary>

```text
Hikari-Pixiv/
├── app/                         # App shell, Compose design system & UI screens (:app)
│   ├── src/main/assets/licenses # Bundled open-source licenses & COUI-Kit NOTICE
│   ├── src/main/java/moe/huiguang/pixiv/
│   │   ├── design/              # COUI wrappers & shared design components
│   │   ├── nav/                 # Activity routing, deep links & text-selection entry
│   │   └── ui/                  # Home / Search / Detail / Viewer / Downloads / Reader / Profile / Settings / About
│   └── proguard-rules.pro       # Release R8 keep & log-stripping rules
├── data/                        # Network clients, parsers, download queue & encrypted stores (:data)
├── docs/
│   └── showcase/                # README showcase screenshots
├── LICENSE                      # Mozilla Public License 2.0
├── NOTICE                       # Copyright notice, disclaimer & third-party inventory
├── signing.properties.example   # Local release signing template
└── app/build.gradle.kts         # App versioning, R8 optimization & signing setup
```

</details>

---

## Community & Credits

- **GitHub Repository**: [silorny/Hikari-Pixiv](https://github.com/silorny/Hikari-Pixiv)
- **Telegram Group**: [Join Chat](https://t.me/+PYSc-rhPaWs4Mjhl)
- **Telegram Channel**: [@Hikari_Pixiv](https://t.me/Hikari_Pixiv)
- **Discord Community**: [Join Server](https://discord.gg/KM2HwUMbNP)
- **Credits**: UI built on [COUI-Kit](https://github.com/ItosEO/COUI-Kit) (`17.0.2-alpha2` · MPL-2.0); powered by `Lucide Icons`, `Coil 3`, `OkHttp`, and `JetBrains Compose`.

---

## License & Disclaimer

- Original source code is licensed under the [Mozilla Public License 2.0 (MPL-2.0)](LICENSE). Pursuant to Section 3.2(a) of MPL-2.0, corresponding source code is available in the official repository above.
- Hikari is an unofficial third-party Pixiv client intended solely for personal learning and technical study. Please review and comply with Pixiv's Terms of Service before use.
- Third-party notices and full license texts are listed in [`NOTICE`](NOTICE) and [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/).
