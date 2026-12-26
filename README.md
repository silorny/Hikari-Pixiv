<div align="center">

<img src="docs/showcase/app-icon.png" width="96" height="96" alt="Hikari App Icon" />

# 绘光 · Hikari

**纯粹、优雅的第三方 Pixiv Android 客户端**  
基于原生 Jetpack Compose 与 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2`）打造 · 遵循纯正 COUI 凝光视觉与交互规范

<p>
  <strong>简体中文</strong> ·
  <a href="README.en.md">English</a> ·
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
  <a href="https://hikari-pixiv-site.pages.dev/"><strong>访问绘光官网</strong></a> ·
  <a href="https://github.com/silorny/Hikari-Pixiv/releases"><strong>立即下载 APK</strong></a> ·
  <a href="#界面预览">界面预览</a> ·
  <a href="#核心特性">核心特性</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#技术与构建文档">构建文档</a> ·
  <a href="#社区与致谢">社区交流</a>
</p>

</div>

---

## 界面预览

<div align="center">
<table>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/home_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/home_light.jpg" />
        <img src="docs/showcase/zh-cn/home_light.jpg" width="240" alt="首页瀑布流与特辑" />
      </picture>
      <br /><sub><strong>首页瀑布流与特辑</strong><br />推荐 · 排行 · 动态 · 收藏</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/detail_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/detail_light.jpg" />
        <img src="docs/showcase/zh-cn/detail_light.jpg" width="240" alt="作品详情与操作底栏" />
      </picture>
      <br /><sub><strong>作品详情与操作底栏</strong><br />原图查看 · 收藏 · 标签跳转</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/search_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/search_light.jpg" />
        <img src="docs/showcase/zh-cn/search_light.jpg" width="240" alt="搜索与标签发现" />
      </picture>
      <br /><sub><strong>搜索与标签发现</strong><br />多标签组合 · 包含 / 排除过滤</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/author_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/author_light.jpg" />
        <img src="docs/showcase/zh-cn/author_light.jpg" width="240" alt="作者主页与外链胶囊" />
      </picture>
      <br /><sub><strong>作者主页与外链胶囊</strong><br />封面预览 · 跨平台外链识别</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/reader_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/reader_light.jpg" />
        <img src="docs/showcase/zh-cn/reader_light.jpg" width="240" alt="沉浸式小说阅读器" />
      </picture>
      <br /><sub><strong>沉浸式小说阅读器</strong><br />振假名注音 · 插图内嵌 · 排版设定</sub>
    </td>
    <td align="center" width="33%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/showcase/zh-cn/results_dark.jpg" />
        <source media="(prefers-color-scheme: light)" srcset="docs/showcase/zh-cn/results_light.jpg" />
        <img src="docs/showcase/zh-cn/results_light.jpg" width="240" alt="多分区搜索结果" />
      </picture>
      <br /><sub><strong>多分区搜索结果</strong><br />插画 / 漫画 · 小说 · 作者</sub>
    </td>
  </tr>
</table>
</div>

---

## 核心特性

| 模块 | 亮点能力 |
| :--- | :--- |
| **🎨 纯正 COUI 凝光美学** | 全应用不依赖 Material 3，严格遵循 `COUI-Kit 17.0.2-alpha2` 视觉与动效契约；支持「跟随系统 / 浅色 / 深色」主题、「凝光轮廓光」独立开关与「惯用左手」悬浮操作栏适配。 |
| **🏠 首页瀑布流与离线缓存** | 集成「推荐」「排行榜」「关注新作」「收藏」分区及 Pixivision 横向特辑；未登录提供精选标签兜底，按账号隔离本地首屏缓存，支持画质分级与 R-18 / R-18G / AI 过滤策略。 |
| **🔎 多标签组合与外链接管** | 支持插画 / 漫画 / 小说 / 作者四分区搜索、多标签气泡与包含/排除（`-`）切换、智能联想、热门排序及收藏数（`100+`–`10000+`）/ AI / 时间范围筛选；支持划词「用绘光打开」及 Pixiv / Pixivision / `pixiv.me` 短链跳转。 |
| **🖼️ 查看器与下载归档中心** | 全屏大图查看器支持纵向连续与左右翻页切换、多段双击与双指缩放、头像/封面大图预览；下载中心支持实时进度与网速、暂停/继续/重试、自定义命名格式、自动分类文件夹与并发数配置，已下载作品支持断网离线浏览。 |
| **📖 沉浸式小说阅读器** | 完整支持官方系列上下话连读、章节目录、`[chapter:]` / `[newpage]` / `[[rb:]]` 振假名与内嵌插图排版；提供滚动与精确分页双模式、全文检索、简繁转换、振假名显隐、字号/字重/行距/边距/音量键翻页、进度自动保存及 TXT 导出。 |
| **🌐 多语言与账号生态** | 支持通过系统浏览器 / Chrome Custom Tabs 进行 Pixiv 官方 OAuth2 PKCE 授权及 Refresh Token 导入，云端收藏与历史同步；应用内实时切换简体中文、繁體中文（香港）、English、日本語 与 العربية。 |

---

## 快速开始

- **系统要求**：Android 14 及以上（`minSdk = 34`，`targetSdk = 37`）
- **应用包名**：`moe.huiguang.pixiv`
- **当前版本**：`0.4.1`

1. 前往 [GitHub Releases](https://github.com/silorny/Hikari-Pixiv/releases) 下载最新签名版 `app-release.apk` 并安装。
2. 首次启动需阅读并同意「用户协议与隐私声明」后方会放行网络与后台通知轮询。
3. 在「我的」或「设置 → 账号管理」中通过系统浏览器 / Chrome Custom Tabs 完成 Pixiv 官方 OAuth2 PKCE 授权登录（也可导入 Refresh Token）。

---

## 技术与构建文档

<details>
<summary><strong>🔒 隐私、安全与网络域边界设计</strong></summary>

- **启动隐私门禁**：首次启动须确认用户协议与隐私声明后才放行网络加载与后台通知轮询；拒绝则退出应用。
- **会话凭证加密与零备份**：主登录通过系统浏览器 / Chrome Custom Tabs 完成 Pixiv 官方 OAuth2 授权；仅在用户主动绑定补充网页会话（用于首页 R-18 混排或 Web 推荐源）时，临时启用带防截屏（`FLAG_SECURE`）与 HTTPS 域名白名单的内置 WebView 访问 `accounts.pixiv.net`（亦支持手动粘贴 `PHPSESSID`），不读取表单密码，结束后立即清空 Cookie/缓存/存储。OAuth2 访问令牌、刷新令牌、可选 `PHPSESSID` 与账号标识等均通过 `AndroidKeyStore`（AES-256-GCM）加密存储在私有目录。退出登录时同步清除该账号的加密凭证、按账号隔离的浏览历史、通知基线、本地收藏与关注缓存、账号缓存及图片/更新缓存（访客浏览历史与下载队列保留于本机）；已关闭 `allowBackup` 与跨设备云端数据迁移（`dataExtractionRules`）。
- **网络域边界隔离与白名单校验**：Pixiv Web `Cookie` 严格限定仅发送至 `pixiv.net`、`www.pixiv.net` 与 `touch.pixiv.net`，OAuth 与 App 令牌仅发往对应 Pixiv 官方 HTTPS 端点（OAuth 禁用重定向并锁死官方域）；跨站重定向或非目标主机时自动剥离 `Cookie`、`Authorization`、`Referer`、`Accept-Language`、`Origin` 与 `X-Csrf-Token`。
- **无状态公开更新检查**：「关于」页展示开发者公开资料、手动点击「检查更新」及后台开启版本更新通知时，均使用无状态独立 HTTP 客户端匿名只读访问 GitHub（`api.github.com` / `github.com` / `*.githubusercontent.com`），不携带 Pixiv `Referer`、Cookie 或语言/设备标识头。
- **开源协议内置展示**：应用内「设置 → 关于 → 开放源代码许可」提供本项目及所有运行时第三方组件的许可信息及协议原文，完整说明亦见 [`NOTICE`](NOTICE)。

</details>

<details>
<summary><strong>🛠️ 环境要求与源码调试构建</strong></summary>

- **JDK**：17 及以上（构建前确保 `JAVA_HOME` 指向有效 JDK 17+ 安装目录）
- **Android SDK**：Platform 37（`compileSdk = 37.1`）、Build-Tools 36
- **构建基线**：Kotlin `2.4.20` · AGP `9.4.1` · Gradle `9.8.0` · Jetpack Compose BOM `2026.08.01`

在仓库根目录执行（Windows PowerShell）：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"

# 1. 运行单元测试
.\gradlew.bat :data:testDebugUnitTest :app:testDebugUnitTest

# 2. 运行 Release Android Lint 静态检查与 Debug 构建
.\gradlew.bat :app:lintRelease :app:assembleDebug
```

> 首次构建需要联网下载 Gradle `9.8.0`、AGP 与依赖缓存；依赖缓存就绪后可附加 `--offline` 进行离线复现。

</details>

<details>
<summary><strong>🔐 Release 签名与正式包构建</strong></summary>

`app/build.gradle.kts` 在 `release` 变体中默认开启 R8 代码压缩/混淆（`isMinifyEnabled = true`）与资源裁剪（`isShrinkResources = true`），并通过以下两种方式读取正式签名配置（均已在 [`.gitignore`](.gitignore) 中忽略，不会提交到 Git）：

**方式一：通过 `signing.properties`（推荐用于本地发布）**

1. 使用 JDK 自带的 `keytool` 生成签名密钥库：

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

2. 复制 [`signing.properties.example`](signing.properties.example) 为根目录 `signing.properties`，并填入密钥路径与密码（Windows 路径请使用正斜杠 `/`）：

```properties
KEYSTORE_FILE=signing/huiguang-release.jks
KEYSTORE_PASSWORD=<your-keystore-password>
KEYSTORE_ALIAS=huiguang
KEYSTORE_ALIAS_PASSWORD=<your-key-password>
```

**方式二：通过环境变量（适合 CI 环境）**

设置以下四个环境变量后直接执行构建即可（环境变量优先级高于 `signing.properties`）：
`KEYSTORE_FILE` · `KEYSTORE_PASSWORD` · `KEYSTORE_ALIAS` · `KEYSTORE_ALIAS_PASSWORD`

**生成正式 APK**：

```powershell
$env:JAVA_HOME = "<path-to-jdk17>"
.\gradlew.bat :app:assembleRelease
```

输出位置：
- 已签名正式安装包：`app/build/outputs/apk/release/app-release.apk`（未配置签名时将产出未签名包 `app-release-unsigned.apk`，不会回退到调试签名）
- R8 混淆映射文件：`app/build/outputs/mapping/release/mapping.txt`

</details>

<details>
<summary><strong>📂 工程结构</strong></summary>

```text
Hikari-Pixiv/
├── app/                         # 应用壳层、Compose 设计层与各功能页面（:app）
│   ├── src/main/assets/licenses # 内置开源协议与 COUI-Kit NOTICE 原文
│   ├── src/main/java/moe/huiguang/pixiv/
│   │   ├── design/              # COUI 适配封装与共享设计层组件
│   │   ├── nav/                 # Activity 路由、外部链接与划词打开入口
│   │   └── ui/                  # 首页 / 搜索 / 详情 / 查看器 / 下载 / 阅读器 / 个人域 / 设置 / 关于
│   └── proguard-rules.pro       # Release R8 混淆保留与日志裁剪规则
├── data/                        # 网络客户端、解析器、下载队列与本地加密/缓存存储（:data）
├── docs/
│   └── showcase/                # README 展示截图资源
├── LICENSE                      # Mozilla Public License 2.0 项目级开源协议
├── NOTICE                       # 版权声明、免责声明与第三方开源组件清单
├── signing.properties.example   # 本地 Release 签名配置模板
└── app/build.gradle.kts         # 应用版本、R8 优化与签名加载配置
```

</details>

---

## 社区与致谢

- **GitHub 仓库**：[silorny/Hikari-Pixiv](https://github.com/silorny/Hikari-Pixiv)
- **Telegram 群组**：[加入交流群](https://t.me/+PYSc-rhPaWs4Mjhl)
- **Telegram 频道**：[@Hikari_Pixiv](https://t.me/Hikari_Pixiv)
- **Discord 社区**：[加入服务器](https://discord.gg/KM2HwUMbNP)
- **上游 UI 致谢**：界面设计体系基于 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（`17.0.2-alpha2` · MPL-2.0）构建；图标与基础组件鸣谢 `Lucide Icons`、`Coil 3`、`OkHttp` 与 `JetBrains Compose`。

---

## 许可与免责声明

- 本项目自有源代码基于 [Mozilla Public License 2.0（MPL-2.0）](LICENSE) 开源发布；依据 MPL-2.0 第 3.2(a) 条，对应版本源代码可通过上述官方仓库获取。
- 本项目为非官方第三方 Pixiv 客户端，仅供个人学习与技术研究使用，使用前请确认并遵守 Pixiv 社区服务条款。
- 第三方组件的版权、许可协议与上游声明见 [`NOTICE`](NOTICE) 及 [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/)。
