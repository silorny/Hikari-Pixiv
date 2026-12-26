<div align="center">

<img src="docs/showcase/app-icon.png" width="96" height="96" alt="Hikari App Icon" />

# 繪光 · Hikari

**純粹、優雅的第三方 Pixiv Android 客戶端**  
基於原生 Jetpack Compose 與 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2`）構建 · 遵循純正 COUI 凝光視覺與互動規範

<p>
  <a href="README.md">简体中文</a> ·
  <a href="README.en.md">English</a> ·
  <a href="README.ja.md">日本語</a> ·
  <strong>繁體中文（香港）</strong>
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
  <a href="https://hikari-pixiv-site.pages.dev/"><strong>瀏覽繪光官網</strong></a> ·
  <a href="https://github.com/silorny/Hikari-Pixiv/releases"><strong>立即下載 APK</strong></a> ·
  <a href="#介面預覽">介面預覽</a> ·
  <a href="#核心特色">核心特色</a> ·
  <a href="#快速開始">快速開始</a> ·
  <a href="#技術與構建文件">構建文件</a> ·
  <a href="#社群與致謝">社群交流</a>
</p>

</div>

---

## 介面預覽

<div align="center">
<table>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/home_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/home_light.jpg" />
        <img src="docs/showcase/zh-hk/home_light.jpg" width="240" alt="首頁瀑布流與特輯" />
      </picture>
      <br /><sub><strong>首頁瀑布流與特輯</strong><br />推薦 · 排行榜 · 動態 · 收藏</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/detail_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/detail_light.jpg" />
        <img src="docs/showcase/zh-hk/detail_light.jpg" width="240" alt="作品詳情與浮動底欄" />
      </picture>
      <br /><sub><strong>作品詳情與操作底欄</strong><br />大圖瀏覽 · 收藏 · 標籤跳轉</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/search_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/search_light.jpg" />
        <img src="docs/showcase/zh-hk/search_light.jpg" width="240" alt="搜尋與標籤探索" />
      </picture>
      <br /><sub><strong>搜尋與標籤探索</strong><br />多標籤組合 · 包含 / 排除過濾</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/author_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/author_light.jpg" />
        <img src="docs/showcase/zh-hk/author_light.jpg" width="240" alt="作者主頁與外鏈膠囊" />
      </picture>
      <br /><sub><strong>作者主頁與外鏈膠囊</strong><br />背景大圖 · 跨平台外鏈識別</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/reader_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/reader_light.jpg" />
        <img src="docs/showcase/zh-hk/reader_light.jpg" width="240" alt="沉浸式小說閱讀器" />
      </picture>
      <br /><sub><strong>沉浸式小說閱讀器</strong><br />振假名注音 · 內嵌插圖 · 排版設定</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-hk/results_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-hk/results_light.jpg" />
        <img src="docs/showcase/zh-hk/results_light.jpg" width="240" alt="多分區搜尋結果" />
      </picture>
      <br /><sub><strong>多分區搜尋結果</strong><br />插畫 / 漫畫 · 小說 · 作者</sub>
    </td>
  </tr>
</table>
</div>

---

## 核心特色

| 模組 | 亮點功能 |
| :--- | :--- |
| **🎨 純正 COUI 凝光美學** | 全應用不依賴 Material 3，嚴格遵循 `COUI-Kit 17.0.2-alpha2` 視覺與動效契約；支援「跟隨系統 / 淺色 / 深色」外觀、「凝光輪廓光」獨立開關與「慣用左手」懸浮操作欄適配。 |
| **🏠 首頁瀑布流與離線緩存** | 整合「推薦」「排行榜」「關注新作」「收藏」分區與 Pixivision 橫向特輯；未登入提供精選標籤兜底，依帳號隔離本機首頁緩存，支援畫質分級及 R-18 / R-18G / AI 內容過濾。 |
| **🔎 多標籤組合與外鏈接管** | 支援插畫 / 漫畫 / 小說 / 作者四分區搜尋、多標籤氣泡與包含/排除（`-`）切換、智能聯想、熱門排序與收藏數（`100+`–`10000+`）/ AI / 時間範圍篩選；支援劃詞「用繪光打開」及 Pixiv / Pixivision / `pixiv.me` 短鏈跳轉。 |
| **🖼️ 檢視器與下載歸檔中心** | 全螢幕大圖檢視器支援縱向連續與左右翻頁切換、多段雙擊與雙指縮放、頭像/封面大圖預覽；下載中心支援即時進度與網速、暫停/繼續/重試、自訂命名格式、自動分類資料夾與並發數配置，已下載作品支援斷網離線瀏覽。 |
| **📖 沉浸式小說閱讀器** | 支援官方系列上下話連讀、章節目錄、`[chapter:]` / `[newpage]` / `[[rb:]]` 振假名與內嵌插圖排版；提供捲動與精確分頁雙模式、全文檢索、簡繁轉換、振假名顯隱、字號/字重/行距/邊距/音量鍵翻頁、進度自動儲存及 TXT 匯出。 |
| **🌐 多語言與帳號生態** | 透過系統瀏覽器 / Chrome Custom Tabs 進行 Pixiv 官方 OAuth2 PKCE 授權及 Refresh Token 匯入，雲端收藏與歷史同步；應用內即時切換简体中文、繁體中文（香港）、English、日本語 與 العربية。 |

---

## 快速開始

- **系統需求**：Android 14 及以上（`minSdk = 34`，`targetSdk = 37`）
- **應用包名**：`moe.huiguang.pixiv`
- **當前版本**：`0.4.1`

1. 前往 [GitHub Releases](https://github.com/silorny/Hikari-Pixiv/releases) 下載最新已簽名 `app-release.apk` 並安裝。
2. 首次啟動須閱讀並同意「用戶協議與隱私聲明」後方會放行網絡與背景通知輪詢。
3. 於「我的」或「設定 → 帳號管理」中透過系統瀏覽器 / Chrome Custom Tabs 完成 Pixiv 官方 OAuth2 PKCE 授權登入（亦可匯入 Refresh Token）。

---

## 技術與構建文件

<details>
<summary><strong>🔒 隱私、安全與網絡域邊界設計</strong></summary>

- **啟動隱私門禁**：首次啟動須確認用戶協議與隱私聲明後才放行網絡載入與背景通知輪詢；拒絕則退出應用。
- **會話憑證加密與零備份**：主登入透過系統瀏覽器 / Chrome Custom Tabs 完成 Pixiv 官方 OAuth2 授權；僅於用戶主動綁定補充網頁工作階段（用於首頁 R-18 混排或 Web 推薦源）時，臨時啟用帶防截屏（`FLAG_SECURE`）與 HTTPS 網域白名單的內建 WebView 存取 `accounts.pixiv.net`（亦支援手動貼上 `PHPSESSID`），不讀取表單密碼，結束後立即清空 Cookie/快取/儲存。OAuth2 存取令牌、刷新令牌、可選 `PHPSESSID` 與帳號識別等皆透過 `AndroidKeyStore`（AES-256-GCM）加密儲存於私有目錄。登出時同步清除該帳號的加密憑證、按帳號隔離的瀏覽歷史、通知基線、本機收藏與關注緩存、帳號緩存及圖片/更新緩存（訪客瀏覽歷史與下載佇列保留於本機）；並已關閉 `allowBackup` 與跨裝置雲端資料遷移（`dataExtractionRules`）。
- **網絡域邊界隔離與白名單校驗**：Pixiv Web `Cookie` 嚴格限定僅傳送至 `pixiv.net`、`www.pixiv.net` 與 `touch.pixiv.net`，OAuth 與 App 令牌僅發往對應 Pixiv 官方 HTTPS 端點（OAuth 禁用重新導向並鎖定官方域）；跨站重新導向或非目標主機時自動剝離 `Cookie`、`Authorization`、`Referer`、`Accept-Language`、`Origin` 與 `X-Csrf-Token`。
- **無狀態公開更新檢查**：「關於」頁顯示開發者公開資料、手動點擊「檢查更新」及背景開啟版本更新通知時，均使用無狀態獨立 HTTP 客戶端匿名唯讀存取 GitHub（`api.github.com` / `github.com` / `*.githubusercontent.com`），不攜帶 Pixiv `Referer`、Cookie 或語言/裝置識別標頭。
- **開源協議內建展示**：應用內「設定 → 關於 → 開放原始碼許可」提供本專案及所有執行期第三方組件的許可資訊及協議原文，完整說明亦見 [`NOTICE`](NOTICE)。

</details>

<details>
<summary><strong>🛠️ 環境需求與原始碼除錯構建</strong></summary>

- **JDK**：17 及以上（構建前確保 `JAVA_HOME` 指向有效 JDK 17+ 安裝目錄）
- **Android SDK**：Platform 37（`compileSdk = 37.1`）、Build-Tools 36
- **構建基線**：Kotlin `2.4.20` · AGP `9.4.1` · Gradle `9.8.0` · Jetpack Compose BOM `2026.08.01`

於倉庫根目錄執行（Windows PowerShell）：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"

# 1. 執行單元測試
.\gradlew.bat :data:testDebugUnitTest :app:testDebugUnitTest

# 2. 執行 Release Android Lint 靜態檢查與 Debug 構建
.\gradlew.bat :app:lintRelease :app:assembleDebug
```

> 首次構建須聯網下載 Gradle `9.8.0`、AGP 與依賴緩存；依賴緩存就緒後可附加 `--offline` 進行離線複現。

</details>

<details>
<summary><strong>🔐 Release 簽名與正式包構建</strong></summary>

`app/build.gradle.kts` 於 `release` 變體中預設開啟 R8 程式碼壓縮/混淆（`isMinifyEnabled = true`）與資源裁剪（`isShrinkResources = true`），並透過以下兩種方式讀取正式簽名配置（均已在 [`.gitignore`](.gitignore) 中忽略，不會提交至 Git）：

**方式一：透過 `signing.properties`（推薦用於本機發佈）**

1. 使用 JDK 內建 `keytool` 產生簽名金鑰庫：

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

2. 複製 [`signing.properties.example`](signing.properties.example) 為根目錄 `signing.properties`，並填入路徑與密碼（Windows 路徑請使用正斜線 `/`）：

```properties
KEYSTORE_FILE=signing/huiguang-release.jks
KEYSTORE_PASSWORD=<your-keystore-password>
KEYSTORE_ALIAS=huiguang
KEYSTORE_ALIAS_PASSWORD=<your-key-password>
```

**方式二：透過環境變數（適合 CI 環境）**

設定以下四個環境變數後直接執行構建即可（環境變數優先權高於 `signing.properties`）：
`KEYSTORE_FILE` · `KEYSTORE_PASSWORD` · `KEYSTORE_ALIAS` · `KEYSTORE_ALIAS_PASSWORD`

**產生正式 APK**：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"
.\gradlew.bat :app:assembleRelease
```

輸出位置：
- 已簽名正式安裝包：`app/build/outputs/apk/release/app-release.apk`（未配置簽名時將產出未簽名包 `app-release-unsigned.apk`，不會退回除錯簽名）
- R8 混淆對映檔：`app/build/outputs/mapping/release/mapping.txt`

</details>

<details>
<summary><strong>📂 工程結構</strong></summary>

```text
Hikari-Pixiv/
├── app/                         # 應用殼層、Compose 設計層與各功能頁面（:app）
│   ├── src/main/assets/licenses # 內建開源協議與 COUI-Kit NOTICE 原文
│   ├── src/main/java/moe/huiguang/pixiv/
│   │   ├── design/              # COUI 適配封裝與共享設計層組件
│   │   ├── nav/                 # Activity 路由、外部連結與劃詞開啟入口
│   │   └── ui/                  # 首頁 / 搜尋 / 詳情 / 檢視器 / 下載 / 閱讀器 / 個人域 / 設定 / 關於
│   └── proguard-rules.pro       # Release R8 混淆保留與日誌裁剪規則
├── data/                        # 網絡客戶端、解析器、下載佇列與本機加密/緩存儲存（:data）
├── docs/
│   └── showcase/                # README 展示截圖資源
├── LICENSE                      # Mozilla Public License 2.0 專案級開源協議
├── NOTICE                       # 版權聲明、免責聲明與第三方開源組件清單
├── signing.properties.example   # 本機 Release 簽名配置範本
└── app/build.gradle.kts         # 應用版本、R8 優化與簽名載入配置
```

</details>

---

## 社群與致謝

- **GitHub 倉庫**：[silorny/Hikari-Pixiv](https://github.com/silorny/Hikari-Pixiv)
- **Telegram 群組**：[加入交流群](https://t.me/+PYSc-rhPaWs4Mjhl)
- **Telegram 頻道**：[@Hikari_Pixiv](https://t.me/Hikari_Pixiv)
- **Discord 社群**：[加入伺服器](https://discord.gg/KM2HwUMbNP)
- **上游 UI 致謝**：介面設計體系基於 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2` · MPL-2.0）構建；圖示與基礎組件鳴謝 `Lucide Icons`、`Coil 3`、`OkHttp` 與 `JetBrains Compose`。

---

## 許可與免責聲明

- 本專案自有原始碼基於 [Mozilla Public License 2.0（MPL-2.0）](LICENSE) 開源發佈；依據 MPL-2.0 第 3.2(a) 條，對應版本原始碼可透過上述官方倉庫取得。
- 本專案為非官方第三方 Pixiv 客戶端，僅供個人學習與技術研究使用，使用前請確認並遵守 Pixiv 社群服務條款。
- 第三方組件的版權、許可協議與上游聲明見 [`NOTICE`](NOTICE) 及 [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/)。
