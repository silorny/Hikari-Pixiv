# 绘光 · 数据层设计说明

`:data` 是独立于界面的纯逻辑与数据模块，仅依赖 Kotlin 标准库、协程、OkHttp 及 Android `SharedPreferences` / `MediaStore` / `DocumentsContract`，不引入任何 Compose 或 UI 层类型。包名统一为 `moe.huiguang.pixiv.data.*`。

---

## 1. 模块分层与核心入口

### 1.1 网络与会话（`net/`）

| 类型 | 文件 | 职责与约定 |
| --- | --- | --- |
| `PixivApi` | `net/PixivApi.kt` | Web Ajax + `app-api.pixiv.net` 双轨客户端，支持注入 `baseUrl`、`appApiBaseUrl`、`cookieProvider`、`oauthTokenProvider` 与 `debugLogging`。涵盖首页推荐、榜单、关注新作、搜索、作品/作者/系列详情、评论列表/楼中楼/表情与贴图/发布删除、收藏与关注写操作及 `pixiv.me` 重定向解析，所有响应读取与解析均在 `Dispatchers.IO` 完成 |
| `PixivOAuthClient` / `PixivAppApi` | `net/PixivOAuthClient.kt`、`net/PixivAppApi.kt` | Pixiv OAuth2 PKCE 授权 URL 构造、回调链接/code 解析、`/auth/token` 交换与单飞自动刷新，以及 OAuth 登录态下的 `app-api.pixiv.net` 接口适配 |
| `CommentProtocol` | `net/CommentProtocol.kt` | Pixiv App API 留言列表、楼中楼回复、官方表情/贴图、发送及删除响应解析，含限流退避与模糊状态判定 |
| `PixivException` | `net/PixivApi.kt` | 传输或服务端异常类型（区分于「资源不存在」，404 等场景返回 `null`） |
| `Session` / `SessionHolder` | `net/Session.kt` | 登录态凭证持有者（OAuth2 Token 与兼容 Cookie）与 Cookie 头规范化工具（`normalizeCookieHeader`） |
| `PixivisionParser` | `net/PixivisionParser.kt` | Pixivision 列表与特辑详情页面解析及官方封面回退构造 |
| `AppUpdateService` | `net/AppUpdateService.kt` | 版本更新检查（GitHub Releases API / Atom 回退）、四语更新日志解析（支持 `<details><summary>` 折叠语言切换、标题与 HTML 语言注释标记）、APK 魔数校验与流式下载 |
| `TranslationService` | `net/TranslationService.kt` | 独立隔离的文本翻译客户端（Google 同主机 `/translate_a/single` 与 `/translate_a/t` 多路由回退、302/429 冷却熔断与原生多 `q` 批量请求，自定义 OpenAI 兼容 LLM 流式/批量翻译、内容拦截自动降级机翻、HTTPS 强制与禁重定向、本机长期 V2 LRU 磁盘缓存） |

### 1.2 领域模型与文本解析（`model/`、`text/`）

| 类型 | 文件 | 职责与约定 |
| --- | --- | --- |
| 发现与榜单模型 | `model/Discovery.kt` | `SearchMode`、`SearchCategory`、`RankingMode`、`SearchSortOrder`、`SearchRatingFilter`、`SearchDateRange`、`SearchAiFilter`、`TagSuggestion`、`TagMetadata` |
| 首页与列表模型 | `model/Feed.kt`、`model/Models.kt` | `HomeFeed`、插画/漫画/小说详情与列表项数据模型 |
| 评论与表情模型 | `model/Comments.kt` | `PixivComment`、`CommentPage`、`CommentEmoji`、`CommentStamp` 与写操作状态模型 |
| 首页缓存编解码 | `model/HomeFeedCodec.kt` | 首页各分栏离线快照的 JSON 序列化与反序列化 |
| 简介与关联作品 | `model/LinkedWorks.kt` | HTML 简介纯文本与链接提取（`parseCaptionContent`、`parseLinkedWorks`、`visibleLinkedWorks`） |
| 小说内容与分块 | `model/NovelContent.kt` | `NovelBlocks` 解析 `[chapter:]`、`[newpage]`、`[uploadedimage:]`、`[pixivimage:]`、`[[rb:]]` 注音、保留行首空白缩进及纯文本章节/序章识别与本地全文检索 |
| 阅读与特辑模型 | `model/Reading.kt`、`model/Pixivision.kt` | 阅读进度 `ReadingMark`、书签 `ReaderBookmark`、Pixivision 摘要与正文块 |
| 分享格式引擎 | `model/ShareFormat.kt` | `ShareFormatter` 自定义作品与作者分享模板占位符展开 |
| 简繁与语种识别 | `text/ChineseScriptConverter.kt`、`text/NovelLanguageDetector.kt` | 纯本地对照表与短语映射的中文简繁转换；基于字符脚本比例的小说语种识别（中文 / 日语 / 其他） |

### 1.3 状态存储与交互同步（`store/`、`repo/`、`sync/`）

| 类型 | 文件 | 职责与约定 |
| --- | --- | --- |
| `KeyValueStore` | `store/KeyValueStore.kt` | 键值对持久化抽象；生产实现为 `SharedPreferencesStore`，测试实现为 `InMemoryKeyValueStore`（应用壳层另通过装饰器对 OAuth2 令牌、PKCE 验证器、账号 ID/昵称及兼容会话凭证进行 Android Keystore AES-256-GCM 加密） |
| `SettingsStore` | `store/SettingsStore.kt` | 管理语言、深浅主题、轮廓光、左手布局、当前登录用户昵称（`sessionUserName`）、关注页作者作品预览开关（`showFollowingAuthorWorks`）、通知管理开关（含追更连载与 Pixivision 特辑检测）与增量基线、自动化与隐私默认开关（含自动翻译与沉浸式阅览，默认关闭）、翻译服务配置（分内容引擎、目标语言、小说标题翻译开关及自定义 LLM 参数）、通过 `Menu` 切换的列表/瀑布流视图与分类/排序持久化状态、内容过滤策略、三级画质、外链开关、下载规则、阅读排版参数、标签收藏与浏览历史，暴露 `StateFlow<SettingsState>` |
| `FavoriteStore` | `store/FavoriteStore.kt` | 管理本地/云端同步状态缓存（收藏作品、关注作者与追更系列） |
| `ReadingStore` | `store/ReadingStore.kt` | 保存每部小说的阅读进度（`ReadingMark`）与中心段落书签列表（`ReaderBookmark`） |
| `HomeFeedCache` | `store/HomeFeedCache.kt` | 按当前账号隔离的首页首屏离线缓存，退出登录时同步清理 |
| `EngagementRepository` | `repo/EngagementRepository.kt` | 统一协调收藏与关注请求节流、并发去重及 HTTP 429 冷却退避，向界面播报 `EngagementEvent` |
| `WebDavSyncSummary` | `sync/WebDavSyncSummary.kt` | 与语言无关的 WebDAV 同步摘要编码与解析（支持旧版多语言摘要文本兼容），确保切换应用语言后即时按当前语言重新渲染 |

### 1.4 媒体下载、离线索引与链接路由（`media/`、`search/`）

| 类型 | 文件 | 职责与约定 |
| --- | --- | --- |
| `DownloadManager` | `media/DownloadManager.kt` | 下载队列调度、并发数控制、暂停/继续/重试/取消、批量系列下载、下载历史记录、入队回调（驱动前台通知服务）及保存后通知 `OfflineWorkStore` |
| `DownloadFormatting` | `media/DownloadFormatting.kt` | 下载文件自定义命名模板（`DownloadNameFormatter`）、目录规则（`DownloadFolderRule`）及安全文件名清洗 |
| `ImageDownloader` | `media/ImageDownloader.kt` | 主机白名单校验，支持通过 `MediaStore.Downloads` 写入 `Download/Hikari` 或通过 SAF 持久化目录树授权写入自定义目录 |
| `OfflineWorkStore` | `media/OfflineWorkStore.kt` | 持久化已下载作品的离线元数据与本地文件 URI 快照，支持无网络或重启后离线查看本地原图与作品详情 |
| `MultiTagQuery` | `search/MultiTagQuery.kt` | 多标签与排除词（`-tag`）表达式解析、规范化组合、`users入り` 收藏分档后缀改写 |
| `SearchIntentParser` | `search/SearchIntent.kt` | 将输入自动识别分流为数字 PID、Pixiv 链接或关键词搜索 |
| `ExternalPixivLinkParser` | `search/ExternalPixivLinkParser.kt` | 解析并校验外部传入的 Pixiv / Pixivision / `pixiv.me` 链接，统一映射至对应应用内路由目标 |

---

## 2. 网络传输与安全边界

- **连接与并发**：`PixivApi.client` 配置 `Dispatcher(maxRequests = 64, maxRequestsPerHost = 12)`、`ConnectionPool(16, 5, TimeUnit.MINUTES)`、`connectTimeout = 15s`、`readTimeout = 30s`、`callTimeout = 45s`（`ImageDownloader` 为多 MB 原图下载单独派生 `readTimeout = 90s`、`callTimeout = 0` 客户端），5xx 或非超时断连间隔 `700ms` 自动重试一次，超时异常不循环重试以便界面快速给出「加载超时」与重试入口；`PixivOAuthClient` 默认客户端禁用自动重定向并锁死官方 HTTPS OAuth 端点。
- **HTTPS 与白名单校验**：`PixivApi` 网络拦截器仅允许向 `pixiv.net`、`app-api.pixiv.net`、`oauth.secure.pixiv.net`、`pximg.net`、`pixivision.net` 及 `pixiv.me` 的 HTTPS 地址发起正式请求；`ImageDownloader.isAllowedMediaUrl` 同样强制限定官方媒体域与 HTTPS 协议。
- **凭证与请求头隔离**：`Cookie` 仅附加到核心 Web 域名（`pixiv.net`、`www.pixiv.net`、`touch.pixiv.net`，明确排除 `embed.pixiv.net`、`app-api.pixiv.net` 与 `oauth.secure.pixiv.net`），`Authorization` 与 `App-OS` 等 App API 头仅发往 `app-api.pixiv.net`；当请求或重定向指向其他主机时，拦截器在每跳网络转发前剥离对应凭证与敏感头；`User-Agent` 使用静态通用值，不读取任何设备或账号标识符。
- **更新检查隔离客户端**：`AppUpdateService.publicHttp` 使用 `CookieJar.NO_COOKIES`，仅允许 HTTPS 访问 `api.github.com`、`github.com` 及 `*.githubusercontent.com`，显式移除 `Referer`、`Cookie`、`Accept-Language` 并固定 `User-Agent` 为 `Hikari`。
- **翻译服务隔离客户端**：`TranslationService` 使用独立 `OkHttpClient`（`CookieJar.NO_COOKIES`、`followRedirects(false)`、`followSslRedirects(false)`），网络层拦截器强制校验 HTTPS 并防御性剥离 `Cookie`、`Referer`、`X-Csrf-Token`；自定义 LLM API Key 由壳层 `CookieEncryptingKeyValueStore` 经 Android Keystore AES-256-GCM 加密存储。

---

## 3. 首页聚合与数据契约

`PixivApi.homeFeed` 并行拉取 `/ajax/top/illust?mode=all&lang=zh` 与 `/ajax/top/novel?mode=all&lang=zh`（按需并行获取 Pixivision 特辑）。当插画主接口在未登录态返回 `400` 时返回 `null`，由上层降级为公开发现流与精选标签聚合；单侧小说请求失败不影响插画流展示。解析阶段先构建 `thumbnails` 作品实体索引表，再依 `recommend`、`ranking`、`follow` / `newPost`、`tags` 中的 ID 列表完成拼装与混合排序。

---

## 4. 离线单元测试

`:data` 模块单元测试全部离线运行，HTTP 用例基于 JDK 内置 `com.sun.net.httpserver.HttpServer`，存储用例基于 `InMemoryKeyValueStore`：

```powershell
.\gradlew.bat :data:testDebugUnitTest --offline
```

当前共包含 **30 个测试类、325 项测试用例**（以下列出核心测试类）：

| 测试类 | 用例数 | 覆盖范围 |
| --- | --- | --- |
| `PixivApiHttpTest` | 40 | Ajax 接口解析、系列列表与回退、5xx 重试、跨站重定向脱敏、Cookie 宿主收窄、主机白名单、并发解析与取消语义 |
| `StoreTest` | 37 | 设置项（含翻译与沉浸式阅览）与阅读排版持久化、登出清理、历史与书签去重与上限控制 |
| `TranslationServiceTest` | 32 | Google 同主机多路由回退（`/translate_a/single` + `/translate_a/t`）、302/429 冷却与批处理快速失败、原生多 `q` 解析、阿拉伯语识别与拒答判定、自定义 LLM 批量/流式翻译、拦截降级机翻、提示词锚点缓存前缀、V2 长期磁盘缓存与迁移、重定向拒绝与密钥脱敏 |
| `CommentsApiHttpTest` | 16 | 作品评论与楼中楼分页、官方表情/贴图目录解析、留言发布与删除请求、429 限流及并发取消语义 |
| `SearchIntentTest` | 16 | 数字 PID、各类 Pixiv URL 与纯关键词识别 |
| `NovelBlocksTest` | 14 | 小说章节、`[newpage]`、内嵌插图、注音、空白缩进及全文搜索命中 |
| `AppUpdateServiceTest` | 13 | 版本比较、GitHub Release JSON / Atom 解析、折叠语言切换与五语（含阿拉伯语）日志提取及下载校验 |
| `LinkedWorksTest` | 12 | 简介 HTML 清洗、关联作品与作者链接提取及去重 |
| `SearchApiHttpTest` | 12 | 搜索独立分页流、日期/AI/收藏阈值与 `popular-preview` / `users入り` 回退及标签联想 |
| `RecommendQualityTest` | 11 | 登录态与访客态首页推荐流质量过滤、软重排与同作者聚合上限 |
| `ExternalPixivLinkParserTest` | 9 | 外部深链、插画/漫画系列、短链、`userinfo` 拒绝与超时错误识别 |
| `EngagementRepositoryTest` | 8 | 收藏/关注请求节流与 429 退避策略 |
| `MultiTagQueryTest` | 8 | 多标签解析、包含/排除切换、联想词替换与分词 |
| `FavoriteStoreTest` | 6 | 作品收藏、作者关注、系列追更的持久化与迁移 |
| `PixivOAuthClientTest` | 6 | OAuth2 PKCE、Client Hash、Token 交换/刷新、重定向禁用与官方域名校验 |
| `HomeFeedCacheTest` | 5 | 按账号隔离缓存与跨账号清理 |
| `WebDavSyncSummaryTest` | 5 | WebDAV 同步摘要标准编码、旧版五语文本兼容解析与往返校验 |
| `ChineseScriptConverterTest` | 4 | 本地简繁字符与常见词组双向转换及需转换判定 |
| `DownloadFormattingTest` | 4 | 自定义命名模板与按作者/标签/日期分目录规则 |
| `PixivisionParserTest` | 4 | Pixivision 列表与文章页 HTML 解析（分布在 `data` 与 `data/net`） |
| `ShareFormatAndStorageTest` | 4 | 自定义分享格式与 SAF 目录树路径展示 |
| `UrlTest` | 4 | 缩略图与 URL 规范化处理（位于 `StoreTest.kt`） |
| `HomeFeedTest` | 2 | 登录态首页聚合与未登录 400 降级逻辑 |
| `NovelLanguageDetectorTest` | 2 | 中文/日语/其他语种小说识别 |
