/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package moe.huiguang.pixiv.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.size.Precision
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.sheet.rememberCouiSheetSurfaceBackdrop
import com.itos.coui.slider.CouiSliderColors
import com.itos.coui.slider.CouiSliderDefaults
import com.itos.coui.slider.Slider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.LocalVolumeKeyHandler
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadManager
import moe.huiguang.pixiv.data.media.DownloadPageTarget
import moe.huiguang.pixiv.data.media.DownloadWorkRequest
import moe.huiguang.pixiv.data.media.ImageDownloader
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.CaptionTarget
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelBlock
import moe.huiguang.pixiv.data.model.NovelBlocks
import moe.huiguang.pixiv.data.model.NovelChapterEntry
import moe.huiguang.pixiv.data.model.NovelImage
import moe.huiguang.pixiv.data.model.NovelSearchHit
import moe.huiguang.pixiv.data.model.NovelSeries
import moe.huiguang.pixiv.data.model.ReaderBookmark
import moe.huiguang.pixiv.data.model.ReadingMark
import moe.huiguang.pixiv.data.model.SeriesLink
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.model.resolveCaptionTarget
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.repo.EngagementEvent
import moe.huiguang.pixiv.data.repo.EngagementKind
import moe.huiguang.pixiv.data.repo.EngagementRepository
import moe.huiguang.pixiv.data.store.ChineseScriptMode
import moe.huiguang.pixiv.data.store.ContentFilter
import moe.huiguang.pixiv.data.store.FavoriteEntry
import moe.huiguang.pixiv.data.store.FavoriteStore
import moe.huiguang.pixiv.data.store.ImageQuality
import moe.huiguang.pixiv.data.store.PaperTheme
import moe.huiguang.pixiv.data.store.ReaderFontFamily
import moe.huiguang.pixiv.data.store.ReaderPageAnimation
import moe.huiguang.pixiv.data.store.ReaderStyle
import moe.huiguang.pixiv.data.store.ReadingStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.text.ChineseScriptConverter
import moe.huiguang.pixiv.data.text.NovelLanguage
import moe.huiguang.pixiv.data.text.NovelLanguageDetector
import java.text.DateFormat
import java.util.Date
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.rememberWindowSizeDp
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.LabeledFloatingToolbar
import moe.huiguang.pixiv.design.components.LabeledToolbarItem
import moe.huiguang.pixiv.design.components.ArtworkAnchor
import moe.huiguang.pixiv.design.components.BarRole
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.artworkSource
import moe.huiguang.pixiv.design.components.motionBar
import moe.huiguang.pixiv.design.components.placeChrome
import moe.huiguang.pixiv.design.components.rememberArtworkAnchor
import moe.huiguang.pixiv.design.components.rememberControlAnchor
import moe.huiguang.pixiv.design.components.withMotion
import moe.huiguang.pixiv.design.components.RetryErrorState
import moe.huiguang.pixiv.design.components.formatUiError
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.SwitchSettingItem
import moe.huiguang.pixiv.design.components.WorkRow
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.ui.common.ExternalLinkConfirmDialog
import moe.huiguang.pixiv.ui.common.rememberTopBarMenuBounds
import moe.huiguang.pixiv.ui.common.copyPlainText
import moe.huiguang.pixiv.ui.common.openExternalUrl
import moe.huiguang.pixiv.ui.novel.NovelCache
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class ReaderToolbarAction {
    TOC,
    BOOKMARK,
    FAVORITE,
    THEME,
    SETTINGS,
}

private object PageTurnSettled : CancellationException("Paged turn settled")

private class PagedTurnController {
    var targetPage by mutableStateOf<Int?>(null)
    var job: Job? = null
    var token: Int = 0
    var acceptingRetarget: Boolean = false
    var lastSeek: Int = -1
    val waveDirection = Animatable(1f)
    var waveDirTarget: Float = 1f
    var waveDirJob: Job? = null

    val isActive: Boolean
        get() = targetPage != null || job?.isActive == true
}

private data class PaperPalette(
    val background: Color,
    val ink: Color,
    val subtle: Color,
    val dark: Boolean,
)

@Composable
private fun paperPalette(theme: PaperTheme, appDark: Boolean): PaperPalette = when (theme) {
    PaperTheme.IVORY -> PaperPalette(
        background = Color(0xFFF7F2E7),
        ink = Color(0xFF2A251D),
        subtle = Color(0x992A251D),
        dark = false,
    )

    PaperTheme.SAGE -> PaperPalette(
        background = Color(0xFFE7F0E6),
        ink = Color(0xFF1F2D21),
        subtle = Color(0x991F2D21),
        dark = false,
    )

    PaperTheme.DARK -> PaperPalette(
        background = Color(0xFF0B0B0C),
        ink = Color(0xFFE8E6E1),
        subtle = Color(0x99E8E6E1),
        dark = true,
    )

    PaperTheme.SYSTEM -> if (appDark) {
        PaperPalette(
            background = Color(0xFF0B0B0C),
            ink = Color(0xFFE8E6E1),
            subtle = Color(0x99E8E6E1),
            dark = true,
        )
    } else {
        PaperPalette(
            background = Color(0xFFF7F5F0),
            ink = Color(0xFF232323),
            subtle = Color(0x99232323),
            dark = false,
        )
    }
}

/**
 * Immersive novel reader:
 * - Paper theme & typography persisted in [SettingsStore]
 * - Screen kept awake while reading
 * - Pixiv markup (`[chapter:]`, `[newpage]`, `[uploadedimage:]`, `[pixivimage:]`, `[[rb:]]`)
 * - Floating COUI [GlowSurface] chrome + interactive progress rail with illustration
 *   anchor snapping and haptic ticks
 * - Series chapter navigation & table of contents
 */
@Composable
fun ReaderScreen(
    novelId: String,
    api: PixivApi,
    cache: NovelCache,
    settings: SettingsStore,
    reading: ReadingStore,
    downloads: ImageDownloader,
    downloadManager: DownloadManager? = null,
    engagement: EngagementRepository? = null,
    favorites: FavoriteStore? = null,
    translation: TranslationService? = null,
    onBack: () -> Unit,
    onOpenEpisode: (String) -> Unit = {},
    onOpenSeries: (String, String) -> Unit = { _, _ -> },
    onOpenWork: (String, String) -> Unit = { _, _ -> },
    onOpenAuthor: (String) -> Unit = {},
    onOpenFanboxCreator: (String) -> Unit = {},
    onOpenFanboxPost: (String) -> Unit = {},
    onOpenNovelImages: ((novelId: String, page: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val appDark = CouiTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val state by settings.state.collectAsState()
    val style = state.reader
    val palette = paperPalette(style.paperTheme, appDark)
    val accent = CouiTheme.colorScheme.accent

    // Keep screen on and ensure status bar icons match the active paper canvas
    // (SideEffect overrides HikariActivity's theme-level status bar pass).
    SideEffect {
        val window = context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !palette.dark
    }
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevLightStatus = controller?.isAppearanceLightStatusBars
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (prevLightStatus != null) controller.isAppearanceLightStatusBars = prevLightStatus
        }
    }

    var novel by remember(novelId) { mutableStateOf(cache.get(novelId)) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(novelId, reloadKey) {
        if (novel != null && reloadKey == 0) return@LaunchedEffect
        val offline = downloadManager?.loadOfflineNovel(novelId)
        if (offline != null && novel == null) {
            cache.put(novelId, offline.detail)
            novel = offline.detail
            error = null
        }
        error = null
        runCatching { api.novel(novelId) ?: error(resources.getString(R.string.error_novel_not_found)) }
            .onSuccess {
                cache.put(novelId, it)
                novel = it
            }
            .onFailure { err ->
                val fallback = offline ?: downloadManager?.loadOfflineNovel(novelId)
                if (fallback != null) {
                    if (novel == null) {
                        cache.put(novelId, fallback.detail)
                        novel = fallback.detail
                    }
                    error = null
                } else if (novel == null) {
                    error = formatUiError(err, resources)
                }
            }
    }

    val work = novel
    if (work == null) {
        val errorBackdrop = rememberCouiBackdrop()
        Box(
            Modifier
                .fillMaxSize()
                .background(palette.background),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .couiBackdrop(errorBackdrop)
                    .background(palette.background),
            )
            if (error != null) {
                RetryErrorState(
                    error = error,
                    onRetry = { reloadKey++ },
                    backdrop = errorBackdrop,
                )
            } else {
                Text(
                    text = stringResource(R.string.search_loading),
                    kind = CouiTextKind.ItemSummary,
                    color = palette.subtle,
                )
            }
        }
        return
    }

    // Immersive opens, offline reading and series navigation can all skip the detail screen.
    LaunchedEffect(work.id, work.title) { settings.recordNovelVisit(work) }

    val rawBlocks = remember(work.id, work.content, work.embeddedImages) {
        NovelBlocks.build(work.content, work.embeddedImages)
    }
    val imageRatios = remember(work.id) { mutableStateMapOf<String, Float>() }
    var resolvedPixivImages by remember(work.id) { mutableStateOf<Map<String, NovelImage>>(emptyMap()) }
    LaunchedEffect(work.id, rawBlocks) {
        val pending = rawBlocks.filterIsInstance<NovelBlock.Image>()
            .filter { it.image == null && it.pixivIllustId != null }
        if (pending.isEmpty()) return@LaunchedEffect
        val resolved = LinkedHashMap<String, NovelImage>()
        val knownRatios = LinkedHashMap<String, Float>()
        val pagesCache = HashMap<String, List<IllustPage>>()
        for (item in pending) {
            val illustId = item.pixivIllustId ?: continue
            val illustPages = pagesCache.getOrPut(illustId) {
                runCatching { api.illustPages(illustId) }.getOrNull().orEmpty()
            }
            val chosen = illustPages.getOrNull((item.pixivPage - 1).coerceAtLeast(0))
            if (chosen != null) {
                if (chosen.width > 0 && chosen.height > 0) {
                    knownRatios[item.imageId] = chosen.width.toFloat() / chosen.height
                }
                resolved[item.imageId] = NovelImage(
                    imageId = item.imageId,
                    displayUrl = chosen.regularUrl,
                    originalUrl = chosen.originalUrl,
                )
            } else if (item.pixivPage == 1) {
                val detail = runCatching { api.illust(illustId) }.getOrNull()
                if (detail != null && detail.thumbUrl.isNotEmpty()) {
                    resolved[item.imageId] = NovelImage(
                        imageId = item.imageId,
                        displayUrl = detail.thumbUrl,
                        originalUrl = detail.thumbUrl,
                    )
                }
            }
        }
        if (resolved.isNotEmpty()) {
            imageRatios.putAll(knownRatios)
            resolvedPixivImages = resolved
        }
    }
    val resolvedBlocks = remember(rawBlocks, resolvedPixivImages) {
        if (resolvedPixivImages.isEmpty()) {
            rawBlocks
        } else {
            rawBlocks.map { block ->
                if (block is NovelBlock.Image && block.image == null) {
                    resolvedPixivImages[block.imageId]?.let { block.copy(image = it) } ?: block
                } else {
                    block
                }
            }
        }
    }
    val novelLanguage = remember(work.id, work.language, work.title, work.content) {
        NovelLanguageDetector.detect(work.language, work.title, work.content)
    }
    val scriptMode = if (novelLanguage == NovelLanguage.CHINESE) style.scriptMode else ChineseScriptMode.ORIGINAL
    val showRuby = style.showRuby
    val scriptBlocks = remember(resolvedBlocks, scriptMode) {
        ChineseScriptConverter.convertBlocks(resolvedBlocks, scriptMode)
    }
    val scriptTitle = remember(work.title, scriptMode) {
        ChineseScriptConverter.convert(work.title, scriptMode)
    }
    val scriptAuthor = remember(work.userName, scriptMode) {
        ChineseScriptConverter.convert(work.userName, scriptMode)
    }
    var confirmRetranslate by rememberSaveable(work.id) { mutableStateOf(false) }
    var translationAnchorBlock by remember(work.id) { mutableIntStateOf(reading.mark(work.id)?.blockIndex ?: 0) }
    val novelTranslator = rememberNovelTranslation(
        novelId = work.id,
        title = scriptTitle,
        sourceBlocks = scriptBlocks,
        novelLanguage = novelLanguage,
        service = translation,
        config = state.translationConfig,
        anchorBlockIndex = translationAnchorBlock,
        officialTitle = work.officialTranslation?.title,
    )
    val untitledTitle = stringResource(R.string.untitled_work)
    val translationsSnapshot = novelTranslator.translatedBlocks.toMap()
    val cleanBilingualMap = remember(scriptBlocks, novelTranslator.mode, translationsSnapshot) {
        if (novelTranslator.mode != NovelTranslationMode.BILINGUAL || translationsSnapshot.isEmpty()) {
            emptyMap()
        } else {
            translationsSnapshot.filter { (index, trans) ->
                if (trans.isBlank()) return@filter false
                val src = scriptBlocks.getOrNull(index)?.let(::blockProseText) ?: return@filter false
                !isEquivalentTranslation(src, trans)
            }
        }
    }
    val blocks = remember(scriptBlocks, novelTranslator.mode, translationsSnapshot) {
        applyNovelTranslation(scriptBlocks, novelTranslator.mode, translationsSnapshot)
    }
    val originalTitleText = scriptTitle.ifBlank { untitledTitle }
    val headingTitle = remember(
        originalTitleText,
        novelTranslator.mode,
        novelTranslator.translatedTitle,
        state.translationConfig.shouldTranslateNovelTitle,
    ) {
        resolveReaderHeadingTitle(
            originalTitle = originalTitleText,
            translatedTitle = novelTranslator.translatedTitle,
            mode = novelTranslator.mode,
            translateTitleWhenOff = state.translationConfig.shouldTranslateNovelTitle,
        )
    }
    val displayedTitle = headingTitle.primary
    val displayedAuthor = scriptAuthor
    val imageSizes = remember(work.id) { mutableStateMapOf<String, IntSize>() }
    val authorFormattedIndent = remember(blocks) {
        NovelBlocks.hasExplicitAuthorIndentation(blocks)
    }
    val embeddedImages = remember(resolvedBlocks) {
        resolvedBlocks.mapIndexedNotNull { idx, b -> (b as? NovelBlock.Image)?.image?.let { idx to it } }
    }
    val hasExplicitChapters = remember(blocks) {
        blocks.any { it is NovelBlock.Chapter }
    }
    var plainHeadingFallback by rememberSaveable(work.id) { mutableStateOf(true) }
    val prologueLabel = stringResource(R.string.reader_prologue)
    val chapters = remember(blocks, prologueLabel, plainHeadingFallback) {
        NovelBlocks.resolveChapters(
            blocks = blocks,
            prologueLabel = prologueLabel,
            enablePlainHeadingFallback = plainHeadingFallback,
        )
    }
    var searchActive by rememberSaveable(work.id) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(work.id) { mutableStateOf("") }
    val activeHighlightQuery = if (searchActive) searchQuery.trim() else ""
    var searchResult by remember(work.id, blocks, activeHighlightQuery) {
        mutableStateOf<List<NovelSearchHit>?>(null)
    }
    LaunchedEffect(work.id, blocks, activeHighlightQuery) {
        if (activeHighlightQuery.isEmpty()) return@LaunchedEffect
        delay(120)
        searchResult = searchReaderBlocks(blocks, activeHighlightQuery)
    }
    val searchHits = searchResult.orEmpty()
    var searchHitIndex by remember(work.id, blocks, activeHighlightQuery) { mutableIntStateOf(0) }
    val searchHighlightColor = accent.copy(alpha = 0.28f)

    val listState = rememberLazyListState()
    LaunchedEffect(listState, work.id, style.paged) {
        if (style.paged) return@LaunchedEffect
        snapshotFlow { (listState.firstVisibleItemIndex - 1).coerceAtLeast(0) }
            .distinctUntilChanged()
            .collect { translationAnchorBlock = it }
    }
    var chrome by remember { mutableStateOf(true) }
    val showStyle = rememberSaveable { mutableStateOf(false) }
    val showTocSheet = rememberSaveable { mutableStateOf(false) }
    val showBookmarkSheet = rememberSaveable { mutableStateOf(false) }
    var lastLightPaper by rememberSaveable {
        mutableStateOf(if (style.paperTheme != PaperTheme.DARK) style.paperTheme else PaperTheme.IVORY)
    }
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val marksMap by reading.marks.collectAsState()
    val savedReadingMark = marksMap[work.id]
    val bookmarksMap by reading.bookmarks.collectAsState()
    val savedBookmarks = bookmarksMap[work.id].orEmpty()
    val bookmarked = savedBookmarks.isNotEmpty() || (savedReadingMark?.bookmarked == true)
    val bookmarkedNovels = engagement?.bookmarkedNovels?.collectAsState()?.value
    val isFavorite = bookmarkedNovels?.get(work.id) ?: (work.bookmarkId != null)
    val latestWork by rememberUpdatedState(work)
    LaunchedEffect(work.id, work.bookmarkId, engagement) {
        engagement?.syncBookmark(
            id = work.id,
            novel = true,
            bookmarkId = work.bookmarkId,
            entry = FavoriteEntry(
                id = work.id,
                title = work.title,
                thumbUrl = work.coverUrl,
                userName = work.userName,
                userId = work.userId,
                kind = "novel",
                illustType = -1,
                savedAt = System.currentTimeMillis(),
            ),
        )
    }
    LaunchedEffect(engagement, work.id) {
        val repo = engagement ?: return@LaunchedEffect
        repo.events.collect { event ->
            when (event) {
                is EngagementEvent.Succeeded -> if (event.kind == EngagementKind.NOVEL && event.id == work.id) {
                    val bid = if (event.active) repo.bookmarkIdOf(work.id, novel = true) else null
                    val updated = latestWork.copy(bookmarkId = bid)
                    novel = updated
                    cache.put(work.id, updated)
                }
                is EngagementEvent.Failed -> if (event.kind == EngagementKind.NOVEL && event.id == work.id) {
                    Toast.makeText(
                        context,
                        event.reason?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.action_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }
    var highlightedBlock by remember { mutableStateOf<Int?>(null) }
    var restored by rememberSaveable(work.id) { mutableStateOf(false) }
    var pendingModeTargetBlock by remember(work.id) { mutableStateOf<Int?>(null) }

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val series = work.series
    val prevEp = series?.prev?.takeIf { it.available }
    val nextEp = series?.next?.takeIf { it.available }
    var resolvedNextEp by remember(work.id, nextEp?.id) { mutableStateOf(nextEp) }
    LaunchedEffect(series?.seriesId, nextEp?.id) {
        val nav = series ?: return@LaunchedEffect
        val target = nextEp ?: return@LaunchedEffect
        if (target.thumbUrl.isNotBlank() && target.userName.isNotBlank()) return@LaunchedEffect
        val episodes = runCatching { api.novelSeriesAllEpisodes(nav.seriesId) }.getOrNull().orEmpty()
        val match = episodes.firstOrNull { it.id == target.id } ?: return@LaunchedEffect
        resolvedNextEp = target.copy(
            thumbUrl = target.thumbUrl.ifBlank { match.thumbUrl },
            userName = target.userName.ifBlank { match.userName },
            title = target.title.ifBlank { match.title },
        )
    }

    val paged = style.paged
    var pagedContentSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val originalTag = when {
        novelLanguage == NovelLanguage.JAPANESE -> "ja"
        scriptMode == ChineseScriptMode.TRADITIONAL -> "zh-Hant"
        scriptMode == ChineseScriptMode.SIMPLIFIED -> "zh-Hans"
        else -> work.language.orEmpty().ifBlank { LocalConfiguration.current.locales[0].toLanguageTag() }
    }
    val originalFamily = readerTypeface(style.fontFamily, originalTag)
    val resolvedFontFamily = if (novelTranslator.mode == NovelTranslationMode.OFF) originalFamily
        else readerTypeface(style.fontFamily, novelTranslator.resolvedTargetCode)
    val bodyStyle = remember(style.fontSize, style.weight, style.lineSpacing, palette.ink, resolvedFontFamily) {
        TextStyle(
            color = palette.ink,
            fontSize = style.fontSize.sp,
            fontWeight = FontWeight(style.weight),
            fontFamily = resolvedFontFamily,
            lineHeight = (style.fontSize * style.lineSpacing).sp,
            textAlign = TextAlign.Start,
            textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        )
    }
    val sourceSize = (style.fontSize - 2).coerceAtLeast(11)
    val sourceStyle = remember(bodyStyle, originalFamily, palette.subtle, sourceSize, style.lineSpacing) {
        bodyStyle.copy(
            fontFamily = originalFamily,
            color = palette.subtle,
            fontSize = sourceSize.sp,
            lineHeight = (sourceSize * style.lineSpacing.coerceAtMost(1.6f)).sp,
        )
    }
    val jumpToPageHolder = remember { mutableStateOf<(Int) -> Unit>({}) }
    val bodyUriHolder = remember { mutableStateOf<(String) -> Unit>({}) }

    LaunchedEffect(paged, work.id, embeddedImages) {
        if (!paged || embeddedImages.isEmpty()) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        val pending = mutableMapOf<String, Float>()
        for ((_, img) in embeddedImages.distinctBy { it.second.imageId }) {
            if (img.imageId in imageRatios || img.displayUrl.isBlank()) continue
            try {
                val req = ImageRequest.Builder(context)
                    .data(img.displayUrl)
                    .size(600)
                    .precision(Precision.INEXACT)
                    .build()
                val res = loader.execute(req).image
                if (res != null && res.height > 0 && res.width > 0) {
                    pending[img.imageId] = res.width.toFloat() / res.height.toFloat()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The visible image can still report its dimensions after a retry.
            }
        }
        imageRatios.putAll(pending.filterKeys { it !in imageRatios })
    }

    var ratiosSnapshot by remember(work.id, paged) { mutableStateOf(imageRatios.toMap()) }
    var pageBreakAnchor by remember(work.id) { mutableStateOf<Int?>(null) }
    val hasSeriesEnd = series != null
    // Margins are already reflected in pagedContentSize. Page animation and
    // volume-key preferences do not change the measured or rendered text.
    val readerPages = remember(
        work.id,
        pageBreakAnchor,
        blocks, scriptBlocks, novelTranslator.mode, cleanBilingualMap,
        headingTitle,
        displayedAuthor,
        bodyStyle,
        sourceStyle,
        style.indent,
        style.paragraphSpacing,
        showRuby,
        resolvedFontFamily,
        originalFamily,
        authorFormattedIndent,
        accent,
        density,
        textMeasurer,
        LocalConfiguration.current.locales,
        pagedContentSize,
        paged,
        ratiosSnapshot,
        hasSeriesEnd,
    ) {
        if (!paged || blocks.isEmpty() || pagedContentSize.width <= 0 || pagedContentSize.height <= 0) {
            emptyList()
        } else {
            paginateNovelBlocks(
                breakBefore = pageBreakAnchor,
                blocks = blocks,
                originals = scriptBlocks,
                bilingual = cleanBilingualMap,
                sourceStyle = sourceStyle,
                title = headingTitle.primary,
                originalTitle = headingTitle.originalSubtitle,
                author = displayedAuthor,
                fontSize = style.fontSize,
                baseWeight = style.weight,
                fontFamily = resolvedFontFamily,
                originalFontFamily = originalFamily,
                indent = style.indent,
                hasExplicitAuthorIndent = authorFormattedIndent,
                bodyStyle = bodyStyle,
                accent = accent,
                jumpPageFormatter = { p -> resources.getString(R.string.reader_jump_page, p) },
                paragraphGapDp = style.paragraphSpacing,
                showRuby = showRuby,
                imageRatios = ratiosSnapshot,
                hasSeriesEnd = hasSeriesEnd,
                widthPx = pagedContentSize.width,
                heightPx = pagedContentSize.height,
                density = density,
                measurer = textMeasurer,
                onJumpPage = { p -> jumpToPageHolder.value(p) },
                onJumpUri = { url -> bodyUriHolder.value(url) },
            )
        }
    }
    val pagerState = rememberPagerState(pageCount = { readerPages.size.coerceAtLeast(1) })
    val pagedTurn = remember(work.id) { PagedTurnController() }
    fun setWaveDirection(forward: Boolean, immediate: Boolean) {
        val target = if (forward) 1f else -1f
        if (pagedTurn.waveDirTarget == target && (!immediate || pagedTurn.waveDirection.value == target)) return
        pagedTurn.waveDirTarget = target
        pagedTurn.waveDirJob?.cancel()
        pagedTurn.waveDirJob = scope.launch {
            if (immediate) {
                pagedTurn.waveDirection.snapTo(target)
            } else {
                pagedTurn.waveDirection.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 550f,
                        visibilityThreshold = 0.01f,
                    ),
                )
            }
        }
    }
    LaunchedEffect(pagerState, paged) {
        if (!paged) return@LaunchedEffect
        var prevPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
        snapshotFlow {
            Pair(
                pagerState.currentPage + pagerState.currentPageOffsetFraction,
                pagedTurn.isActive,
            )
        }.collect { (pos, programmatic) ->
            val delta = pos - prevPos
            prevPos = pos
            if (!programmatic && abs(delta) > 0.0015f) {
                val nearBoundary = abs(pos - pos.roundToInt()) < 0.05f
                setWaveDirection(forward = delta > 0f, immediate = nearBoundary)
            }
        }
    }
    val latestReaderPages by rememberUpdatedState(readerPages)
    // Re-anchor after cache restoration, but never pull a reader back after they turn a page.
    var followBreak by remember(work.id) { mutableStateOf(false) }
    // Only the page geometry waits for a quiet period. Visible images can use their
    // actual aspect ratios immediately, including those arriving during a page turn.
    var imageAnchor by remember(work.id, paged) { mutableStateOf<Pair<Int, PageSlice>?>(null) }
    LaunchedEffect(work.id, paged, pagerState) {
        if (!paged) return@LaunchedEffect
        snapshotFlow { imageRatios.toMap() }.debounce(200).collectLatest { ratios ->
            if (ratios == ratiosSnapshot) return@collectLatest
            snapshotFlow { !pagerState.isScrollInProgress && pagedTurn.targetPage == null }.first { it }
            val index = pagerState.currentPage
            imageAnchor = latestReaderPages.getOrNull(index)?.slices?.firstOrNull()?.let { index to it }
            ratiosSnapshot = ratios
        }
    }
    LaunchedEffect(ratiosSnapshot) {
        val (index, anchor) = imageAnchor ?: return@LaunchedEffect
        imageAnchor = null
        if (!restored || followBreak || pendingModeTargetBlock != null || pagedTurn.isActive ||
            pagerState.isScrollInProgress || pagerState.currentPage != index
        ) return@LaunchedEffect
        val target = readerPages.indexOfFirst { page -> page.slices.any { it.containsAnchor(anchor) } }
        if (target >= 0 && target != index) pagerState.scrollToPage(target)
    }
    val pinnedPage = pageBreakAnchor?.let { anchor -> readerPages.indexOfFirst { it.firstBlockIndex == anchor } }
    LaunchedEffect(paged, pinnedPage, pageBreakAnchor, followBreak) {
        if (paged && followBreak && pinnedPage != null && pinnedPage >= 0) {
            pagedTurn.token++
            pagedTurn.acceptingRetarget = false
            pagedTurn.targetPage = null
            pagerState.scrollToPage(pinnedPage)
            snapshotFlow { pagerState.currentPage }.first { it != pinnedPage }
            followBreak = false
        }
    }
    LaunchedEffect(pagerState, readerPages, paged) {
        if (!paged) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }.collect { page ->
            readerPages.getOrNull(page)?.let { translationAnchorBlock = it.firstBlockIndex }
        }
    }
    val volumeKeyHandlerState = LocalVolumeKeyHandler.current
    val latestPaged by rememberUpdatedState(paged)
    val latestVolumeKeyPaging by rememberUpdatedState(style.volumeKeyPaging)
    fun cancelPendingPageTurn() {
        pagedTurn.token++
        pagedTurn.acceptingRetarget = false
        pagedTurn.targetPage = null
        pagedTurn.job?.cancel()
        pagedTurn.job = null
    }
    fun turnPagedBy(delta: Int): Boolean {
        val pages = latestReaderPages
        if (!latestPaged || pages.isEmpty() || delta == 0) return false
        val activePending = if (pagedTurn.isActive) pagedTurn.targetPage else null
        val nextPage = computeNextPagedTarget(
            currentPage = pagerState.currentPage,
            targetPage = pagerState.targetPage,
            pendingTargetPage = activePending,
            isScrollInProgress = pagerState.isScrollInProgress,
            pageCount = pages.size,
            delta = delta,
        ) ?: return false
        pagedTurn.lastSeek = -1
        setWaveDirection(forward = delta > 0, immediate = !pagerState.isScrollInProgress)
        if (pagedTurn.acceptingRetarget && pagedTurn.job?.isActive == true) {
            pagedTurn.targetPage = nextPage
            return true
        }
        val token = ++pagedTurn.token
        pagedTurn.targetPage = nextPage
        pagedTurn.acceptingRetarget = false
        pagedTurn.job?.cancel()
        pagedTurn.job = scope.launch {
            try {
                pagerState.scroll(MutatePriority.Default) {
                    val pagePitchPx = (pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing).toFloat()
                    if (pagePitchPx <= 0f) {
                        val goal = pagedTurn.targetPage ?: nextPage
                        with(pagerState) { updateCurrentPage(goal, 0f) }
                        return@scroll
                    }
                    val startPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    val anim = Animatable(startPos)
                    pagedTurn.acceptingRetarget = true
                    try {
                        coroutineScope {
                            snapshotFlow { pagedTurn.targetPage }
                                .collectLatest { goal ->
                                    if (goal == null) return@collectLatest
                                    anim.animateTo(
                                        targetValue = goal.toFloat(),
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = 800f,
                                            visibilityThreshold = 0.002f,
                                        ),
                                    ) {
                                        val actual = pagerState.currentPage + pagerState.currentPageOffsetFraction
                                        val deltaPx = (value - actual) * pagePitchPx
                                        if (abs(deltaPx) > 0.01f) {
                                            scrollBy(deltaPx)
                                        }
                                    }
                                    with(pagerState) { this@scroll.updateCurrentPage(goal, 0f) }
                                    if (pagedTurn.targetPage == goal) {
                                        pagedTurn.acceptingRetarget = false
                                        pagedTurn.targetPage = null
                                        throw PageTurnSettled
                                    }
                                }
                        }
                    } catch (_: PageTurnSettled) {
                        // Settled cleanly at latest requested target page.
                    }
                }
            } finally {
                if (pagedTurn.token == token) {
                    pagedTurn.acceptingRetarget = false
                    pagedTurn.targetPage = null
                    pagedTurn.job = null
                }
            }
        }
        return true
    }
    val latestTurnPagedBy by rememberUpdatedState(::turnPagedBy)
    val modalOpen by remember {
        derivedStateOf {
            showStyle.value || showTocSheet.value || showBookmarkSheet.value ||
                searchActive || pendingExternalUrl != null
        }
    }
    DisposableEffect(volumeKeyHandlerState) {
        if (volumeKeyHandlerState == null) return@DisposableEffect onDispose {}
        val handler: (KeyEvent) -> Boolean = handler@{ event ->
            if (!latestPaged || !latestVolumeKeyPaging || modalOpen) return@handler false
            val keyCode = event.keyCode
            if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
                return@handler false
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                latestTurnPagedBy(if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
            }
            true
        }
        volumeKeyHandlerState.value = handler
        onDispose {
            if (volumeKeyHandlerState.value === handler) {
                volumeKeyHandlerState.value = null
            }
        }
    }

    fun jumpToBlock(blockIndex: Int) {
        val clamped = blockIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        if (paged && readerPages.isNotEmpty()) {
            val targetPage = readerPages.indexOfLast { it.firstBlockIndex <= clamped }.coerceAtLeast(0)
            cancelPendingPageTurn()
            pagedTurn.job = scope.launch { pagerState.animateScrollToPage(targetPage) }
        } else {
            val listItemIndex = if (clamped == 0) 0 else (clamped + 1).coerceAtMost(blocks.size)
            cancelPendingPageTurn()
            pagedTurn.job = scope.launch { listState.animateScrollToItem(listItemIndex) }
        }
    }

    fun jumpToPixivSectionPage(sectionPage: Int) {
        val targetBlock = NovelBlocks.blockIndexForSectionPage(blocks, sectionPage)
        if (targetBlock != null) {
            jumpToBlock(targetBlock)
        } else {
            Toast.makeText(
                context,
                resources.getString(R.string.reader_jump_out_of_range, sectionPage),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun handleBodyUri(url: String) {
        when (val target = resolveCaptionTarget(url)) {
            is CaptionTarget.Illust -> onOpenWork("illust", target.id)
            is CaptionTarget.Novel -> if (target.id != work.id) onOpenEpisode(target.id)
            is CaptionTarget.User -> onOpenAuthor(target.id)
            is CaptionTarget.External -> when (val fanbox = parseFanboxUrl(target.url)) {
                is FanboxLinkTarget.Creator -> onOpenFanboxCreator(fanbox.creatorId)
                is FanboxLinkTarget.Post -> onOpenFanboxPost(fanbox.postId)
                null -> pendingExternalUrl = target.url
            }
            null -> Unit
        }
    }

    jumpToPageHolder.value = ::jumpToPixivSectionPage
    bodyUriHolder.value = ::handleBodyUri

    fun openImagePreview(blockIndex: Int, anchor: ArtworkAnchor?, cacheKey: MemoryCache.Key?) {
        val idx = embeddedImages.indexOfFirst { it.first == blockIndex }
        if (idx < 0) return
        val open = onOpenNovelImages ?: return
        // Read the latest sizes on demand. Keep repeated illustrations in reading order.
        val viewerPages = embeddedImages.map { (_, img) ->
            val knownSize = imageSizes[img.imageId]
            val knownRatio = imageRatios[img.imageId]
            val w = knownSize?.width ?: knownRatio?.takeIf { it > 0f }?.let { (it * 1000f).roundToInt() } ?: 0
            val h = knownSize?.height ?: knownRatio?.takeIf { it > 0f }?.let { 1000 } ?: 0
            IllustPage(img.displayUrl, img.originalUrl, w, h)
        }
        cache.putViewerPages(work.id, viewerPages)
        val appContainer = (context.applicationContext as? App)?.container
        val liveKey = cacheKey?.takeIf { appContainer?.imageLoader?.memoryCache?.get(it) != null }
        appContainer?.pendingCover?.offer(
            id = work.id,
            novel = true,
            key = liveKey,
            masked = false,
            now = SystemClock.elapsedRealtime(),
            page = idx,
        )
        if (anchor != null && anchor.ready && liveKey != null) {
            anchor.withMotion { open(work.id, idx) }
        } else {
            open(work.id, idx)
        }
    }

    fun blockIndexFromListItem(listItemIndex: Int): Int {
        if (blocks.isEmpty()) return 0
        return (listItemIndex - 1).coerceIn(0, blocks.lastIndex)
    }

    fun listItemFromBlockIndex(blockIndex: Int): Int {
        if (blocks.isEmpty()) return 0
        val clamped = blockIndex.coerceIn(0, blocks.lastIndex)
        return if (clamped == 0) 0 else clamped + 1
    }

    fun captureReadingPosition(): Pair<Int, Float> {
        if (blocks.isEmpty()) return 0 to 0f
        return if (paged) {
            val blockIdx = (latestReaderPages.getOrNull(pagerState.currentPage)?.firstBlockIndex ?: 0)
                .coerceIn(0, blocks.lastIndex)
            blockIdx to 0f
        } else {
            val listIdx = listState.firstVisibleItemIndex
            if (listIdx <= 0) {
                0 to 0f
            } else {
                val blockIdx = blockIndexFromListItem(listIdx)
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIdx }
                val inBlock = if (item != null && item.size > 0 && listIdx - 1 == blockIdx) {
                    (listState.firstVisibleItemScrollOffset.toFloat() / item.size).coerceIn(0f, 0.999f)
                } else {
                    0f
                }
                blockIdx to inBlock
            }
        }
    }

    fun captureCenterReadingPosition(): Pair<Int, Float> {
        if (blocks.isEmpty()) return 0 to 0f
        return if (paged) {
            val page = readerPages.getOrNull(pagerState.currentPage)
            val blockIdx = (page?.centerBlockIndex ?: page?.firstBlockIndex ?: 0)
                .coerceIn(0, blocks.lastIndex)
            blockIdx to 0f
        } else {
            val info = listState.layoutInfo
            val contentItems = info.visibleItemsInfo.filter { it.index in 1..blocks.size }
            if (contentItems.isEmpty()) {
                0 to 0f
            } else {
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
                fun itemDistance(offset: Int, size: Int): Int {
                    val top = offset
                    val bottom = offset + size
                    return if (viewportCenter in top..bottom) 0 else abs((top + bottom) / 2 - viewportCenter)
                }
                val centerItem = contentItems.minByOrNull { itemDistance(it.offset, it.size) }
                val rawBlockIdx = centerItem?.let { blockIndexFromListItem(it.index) } ?: 0
                val targetItem = if (blocks[rawBlockIdx] is NovelBlock.Paragraph || blocks[rawBlockIdx] is NovelBlock.Chapter) {
                    centerItem
                } else {
                    contentItems
                        .filter { item ->
                            val idx = blockIndexFromListItem(item.index)
                            blocks[idx] is NovelBlock.Paragraph || blocks[idx] is NovelBlock.Chapter
                        }
                        .minByOrNull { itemDistance(it.offset, it.size) }
                        ?: centerItem
                }
                val blockIdx = targetItem?.let { blockIndexFromListItem(it.index) } ?: rawBlockIdx
                val inBlock = if (targetItem != null && targetItem.size > 0) {
                    ((viewportCenter - targetItem.offset).toFloat() / targetItem.size).coerceIn(0f, 0.999f)
                } else {
                    0f
                }
                blockIdx to inBlock
            }
        }
    }

    // Live sub-item progress read inside the bottom bar leaves so scroll
    // frames never trigger a full ReaderScreen recomposition.
    val progressState = remember(blocks.size, paged, readerPages.size) {
        derivedStateOf {
            if (paged) {
                val totalPages = readerPages.size
                if (totalPages <= 1) 0f else (pagerState.currentPage.toFloat() / (totalPages - 1)).coerceIn(0f, 1f)
            } else {
                val total = blocks.size
                if (total <= 1) {
                    0f
                } else {
                    val listIdx = listState.firstVisibleItemIndex
                    if (listIdx <= 0) {
                        0f
                    } else if (!listState.canScrollForward) {
                        1f
                    } else {
                        val blockIdx = (listIdx - 1).coerceIn(0, total - 1)
                        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIdx }
                        val inner = if (item != null && item.size > 0 && listIdx - 1 == blockIdx) {
                            (listState.firstVisibleItemScrollOffset.toFloat() / item.size).coerceIn(0f, 0.999f)
                        } else {
                            0f
                        }
                        ((blockIdx + inner) / (total - 1)).coerceIn(0f, 1f)
                    }
                }
            }
        }
    }
    val canStepPrevState = remember(blocks.size, paged, readerPages.size) {
        derivedStateOf {
            if (paged) {
                readerPages.size > 1 && pagerState.currentPage > 0
            } else {
                blocks.size > 1 && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
            }
        }
    }
    val canStepNextState = remember(blocks.size, paged, readerPages.size) {
        derivedStateOf {
            if (paged) {
                readerPages.size > 1 && pagerState.currentPage < readerPages.lastIndex
            } else {
                blocks.size > 1 && listState.canScrollForward
            }
        }
    }

    LaunchedEffect(work.id, blocks.size, paged, readerPages.size) {
        if (restored || blocks.isEmpty()) return@LaunchedEffect
        val saved = reading.mark(work.id)
        val hasSavedProgress = saved != null &&
            saved.blockIndex in blocks.indices &&
            (saved.blockIndex > 0 || saved.inBlockFraction > 0.01f)
        if (hasSavedProgress) {
            if (paged) {
                if (readerPages.isEmpty()) return@LaunchedEffect
                val targetPage = readerPages.indexOfLast { it.firstBlockIndex <= saved.blockIndex }.coerceAtLeast(0)
                pagerState.scrollToPage(targetPage)
            } else {
                val targetListItem = if (saved.blockIndex == 0) {
                    1
                } else {
                    (saved.blockIndex + 1).coerceAtMost(blocks.size)
                }
                listState.scrollToItem(targetListItem)
                if (saved.inBlockFraction > 0.01f) {
                    val measuredSize = withTimeoutOrNull(180L) {
                        snapshotFlow {
                            listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == targetListItem }
                                ?.size ?: 0
                        }.first { it > 0 }
                    }
                    if (measuredSize != null && measuredSize > 0) {
                        val offsetPx = (measuredSize * saved.inBlockFraction).roundToInt().coerceAtLeast(0)
                        if (offsetPx > 0) {
                            listState.scrollToItem(targetListItem, offsetPx)
                        }
                    }
                }
            }
            val pct = (saved.fraction * 100).roundToInt()
            Toast.makeText(
                context,
                resources.getString(R.string.reader_restored, pct),
                Toast.LENGTH_SHORT,
            ).show()
        }
        restored = true
    }

    LaunchedEffect(paged, readerPages, pendingModeTargetBlock) {
        val targetBlock = pendingModeTargetBlock ?: return@LaunchedEffect
        if (paged) {
            if (readerPages.isEmpty()) return@LaunchedEffect
            val targetPage = readerPages.indexOfLast { it.firstBlockIndex <= targetBlock }.coerceAtLeast(0)
            pagerState.scrollToPage(targetPage)
        } else {
            listState.scrollToItem(listItemFromBlockIndex(targetBlock))
        }
        pendingModeTargetBlock = null
    }

    // Auto-save debounced so scrolling/paging does not hammer SharedPreferences.
    LaunchedEffect(work.id, blocks.size, paged, readerPages.size) {
        if (blocks.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val (blockIdx, inBlock) = captureReadingPosition()
            blockIdx to ((inBlock * 100f).roundToInt() / 100f)
        }
            .debounce(700)
            .distinctUntilChanged()
            .collect { (index, subFraction) ->
                reading.saveAuto(
                    ReadingMark(
                        novelId = work.id,
                        title = work.title,
                        blockIndex = index,
                        inBlockFraction = subFraction,
                        totalBlocks = blocks.size,
                        updatedAt = System.currentTimeMillis(),
                        bookmarked = bookmarked,
                    ),
                )
            }
    }

    // Flush final reading position when leaving ReaderContent so quick exits before
    // the 700ms debounce do not lose sub-block scroll progress.
    val latestBlocks by rememberUpdatedState(blocks)
    val latestBookmarked by rememberUpdatedState(bookmarked)
    val latestTitle by rememberUpdatedState(work.title)
    val latestCapture by rememberUpdatedState(::captureReadingPosition)
    DisposableEffect(work.id) {
        onDispose {
            if (latestBlocks.isEmpty()) return@onDispose
            val (index, subFraction) = latestCapture()
            reading.saveAuto(
                ReadingMark(
                    novelId = work.id,
                    title = latestTitle,
                    blockIndex = index,
                    inBlockFraction = subFraction,
                    totalBlocks = latestBlocks.size,
                    updatedAt = System.currentTimeMillis(),
                    bookmarked = latestBookmarked,
                ),
            )
        }
    }

    // The menu can keep its initial callback from before the first layout.
    fun currentTranslationAnchor(): Int = if (latestPaged) {
        latestReaderPages.getOrNull(pagerState.currentPage)?.firstBlockIndex ?: translationAnchorBlock
    } else {
        (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
    }

    fun seekToFraction(fraction: Float) {
        highlightedBlock = null
        val clamped = fraction.coerceIn(0f, 1f)
        val curPaged = latestPaged
        val curPages = latestReaderPages
        val curBlocks = latestBlocks
        if (curPaged && curPages.isNotEmpty()) {
            val targetPage = (clamped * (curPages.size - 1)).roundToInt().coerceIn(0, curPages.lastIndex)
            if (targetPage != pagedTurn.lastSeek || (pagedTurn.job?.isActive != true && targetPage != pagerState.currentPage)) {
                pagedTurn.lastSeek = targetPage
                cancelPendingPageTurn()
                pagedTurn.job = scope.launch { pagerState.scrollToPage(targetPage) }
            }
            return
        }
        if (curBlocks.size <= 1) return
        val targetListItem = if (clamped >= 0.995f) {
            (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(curBlocks.size)
        } else {
            val targetBlock = (clamped * (curBlocks.size - 1)).roundToInt().coerceIn(0, curBlocks.lastIndex)
            listItemFromBlockIndex(targetBlock)
        }
        if (targetListItem != pagedTurn.lastSeek) {
            pagedTurn.lastSeek = targetListItem
            cancelPendingPageTurn()
            pagedTurn.job = scope.launch { listState.scrollToItem(targetListItem) }
        }
    }

    fun stepProgress(deltaSteps: Int) {
        val curPaged = latestPaged
        val curPages = latestReaderPages
        val curBlocks = latestBlocks
        if (curBlocks.size <= 1 || deltaSteps == 0) return
        pagedTurn.lastSeek = -1
        if (curPaged && curPages.isNotEmpty()) {
            turnPagedBy(deltaSteps)
            return
        }
        val (currentBlock, _) = captureReadingPosition()
        val currentPercent = (progressState.value * 100f).roundToInt().coerceIn(0, 100)
        val targetBlock = computeSteppedScrollBlock(
            blockCount = curBlocks.size,
            currentBlock = currentBlock,
            currentPercent = currentPercent,
            deltaSteps = deltaSteps,
        )
        val targetListItem = if (deltaSteps > 0 && targetBlock >= curBlocks.lastIndex) {
            (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(curBlocks.size)
        } else {
            listItemFromBlockIndex(targetBlock)
        }
        cancelPendingPageTurn()
        pagedTurn.job = scope.launch { listState.animateScrollToItem(targetListItem) }
    }

    fun togglePagedMode() {
        val (currentBlock, _) = captureReadingPosition()
        val nextPaged = !paged
        pagedTurn.lastSeek = -1
        cancelPendingPageTurn()
        followBreak = false
        pageBreakAnchor = null
        pendingModeTargetBlock = currentBlock
        settings.setReaderPaged(nextPaged)
    }

    val contentBackdrop = rememberCouiBackdrop()

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // Opaque backdrop source wrapping the paper background + novel content so
        // floating COUI top/bottom bars, the progress bar and its drag bubble blur real text behind them.
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(contentBackdrop)
                .background(palette.background),
        ) {
            if (blocks.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = touchAction { chrome = !chrome },
                        )
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            if (work.isLoginOnly) R.string.reader_login_only else R.string.reader_no_content,
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = palette.subtle,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (paged) {
                val isRtlPager = LocalLayoutDirection.current == LayoutDirection.Rtl
                val toggleChrome = touchAction { chrome = !chrome }
                val latestToggleChrome by rememberUpdatedState(toggleChrome)
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(work.id, isRtlPager) {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial,
                                )
                                val alreadyConsumed = down.isConsumed
                                val zone = resolvePagedTapZone(
                                    x = down.position.x,
                                    width = size.width.toFloat(),
                                    isRtl = isRtlPager,
                                )
                                val interceptInInitial = !alreadyConsumed &&
                                    zone != PagedTapZone.CENTER &&
                                    latestReaderPages.isNotEmpty() &&
                                    pagedTurn.isActive
                                if (interceptInInitial) {
                                    down.consume()
                                }

                                val downPosition = down.position
                                val downUptime = down.uptimeMillis
                                val touchSlop = viewConfiguration.touchSlop
                                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                var canceled = alreadyConsumed
                                var completedTap = false

                                while (true) {
                                    val event = awaitPointerEvent(
                                        pass = if (interceptInInitial) PointerEventPass.Initial else PointerEventPass.Final,
                                    )
                                    val activePointers = event.changes.count { it.pressed }
                                    if (activePointers > 1) {
                                        canceled = true
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        if (activePointers == 0) break
                                        continue
                                    }
                                    if ((change.position - downPosition).getDistance() > touchSlop) {
                                        canceled = true
                                    }
                                    if (change.uptimeMillis - downUptime >= longPressTimeout) {
                                        canceled = true
                                    }
                                    if (interceptInInitial && change.pressed && !canceled) {
                                        change.consume()
                                    } else if (!interceptInInitial && change.isConsumed) {
                                        canceled = true
                                    }
                                    if (!change.pressed) {
                                        if (!canceled) {
                                            if (interceptInInitial) {
                                                change.consume()
                                            }
                                            completedTap = true
                                        }
                                        if (activePointers == 0) break
                                    }
                                }

                                if (completedTap) {
                                    if (latestReaderPages.isEmpty()) {
                                        latestToggleChrome()
                                    } else {
                                        when (zone) {
                                            PagedTapZone.PREV -> latestTurnPagedBy(-1)
                                            PagedTapZone.NEXT -> latestTurnPagedBy(1)
                                            PagedTapZone.CENTER -> latestToggleChrome()
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val halfScreenWidth = maxWidth * 0.5f
                    val innerMaxW = minOf(maxWidth, AdaptiveTokens.ReadableMaxWidth)
                    val contentW = (innerMaxW - (style.horizontalMargin * 2).dp).coerceAtLeast(1.dp)
                    val contentH = (maxHeight - (statusTop + 52.dp + navBottom + 4.dp + (style.verticalMargin * 2).dp)).coerceAtLeast(1.dp)
                    val widthPx = with(density) { contentW.roundToPx() }
                    val heightPx = with(density) { contentH.roundToPx() }
                    val fullPageWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    LaunchedEffect(widthPx, heightPx) {
                        pagedContentSize = androidx.compose.ui.unit.IntSize(widthPx, heightPx)
                    }
                    if (readerPages.isNotEmpty()) {
                        val pageAnim = style.pageAnimation
                        val rtlSign = if (isRtlPager) -1f else 1f
                        val curlPath = remember { Path() }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                            flingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                snapPositionalThreshold = 0.32f,
                                snapAnimationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = 650f,
                                ),
                            ),
                        ) { pageIdx ->
                            val page = readerPages[pageIdx]
                            val sliceFractions = remember(page, density) {
                                if (page.slices.size <= 1) {
                                    List(page.slices.size) { 0f }
                                } else {
                                    val estHeights = page.slices.map { slice ->
                                        when (slice) {
                                            is PageSlice.Heading -> with(density) { 80.dp.toPx() }
                                            is PageSlice.Chapter -> with(density) { 44.dp.toPx() }
                                            is PageSlice.Paragraph -> slice.heightPx.toFloat()
                                            is PageSlice.Image -> slice.heightPx.toFloat() + with(density) { 12.dp.toPx() }
                                            PageSlice.PageBreak -> with(density) { 29.dp.toPx() }
                                            PageSlice.SeriesEnd -> with(density) { 216.dp.toPx() }
                                        }
                                    }
                                    val totalH = estHeights.sum().coerceAtLeast(1f)
                                    var acc = 0f
                                    estHeights.map { h ->
                                        val frac = (acc / totalH).coerceIn(0f, 1f)
                                        acc += h
                                        frac
                                    }
                                }
                            }
                            val pageModifier = when (pageAnim) {
                                ReaderPageAnimation.SLIDE -> Modifier
                                    .fillMaxSize()
                                    .background(palette.background)

                                ReaderPageAnimation.PARAGRAPH_WAVE -> Modifier
                                    .fillMaxSize()

                                ReaderPageAnimation.COVER -> Modifier
                                    .fillMaxSize()
                                    .zIndex(-pageIdx.toFloat())
                                    .graphicsLayer {
                                        val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                        translationX = if (pageOffset > 0f) -pageOffset * size.width * rtlSign else 0f
                                    }
                                    .background(palette.background)
                                    .drawWithContent {
                                        drawContent()
                                        val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                        if (pageOffset > 0.001f && pageOffset < 1f) {
                                            drawRect(
                                                color = Color.Black.copy(
                                                    alpha = pageOffset * if (palette.dark) 0.28f else 0.10f,
                                                ),
                                            )
                                            val shadowW = 26.dp.toPx()
                                            val shadowStart = computeCoverShadowStartX(
                                                pageOffset = pageOffset,
                                                pageWidthPx = size.width,
                                                shadowWidthPx = shadowW,
                                                isRtl = isRtlPager,
                                            )
                                            val edgeFade = (pageOffset * 6f).coerceIn(0f, 1f) * ((1f - pageOffset) * 6f).coerceIn(0f, 1f)
                                            val shadowAlpha = (if (palette.dark) 0.55f else 0.24f) * edgeFade
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    colors = if (isRtlPager) {
                                                        listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = shadowAlpha),
                                                        )
                                                    } else {
                                                        listOf(
                                                            Color.Black.copy(alpha = shadowAlpha),
                                                            Color.Transparent,
                                                        )
                                                    },
                                                    startX = shadowStart,
                                                    endX = shadowStart + shadowW,
                                                ),
                                                topLeft = Offset(shadowStart, 0f),
                                                size = Size(shadowW, size.height),
                                            )
                                        }
                                    }

                                ReaderPageAnimation.SIMULATION -> Modifier
                                    .fillMaxSize()
                                    .zIndex(-pageIdx.toFloat())
                                    .graphicsLayer {
                                        val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                        translationX = if (pageOffset != 0f && abs(pageOffset) < 1f) {
                                            -pageOffset * size.width * rtlSign
                                        } else {
                                            0f
                                        }
                                    }
                                    .drawWithContent {
                                        val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                        if (pageOffset < 0f && pageOffset > -1f) {
                                            val curl = (-pageOffset).coerceIn(0f, 1f)
                                            val wave = sin(curl * PI).toFloat()
                                            val w = size.width
                                            val h = size.height
                                            val foldX = if (isRtlPager) curl * w else (1f - curl) * w
                                            val flapW = (wave * w * 0.28f).coerceAtLeast(0f)
                                            val castShadowW = (flapW * 0.45f + 18.dp.toPx()) * wave
                                            val creaseShadeW = 24.dp.toPx() * wave

                                            if (isRtlPager) {
                                                clipRect(left = foldX, top = 0f, right = w, bottom = h) {
                                                    drawRect(palette.background)
                                                    this@drawWithContent.drawContent()
                                                    if (creaseShadeW > 0.5f) {
                                                        drawRect(
                                                            brush = Brush.horizontalGradient(
                                                                colors = listOf(
                                                                    Color.Black.copy(alpha = if (palette.dark) 0.26f else 0.11f),
                                                                    Color.Transparent,
                                                                ),
                                                                startX = foldX,
                                                                endX = foldX + creaseShadeW,
                                                            ),
                                                            topLeft = Offset(foldX, 0f),
                                                            size = Size(creaseShadeW, h),
                                                        )
                                                    }
                                                }
                                            } else {
                                                clipRect(left = 0f, top = 0f, right = foldX, bottom = h) {
                                                    drawRect(palette.background)
                                                    this@drawWithContent.drawContent()
                                                    if (creaseShadeW > 0.5f) {
                                                        val startX = (foldX - creaseShadeW).coerceAtLeast(0f)
                                                        drawRect(
                                                            brush = Brush.horizontalGradient(
                                                                colors = listOf(
                                                                    Color.Transparent,
                                                                    Color.Black.copy(alpha = if (palette.dark) 0.26f else 0.11f),
                                                                ),
                                                                startX = startX,
                                                                endX = foldX,
                                                            ),
                                                            topLeft = Offset(startX, 0f),
                                                            size = Size(foldX - startX, h),
                                                        )
                                                    }
                                                }
                                            }

                                            // Cast shadow on the revealed underneath page.
                                            if (castShadowW > 0.5f) {
                                                val sStart = if (isRtlPager) foldX - castShadowW else foldX
                                                drawRect(
                                                    brush = Brush.horizontalGradient(
                                                        colors = if (isRtlPager) {
                                                            listOf(
                                                                Color.Transparent,
                                                                Color.Black.copy(alpha = if (palette.dark) 0.62f else 0.32f),
                                                            )
                                                        } else {
                                                            listOf(
                                                                Color.Black.copy(alpha = if (palette.dark) 0.62f else 0.32f),
                                                                Color.Transparent,
                                                            )
                                                        },
                                                        startX = sStart,
                                                        endX = sStart + castShadowW,
                                                    ),
                                                    topLeft = Offset(sStart, 0f),
                                                    size = Size(castShadowW, h),
                                                )
                                            }

                                            // Cylindrical folded paper back flap.
                                            if (flapW > 1f) {
                                                val taper = 6.dp.toPx() * wave
                                                val outerX = if (isRtlPager) foldX + flapW else foldX - flapW
                                                curlPath.reset()
                                                curlPath.moveTo(foldX, 0f)
                                                curlPath.quadraticTo(
                                                    (foldX + outerX) * 0.5f,
                                                    taper,
                                                    outerX,
                                                    taper * 0.6f,
                                                )
                                                curlPath.lineTo(outerX, h - taper * 0.6f)
                                                curlPath.quadraticTo(
                                                    (foldX + outerX) * 0.5f,
                                                    h - taper,
                                                    foldX,
                                                    h,
                                                )
                                                curlPath.close()

                                                val backBase = palette.background
                                                val backShadow = lerpColor(backBase, Color.Black, if (palette.dark) 0.42f else 0.16f)
                                                val backCrest = lerpColor(backBase, Color.White, if (palette.dark) 0.10f else 0.45f)
                                                val backEdge = lerpColor(backBase, Color.Black, if (palette.dark) 0.28f else 0.10f)
                                                drawPath(
                                                    path = curlPath,
                                                    brush = Brush.horizontalGradient(
                                                        colorStops = if (isRtlPager) {
                                                            arrayOf(
                                                                0f to backShadow,
                                                                0.32f to backCrest,
                                                                0.75f to backBase,
                                                                1f to backEdge,
                                                            )
                                                        } else {
                                                            arrayOf(
                                                                0f to backEdge,
                                                                0.25f to backBase,
                                                                0.68f to backCrest,
                                                                1f to backShadow,
                                                            )
                                                        },
                                                        startX = minOf(foldX, outerX),
                                                        endX = maxOf(foldX, outerX),
                                                    ),
                                                )
                                                val innerLipW = 10.dp.toPx() * wave
                                                val lipStart = if (isRtlPager) outerX else outerX - innerLipW
                                                drawRect(
                                                    brush = Brush.horizontalGradient(
                                                        colors = if (isRtlPager) {
                                                            listOf(
                                                                Color.Black.copy(alpha = if (palette.dark) 0.34f else 0.14f),
                                                                Color.Transparent,
                                                            )
                                                        } else {
                                                            listOf(
                                                                Color.Transparent,
                                                                Color.Black.copy(alpha = if (palette.dark) 0.34f else 0.14f),
                                                            )
                                                        },
                                                        startX = lipStart,
                                                        endX = lipStart + innerLipW,
                                                    ),
                                                    topLeft = Offset(lipStart, 0f),
                                                    size = Size(innerLipW, h),
                                                )
                                            }
                                        } else {
                                            drawRect(palette.background)
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                            }
                            Box(
                                modifier = pageModifier
                                    .padding(
                                        top = statusTop + 52.dp + style.verticalMargin.dp,
                                        bottom = navBottom + 4.dp + style.verticalMargin.dp,
                                    ),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    Modifier
                                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                                        .fillMaxSize()
                                        .padding(horizontal = style.horizontalMargin.dp),
                                ) {
                                SelectionContainer {
                                    Column(Modifier.fillMaxSize()) {
                                        page.slices.forEachIndexed { position, slice ->
                                            val waveMod = if (pageAnim == ReaderPageAnimation.PARAGRAPH_WAVE) {
                                                val yFrac = sliceFractions.getOrElse(position) { 0f }
                                                Modifier.graphicsLayer {
                                                    val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                                    translationX = computeParagraphWaveExtraOffsetPx(
                                                        pageOffset = pageOffset,
                                                        sliceFraction = yFrac,
                                                        pageWidthPx = fullPageWidthPx,
                                                        waveDirection = pagedTurn.waveDirection.value,
                                                        isRtl = isRtlPager,
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            }
                                            if (position > 0) {
                                                val previous = page.slices[position - 1]
                                                val paired = slice is PageSlice.Paragraph && previous.isSourceFor(slice.blockIndex)
                                                Spacer(Modifier.height(if (paired) bilingualGap else style.paragraphSpacing.dp))
                                            }
                                            Box(waveMod) {
                                            when (slice) {
                                                is PageSlice.Heading -> Column(Modifier.padding(bottom = 10.dp)) {
                                                    if (slice.originalTitle != null) {
                                                        BasicText(
                                                            text = slice.originalTitle,
                                                            style = TextStyle(
                                                                color = palette.subtle,
                                                                fontSize = (style.fontSize + 1).sp,
                                                                fontWeight = FontWeight.Medium,
                                                                fontFamily = originalFamily,
                                                                lineHeight = ((style.fontSize + 1) * 1.4f).sp,
                                                                textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                                                            ),
                                                            modifier = Modifier
                                                                .padding(bottom = 4.dp)
                                                                .originalRule(palette.subtle),
                                                        )
                                                    }
                                                    BasicText(
                                                        text = slice.title.ifBlank { stringResource(R.string.untitled_work) },
                                                        style = TextStyle(
                                                            color = palette.ink,
                                                            fontSize = (style.fontSize + 6).sp,
                                                            fontWeight = FontWeight.Bold,
                                                            fontFamily = resolvedFontFamily,
                                                            lineHeight = (style.fontSize + 14).sp,
                                                            textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                                                        ),
                                                    )
                                                    Spacer(Modifier.height(6.dp))
                                                    BasicText(
                                                        text = slice.author,
                                                        style = TextStyle(
                                                            color = palette.subtle,
                                                            fontSize = 13.sp,
                                                            fontFamily = resolvedFontFamily,
                                                            textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                                                        ),
                                                    )
                                                }

                                                is PageSlice.Chapter -> ChapterHeading(
                                                    title = slice.title,
                                                    fontSize = style.fontSize,
                                                    fontFamily = resolvedFontFamily,
                                                    ink = palette.ink,
                                                    accent = accent,
                                                    highlightQuery = activeHighlightQuery,
                                                    highlightColor = searchHighlightColor,
                                                )

                                                is PageSlice.Paragraph -> PagedParagraph(
                                                    slice, novelTranslator, bodyStyle, sourceStyle, palette.subtle,
                                                    activeHighlightQuery, searchHighlightColor,
                                                )

                                                is PageSlice.Image -> EmbeddedImage(
                                                    image = slice.image,
                                                    dark = palette.dark,
                                                    paperColor = palette.background,
                                                    active = slice.blockIndex == highlightedBlock,
                                                    accent = accent,
                                                    subtle = palette.subtle,
                                                    pagedHeightDp = with(density) { slice.heightPx.toDp() },
                                                    knownRatio = slice.image?.imageId?.let { imageRatios[it] },
                                                    contentScale = ContentScale.Fit,
                                                    onIntrinsicAspectRatio = { r ->
                                                        val key = slice.image?.imageId ?: return@EmbeddedImage
                                                        if (r > 0f && imageRatios[key] != r) {
                                                            imageRatios[key] = r
                                                        }
                                                    },
                                                    onIntrinsicSize = { sz ->
                                                        val key = slice.image?.imageId ?: return@EmbeddedImage
                                                        if (sz.width > 0 && sz.height > 0 && imageSizes[key] != sz) {
                                                            imageSizes[key] = sz
                                                        }
                                                    },
                                                    onClick = { anchor, cacheKey ->
                                                        openImagePreview(slice.blockIndex, anchor, cacheKey)
                                                    },
                                                )

                                                is PageSlice.PageBreak -> PageBreakLine(palette.subtle)

                                                is PageSlice.SeriesEnd -> {
                                                    val nav = series
                                                    if (nav != null) {
                                                        SeriesEndCard(
                                                            series = nav,
                                                            nextEp = resolvedNextEp,
                                                            fallbackCoverUrl = work.coverUrl,
                                                            fallbackAuthor = displayedAuthor,
                                                            palette = palette,
                                                            accent = accent,
                                                            fontFamily = resolvedFontFamily,
                                                            onOpenEpisode = onOpenEpisode,
                                                            onOpenSeries = { onOpenSeries(nav.seriesId, work.id) },
                                                        )
                                                    }
                                                }
                                            }
                                            }
                                        }
                                    }
                                }
                                val footerWaveMod = if (pageAnim == ReaderPageAnimation.PARAGRAPH_WAVE) {
                                    Modifier.graphicsLayer {
                                        val pageOffset = (pageIdx - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                        translationX = computeParagraphWaveExtraOffsetPx(
                                            pageOffset = pageOffset,
                                            sliceFraction = 1f,
                                            pageWidthPx = fullPageWidthPx,
                                            waveDirection = pagedTurn.waveDirection.value,
                                            isRtl = isRtlPager,
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .then(footerWaveMod),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = work.title.ifBlank { untitledTitle },
                                        style = TextStyle(
                                            color = palette.subtle.copy(alpha = 0.7f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = halfScreenWidth),
                                    )
                                    BasicText(
                                        text = "\u2066${pageIdx + 1} / ${readerPages.size}\u2069",
                                        style = TextStyle(
                                            color = palette.subtle.copy(alpha = 0.7f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = touchAction { chrome = !chrome },
                        ),
                ) {
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .overscroll(overscroll),
                            contentPadding = PaddingValues(
                                start = style.horizontalMargin.dp,
                                end = style.horizontalMargin.dp,
                                top = statusTop + 52.dp + style.verticalMargin.dp,
                                bottom = navBottom + 120.dp + style.verticalMargin.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(style.paragraphSpacing.dp),
                        ) {
                            item(key = "novel-heading") {
                                CenteredReadableBox {
                                    Column(Modifier.padding(bottom = 12.dp)) {
                                        if (headingTitle.originalSubtitle != null) {
                                            BasicText(
                                                text = headingTitle.originalSubtitle,
                                                style = TextStyle(
                                                    color = palette.subtle,
                                                    fontSize = (style.fontSize + 1).sp,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFamily = originalFamily,
                                                    lineHeight = ((style.fontSize + 1) * 1.4f).sp,
                                                ),
                                                modifier = Modifier
                                                    .padding(bottom = 4.dp)
                                                    .originalRule(palette.subtle),
                                            )
                                        }
                                        BasicText(
                                            text = headingTitle.primary.ifBlank { stringResource(R.string.untitled_work) },
                                            style = TextStyle(
                                                color = palette.ink,
                                                fontSize = (style.fontSize + 6).sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = resolvedFontFamily,
                                                lineHeight = (style.fontSize + 14).sp,
                                            ),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        BasicText(
                                            text = displayedAuthor,
                                            style = TextStyle(
                                                color = palette.subtle,
                                                fontSize = 13.sp,
                                                fontFamily = resolvedFontFamily,
                                            ),
                                        )
                                    }
                                }
                            }

                            items(blocks.size, key = { it }) { index ->
                                CenteredReadableBox {
                                    val preview = novelTranslator.preview(index)
                                    val scriptBlock = scriptBlocks.getOrNull(index)
                                    val sourceProse = scriptBlock?.let(::blockProseText)
                                    val bilingualTranslation = if (novelTranslator.mode == NovelTranslationMode.BILINGUAL && sourceProse != null) {
                                        (preview ?: translationsSnapshot[index])
                                            ?.takeIf { it.isNotBlank() && !isEquivalentTranslation(sourceProse, it) }
                                    } else {
                                        null
                                    }
                                    if (bilingualTranslation != null && scriptBlock is NovelBlock.Chapter) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            BasicText(
                                                text = scriptBlock.title,
                                                style = TextStyle(
                                                    color = palette.subtle,
                                                    fontSize = (style.fontSize + 1).sp,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFamily = originalFamily,
                                                ),
                                                modifier = Modifier.padding(top = 12.dp).originalRule(palette.subtle),
                                            )
                                            ChapterHeading(
                                                title = bilingualTranslation,
                                                fontSize = style.fontSize,
                                                fontFamily = resolvedFontFamily,
                                                ink = palette.ink,
                                                accent = accent,
                                                highlightQuery = activeHighlightQuery,
                                                highlightColor = searchHighlightColor,
                                            )
                                        }
                                    } else if (bilingualTranslation != null && scriptBlock is NovelBlock.Paragraph) {
                                        val translatedParagraph = remember(scriptBlock, bilingualTranslation) {
                                            scriptBlock.copy(
                                                text = bilingualTranslation,
                                                spans = listOf(moe.huiguang.pixiv.data.model.NovelSpan.Text(bilingualTranslation)),
                                            )
                                        }
                                        val indent = scriptBlock.pairedIndent(style.indent, authorFormattedIndent)
                                        Column(verticalArrangement = Arrangement.spacedBy(bilingualGap)) {
                                            ParagraphText(
                                                paragraph = scriptBlock,
                                                indentPrefix = indent,
                                                fontSizeSp = sourceSize,
                                                baseWeight = style.weight,
                                                bodyStyle = sourceStyle,
                                                modifier = Modifier.originalRule(palette.subtle),
                                                accent = accent,
                                                measurer = textMeasurer,
                                                onJumpPage = ::jumpToPixivSectionPage,
                                                onJumpUri = ::handleBodyUri,
                                                showRuby = showRuby,
                                                highlightQuery = activeHighlightQuery,
                                                highlightColor = searchHighlightColor,
                                            )
                                            ParagraphText(
                                                paragraph = translatedParagraph,
                                                modifier = Modifier.absolutePadding(left = originalInset),
                                                indentPrefix = indent,
                                                fontSizeSp = style.fontSize,
                                                baseWeight = style.weight,
                                                bodyStyle = bodyStyle,
                                                accent = accent,
                                                measurer = textMeasurer,
                                                onJumpPage = ::jumpToPixivSectionPage,
                                                onJumpUri = ::handleBodyUri,
                                                showRuby = false,
                                                highlightQuery = activeHighlightQuery,
                                                highlightColor = searchHighlightColor,
                                            )
                                        }
                                    } else {
                                        val visibleBlock = if (preview != null && novelTranslator.mode == NovelTranslationMode.TRANSLATED) {
                                            translatedBlock(blocks[index], preview)
                                        } else blocks[index]
                                        when (val block = visibleBlock) {
                                            is NovelBlock.Chapter -> ChapterHeading(
                                                title = block.title,
                                                fontSize = style.fontSize,
                                                fontFamily = resolvedFontFamily,
                                                ink = palette.ink,
                                                accent = accent,
                                                highlightQuery = activeHighlightQuery,
                                                highlightColor = searchHighlightColor,
                                            )

                                            is NovelBlock.Paragraph -> ParagraphText(
                                                paragraph = block,
                                                indentPrefix = NovelBlocks.resolveIndentPrefix(
                                                    paragraph = block,
                                                    indentSetting = style.indent,
                                                    hasExplicitAuthorIndent = authorFormattedIndent,
                                                ),
                                                fontSizeSp = style.fontSize,
                                                baseWeight = style.weight,
                                                bodyStyle = bodyStyle,
                                                accent = accent,
                                                measurer = textMeasurer,
                                                onJumpPage = ::jumpToPixivSectionPage,
                                                onJumpUri = ::handleBodyUri,
                                                showRuby = showRuby && novelTranslator.mode == NovelTranslationMode.OFF,
                                                highlightQuery = activeHighlightQuery,
                                                highlightColor = searchHighlightColor,
                                            )

                                            is NovelBlock.Image -> EmbeddedImage(
                                                image = block.image,
                                                dark = palette.dark,
                                                paperColor = palette.background,
                                                active = index == highlightedBlock,
                                                accent = accent,
                                                subtle = palette.subtle,
                                                knownRatio = block.image?.imageId?.let { imageRatios[it] },
                                                onIntrinsicAspectRatio = { r ->
                                                    val key = block.image?.imageId ?: return@EmbeddedImage
                                                    if (r > 0f && imageRatios[key] != r) {
                                                        imageRatios[key] = r
                                                    }
                                                },
                                                onIntrinsicSize = { sz ->
                                                    val key = block.image?.imageId ?: return@EmbeddedImage
                                                    if (sz.width > 0 && sz.height > 0 && imageSizes[key] != sz) {
                                                        imageSizes[key] = sz
                                                    }
                                                },
                                                onClick = { anchor, cacheKey ->
                                                    openImagePreview(index, anchor, cacheKey)
                                                },
                                            )

                                            is NovelBlock.PageBreak -> PageBreakLine(palette.subtle)
                                        }
                                    }
                                }
                            }

                            if (series != null) {
                                item(key = "series-end-card") {
                                    CenteredReadableBox {
                                        SeriesEndCard(
                                            series = series,
                                            nextEp = resolvedNextEp,
                                            fallbackCoverUrl = work.coverUrl,
                                            fallbackAuthor = displayedAuthor,
                                            palette = palette,
                                            accent = accent,
                                            fontFamily = resolvedFontFamily,
                                            onOpenEpisode = onOpenEpisode,
                                            onOpenSeries = { onOpenSeries(series.seriesId, work.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val chromeSlideExtraPx = with(density) { (navBottom + 44.dp).roundToPx() }
        val defaultWorkTemplate = stringResource(R.string.share_format_default_work)

        BackHandler(enabled = searchActive) {
            searchActive = false
            searchQuery = ""
        }

        LaunchedEffect(searchActive, searchHits) {
            if (!searchActive || searchHits.isEmpty()) return@LaunchedEffect
            val curBlock = captureCenterReadingPosition().first
            val firstIdx = searchHits.indexOfFirst { it.blockIndex >= curBlock }.takeIf { it >= 0 } ?: 0
            searchHitIndex = firstIdx
            jumpToBlock(searchHits[firstIdx].blockIndex)
        }

        // Floating top chrome (slide only, avoiding outer alpha layers over COUI RenderEffect surfaces).
        AnimatedVisibility(
            visible = chrome || searchActive,
            enter = slideInVertically(tween(220)) { -it - chromeSlideExtraPx },
            exit = slideOutVertically(tween(220)) { -it - chromeSlideExtraPx },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .placeChrome(top = true),
        ) {
            Box(Modifier.motionBar(top = true, role = BarRole.Surface) { chrome || searchActive }) {
            ReaderTopBar(
                title = originalTitleText,
                backdrop = contentBackdrop,
                paperColor = palette.background,
                dark = palette.dark,
                ink = palette.ink,
                exporting = exporting,
                novelLanguage = novelLanguage,
                scriptMode = scriptMode,
                showRuby = showRuby,
                showTranslateMenu = novelTranslator.available,
                translationMode = novelTranslator.mode,
                canStartTranslation = novelTranslator.canStart,
                translationStarted = novelTranslator.started || novelTranslator.completedCount > 0,
                onResumeTranslation = {
                    novelTranslator.retry(currentTranslationAnchor())
                },
                searchActive = searchActive,
                searchQuery = searchQuery,
                searchHitIndex = searchHitIndex,
                searchHitCount = searchHits.size,
                searchPending = searchResult == null,
                onBack = onBack,
                onStartSearch = {
                    searchActive = true
                    chrome = true
                },
                onCloseSearch = {
                    searchActive = false
                    searchQuery = ""
                },
                onSearchQueryChange = { q -> searchQuery = q },
                onPrevSearchHit = {
                    if (searchHits.isNotEmpty()) {
                        val nextIdx = (searchHitIndex - 1 + searchHits.size) % searchHits.size
                        searchHitIndex = nextIdx
                        jumpToBlock(searchHits[nextIdx].blockIndex)
                    }
                },
                onNextSearchHit = {
                    if (searchHits.isNotEmpty()) {
                        val nextIdx = (searchHitIndex + 1) % searchHits.size
                        searchHitIndex = nextIdx
                        jumpToBlock(searchHits[nextIdx].blockIndex)
                    }
                },
                onSelectScriptMode = { mode -> settings.setReaderScriptMode(mode) },
                onRetranslate = { confirmRetranslate = true },
                onSelectTranslationMode = { mode ->
                    val anchor = currentTranslationAnchor()
                    if (mode != novelTranslator.mode) {
                        if (latestPaged) {
                            pageBreakAnchor = anchor
                            followBreak = true
                        } else {
                            val first = listState.firstVisibleItemIndex
                            listState.requestScrollToItem(first)
                        }
                        novelTranslator.setMode(mode, anchor)
                    }
                },
                onToggleRuby = { settings.setReaderShowRuby(!showRuby) },
                onViewWorkDetail = { onOpenWork("novel", work.id) },
                onExport = {
                    if (exporting) return@ReaderTopBar
                    val body = NovelBlocks.toPlainText(blocks)
                    val header = buildString {
                        append(displayedTitle).append('\n')
                        append(resources.getString(R.string.novel_export_author_line, displayedAuthor)).append('\n')
                        append(PixivApi.NOVEL_PAGE_URL).append(work.id).append("\n\n")
                    }
                    if (downloadManager != null) {
                        val req = DownloadWorkRequest(
                            workId = work.id,
                            kind = HistoryEntry.KIND_NOVEL,
                            illustType = 0,
                            title = displayedTitle,
                            userName = displayedAuthor,
                            userId = work.userId,
                            thumbUrl = work.coverUrl,
                            xRestrict = work.xRestrict,
                            aiType = work.aiType,
                            typeLabel = resources.getString(R.string.filter_novel),
                            items = listOf(DownloadPageTarget.TextFile(0, header + body)),
                            offlineNovel = work,
                        )
                        downloadManager.enqueue(req)
                        Toast.makeText(
                            context,
                            resources.getString(R.string.download_task_enqueued),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        exporting = true
                        scope.launch {
                            val name = ImageDownloader.safeName(
                                "pixiv_novel_${work.id}_${displayedTitle}.txt",
                                "pixiv_novel_${work.id}.txt",
                            )
                            val result = runCatching { downloads.saveText(context, name, header + body) }
                            exporting = false
                            Toast.makeText(
                                context,
                                resources.getString(
                                    if (result.isSuccess) R.string.viewer_saved else R.string.viewer_save_failed,
                                    result.getOrNull() ?: "",
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                onShare = {
                    val shareText = ShareFormatter.formatWork(
                        template = state.workShareFormat,
                        title = work.title,
                        userName = work.userName,
                        userId = work.userId,
                        illustId = work.id,
                        url = PixivApi.NOVEL_PAGE_URL + work.id,
                        tags = work.tags,
                        fallbackTemplate = defaultWorkTemplate,
                    )
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(send, null))
                },
                onOpenBrowser = {
                    openExternalUrl(context, PixivApi.NOVEL_PAGE_URL + work.id)
                },
            )
            }
        }

        val showTranslationBanner =
            novelTranslator.mode != NovelTranslationMode.OFF &&
                (novelTranslator.translating || novelTranslator.errorMessage != null)
        AnimatedVisibility(
            visible = showTranslationBanner && !searchActive,
            enter = slideInVertically(tween(200)) { -it - chromeSlideExtraPx },
            exit = slideOutVertically(tween(200)) { -it - chromeSlideExtraPx },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTop + if (chrome) 58.dp else 10.dp),
        ) {
            ReaderTranslationBanner(
                backdrop = contentBackdrop,
                dark = palette.dark,
                ink = palette.ink,
                accent = accent,
                live = novelTranslator.liveIndex,
                translating = novelTranslator.translating,
                completedCount = novelTranslator.completedCount,
                totalCount = novelTranslator.totalCount,
                errorMessage = novelTranslator.errorMessage,
                onStop = { novelTranslator.cancel() },
                onRetry = {
                    val anchor = currentTranslationAnchor()
                    novelTranslator.retry(anchor)
                },
            )
        }

        // Non-persistent bottom dock: slide only so COUI backdrop blur & caustic surfaces
        // never get wrapped in a translucent offscreen alpha layer during hide/show transitions.
        val bottomDockClearance = maxOf(
            navBottom,
            WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
        )
        AnimatedVisibility(
            visible = chrome && blocks.isNotEmpty(),
            enter = slideInVertically(tween(220)) { it + chromeSlideExtraPx },
            exit = slideOutVertically(tween(220)) { it + chromeSlideExtraPx },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .placeChrome(top = false)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(bottom = bottomDockClearance + 12.dp, start = 16.dp, end = 16.dp),
        ) {
            val hasChapters = chapters.isNotEmpty()
            val hasSeries = series != null
            val tocLabel = stringResource(
                if (!hasChapters && hasSeries) R.string.detail_series else R.string.reader_toc,
            )
            val tocEnabled = hasChapters || hasSeries
            val favoriteColor = if (palette.dark) CouiColor.Night.RED else CouiColor.Day.RED
            val toolbarItems = listOf(
                LabeledToolbarItem(
                    value = ReaderToolbarAction.TOC,
                    label = tocLabel,
                    icon = CouiIcons.Outlined.ListFilter,
                    enabled = tocEnabled,
                ),
                LabeledToolbarItem(
                    value = ReaderToolbarAction.BOOKMARK,
                    label = stringResource(if (bookmarked) R.string.reader_bookmarked_short else R.string.reader_bookmark),
                    icon = if (bookmarked) LucideThin.BookmarkCheck else LucideThin.Bookmark,
                    selected = bookmarked,
                    tint = if (bookmarked) accent else null,
                ),
                LabeledToolbarItem(
                    value = ReaderToolbarAction.FAVORITE,
                    label = stringResource(if (isFavorite) R.string.detail_favorited_short else R.string.reader_favorite),
                    icon = if (isFavorite) CouiIcons.Filled.Favorite else CouiIcons.Outlined.Favorite,
                    selected = isFavorite,
                    tint = if (isFavorite) favoriteColor else null,
                ),
                LabeledToolbarItem(
                    value = ReaderToolbarAction.THEME,
                    label = stringResource(R.string.reader_day_night),
                    icon = if (palette.dark) LucideThin.Moon else LucideThin.Sun,
                    selected = palette.dark,
                ),
                LabeledToolbarItem(
                    value = ReaderToolbarAction.SETTINGS,
                    label = stringResource(R.string.reader_settings),
                    icon = CouiIcons.Outlined.Setting,
                ),
            )
            Column(
                modifier = Modifier
                    .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                    .fillMaxWidth()
                    .motionBar(top = false, role = BarRole.Capsule) { chrome && blocks.isNotEmpty() }
                    .pointerInput(chrome, blocks.isNotEmpty()) {
                        if (!chrome || blocks.isEmpty()) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!down.isConsumed) {
                                down.consume()
                                waitForUpOrCancellation()?.consume()
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ReaderBottomProgressBar(
                    backdrop = contentBackdrop,
                    dark = palette.dark,
                    accent = accent,
                    progress = progressState,
                    canSeek = if (paged) readerPages.size > 1 else blocks.size > 1,
                    canStepPrev = canStepPrevState,
                    canStepNext = canStepNextState,
                    onSeekFraction = { f -> seekToFraction(f) },
                    onSeekFinished = { pagedTurn.lastSeek = -1 },
                    onStepPrev = { stepProgress(-1) },
                    onStepNext = { stepProgress(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                )
                LabeledFloatingToolbar(
                    items = toolbarItems,
                    onItemClick = { action ->
                        when (action) {
                            ReaderToolbarAction.TOC -> showTocSheet.value = true
                            ReaderToolbarAction.BOOKMARK -> showBookmarkSheet.value = true
                            ReaderToolbarAction.FAVORITE -> {
                                val repo = engagement
                                if (state.session == null || repo == null) {
                                    Toast.makeText(
                                        context,
                                        resources.getString(R.string.bookmarks_need_login),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    val nextFav = !isFavorite
                                    repo.toggleBookmark(
                                        FavoriteEntry(
                                            id = work.id,
                                            title = work.title,
                                            thumbUrl = work.coverUrl,
                                            userName = work.userName,
                                            userId = work.userId,
                                            kind = "novel",
                                            illustType = -1,
                                            savedAt = System.currentTimeMillis(),
                                        ),
                                    )
                                    Toast.makeText(
                                        context,
                                        resources.getString(
                                            if (nextFav) R.string.detail_favorited else R.string.detail_unfavorited,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                            ReaderToolbarAction.THEME -> {
                                if (!palette.dark) {
                                    lastLightPaper = style.paperTheme
                                    settings.setReaderPaperTheme(PaperTheme.DARK)
                                } else {
                                    val restore = if (
                                        lastLightPaper == PaperTheme.DARK ||
                                        (lastLightPaper == PaperTheme.SYSTEM && appDark)
                                    ) {
                                        PaperTheme.IVORY
                                    } else {
                                        lastLightPaper
                                    }
                                    settings.setReaderPaperTheme(restore)
                                }
                            }
                            ReaderToolbarAction.SETTINGS -> showStyle.value = true
                        }
                    },
                    backdrop = contentBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    dark = palette.dark,
                )
            }
        }
    }

    val sheetDark = palette.dark
    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(sheetDark) else null
    val screenHeight = rememberWindowSizeDp().height
    val halfSheetHeight = (screenHeight * if (screenHeight < 520.dp) 0.78f else 0.5f)
        .coerceIn(220.dp, (screenHeight - 64.dp).coerceAtLeast(220.dp))

    Dialog(
        visible = confirmRetranslate,
        onDismissRequest = { confirmRetranslate = false },
        title = stringResource(R.string.reader_retranslate),
        message = stringResource(R.string.reader_retranslate_message),
        dark = sheetDark,
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(text = stringResource(R.string.reader_retranslate), onClick = touchAction {
            confirmRetranslate = false
            novelTranslator.retranslate(currentTranslationAnchor())
        }),
        dismissAction = CouiDialogAction(text = stringResource(R.string.action_cancel), onClick = touchAction { confirmRetranslate = false }),
    )

    ReaderSettingsSheet(
        visible = showStyle,
        sheetHeight = halfSheetHeight,
        style = style,
        dark = sheetDark,
        windowBackdrop = windowBackdrop,
        onPagedChange = { targetPaged ->
            if (targetPaged != paged) togglePagedMode()
        },
        onPageAnimation = { settings.setReaderPageAnimation(it) },
        onFontSize = { settings.setReaderFontSize(it) },
        onFontFamily = { settings.setReaderFontFamily(it) },
        onWeight = { settings.setReaderWeight(it) },
        onIndent = { settings.setReaderIndent(it) },
        onVolumeKeyPaging = { settings.setReaderVolumeKeyPaging(it) },
        onPaperTheme = { settings.setReaderPaperTheme(it) },
        onLineSpacing = { settings.setReaderLineSpacing(it) },
        onParagraphSpacing = { settings.setReaderParagraphSpacing(it) },
        onHorizontalMargin = { settings.setReaderHorizontalMargin(it) },
        onVerticalMargin = { settings.setReaderVerticalMargin(it) },
        onReset = { settings.resetReaderStyle() },
    )

    TocSeriesHalfSheet(
        visible = showTocSheet,
        sheetHeight = halfSheetHeight,
        workId = work.id,
        chapters = chapters,
        hasExplicitChapters = hasExplicitChapters,
        plainHeadingFallback = plainHeadingFallback,
        currentBlockIndex = captureCenterReadingPosition().first,
        series = series,
        api = api,
        favorites = favorites,
        listQuality = state.listQuality,
        contentFilter = state.contentFilter,
        dark = sheetDark,
        windowBackdrop = windowBackdrop,
        onTogglePlainHeadingFallback = { plainHeadingFallback = !plainHeadingFallback },
        onSelectBlock = { idx ->
            showTocSheet.value = false
            jumpToBlock(idx)
        },
        onOpenEpisode = { epId ->
            showTocSheet.value = false
            onOpenEpisode(epId)
        },
        onOpenSeries = {
            showTocSheet.value = false
            series?.let { onOpenSeries(it.seriesId, work.id) }
        },
        onBatchDownload = { episodes ->
            if (episodes.isEmpty()) return@TocSeriesHalfSheet
            Toast.makeText(
                context,
                resources.getString(R.string.reader_series_download_started, episodes.size),
                Toast.LENGTH_SHORT,
            ).show()
            scope.launch {
                val sorted = episodes.sortedBy { it.order }
                for (ep in sorted) {
                    val detail = if (ep.id == work.id) work else runCatching { api.novel(ep.id) }.getOrNull()
                    if (detail != null) {
                        val epBlocks = NovelBlocks.build(detail.content, detail.embeddedImages)
                        val body = NovelBlocks.toPlainText(epBlocks)
                        val header = buildString {
                            append(detail.title).append('\n')
                            append(resources.getString(R.string.novel_export_author_line, detail.userName)).append('\n')
                            append(PixivApi.NOVEL_PAGE_URL).append(detail.id).append("\n\n")
                        }
                        if (downloadManager != null) {
                            downloadManager.enqueue(
                                DownloadWorkRequest(
                                    workId = detail.id,
                                    kind = HistoryEntry.KIND_NOVEL,
                                    illustType = 0,
                                    title = detail.title,
                                    userName = detail.userName,
                                    userId = detail.userId,
                                    thumbUrl = detail.coverUrl,
                                    xRestrict = detail.xRestrict,
                                    aiType = detail.aiType,
                                    typeLabel = resources.getString(R.string.filter_novel),
                                    items = listOf(DownloadPageTarget.TextFile(0, header + body)),
                                    offlineNovel = detail,
                                ),
                            )
                        } else {
                            val name = ImageDownloader.safeName(
                                "pixiv_novel_${detail.id}_${detail.title}.txt",
                                "pixiv_novel_${detail.id}.txt",
                            )
                            runCatching { downloads.saveText(context, name, header + body) }
                        }
                    }
                    if (ep.id != work.id) delay(250)
                }
            }
        },
    )

    BookmarkHalfSheet(
        visible = showBookmarkSheet,
        sheetHeight = halfSheetHeight,
        novelId = work.id,
        novelTitle = displayedTitle.ifBlank { stringResource(R.string.untitled_work) },
        blocks = blocks,
        chapters = chapters,
        bookmarks = savedBookmarks,
        captureCenter = ::captureCenterReadingPosition,
        currentFraction = progressState.value,
        dark = sheetDark,
        windowBackdrop = windowBackdrop,
        onAddBookmark = { bookmark ->
            reading.addBookmark(bookmark)
            Toast.makeText(
                context,
                resources.getString(R.string.reader_bookmarked),
                Toast.LENGTH_SHORT,
            ).show()
        },
        onJumpToBookmark = { blockIdx ->
            showBookmarkSheet.value = false
            jumpToBlock(blockIdx)
        },
        onRemoveBookmark = { bookmarkId ->
            reading.removeBookmark(work.id, bookmarkId)
            Toast.makeText(
                context,
                resources.getString(R.string.reader_unbookmarked),
                Toast.LENGTH_SHORT,
            ).show()
        },
    )

    pendingExternalUrl?.let { extUrl ->
        ExternalLinkConfirmDialog(
            visible = true,
            url = extUrl,
            dark = sheetDark,
            colors = CouiPageDefaults.themeColors(sheetDark),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            onDismiss = { pendingExternalUrl = null },
            onCopyUrl = {
                copyPlainText(
                    context = context,
                    label = "url",
                    text = extUrl,
                    toastMessage = resources.getString(R.string.detail_link_copied),
                )
            },
            onOpenUrl = {
                pendingExternalUrl = null
                openExternalUrl(context, extUrl)
            },
        )
    }
}

// NovelBlocks.search never matches across blocks. Chunking preserves its offsets and
// snippets while allowing a superseded query to stop before scanning the whole novel.
internal suspend fun searchReaderBlocks(blocks: List<NovelBlock>, query: String): List<NovelSearchHit> =
    withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext emptyList()
        val hits = ArrayList<NovelSearchHit>()
        val batchSize = 64
        for (offset in blocks.indices step batchSize) {
            ensureActive()
            val batch = blocks.subList(offset, minOf(offset + batchSize, blocks.size))
            for (hit in NovelBlocks.search(batch, query)) {
                hits.add(if (offset == 0) hit else hit.copy(blockIndex = offset + hit.blockIndex))
            }
        }
        hits
    }

@Composable
private fun ChapterHeading(
    title: String,
    fontSize: Int,
    ink: Color,
    accent: Color,
    fontFamily: FontFamily = FontFamily.Default,
    highlightQuery: String = "",
    highlightColor: Color = accent.copy(alpha = 0.28f),
) {
    val annotated = remember(title, highlightQuery, highlightColor) {
        applySearchHighlight(AnnotatedString(title), highlightQuery, highlightColor)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height((fontSize + 7).dp)
                .clip(CouiCapsuleShape)
                .background(accent),
        )
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = annotated,
            style = TextStyle(
                color = ink,
                fontSize = (fontSize + 4).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamily,
                lineHeight = ((fontSize + 4) * 1.4f).sp,
                textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
            ),
        )
    }
}

@Composable
private fun ParagraphText(
    modifier: Modifier = Modifier,
    paragraph: NovelBlock.Paragraph,
    indentPrefix: String,
    fontSizeSp: Int,
    baseWeight: Int,
    bodyStyle: TextStyle,
    accent: Color,
    measurer: TextMeasurer,
    onJumpPage: (Int) -> Unit,
    onJumpUri: (String) -> Unit,
    showRuby: Boolean = true,
    highlightQuery: String = "",
    highlightColor: Color = accent.copy(alpha = 0.28f),
) {
    val resources = LocalResources.current
    val density = LocalDensity.current
    val latestJumpPage by rememberUpdatedState(onJumpPage)
    val latestJumpUri by rememberUpdatedState(onJumpUri)
    val rendered = remember(
        paragraph,
        indentPrefix,
        fontSizeSp,
        baseWeight,
        bodyStyle,
        accent,
        showRuby,
        highlightQuery,
        highlightColor,
    ) {
        buildRenderedParagraph(
            paragraph = paragraph,
            indentPrefix = indentPrefix,
            fontSizeSp = fontSizeSp,
            baseWeight = baseWeight,
            bodyStyle = bodyStyle,
            accent = accent,
            jumpPageFormatter = { p -> resources.getString(R.string.reader_jump_page, p) },
            density = density,
            measurer = measurer,
            onJumpPage = { p -> latestJumpPage(p) },
            onJumpUri = { url -> latestJumpUri(url) },
            showRuby = showRuby,
            highlightQuery = highlightQuery,
            highlightColor = highlightColor,
        )
    }
    BasicText(
        modifier = modifier,
        text = rendered.text,
        inlineContent = rendered.inlineContent,
        style = bodyStyle,
    )
}

@Composable
private fun PageBreakLine(subtle: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.36f)
                .height(1.dp)
                .background(subtle.copy(alpha = 0.25f)),
        )
    }
}

@Composable
private fun EmbeddedImage(
    image: NovelImage?,
    dark: Boolean,
    paperColor: Color,
    active: Boolean,
    accent: Color,
    subtle: Color,
    pagedHeightDp: Dp? = null,
    knownRatio: Float? = null,
    contentScale: ContentScale = ContentScale.FillWidth,
    onIntrinsicAspectRatio: ((Float) -> Unit)? = null,
    onIntrinsicSize: ((IntSize) -> Unit)? = null,
    onClick: (ArtworkAnchor?, MemoryCache.Key?) -> Unit,
) {
    if (image == null) {
        Text(
            text = stringResource(R.string.reader_image_missing),
            kind = CouiTextKind.ItemSummary,
            color = subtle,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    val shape = CouiShape(14.dp, 3f)
    val anchor = rememberArtworkAnchor(
        identity = image.imageId to image.displayUrl,
        radius = 14.dp,
        enabled = image.displayUrl.isNotBlank(),
    )?.apply {
        allowCrop = true
        color = paperColor.toArgb()
    }
    val cacheKey = remember(image.displayUrl) { mutableStateOf<MemoryCache.Key?>(null) }

    val imageBox: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(
            boxModifier
                .then(if (active) Modifier.border(2.dp, accent, shape) else Modifier)
                .clip(shape)
                .artworkSource(anchor)
                .softClickable(dark = dark) { onClick(anchor, cacheKey.value) },
            contentAlignment = Alignment.Center,
        ) {
            RetryableImage(
                url = image.displayUrl,
                contentDescription = null,
                contentScale = contentScale,
                onReadyChanged = anchor?.let { a -> { a.ready = it } },
                onCacheKey = { cacheKey.value = it },
                onIntrinsicAspectRatio = onIntrinsicAspectRatio,
                onIntrinsicSize = onIntrinsicSize,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (pagedHeightDp != null) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(pagedHeightDp),
            contentAlignment = Alignment.Center,
        ) {
            val safeRatio = knownRatio?.takeIf { it > 0f && it.isFinite() }
            val fitModifier = if (safeRatio != null && maxWidth > 0.dp && pagedHeightDp > 0.dp) {
                val boxRatio = maxWidth / pagedHeightDp
                if (safeRatio >= boxRatio) {
                    Modifier.width(maxWidth).height(maxWidth / safeRatio)
                } else {
                    Modifier.width(pagedHeightDp * safeRatio).height(pagedHeightDp)
                }
            } else {
                Modifier.fillMaxSize()
            }
            imageBox(fitModifier)
        }
    } else {
        val safeRatio = knownRatio?.takeIf { it > 0f && it.isFinite() }?.coerceIn(0.25f, 4f)
        val scrollModifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .let { mod ->
                if (safeRatio != null) mod.aspectRatio(safeRatio) else mod.heightIn(min = 180.dp)
            }
        imageBox(scrollModifier)
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    backdrop: CouiBackdrop,
    paperColor: Color,
    dark: Boolean,
    ink: Color,
    exporting: Boolean,
    novelLanguage: NovelLanguage,
    scriptMode: ChineseScriptMode,
    showRuby: Boolean,
    showTranslateMenu: Boolean,
    translationMode: NovelTranslationMode,
    canStartTranslation: Boolean,
    translationStarted: Boolean,
    onResumeTranslation: () -> Unit,
    searchActive: Boolean,
    searchQuery: String,
    searchHitIndex: Int,
    searchHitCount: Int,
    searchPending: Boolean,
    onBack: () -> Unit,
    onStartSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPrevSearchHit: () -> Unit,
    onNextSearchHit: () -> Unit,
    onSelectScriptMode: (ChineseScriptMode) -> Unit,
    onRetranslate: () -> Unit,
    onSelectTranslationMode: (NovelTranslationMode) -> Unit,
    onToggleRuby: () -> Unit,
    onViewWorkDetail: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val searchLabel = stringResource(R.string.reader_search)
    val scriptConvertLabel = stringResource(R.string.reader_script_convert)
    val originalLabel = stringResource(R.string.reader_script_original)
    val simplifiedLabel = stringResource(R.string.reader_script_simplified)
    val traditionalLabel = stringResource(R.string.reader_script_traditional)
    val showRubyLabel = stringResource(R.string.reader_show_ruby)
    val translateLabel = stringResource(R.string.reader_translate)
    val translateOffLabel = stringResource(R.string.reader_translate_off)
    val translateOnlyLabel = stringResource(R.string.reader_translate_only)
    val resumeLabel = stringResource(if (translationStarted) R.string.reader_resume_translation else R.string.reader_start_translation)
    val refreshLabel = stringResource(R.string.reader_retranslate)
    val translateBilingualLabel = stringResource(R.string.reader_translate_bilingual)
    val workDetailLabel = stringResource(R.string.reader_view_work_detail)
    val exportLabel = if (exporting) "…" else stringResource(R.string.reader_export)
    val shareLabel = stringResource(R.string.detail_action_share)
    val openBrowserLabel = stringResource(R.string.reader_open_browser)

    val menuItems = remember(
        searchLabel,
        novelLanguage,
        scriptConvertLabel,
        originalLabel,
        simplifiedLabel,
        traditionalLabel,
        scriptMode,
        showRubyLabel,
        showRuby,
        showTranslateMenu,
        translationMode,
        translateLabel,
        translateOffLabel,
        translateOnlyLabel,
        translateBilingualLabel, refreshLabel, canStartTranslation, resumeLabel,
        workDetailLabel,
        exportLabel,
        shareLabel,
        openBrowserLabel,
    ) {
        buildList {
            add(CouiMenuItem(value = 0, text = searchLabel))
            if (showTranslateMenu) {
                add(
                    CouiMenuItem(
                        value = 14,
                        text = translateLabel,
                        children = listOfNotNull(
                            CouiMenuItem(
                                value = 20,
                                text = translateOffLabel,
                                selected = translationMode == NovelTranslationMode.OFF,
                            ),
                            CouiMenuItem(
                                value = 21,
                                text = translateOnlyLabel,
                                selected = translationMode == NovelTranslationMode.TRANSLATED,
                            ),
                            CouiMenuItem(
                                value = 22,
                                text = translateBilingualLabel,
                                selected = translationMode == NovelTranslationMode.BILINGUAL,
                            ),
                            if (canStartTranslation) CouiMenuItem(value = 24, text = resumeLabel) else null,
                            if (translationMode != NovelTranslationMode.OFF) CouiMenuItem(value = 23, text = refreshLabel) else null,
                        ),
                    ),
                )
            }
            when (novelLanguage) {
                NovelLanguage.CHINESE -> add(
                    CouiMenuItem(
                        value = 1,
                        text = scriptConvertLabel,
                        children = listOf(
                            CouiMenuItem(
                                value = 10,
                                text = originalLabel,
                                selected = scriptMode == ChineseScriptMode.ORIGINAL,
                            ),
                            CouiMenuItem(
                                value = 11,
                                text = simplifiedLabel,
                                selected = scriptMode == ChineseScriptMode.SIMPLIFIED,
                            ),
                            CouiMenuItem(
                                value = 12,
                                text = traditionalLabel,
                                selected = scriptMode == ChineseScriptMode.TRADITIONAL,
                            ),
                        ),
                    ),
                )
                NovelLanguage.JAPANESE -> add(
                    CouiMenuItem(
                        value = 13,
                        text = showRubyLabel,
                        selected = showRuby,
                    ),
                )
                NovelLanguage.OTHER -> Unit
            }
            add(CouiMenuItem(value = 2, text = workDetailLabel))
            add(CouiMenuItem(value = 3, text = exportLabel))
            add(CouiMenuItem(value = 4, text = shareLabel))
            add(CouiMenuItem(value = 5, text = openBrowserLabel))
        }
    }

    TopAppBarSurface(
        modifier = Modifier.fillMaxWidth(),
        backdrop = backdrop,
        backgroundAlpha = 1f,
        gradientColor = paperColor,
        dark = dark,
    ) {
        val density = LocalDensity.current
        val slideDir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
        val slidePx = with(density) { 12.dp.toPx() } * slideDir
        val emergeShiftPx = with(density) { 16.dp.toPx() } * slideDir
        val iconTint = if (dark) Color.White else ink
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        val searchProgress = remember { Animatable(if (searchActive) 1f else 0f) }

        LaunchedEffect(searchActive) {
            searchProgress.animateTo(
                targetValue = if (searchActive) 1f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = 380f,
                    visibilityThreshold = 0.001f,
                ),
            )
        }
        LaunchedEffect(searchActive) {
            if (searchActive) {
                delay(90L)
                focusRequester.requestFocus()
            } else {
                keyboard?.hide()
            }
        }

        val p = searchProgress.value.coerceIn(0f, 1f)
        val showSearchUi = searchActive || p > 0.01f
        val showTitleUi = !searchActive || p < 0.99f
        val titleAnchor = rememberControlAnchor(Unit, 19.dp)

        // Single persistent row: glass surfaces stay mounted with zero outer alpha layers
        // while a shared spring smoothly morphs icons, width, and the search input slot.
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlowSurface(
                backdrop = backdrop,
                dark = dark,
                modifier = Modifier.size(40.dp),
                shape = CouiTopAppBarButtonDefaults.circleShape,
                cornerWeight = 2f,
                preset = SpotlightPreset.OpaqueSmall2,
                blurRadius = 20f,
                whiteMaterial = !dark,
                toolbarMaterial = dark,
                onClick = if (searchActive) onCloseSearch else onBack,
                foregroundComposition = true,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (showTitleUi) {
                        Image(
                            imageVector = CouiIcons.Filled.Back,
                            contentDescription = if (!searchActive) stringResource(R.string.action_back) else null,
                            colorFilter = ColorFilter.tint(iconTint),
                            modifier = Modifier
                                .size(22.dp)
                                .then(if (searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                .graphicsLayer {
                                    alpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                                    rotationZ = -90f * p * slideDir
                                    val s = 1f - 0.28f * p
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                    if (showSearchUi) {
                        Image(
                            imageVector = LucideThin.X,
                            contentDescription = if (searchActive) stringResource(R.string.action_cancel) else null,
                            colorFilter = ColorFilter.tint(iconTint),
                            modifier = Modifier
                                .size(22.dp)
                                .then(if (!searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                .graphicsLayer {
                                    alpha = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                                    rotationZ = 90f * (1f - p) * slideDir
                                    val s = 0.72f + 0.28f * p
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            GlowSurface(
                backdrop = backdrop,
                dark = dark,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .artworkSource(titleAnchor),
                shape = CouiCapsuleShape,
                blurRadius = 20f,
                whiteMaterial = !dark,
                toolbarMaterial = dark,
                interactive = !searchActive,
                onClick = if (!searchActive) ({ titleAnchor.withMotion(onViewWorkDetail) }) else null,
                foregroundComposition = true,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (showTitleUi) {
                        BasicText(
                            text = title,
                            style = TextStyle(
                                color = iconTint,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 14.dp)
                                .then(if (searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                .graphicsLayer {
                                    alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                                    translationX = -p * slidePx
                                    val s = 1f - 0.05f * p
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                    if (showSearchUi) {
                        val hintText = iconTint.copy(alpha = 0.45f)
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp)
                                .then(if (!searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                .graphicsLayer {
                                    alpha = ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
                                    translationX = (1f - p) * slidePx
                                    val s = 0.96f + 0.04f * p
                                    scaleX = s
                                    scaleY = s
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                imageVector = LucideThin.Search,
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(hintText),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (searchQuery.isEmpty()) {
                                    BasicText(
                                        text = stringResource(R.string.reader_search_hint),
                                        style = TextStyle(color = hintText, fontSize = 14.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    enabled = searchActive,
                                    singleLine = true,
                                    textStyle = TextStyle(color = iconTint, fontSize = 14.sp),
                                    cursorBrush = SolidColor(CouiTheme.colorSchemeFor(dark).accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester),
                                )
                            }
                            if (searchQuery.isNotBlank() && !searchPending) {
                                Spacer(Modifier.width(6.dp))
                                BasicText(
                                    text = if (searchHitCount > 0) {
                                        stringResource(R.string.reader_search_count, searchHitIndex + 1, searchHitCount)
                                    } else {
                                        stringResource(R.string.reader_search_empty)
                                    },
                                    style = TextStyle(color = hintText, fontSize = 12.sp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(lerp(8.dp, 6.dp, p)))
            Box(
                modifier = Modifier.width(lerp(0.dp, 40.dp, p)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (p > 0.06f) {
                    CircleTopBarButton(
                        icon = LucideThin.ChevronUp,
                        contentDescription = stringResource(R.string.reader_progress_prev_step),
                        onClick = onPrevSearchHit,
                        backdrop = backdrop,
                        dark = dark,
                        enabled = searchActive && searchHitCount > 0,
                        size = 36.dp,
                        blurRadius = 20f,
                        modifier = Modifier.graphicsLayer {
                            val s = (0.45f + 0.55f * p).coerceIn(0.45f, 1.04f)
                            scaleX = s
                            scaleY = s
                            translationX = (1f - p) * emergeShiftPx
                        },
                    )
                }
            }
            val menuBounds = rememberTopBarMenuBounds(offsetY = 8.dp)
            Box(menuBounds.anchorModifier) {
                val rightSize = lerp(40.dp, 36.dp, p)
                val rightEnabled = !searchActive || searchHitCount > 0
                GlowSurface(
                    backdrop = backdrop,
                    dark = dark,
                    modifier = Modifier.size(rightSize),
                    shape = CouiTopAppBarButtonDefaults.circleShape,
                    cornerWeight = 2f,
                    preset = SpotlightPreset.OpaqueSmall2,
                    blurRadius = 20f,
                    whiteMaterial = !dark,
                    toolbarMaterial = dark,
                    interactive = rightEnabled,
                    onClick = if (!rightEnabled) {
                        null
                    } else if (searchActive) {
                        onNextSearchHit
                    } else {
                        { menuExpanded = true }
                    },
                    foregroundComposition = true,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (showTitleUi) {
                            Image(
                                imageVector = CouiIcons.Filled.More,
                                contentDescription = if (!searchActive) stringResource(R.string.action_more) else null,
                                colorFilter = ColorFilter.tint(iconTint),
                                modifier = Modifier
                                    .size(22.dp)
                                    .then(if (searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                    .graphicsLayer {
                                        alpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                                        rotationZ = 90f * p * slideDir
                                        val s = 1f - 0.28f * p
                                        scaleX = s
                                        scaleY = s
                                    },
                            )
                        }
                        if (showSearchUi) {
                            val chevronTint = iconTint.copy(
                                alpha = if (searchActive && searchHitCount == 0) 0.35f else 1f,
                            )
                            Image(
                                imageVector = LucideThin.ChevronDown,
                                contentDescription = if (searchActive) stringResource(R.string.reader_progress_next_step) else null,
                                colorFilter = ColorFilter.tint(chevronTint),
                                modifier = Modifier
                                    .size(22.dp)
                                    .then(if (!searchActive) Modifier.clearAndSetSemantics {} else Modifier)
                                    .graphicsLayer {
                                        alpha = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                                        rotationZ = -90f * (1f - p) * slideDir
                                        val s = 0.72f + 0.28f * p
                                        scaleX = s
                                        scaleY = s
                                    },
                            )
                        }
                    }
                }
                Menu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    showSelectionCheckmark = true,
                    modifier = menuBounds.menuModifier(minWidth = 180.dp),
                    offset = DpOffset(0.dp, 8.dp),
                    style = CouiMenuDefaults.style(dark = dark),
                    items = menuItems,
                    onItemClick = touchSelection { item ->
                        menuExpanded = false
                        when (item.value) {
                            0 -> onStartSearch()
                            10 -> onSelectScriptMode(ChineseScriptMode.ORIGINAL)
                            11 -> onSelectScriptMode(ChineseScriptMode.SIMPLIFIED)
                            12 -> onSelectScriptMode(ChineseScriptMode.TRADITIONAL)
                            13 -> onToggleRuby()
                            20 -> onSelectTranslationMode(NovelTranslationMode.OFF)
                            21 -> onSelectTranslationMode(NovelTranslationMode.TRANSLATED)
                            24 -> onResumeTranslation()
                            23 -> onRetranslate()
                            22 -> onSelectTranslationMode(NovelTranslationMode.BILINGUAL)
                            2 -> onViewWorkDetail()
                            3 -> onExport()
                            4 -> onShare()
                            5 -> onOpenBrowser()
                        }
                    },
                )
            }
        }
    }
}

// The slot has exactly the measured height of this slice. A growing translation
// invalidates this paragraph only; completed text goes through normal pagination.
@Composable
private fun PagedParagraph(
    slice: PageSlice.Paragraph,
    controller: NovelTranslationController,
    body: TextStyle,
    source: TextStyle,
    subtle: Color,
    highlightQuery: String,
    highlightColor: Color,
) {
    val live = if (slice.original) null else controller.preview(slice.blockIndex)
    val inset = when {
        slice.original -> Modifier.originalRule(subtle)
        slice.paired -> Modifier.absolutePadding(left = originalInset)
        else -> Modifier
    }
    val text = remember(slice, highlightQuery, highlightColor) {
        applySearchHighlight(slice.text, highlightQuery, highlightColor, slice.paragraphText, slice.charStart)
    }
    if (live == null) {
        BasicText(text, modifier = inset, inlineContent = slice.inlineContent, style = if (slice.original) source else body)
        return
    }
    val height = with(LocalDensity.current) { slice.heightPx.toDp() }
    Column(inset.height(height)) {
        val showSource = !slice.paired && controller.mode == NovelTranslationMode.BILINGUAL && slice.lineCount > 1
        if (showSource) {
            BasicText(text, modifier = Modifier.originalRule(subtle), inlineContent = slice.inlineContent,
                style = source, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentAlignment = Alignment.TopStart) {
            BasicText(
                text = live,
                style = body,
                modifier = Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true),
            )
        }
    }
}

@Composable
private fun ReaderTranslationBanner(
    live: Int?,
    backdrop: CouiBackdrop,
    dark: Boolean,
    ink: Color,
    accent: Color,
    translating: Boolean,
    completedCount: Int,
    totalCount: Int,
    errorMessage: String?,
    onStop: () -> Unit,
    onRetry: () -> Unit,
) {
    var waitingStage by remember(translating, completedCount, live) { mutableIntStateOf(0) }
    LaunchedEffect(translating, completedCount, live) {
        if (!translating || live != null) return@LaunchedEffect
        delay(8_000)
        waitingStage = 1
        delay(17_000)
        waitingStage = 2
    }
    GlowSurface(
        backdrop = backdrop,
        dark = dark,
        modifier = Modifier.widthIn(max = 320.dp),
        shape = CouiCapsuleShape,
        whiteMaterial = !dark,
        toolbarMaterial = dark,
        interactive = false,
        foregroundComposition = true,
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center).animateContentSize(tween(260), Alignment.Center)
                .heightIn(min = 34.dp).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                if (translating) {
                    BasicText(
                        text = stringResource(
                            when {
                                live != null -> R.string.reader_translating_progress
                                waitingStage == 2 -> R.string.reader_wait_long
                                waitingStage == 1 -> R.string.reader_wait_slow
                                else -> R.string.reader_waiting_translation
                            },
                            completedCount, totalCount,
                        ),
                        style = TextStyle(color = if (dark) Color.White else ink, fontSize = 12.sp),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = stringResource(R.string.reader_translate_stop),
                        style = TextStyle(
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier.softClickable(dark = dark, shape = CouiCapsuleShape, role = Role.Button, onClick = onStop),
                    )
                } else if (errorMessage != null) {
                    BasicText(
                        text = stringResource(R.string.reader_translate_failed, errorMessage),
                        style = TextStyle(color = if (dark) Color.White else ink, fontSize = 12.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 220.dp),
                    )
                    BasicText(
                        text = stringResource(R.string.translation_retry),
                        style = TextStyle(
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier.softClickable(dark = dark, shape = CouiCapsuleShape, role = Role.Button, onClick = onRetry),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderBottomProgressBar(
    backdrop: CouiBackdrop,
    dark: Boolean,
    accent: Color,
    progress: State<Float>,
    canSeek: Boolean,
    canStepPrev: State<Boolean>,
    canStepNext: State<Boolean>,
    onSeekFraction: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val latestOnSeekFraction by rememberUpdatedState(onSeekFraction)
    val latestOnSeekFinished by rememberUpdatedState(onSeekFinished)
    val latestOnStepPrev by rememberUpdatedState(onStepPrev)
    val latestOnStepNext by rememberUpdatedState(onStepNext)
    val sliderAccent = CouiTheme.colorSchemeFor(dark).controlAccent
    val sliderColors = remember(sliderAccent, dark, canSeek) {
        CouiSliderDefaults.colors(sliderAccent, dark, enabled = canSeek)
    }
    var dragging by remember { mutableStateOf(false) }
    var draftFraction by remember { mutableFloatStateOf(0f) }
    var lastStableFraction by remember { mutableFloatStateOf(0f) }
    var bubbleAnchorToThumb by remember { mutableStateOf(false) }
    var stepBubbleNonce by remember { mutableIntStateOf(0) }
    var stepBubbleVisible by remember { mutableStateOf(false) }
    var capsuleWidthPx by remember { mutableIntStateOf(0) }
    var bubbleWidthPx by remember { mutableIntStateOf(0) }
    var bubbleHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(stepBubbleNonce) {
        if (stepBubbleNonce > 0) {
            stepBubbleVisible = true
            delay(1100)
            stepBubbleVisible = false
        }
    }

    val displayFraction = (if (dragging) draftFraction else progress.value).coerceIn(0f, 1f)
    val bubbleFraction = if (!dragging && !stepBubbleVisible && bubbleAnchorToThumb) {
        lastStableFraction.coerceIn(0f, 1f)
    } else {
        displayFraction
    }
    val percentInt = (bubbleFraction * 100f).roundToInt().coerceIn(0, 100)
    // Match 44.dp capsule cap radius (22.dp) so 0%/100% thumb + radial shadow stay concentric with capsule ends.
    val trackPadPx = with(density) { 22.dp.toPx() }
    val bubbleGapPx = with(density) { 10.dp.roundToPx() }
    val fallbackBubbleH = with(density) { 32.dp.roundToPx() }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircleTopBarButton(
            icon = LucideThin.ChevronLeft,
            contentDescription = stringResource(R.string.reader_progress_prev_step),
            onClick = {
                bubbleAnchorToThumb = false
                stepBubbleNonce++
                latestOnStepPrev()
            },
            backdrop = backdrop,
            dark = dark,
            enabled = canStepPrev.value,
            size = 40.dp,
            blurRadius = 25f,
            whiteMaterial = false,
            toolbarMaterial = true,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlowSurface(
                backdrop = backdrop,
                dark = dark,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .onSizeChanged { capsuleWidthPx = it.width },
                shape = CouiCapsuleShape,
                whiteMaterial = false,
                toolbarMaterial = true,
                blurRadius = 25f,
                interactive = false,
                foregroundComposition = true,
            ) {
                SteppedProgressSlider(
                    fraction = displayFraction,
                    colors = sliderColors,
                    dark = dark,
                    enabled = canSeek,
                    onDragStateChange = { isDragging ->
                        if (isDragging) {
                            stepBubbleVisible = false
                            bubbleAnchorToThumb = true
                            if (!dragging) {
                                val current = progress.value.coerceIn(0f, 1f)
                                draftFraction = current
                                lastStableFraction = current
                            }
                        } else {
                            lastStableFraction = draftFraction.coerceIn(0f, 1f)
                        }
                        dragging = isDragging
                    },
                    onValueChange = { nextFraction ->
                        draftFraction = nextFraction
                        lastStableFraction = nextFraction
                        latestOnSeekFraction(nextFraction)
                    },
                    onValueChangeFinished = {
                        lastStableFraction = draftFraction.coerceIn(0f, 1f)
                        dragging = false
                        latestOnSeekFinished()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            val isRtlSlider = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            val usablePx = (capsuleWidthPx - 2f * trackPadPx).coerceAtLeast(1f)
            val thumbCenterX = if (isRtlSlider) {
                trackPadPx + (1f - bubbleFraction) * usablePx
            } else {
                trackPadPx + bubbleFraction * usablePx
            }
            val bubbleX = if (dragging || (!stepBubbleVisible && bubbleAnchorToThumb)) {
                (thumbCenterX - bubbleWidthPx / 2f)
                    .roundToInt()
                    .coerceIn(0, (capsuleWidthPx - bubbleWidthPx).coerceAtLeast(0))
            } else {
                ((capsuleWidthPx - bubbleWidthPx) / 2f)
                    .roundToInt()
                    .coerceAtLeast(0)
            }
            val bubbleYOffset = (if (bubbleHeightPx > 0) bubbleHeightPx else fallbackBubbleH) + bubbleGapPx

            androidx.compose.animation.AnimatedVisibility(
                visible = dragging || stepBubbleVisible,
                enter = scaleIn(tween(140), initialScale = 0f),
                exit = scaleOut(tween(110), targetScale = 0f),
                modifier = Modifier
                    .align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset(bubbleX, -bubbleYOffset) },
            ) {
                GlowSurface(
                    backdrop = backdrop,
                    dark = dark,
                    shape = CouiCapsuleShape,
                    preset = SpotlightPreset.OpaqueSmall2,
                    whiteMaterial = false,
                    toolbarMaterial = true,
                    blurRadius = 25f,
                    interactive = false,
                    foregroundComposition = true,
                    modifier = Modifier.onSizeChanged {
                        bubbleWidthPx = it.width
                        bubbleHeightPx = it.height
                    },
                ) {
                    BasicText(
                        text = "$percentInt%",
                        style = TextStyle(
                            color = if (dark) Color.White else CouiTheme.colorSchemeFor(false).onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
        CircleTopBarButton(
            icon = LucideThin.ChevronRight,
            contentDescription = stringResource(R.string.reader_progress_next_step),
            onClick = {
                bubbleAnchorToThumb = false
                stepBubbleNonce++
                latestOnStepNext()
            },
            backdrop = backdrop,
            dark = dark,
            enabled = canStepNext.value,
            size = 40.dp,
            blurRadius = 25f,
            whiteMaterial = false,
            toolbarMaterial = true,
        )
    }
}

@Composable
private fun SteppedProgressSlider(
    fraction: Float,
    colors: CouiSliderColors,
    dark: Boolean,
    enabled: Boolean,
    onDragStateChange: (Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 100,
) {
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestFraction by rememberUpdatedState(fraction)
    val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)

    var activeTouch by remember { mutableStateOf(false) }
    val trackHeightDp by animateDpAsState(
        targetValue = if (activeTouch) 10.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "readerSliderTrack",
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (activeTouch) 9.dp else 7.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "readerSliderThumb",
    )
    val (spotspotlightInput, drawSpotlight) = rememberCouiSpotlight(
        interactive = enabled,
        preset = SpotlightPreset.OpaqueMedium1,
        dark = dark,
    )
    // Match outer 44.dp capsule end cap radius (22.dp) for concentric thumb & track endpoints.
    val trackPadPx = with(density) { 22.dp.toPx() }
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl

    Canvas(
        modifier = modifier
            .then(spotspotlightInput)
            .pointerInput(enabled, steps, trackPadPx, isRtl) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usable = (size.width - 2f * trackPadPx).coerceAtLeast(1f)
                    val anchorX = down.position.x
                    val anchorFraction = latestFraction.coerceIn(0f, 1f)
                    var dragging = false
                    var completed = false
                    var lastStep = (anchorFraction * steps).roundToInt().coerceIn(0, steps)
                    activeTouch = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragging) {
                                    val inside = change.position.x in 0f..size.width.toFloat() &&
                                        change.position.y in -24f..(size.height + 24f)
                                    if (inside) {
                                        val raw = ((change.position.x - trackPadPx) / usable).coerceIn(0f, 1f)
                                        val tapped = if (isRtl) 1f - raw else raw
                                        val step = (tapped * steps).roundToInt().coerceIn(0, steps)
                                        if (step != lastStep) {
                                            performSteppedSliderHaptic(view, haptics, step == 0 || step == steps)
                                        }
                                        latestOnValueChange(step.toFloat() / steps)
                                        latestOnValueChangeFinished()
                                        change.consume()
                                    }
                                } else {
                                    latestOnDragStateChange(false)
                                    latestOnValueChangeFinished()
                                    change.consume()
                                }
                                completed = true
                                break
                            }

                            val rawDx = change.position.x - anchorX
                            val dx = if (isRtl) -rawDx else rawDx
                            val dy = change.position.y - down.position.y
                            if (!dragging) {
                                val slop = viewConfiguration.touchSlop * 0.5f
                                if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) {
                                    break
                                }
                                if (abs(dx) > slop) {
                                    dragging = true
                                    latestOnDragStateChange(true)
                                }
                            }
                            if (dragging) {
                                change.consume()
                                val step = computeRelativeSliderStep(anchorFraction, dx, usable, steps)
                                if (step != lastStep) {
                                    lastStep = step
                                    performSteppedSliderHaptic(view, haptics, step == 0 || step == steps)
                                }
                                latestOnValueChange(step.toFloat() / steps)
                            }
                        }
                    } finally {
                        activeTouch = false
                        if (!completed) {
                            latestOnDragStateChange(false)
                            if (dragging) latestOnValueChangeFinished()
                        }
                    }
                }
            },
    ) {
        val usable = (size.width - 2f * trackPadPx).coerceAtLeast(1f)
        val trackHeight = trackHeightDp.toPx()
        val cy = size.height / 2f
        val halfTrack = trackHeight / 2f
        val radius = CornerRadius(halfTrack)

        drawRoundRect(
            color = colors.inactiveTrack,
            topLeft = Offset(trackPadPx - halfTrack, cy - halfTrack),
            size = Size(usable + trackHeight, trackHeight),
            cornerRadius = radius,
        )

        val clamped = fraction.coerceIn(0f, 1f)
        val activeWidth = (clamped * usable).coerceAtLeast(0f)
        val activeStartX = if (isRtl) (trackPadPx + usable - activeWidth) - halfTrack else trackPadPx - halfTrack
        if (activeWidth > 0f) {
            drawRoundRect(
                color = colors.activeTrack,
                topLeft = Offset(activeStartX, cy - halfTrack),
                size = Size(activeWidth + trackHeight, trackHeight),
                cornerRadius = radius,
            )
        }

        drawSpotlight?.invoke(this)

        val thumbRadius = thumbRadiusDp.toPx()
        val thumbCenter = Offset(if (isRtl) trackPadPx + usable - activeWidth else trackPadPx + activeWidth, cy)
        val shadowRadius = thumbRadius + 3.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.55f to colors.thumbShadow,
                    1f to Color.Transparent,
                ),
                center = thumbCenter,
                radius = shadowRadius,
            ),
            radius = shadowRadius,
            center = thumbCenter,
        )
        drawCircle(
            color = colors.thumb,
            radius = thumbRadius,
            center = thumbCenter,
        )
    }
}

private fun performSteppedSliderHaptic(view: View, haptics: HapticFeedback, isEndpoint: Boolean) {
    if (!view.isHapticFeedbackEnabled) return
    val hapticCode = if (isEndpoint) 306 else 305
    if (view.performHapticFeedback(hapticCode)) return
    val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        if (isEndpoint) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    if (!view.performHapticFeedback(fallback)) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/**
 * Computes the quantized step index when dragging relative to the current thumb position,
 * preventing an immediate jump to the finger's touch-down coordinate.
 */
internal fun computeRelativeSliderStep(
    anchorFraction: Float,
    deltaXPx: Float,
    usableWidthPx: Float,
    steps: Int = 100,
): Int {
    if (steps <= 0 || usableWidthPx <= 0f) return 0
    val raw = (anchorFraction.coerceIn(0f, 1f) + deltaXPx / usableWidthPx).coerceIn(0f, 1f)
    return (raw * steps).roundToInt().coerceIn(0, steps)
}

/**
 * Computes the next scroll-mode block index for a single +/-1 step (out of 100 slider ticks),
 * advancing at least one block when movement is possible so precision step buttons never stall.
 */
internal fun computeSteppedScrollBlock(
    blockCount: Int,
    currentBlock: Int,
    currentPercent: Int,
    deltaSteps: Int,
): Int {
    if (blockCount <= 1 || deltaSteps == 0) return currentBlock.coerceIn(0, (blockCount - 1).coerceAtLeast(0))
    val last = blockCount - 1
    val clampedCurrent = currentBlock.coerceIn(0, last)
    val clampedPercent = currentPercent.coerceIn(0, 100)
    val targetPercent = (clampedPercent + deltaSteps).coerceIn(0, 100)
    val scaledTarget = ((targetPercent / 100f) * last).roundToInt().coerceIn(0, last)
    return if (deltaSteps > 0) {
        if (clampedCurrent >= last) last else maxOf(clampedCurrent + 1, scaledTarget).coerceAtMost(last)
    } else {
        if (clampedCurrent <= 0) 0 else minOf(clampedCurrent - 1, scaledTarget).coerceAtLeast(0)
    }
}

internal enum class PagedTapZone {
    PREV,
    CENTER,
    NEXT,
}

internal fun resolvePagedTapZone(
    x: Float,
    width: Float,
    isRtl: Boolean,
): PagedTapZone {
    if (width <= 0f) return PagedTapZone.CENTER
    val fraction = x / width
    return when {
        fraction < 1f / 3f -> if (isRtl) PagedTapZone.NEXT else PagedTapZone.PREV
        fraction > 2f / 3f -> if (isRtl) PagedTapZone.PREV else PagedTapZone.NEXT
        else -> PagedTapZone.CENTER
    }
}

internal fun computeNextPagedTarget(
    currentPage: Int,
    targetPage: Int,
    pendingTargetPage: Int?,
    isScrollInProgress: Boolean,
    pageCount: Int,
    delta: Int,
): Int? {
    if (pageCount <= 1 || delta == 0) return null
    val lastIndex = pageCount - 1
    val basePage = when {
        pendingTargetPage != null -> pendingTargetPage.coerceIn(0, lastIndex)
        isScrollInProgress -> targetPage.coerceIn(0, lastIndex)
        else -> currentPage.coerceIn(0, lastIndex)
    }
    val nextPage = (basePage + delta).coerceIn(0, lastIndex)
    return if (nextPage == basePage) null else nextPage
}

/**
 * Computes extra horizontal offset (px) for a slice at vertical fraction [sliceFraction]
 * (0f = top, 1f = bottom) during PARAGRAPH_WAVE page turns.
 * Uses a smooth sin(u * PI) wave centered at y = 0.5 so every paragraph responds immediately
 * from the first pixel of drag (zero dead zone), top leads and bottom trails, and adjacent
 * pages stay exactly one page width apart at every height.
 */
internal fun computeParagraphWaveExtraOffsetPx(
    pageOffset: Float,
    sliceFraction: Float,
    pageWidthPx: Float,
    waveDirection: Float,
    isRtl: Boolean,
    amplitude: Float = 0.26f,
): Float {
    if (pageWidthPx <= 0f || pageOffset == 0f || abs(pageOffset) >= 1f) return 0f
    val y = sliceFraction.coerceIn(0f, 1f)
    val dir = waveDirection.coerceIn(-1f, 1f)
    if (abs(dir) < 0.001f) return 0f
    val u = if (pageOffset < 0f) -pageOffset else 1f - pageOffset
    val rtlSign = if (isRtl) -1f else 1f
    val wave = sin(u * PI).toFloat()
    return -dir * amplitude * (0.5f - y) * wave * pageWidthPx * rtlSign
}

/**
 * Computes the left-x coordinate (px) of the cast shadow drawn on the stationary underneath
 * page during a COVER page turn, anchored flush against the sliding top page's trailing edge.
 */
internal fun computeCoverShadowStartX(
    pageOffset: Float,
    pageWidthPx: Float,
    shadowWidthPx: Float,
    isRtl: Boolean,
): Float {
    val edgeX = if (isRtl) (1f - pageOffset) * pageWidthPx else pageOffset * pageWidthPx
    return if (isRtl) edgeX - shadowWidthPx else edgeX
}

@Composable
private fun SeriesEndCard(
    series: moe.huiguang.pixiv.data.model.SeriesNav,
    nextEp: SeriesLink?,
    fallbackCoverUrl: String,
    fallbackAuthor: String,
    palette: PaperPalette,
    accent: Color,
    fontFamily: FontFamily,
    onOpenEpisode: (String) -> Unit,
    onOpenSeries: () -> Unit,
) {
    val cardShape = CachedCouiShape(20.dp, 3f)
    val coverShape = CachedCouiShape(12.dp, 3f)
    val surfaceColor = if (palette.dark) Color.White.copy(alpha = 0.06f) else palette.ink.copy(alpha = 0.04f)
    val borderColor = palette.ink.copy(alpha = if (palette.dark) 0.12f else 0.08f)
    val coverUrl = nextEp?.thumbUrl?.takeIf { it.isNotBlank() } ?: fallbackCoverUrl
    val author = nextEp?.userName?.takeIf { it.isNotBlank() } ?: fallbackAuthor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(0.8.dp)
                    .background(palette.subtle.copy(alpha = 0.25f)),
            )
            BasicText(
                text = "◆",
                style = TextStyle(
                    color = palette.subtle.copy(alpha = 0.45f),
                    fontSize = 10.sp,
                ),
            )
            Box(
                Modifier
                    .weight(1f)
                    .height(0.8.dp)
                    .background(palette.subtle.copy(alpha = 0.25f)),
            )
        }

        if (nextEp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(surfaceColor)
                    .border(0.8.dp, borderColor, cardShape)
                    .softClickable(dark = palette.dark, shape = cardShape, onClick = { onOpenEpisode(nextEp.id) }),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(94.dp)
                            .clip(coverShape)
                            .background(palette.ink.copy(alpha = 0.06f))
                            .border(0.6.dp, borderColor, coverShape),
                    ) {
                        if (coverUrl.isNotBlank()) {
                            RetryableImage(
                                url = coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CouiCapsuleShape)
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                BasicText(
                                    text = stringResource(R.string.reader_next_episode),
                                    style = TextStyle(
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                )
                            }
                            BasicText(
                                text = stringResource(R.string.detail_series_order, nextEp.order),
                                style = TextStyle(
                                    color = palette.subtle,
                                    fontSize = 11.sp,
                                ),
                                maxLines = 1,
                            )
                        }
                        BasicText(
                            text = nextEp.title.ifBlank { nextEp.id },
                            style = TextStyle(
                                color = palette.ink,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = fontFamily,
                                lineHeight = 22.sp,
                                textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (series.title.isNotBlank()) {
                            BasicText(
                                text = series.title,
                                style = TextStyle(
                                    color = palette.subtle,
                                    fontSize = 12.sp,
                                    textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText(
                                text = author,
                                style = TextStyle(
                                    color = palette.subtle,
                                    fontSize = 12.sp,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                BasicText(
                                    text = stringResource(R.string.reader_continue_reading),
                                    style = TextStyle(
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                                Image(
                                    imageVector = CouiIcons.Filled.Next,
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(accent),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(CouiCapsuleShape)
                    .softClickable(dark = palette.dark, shape = CouiCapsuleShape, onClick = onOpenSeries)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                BasicText(
                    text = stringResource(R.string.reader_series_view_all),
                    style = TextStyle(
                        color = palette.subtle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(surfaceColor)
                    .border(0.8.dp, borderColor, cardShape)
                    .softClickable(dark = palette.dark, shape = cardShape, onClick = onOpenSeries),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(72.dp)
                            .clip(coverShape)
                            .background(palette.ink.copy(alpha = 0.06f))
                            .border(0.6.dp, borderColor, coverShape),
                    ) {
                        if (coverUrl.isNotBlank()) {
                            RetryableImage(
                                url = coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CouiCapsuleShape)
                                .background(palette.ink.copy(alpha = if (palette.dark) 0.12f else 0.08f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            BasicText(
                                text = stringResource(R.string.reader_series_complete_end),
                                style = TextStyle(
                                    color = palette.subtle,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                        if (series.title.isNotBlank()) {
                            BasicText(
                                text = series.title,
                                style = TextStyle(
                                    color = palette.ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = fontFamily,
                                    textDirection = androidx.compose.ui.text.style.TextDirection.ContentOrLtr,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText(
                                text = author,
                                style = TextStyle(
                                    color = palette.subtle,
                                    fontSize = 12.sp,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            BasicText(
                                text = stringResource(R.string.reader_series_view_all),
                                style = TextStyle(
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val SwatchShape = CachedCouiShape(14.dp, 3f)

@Composable
private fun ReaderSettingsSheet(
    visible: MutableState<Boolean>,
    sheetHeight: Dp,
    style: ReaderStyle,
    dark: Boolean,
    windowBackdrop: CouiBackdrop?,
    onPagedChange: (Boolean) -> Unit,
    onPageAnimation: (ReaderPageAnimation) -> Unit,
    onFontSize: (Int) -> Unit,
    onFontFamily: (ReaderFontFamily) -> Unit,
    onWeight: (Int) -> Unit,
    onIndent: (Boolean) -> Unit,
    onVolumeKeyPaging: (Boolean) -> Unit,
    onPaperTheme: (PaperTheme) -> Unit,
    onLineSpacing: (Float) -> Unit,
    onParagraphSpacing: (Int) -> Unit,
    onHorizontalMargin: (Int) -> Unit,
    onVerticalMargin: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors(dark)
    val checkIcon = LucideThin.Check
    val restartIcon = LucideThin.RotateCcw
    val sheetMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiSheetDefaults.material(dark)
    } else {
        null
    }
    var confirmReset by remember { mutableStateOf(false) }

    BottomSheet(
        visible = visible,
        dark = dark,
        sheetHeight = sheetHeight,
        showDragHandle = true,
        colors = CouiSheetDefaults.colors(dark),
        backdrop = windowBackdrop,
        material = sheetMaterial,
        leadingButton = CouiSheetButton(
            onClick = touchAction { visible.value = false },
            enabled = visible.value,
            icon = {
                Image(
                    imageVector = checkIcon,
                    contentDescription = stringResource(R.string.action_ok),
                    colorFilter = ColorFilter.tint(LocalCouiContentColor.current),
                    modifier = Modifier.size(22.dp),
                )
            },
        ),
        titleContent = {
            Text(
                text = stringResource(R.string.reader_settings),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            onClick = touchAction { confirmReset = true },
            enabled = visible.value,
            icon = {
                Image(
                    imageVector = restartIcon,
                    contentDescription = stringResource(R.string.share_format_reset),
                    colorFilter = ColorFilter.tint(LocalCouiContentColor.current),
                    modifier = Modifier.size(22.dp),
                )
            },
        ),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.reader_paper_theme),
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
            modifier = Modifier.padding(horizontal = CouiPageDefaults.horizontalMargin + 4.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiPageDefaults.horizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val themes = listOf(PaperTheme.SYSTEM, PaperTheme.IVORY, PaperTheme.SAGE, PaperTheme.DARK)
            themes.forEach { theme ->
                PaperSwatchChip(
                    theme = theme,
                    appDark = dark,
                    selected = style.paperTheme == theme,
                    accent = colors.accent,
                    onClick = {
                        onPaperTheme(theme)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Group(colors = colors) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = stringResource(R.string.reader_mode_title),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.reader_mode_scroll),
                        stringResource(R.string.reader_mode_paged),
                    ),
                    selectedIndex = if (style.paged) 1 else 0,
                    onSelected = touchSelection { idx -> onPagedChange(idx == 1) },
                    small = true,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.reader_page_animation_title),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                val pageAnimations = listOf(
                    ReaderPageAnimation.SLIDE,
                    ReaderPageAnimation.SIMULATION,
                    ReaderPageAnimation.PARAGRAPH_WAVE,
                    ReaderPageAnimation.COVER,
                )
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.reader_anim_slide),
                        stringResource(R.string.reader_anim_simulation),
                        stringResource(R.string.reader_anim_paragraph_wave),
                        stringResource(R.string.reader_anim_cover),
                    ),
                    selectedIndex = pageAnimations.indexOf(style.pageAnimation).coerceAtLeast(0),
                    onSelected = touchSelection { idx -> onPageAnimation(pageAnimations[idx]) },
                    small = true,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.reader_font_size, style.fontSize),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FontStepButton(
                        label = "A-",
                        enabled = style.fontSize > 13,
                        dark = dark,
                        onClick = {
                            onFontSize((style.fontSize - 1).coerceAtLeast(13))
                        },
                    )
                    Slider(
                        modifier = Modifier.weight(1f),
                        value = style.fontSize.toFloat(),
                        onValueChange = { onFontSize(it.roundToInt()) },
                        dark = dark,
                        valueRange = 13f..23f,
                        steps = 9,
                    )
                    FontStepButton(
                        label = "A+",
                        enabled = style.fontSize < 23,
                        dark = dark,
                        onClick = {
                            onFontSize((style.fontSize + 1).coerceAtMost(23))
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.reader_font_family),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                val fontFamilies = listOf(
                    ReaderFontFamily.SYSTEM,
                    ReaderFontFamily.SERIF,
                    ReaderFontFamily.SANS_SERIF,
                )
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.reader_font_system),
                        stringResource(R.string.reader_font_serif),
                        stringResource(R.string.reader_font_sans_serif),
                    ),
                    selectedIndex = fontFamilies.indexOf(style.fontFamily).coerceAtLeast(0),
                    onSelected = touchSelection { onFontFamily(fontFamilies[it]) },
                    small = true,
                )
                Spacer(Modifier.height(14.dp))
                val spacings = listOf(1.6f, 1.9f, 2.2f)
                val spacingIndex = spacings.indices.minByOrNull { abs(spacings[it] - style.lineSpacing) } ?: 1
                Text(
                    text = stringResource(R.string.reader_line_spacing, spacings[spacingIndex].toString()),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf("\u20661.6×\u2069", "\u20661.9×\u2069", "\u20662.2×\u2069"),
                    selectedIndex = spacingIndex,
                    onSelected = touchSelection { onLineSpacing(spacings[it]) },
                    small = true,
                )
                Spacer(Modifier.height(14.dp))
                val paragraphSpacings = listOf(8, 14, 22)
                val paragraphSpacingIndex = paragraphSpacings.indices
                    .minByOrNull { abs(paragraphSpacings[it] - style.paragraphSpacing) } ?: 1
                Text(
                    text = stringResource(R.string.reader_paragraph_spacing),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.reader_spacing_compact),
                        stringResource(R.string.reader_spacing_standard),
                        stringResource(R.string.reader_spacing_loose),
                    ),
                    selectedIndex = paragraphSpacingIndex,
                    onSelected = touchSelection { onParagraphSpacing(paragraphSpacings[it]) },
                    small = true,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.reader_weight),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(8.dp))
                val weights = listOf(300, 400, 500, 700)
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.reader_weight_light),
                        stringResource(R.string.reader_weight_regular),
                        stringResource(R.string.reader_weight_medium),
                        stringResource(R.string.reader_weight_bold),
                    ),
                    selectedIndex = weights.indexOf(style.weight).coerceAtLeast(0),
                    onSelected = touchSelection { onWeight(weights[it]) },
                    small = true,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.reader_page_margins), colors = colors) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(
                    text = stringResource(R.string.reader_margin_horizontal, style.horizontalMargin),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(4.dp))
                Slider(
                    modifier = Modifier.fillMaxWidth(),
                    value = style.horizontalMargin.toFloat(),
                    onValueChange = { onHorizontalMargin(it.roundToInt()) },
                    dark = dark,
                    valueRange = 10f..40f,
                    steps = 29,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.reader_margin_vertical, style.verticalMargin),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
                Spacer(Modifier.height(4.dp))
                Slider(
                    modifier = Modifier.fillMaxWidth(),
                    value = style.verticalMargin.toFloat(),
                    onValueChange = { onVerticalMargin(it.roundToInt()) },
                    dark = dark,
                    valueRange = 4f..40f,
                    steps = 35,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Group(colors = colors) {
            SwitchSettingItem(
                title = stringResource(R.string.reader_indent),
                checked = style.indent,
                onCheckedChange = onIndent,
            )
            Divider()
            SwitchSettingItem(
                title = stringResource(R.string.reader_volume_key_paging),
                summary = stringResource(R.string.reader_volume_key_paging_summary),
                checked = style.volumeKeyPaging,
                onCheckedChange = onVolumeKeyPaging,
            )
        }
        Spacer(Modifier.height(16.dp))

        val sheetDialogBackdrop = rememberCouiWindowBackdrop()
        val sheetDialogMaterial = if (sheetDialogBackdrop != null) CouiDialogDefaults.material(dark) else null
        val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)
        Dialog(
            visible = confirmReset,
            onDismissRequest = { confirmReset = false },
            title = stringResource(R.string.reader_style_reset_title),
            message = stringResource(R.string.reader_style_reset_message),
            dark = dark,
            placement = rememberAdaptiveDialogPlacement(),
            material = sheetDialogMaterial,
            backdrop = sheetDialogBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.reader_style_reset_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    onReset()
                    confirmReset = false
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { confirmReset = false },
            ),
        )
    }
}

@Composable
private fun PaperSwatchChip(
    theme: PaperTheme,
    appDark: Boolean,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swatchPalette = paperPalette(theme, appDark)
    val label = when (theme) {
        PaperTheme.SYSTEM -> stringResource(R.string.reader_paper_system)
        PaperTheme.IVORY -> stringResource(R.string.reader_paper_ivory)
        PaperTheme.SAGE -> stringResource(R.string.reader_paper_sage)
        PaperTheme.DARK -> stringResource(R.string.reader_paper_dark)
    }
    val border = if (selected) {
        BorderStroke(2.dp, accent)
    } else {
        BorderStroke(0.5.dp, if (swatchPalette.dark) Color(0x33FFFFFF) else Color(0x26000000))
    }
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(SwatchShape)
            .background(swatchPalette.background, SwatchShape)
            .border(border, SwatchShape)
            .softClickable(
                dark = swatchPalette.dark,
                haptic = HapticFeedbackType.SegmentTick,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (theme == PaperTheme.SYSTEM) {
                Canvas(Modifier.size(12.dp)) {
                    val strokeColor = if (appDark) Color(0xFFE8E6E1) else Color(0xFF232323)
                    drawCircle(color = Color(0xFFF7F5F0))
                    drawArc(
                        color = Color(0xFF141416),
                        startAngle = 90f,
                        sweepAngle = 180f,
                        useCenter = true,
                    )
                    drawCircle(
                        color = strokeColor.copy(alpha = 0.45f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            BasicText(
                text = label,
                style = TextStyle(
                    color = swatchPalette.ink,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FontStepButton(
    label: String,
    enabled: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Box(
        modifier = Modifier
            .width(38.dp)
            .height(30.dp)
            .clip(CouiCapsuleShape)
            .background(if (dark) Color(0x1FFFFFFF) else Color(0x12000000), CouiCapsuleShape)
            .softClickable(
                dark = dark,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (enabled) colors.title else colors.summary.copy(alpha = 0.45f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun TocSeriesHalfSheet(
    visible: MutableState<Boolean>,
    sheetHeight: Dp,
    workId: String,
    chapters: List<NovelChapterEntry>,
    hasExplicitChapters: Boolean,
    plainHeadingFallback: Boolean,
    currentBlockIndex: Int,
    series: moe.huiguang.pixiv.data.model.SeriesNav?,
    api: PixivApi,
    favorites: FavoriteStore?,
    listQuality: ImageQuality,
    contentFilter: ContentFilter,
    dark: Boolean,
    windowBackdrop: CouiBackdrop?,
    onTogglePlainHeadingFallback: () -> Unit,
    onSelectBlock: (Int) -> Unit,
    onOpenEpisode: (String) -> Unit,
    onOpenSeries: () -> Unit,
    onBatchDownload: (List<SeriesLink>) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors(dark)
    val scope = rememberCoroutineScope()
    val hasChapters = chapters.isNotEmpty()
    val hasSeries = series != null
    val sheetMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiSheetDefaults.material(dark)
    } else {
        null
    }
    var selectedTab by rememberSaveable(workId, hasChapters, hasSeries) {
        mutableIntStateOf(if (hasChapters) 0 else 1)
    }
    val showingSeries = !hasChapters || (hasSeries && selectedTab == 1)
    var tocDescending by rememberSaveable(workId) { mutableStateOf(false) }
    var seriesDescending by rememberSaveable(workId) { mutableStateOf(false) }
    var tocMenuExpanded by remember { mutableStateOf(false) }
    var seriesMenuExpanded by remember { mutableStateOf(false) }

    var seriesEpisodes by remember(workId, series?.seriesId) { mutableStateOf<List<SeriesLink>>(emptyList()) }
    var seriesLoading by remember(workId, series?.seriesId) { mutableStateOf(false) }
    var seriesMeta by remember(workId, series?.seriesId) { mutableStateOf<NovelSeries?>(null) }
    val followedSeriesSet by favorites?.followedSeries?.collectAsState()
        ?: remember { mutableStateOf(emptySet()) }
    var remoteWatched by remember(workId, series?.seriesId) { mutableStateOf<Boolean?>(null) }
    val seriesFollowed = remoteWatched ?: (series?.seriesId?.let { it in followedSeriesSet } == true)

    LaunchedEffect(visible.value, showingSeries, series?.seriesId) {
        val nav = series ?: return@LaunchedEffect
        if (!visible.value || !showingSeries) return@LaunchedEffect
        if (seriesMeta == null) {
            val meta = runCatching { api.novelSeries(nav.seriesId) }.getOrNull()
            if (meta != null) {
                seriesMeta = meta
                remoteWatched = meta.isWatched || (nav.seriesId in followedSeriesSet)
                if (meta.isWatched) favorites?.setSeriesFollowed(nav.seriesId, true)
            }
        }
        if (seriesEpisodes.isEmpty() && !seriesLoading) {
            seriesLoading = true
            val content = runCatching { api.novelSeriesAllEpisodes(nav.seriesId) }.getOrDefault(emptyList())
            seriesEpisodes = if (content.isNotEmpty()) {
                content
            } else {
                runCatching {
                    api.seriesEpisodes(
                        seriesId = nav.seriesId,
                        startId = workId,
                        isNovel = true,
                        cap = 30,
                    )
                }.getOrDefault(emptyList())
            }
            seriesLoading = false
        }
    }

    val activeChapterBlock = remember(chapters, currentBlockIndex) {
        chapters.lastOrNull { it.blockIndex <= currentBlockIndex }?.blockIndex
    }
    val displayedChapters = remember(chapters, tocDescending) {
        if (tocDescending) chapters.asReversed() else chapters
    }
    val displayedEpisodes = remember(seriesEpisodes, seriesDescending) {
        if (seriesDescending) seriesEpisodes.asReversed() else seriesEpisodes
    }

    val tocScrollState = rememberScrollState()
    var tocViewportH by remember { mutableIntStateOf(0) }
    var tocContainerTopY by remember { mutableFloatStateOf(0f) }
    val chapterOffsetMap = remember { mutableStateMapOf<Int, Int>() }
    val seriesListState = rememberLazyListState()

    fun scrollTocToCurrent(animate: Boolean) {
        val targetBlock = activeChapterBlock ?: return
        val desired = when (targetBlock) {
            displayedChapters.firstOrNull()?.blockIndex -> 0
            displayedChapters.lastOrNull()?.blockIndex -> tocScrollState.maxValue
            else -> {
                val y = chapterOffsetMap[targetBlock] ?: return
                (y - (tocViewportH * 0.30f).roundToInt()).coerceIn(0, tocScrollState.maxValue)
            }
        }
        scope.launch {
            if (animate) tocScrollState.animateScrollTo(desired) else tocScrollState.scrollTo(desired)
        }
    }

    suspend fun scrollSeriesToCurrent(animate: Boolean) {
        val epIdx = displayedEpisodes.indexOfFirst { it.id == workId }
        if (epIdx < 0) return
        val headerOffset = if (seriesMeta?.title?.isNotBlank() == true || series?.title?.isNotBlank() == true) 1 else 0
        val totalItems = displayedEpisodes.size + headerOffset
        val targetIdx = epIdx + headerOffset
        val (scrollIdx, scrollOffset) = when (epIdx) {
            0 -> 0 to 0
            displayedEpisodes.lastIndex -> {
                val info = seriesListState.layoutInfo
                val vpH = info.viewportSize.height
                val estItemH = info.visibleItemsInfo.firstOrNull()?.size ?: 220
                if (vpH > 0) {
                    (totalItems - 1).coerceAtLeast(0) to 0
                } else {
                    targetIdx to 0
                }
            }
            else -> (targetIdx - 1).coerceAtLeast(0) to 0
        }
        if (animate) {
            seriesListState.animateScrollToItem(scrollIdx, scrollOffset)
        } else {
            seriesListState.scrollToItem(scrollIdx, scrollOffset)
        }
    }

    LaunchedEffect(visible.value, showingSeries, activeChapterBlock, tocDescending, displayedChapters.size) {
        if (!visible.value || showingSeries || activeChapterBlock == null) return@LaunchedEffect
        val ready = withTimeoutOrNull(800L) {
            snapshotFlow { chapterOffsetMap[activeChapterBlock] to tocViewportH }
                .first { (y, h) -> y != null && h > 0 }
        } ?: return@LaunchedEffect
        val targetY = ready.first ?: return@LaunchedEffect
        val viewH = ready.second
        val desired = when (activeChapterBlock) {
            displayedChapters.firstOrNull()?.blockIndex -> 0
            displayedChapters.lastOrNull()?.blockIndex -> tocScrollState.maxValue
            else -> (targetY - (viewH * 0.30f).roundToInt()).coerceIn(0, tocScrollState.maxValue)
        }
        tocScrollState.scrollTo(desired)
    }

    LaunchedEffect(visible.value, showingSeries, workId, displayedEpisodes.size, seriesDescending) {
        if (!visible.value || !showingSeries || displayedEpisodes.isEmpty()) return@LaunchedEffect
        withTimeoutOrNull(800L) {
            snapshotFlow { seriesListState.layoutInfo.viewportSize.height }.first { it > 0 }
        } ?: return@LaunchedEffect
        scrollSeriesToCurrent(animate = false)
    }

    val sortLabel = stringResource(
        if (showingSeries) {
            if (seriesDescending) R.string.reader_sort_asc else R.string.reader_sort_desc
        } else {
            if (tocDescending) R.string.reader_sort_asc else R.string.reader_sort_desc
        },
    )
    val locateChapterLabel = stringResource(R.string.reader_toc_locate_current)
    val fallbackLabel = stringResource(R.string.reader_toc_plain_heading_fallback)
    val tocMenuItems = remember(sortLabel, locateChapterLabel, hasExplicitChapters, plainHeadingFallback, fallbackLabel) {
        buildList {
            add(CouiMenuItem(value = 0, text = sortLabel))
            add(CouiMenuItem(value = 1, text = locateChapterLabel))
            if (!hasExplicitChapters) {
                add(CouiMenuItem(value = 2, text = fallbackLabel, checked = plainHeadingFallback))
            }
        }
    }

    val watchLabel = stringResource(
        if (seriesFollowed) R.string.reader_series_unwatch else R.string.reader_series_watch,
    )
    val locateEpLabel = stringResource(R.string.reader_series_locate_current)
    val batchDownloadLabel = stringResource(R.string.reader_series_batch_download)
    val viewSeriesLabel = stringResource(R.string.reader_series_view_detail)
    val seriesMenuItems = remember(sortLabel, watchLabel, locateEpLabel, batchDownloadLabel, viewSeriesLabel, seriesEpisodes.isNotEmpty()) {
        listOf(
            CouiMenuItem(value = 0, text = sortLabel),
            CouiMenuItem(value = 1, text = watchLabel),
            CouiMenuItem(value = 2, text = locateEpLabel, enabled = seriesEpisodes.isNotEmpty()),
            CouiMenuItem(value = 3, text = batchDownloadLabel, enabled = seriesEpisodes.isNotEmpty()),
            CouiMenuItem(value = 4, text = viewSeriesLabel),
        )
    }

    BottomSheet(
        visible = visible,
        dark = dark,
        sheetHeight = sheetHeight,
        showDragHandle = true,
        scrollableContent = false,
        colors = CouiSheetDefaults.colors(dark),
        backdrop = windowBackdrop,
        material = sheetMaterial,
        leadingButton = CouiSheetButton(
            onClick = touchAction { visible.value = false },
            enabled = visible.value,
            icon = {
                Image(
                    imageVector = LucideThin.X,
                    contentDescription = stringResource(R.string.action_cancel),
                    colorFilter = ColorFilter.tint(LocalCouiContentColor.current),
                    modifier = Modifier.size(20.dp),
                )
            },
        ),
        titleContent = {
            if (hasChapters && hasSeries) {
                SegmentedControl(
                    labels = listOf(
                        stringResource(R.string.reader_toc),
                        stringResource(R.string.detail_series),
                    ),
                    selectedIndex = selectedTab.coerceIn(0, 1),
                    onSelected = touchSelection { selectedTab = it },
                    small = false,
                    modifier = Modifier.widthIn(min = 168.dp, max = 216.dp),
                )
            } else {
                Text(
                    text = stringResource(if (!hasChapters && hasSeries) R.string.detail_series else R.string.reader_toc),
                    kind = CouiTextKind.SheetTitle,
                )
            }
        },
        trailingButton = if (hasChapters || hasSeries) {
            CouiSheetButton(
                onClick = touchAction {
                    if (showingSeries) seriesMenuExpanded = true else tocMenuExpanded = true
                },
                enabled = visible.value,
                icon = {
                    Image(
                        imageVector = CouiIcons.Filled.More,
                        contentDescription = stringResource(R.string.action_more),
                        colorFilter = ColorFilter.tint(LocalCouiContentColor.current),
                        modifier = Modifier.size(20.dp),
                    )
                },
                popupContent = {
                    if (showingSeries) {
                        Menu(
                            expanded = seriesMenuExpanded,
                            onDismissRequest = { seriesMenuExpanded = false },
                            modifier = Modifier.widthIn(min = 180.dp),
                            offset = DpOffset(0.dp, 8.dp),
                            style = CouiMenuDefaults.style(dark = dark),
                            items = seriesMenuItems,
                            onItemClick = touchSelection { item ->
                                seriesMenuExpanded = false
                                when (item.value) {
                                    0 -> seriesDescending = !seriesDescending
                                    1 -> {
                                        val nav = series ?: return@touchSelection
                                        val target = !seriesFollowed
                                        remoteWatched = target
                                        favorites?.setSeriesFollowed(nav.seriesId, target)
                                        scope.launch {
                                            runCatching { api.watchNovelSeries(nav.seriesId, target) }
                                        }
                                    }
                                    2 -> scope.launch { scrollSeriesToCurrent(animate = true) }
                                    3 -> onBatchDownload(seriesEpisodes)
                                    4 -> onOpenSeries()
                                }
                            },
                        )
                    } else {
                        Menu(
                            expanded = tocMenuExpanded,
                            onDismissRequest = { tocMenuExpanded = false },
                            modifier = Modifier.widthIn(min = 180.dp),
                            offset = DpOffset(0.dp, 8.dp),
                            style = CouiMenuDefaults.style(dark = dark),
                            items = tocMenuItems,
                            onItemClick = touchSelection { item ->
                                tocMenuExpanded = false
                                when (item.value) {
                                    0 -> tocDescending = !tocDescending
                                    1 -> scrollTocToCurrent(animate = true)
                                    2 -> onTogglePlainHeadingFallback()
                                }
                            },
                        )
                    }
                },
            )
        } else {
            null
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!showingSeries) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .onSizeChanged { tocViewportH = it.height }
                        .onGloballyPositioned { tocContainerTopY = it.positionInRoot().y }
                        .verticalScroll(tocScrollState)
                        .padding(top = 4.dp, bottom = 16.dp),
                ) {
                    Group {
                        displayedChapters.forEachIndexed { index, entry ->
                            val isCurrent = entry.blockIndex == activeChapterBlock
                            val isRead = activeChapterBlock != null && entry.blockIndex < activeChapterBlock
                            val titleColor = when {
                                isCurrent -> colors.accent
                                isRead -> colors.summary
                                else -> colors.title
                            }
                            Item(
                                onClick = touchAction { onSelectBlock(entry.blockIndex) },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    val yInScroll = (coords.positionInRoot().y - tocContainerTopY + tocScrollState.value).roundToInt()
                                    chapterOffsetMap[entry.blockIndex] = yInScroll
                                },
                            ) {
                                Text(
                                    text = entry.title,
                                    kind = CouiTextKind.ItemTitle,
                                    color = titleColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (index < displayedChapters.lastIndex) Divider()
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = seriesListState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    val nav = series
                    val headerTitle = seriesMeta?.title?.ifBlank { nav?.title ?: "" } ?: nav?.title.orEmpty()
                    if (headerTitle.isNotBlank()) {
                        item(key = "series-header") {
                            Text(
                                text = headerTitle,
                                kind = CouiTextKind.GroupTitle,
                                color = colors.summary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(
                                    horizontal = CouiPageDefaults.horizontalMargin + 4.dp,
                                    vertical = 6.dp,
                                ),
                            )
                        }
                    }
                    when {
                        seriesLoading && seriesEpisodes.isEmpty() -> item(key = "series-loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.reader_series_loading),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            }
                        }
                        displayedEpisodes.isEmpty() -> item(key = "series-empty") {
                            val prevEp = nav?.prev?.takeIf { it.available }
                            val nextEp = nav?.next?.takeIf { it.available }
                            Column {
                                if (prevEp != null) {
                                    WorkRow(
                                        isNovel = true,
                                        thumbUrl = prevEp.thumbUrl,
                                        title = prevEp.title.ifBlank { prevEp.id },
                                        author = prevEp.userName,
                                        meta = stringResource(R.string.detail_series_order, prevEp.order),
                                        surface = true,
                                        listQuality = listQuality,
                                        contentFilter = contentFilter,
                                        onClick = { onOpenEpisode(prevEp.id) },
                                    )
                                }
                                if (nextEp != null) {
                                    WorkRow(
                                        isNovel = true,
                                        thumbUrl = nextEp.thumbUrl,
                                        title = nextEp.title.ifBlank { nextEp.id },
                                        author = nextEp.userName,
                                        meta = stringResource(R.string.detail_series_order, nextEp.order),
                                        surface = true,
                                        listQuality = listQuality,
                                        contentFilter = contentFilter,
                                        onClick = { onOpenEpisode(nextEp.id) },
                                    )
                                }
                                if (prevEp == null && nextEp == null) {
                                    Group {
                                        Item {
                                            Text(
                                                text = stringResource(R.string.reader_series_empty),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> items(displayedEpisodes, key = { it.id }) { ep ->
                            val isCurrent = ep.id == workId
                            val orderLabel = stringResource(R.string.detail_series_order, ep.order)
                            val metaText = if (isCurrent) {
                                "$orderLabel · ${stringResource(R.string.reader_current_episode)}"
                            } else {
                                orderLabel
                            }
                            WorkRow(
                                isNovel = true,
                                thumbUrl = ep.thumbUrl,
                                title = ep.title.ifBlank { ep.id },
                                author = ep.userName,
                                meta = metaText,
                                highlighted = isCurrent,
                                surface = true,
                                listQuality = listQuality,
                                contentFilter = contentFilter,
                                onClick = {
                                    if (isCurrent) visible.value = false
                                    else onOpenEpisode(ep.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkHalfSheet(
    visible: MutableState<Boolean>,
    sheetHeight: Dp,
    novelId: String,
    novelTitle: String,
    blocks: List<NovelBlock>,
    chapters: List<NovelChapterEntry>,
    bookmarks: List<ReaderBookmark>,
    captureCenter: () -> Pair<Int, Float>,
    currentFraction: Float,
    dark: Boolean,
    windowBackdrop: CouiBackdrop?,
    onAddBookmark: (ReaderBookmark) -> Unit,
    onJumpToBookmark: (Int) -> Unit,
    onRemoveBookmark: (String) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors(dark)
    val sheetMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiSheetDefaults.material(dark)
    } else {
        null
    }
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    fun excerptAt(blockIdx: Int): String {
        val block = blocks.getOrNull(blockIdx)
        val raw = when (block) {
            is NovelBlock.Chapter -> block.title
            is NovelBlock.Paragraph -> block.text
            is NovelBlock.Image -> "🖼"
            is NovelBlock.PageBreak, null -> ""
        }.replace('\n', ' ').trim()
        return if (raw.length > 56) raw.take(56) + "…" else raw
    }

    fun percentFor(blockIdx: Int, sub: Float): Int {
        val frac = if (blocks.size <= 1) {
            0f
        } else {
            ((blockIdx + sub.coerceIn(0f, 0.999f)) / (blocks.size - 1)).coerceIn(0f, 1f)
        }
        return (frac * 100f).roundToInt().coerceIn(0, 100)
    }

    BottomSheet(
        visible = visible,
        dark = dark,
        sheetHeight = sheetHeight,
        showDragHandle = true,
        colors = CouiSheetDefaults.colors(dark),
        backdrop = windowBackdrop,
        material = sheetMaterial,
        leadingButton = CouiSheetButton(
            onClick = touchAction { visible.value = false },
            enabled = visible.value,
            icon = {
                Image(
                    imageVector = LucideThin.X,
                    contentDescription = stringResource(R.string.action_cancel),
                    colorFilter = ColorFilter.tint(LocalCouiContentColor.current),
                    modifier = Modifier.size(20.dp),
                )
            },
        ),
        titleContent = {
            Text(
                text = stringResource(R.string.reader_bookmark),
                kind = CouiTextKind.SheetTitle,
            )
        },
    ) {
        val sheetSurfaceBackdrop = rememberCouiSheetSurfaceBackdrop()
        Spacer(Modifier.height(4.dp))
        Group(title = stringResource(R.string.reader_bookmark_current), colors = colors) {
            val (curBlock, curSub) = remember(visible.value, currentFraction, blocks) {
                captureCenter()
            }
            val curChapterTitle = chapters.lastOrNull { it.blockIndex <= curBlock }?.title.orEmpty()
            val curExcerpt = excerptAt(curBlock)
            val curPercent = percentFor(curBlock, curSub)
            val saveBookmark = {
                val now = System.currentTimeMillis()
                onAddBookmark(
                    ReaderBookmark(
                        id = "${novelId}_$now",
                        novelId = novelId,
                        novelTitle = novelTitle,
                        blockIndex = curBlock,
                        inBlockFraction = curSub,
                        totalBlocks = blocks.size,
                        chapterTitle = curChapterTitle,
                        excerpt = curExcerpt,
                        createdAt = now,
                    ),
                )
            }
            Item(
                onClick = touchAction(action = saveBookmark),
                trailing = {
                    Spacer(Modifier.width(8.dp))
                    CircleTopBarButton(
                        icon = LucideThin.Bookmark,
                        contentDescription = stringResource(R.string.reader_bookmark_save_here),
                        onClick = saveBookmark,
                        backdrop = sheetSurfaceBackdrop,
                        dark = dark,
                        size = 36.dp,
                        iconSize = 18.dp,
                        whiteMaterial = !dark,
                        iconTint = colors.accent,
                    )
                },
                summary = {
                    val infoLine = listOfNotNull(
                        curChapterTitle.takeIf { it.isNotBlank() },
                        novelTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    Column {
                        if (infoLine.isNotEmpty()) {
                            Text(
                                text = infoLine,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (curExcerpt.isNotEmpty()) {
                            Text(
                                text = curExcerpt,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.reader_bookmark_save_here),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.accent,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$curPercent%",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.accent,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Group(title = stringResource(R.string.reader_bookmark_saved_label), colors = colors) {
            if (bookmarks.isNotEmpty()) {
                bookmarks.forEachIndexed { index, bm ->
                    val bmPercent = (bm.fraction * 100f).roundToInt().coerceIn(0, 100)
                    val bmChapter = bm.chapterTitle.ifBlank {
                        chapters.lastOrNull { it.blockIndex <= bm.blockIndex }?.title.orEmpty()
                    }
                    val bmTitle = bm.novelTitle.ifBlank { novelTitle }
                    val bmExcerpt = bm.excerpt.ifBlank { excerptAt(bm.blockIndex) }
                    val headerText = listOfNotNull(
                        bmChapter.takeIf { it.isNotBlank() },
                        bmTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    val summaryText = bmExcerpt.ifBlank {
                        dateFormatter.format(Date(bm.createdAt))
                    }
                    Item(
                        onClick = touchAction { onJumpToBookmark(bm.blockIndex) },
                        trailing = {
                            Spacer(Modifier.width(8.dp))
                            CircleTopBarButton(
                                icon = LucideThin.X,
                                contentDescription = stringResource(R.string.reader_bookmark_remove),
                                onClick = { onRemoveBookmark(bm.id) },
                                backdrop = sheetSurfaceBackdrop,
                                dark = dark,
                                size = 36.dp,
                                iconSize = 18.dp,
                                whiteMaterial = !dark,
                                iconTint = colors.summary,
                            )
                        },
                        summary = {
                            Text(
                                text = summaryText,
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = headerText,
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "$bmPercent%",
                                kind = CouiTextKind.ItemSummary,
                                color = colors.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    if (index < bookmarks.lastIndex) Divider()
                }
            } else {
                Item {
                    Text(
                        text = stringResource(R.string.reader_bookmark_empty),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private val originalInset = 10.dp
private val bilingualGap = 2.dp

// Decide once from the source so a growing preview never shifts the pair horizontally.
private fun NovelBlock.Paragraph.pairedIndent(enabled: Boolean, authorIndented: Boolean): String {
    val prose = text.trimStart()
    if (prose.length <= 18 || prose.firstOrNull() in listOf('「', '『', '“', '‘', '«', '—', '"')) return ""
    return NovelBlocks.resolveIndentPrefix(this, enabled, authorIndented)
}

private fun PageSlice?.isSourceFor(index: Int) =
    this is PageSlice.Paragraph && original && blockIndex == index

private fun Modifier.originalRule(color: Color): Modifier = drawBehind {
    val x = 1.dp.toPx()
    val inset = 2.dp.toPx().coerceAtMost(size.height / 2)
    drawLine(color.copy(alpha = color.alpha * 0.55f), Offset(x, inset), Offset(x, size.height - inset), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
}.absolutePadding(left = originalInset)

private sealed interface PageSlice {
    data class Heading(val title: String, val originalTitle: String?, val author: String) : PageSlice
    data class Chapter(val blockIndex: Int, val title: String) : PageSlice
    data class Paragraph(
        val blockIndex: Int,
        val text: AnnotatedString,
        val paragraphText: String,
        val charStart: Int,
        val inlineContent: Map<String, InlineTextContent>,
        val original: Boolean,
        val paired: Boolean,
        val heightPx: Int,
        val lineCount: Int,
    ) : PageSlice
    data class Image(val blockIndex: Int, val image: NovelImage?, val heightPx: Int) : PageSlice
    data object PageBreak : PageSlice
    data object SeriesEnd : PageSlice
}

// A long block can span several pages, and a bilingual pair shares one block index.
private fun PageSlice.containsAnchor(anchor: PageSlice): Boolean = when (anchor) {
    is PageSlice.Paragraph -> this is PageSlice.Paragraph && blockIndex == anchor.blockIndex &&
        original == anchor.original && anchor.charStart in charStart until (charStart + text.length)
    is PageSlice.Image -> this is PageSlice.Image && blockIndex == anchor.blockIndex
    is PageSlice.Chapter -> this is PageSlice.Chapter && blockIndex == anchor.blockIndex
    else -> this == anchor
}

private data class ReaderPage(
    val firstBlockIndex: Int,
    val slices: List<PageSlice>,
) {
    val centerBlockIndex: Int
        get() {
            val contentBlocks = slices.mapNotNull { slice ->
                when (slice) {
                    is PageSlice.Chapter -> slice.blockIndex
                    is PageSlice.Paragraph -> slice.blockIndex
                    is PageSlice.Image -> slice.blockIndex
                    is PageSlice.Heading, PageSlice.PageBreak, PageSlice.SeriesEnd -> null
                }
            }
            return if (contentBlocks.isEmpty()) firstBlockIndex else contentBlocks[contentBlocks.size / 2]
        }
}

private fun paginateNovelBlocks(
    breakBefore: Int?,
    originals: List<NovelBlock>,
    bilingual: Map<Int, String>,
    sourceStyle: TextStyle,
    blocks: List<NovelBlock>,
    title: String,
    originalTitle: String? = null,
    author: String,
    fontSize: Int,
    baseWeight: Int,
    fontFamily: FontFamily,
    originalFontFamily: FontFamily = fontFamily,
    indent: Boolean,
    hasExplicitAuthorIndent: Boolean,
    bodyStyle: TextStyle,
    accent: Color,
    jumpPageFormatter: (Int) -> String,
    paragraphGapDp: Int,
    showRuby: Boolean,
    imageRatios: Map<String, Float>,
    hasSeriesEnd: Boolean = false,
    widthPx: Int,
    heightPx: Int,
    density: androidx.compose.ui.unit.Density,
    measurer: TextMeasurer,
    onJumpPage: (Int) -> Unit,
    onJumpUri: (String) -> Unit,
): List<ReaderPage> {
    if (widthPx <= 0 || heightPx <= 0) return emptyList()
    val maxWidth = widthPx.coerceAtLeast(1)
    val gapPx = with(density) { paragraphGapDp.dp.roundToPx() }
    val pairGapPx = with(density) { bilingualGap.roundToPx() }
    val footerReservePx = with(density) { 26.dp.roundToPx() }
    val pageLimit = (heightPx - footerReservePx).coerceAtLeast(120)
    val pages = mutableListOf<ReaderPage>()
    var currentSlices = mutableListOf<PageSlice>()
    var currentHeight = 0
    var currentFirstBlock = 0

    fun flushPage(nextBlockIndex: Int) {
        if (currentSlices.isNotEmpty()) {
            pages.add(ReaderPage(currentFirstBlock, currentSlices))
            currentSlices = mutableListOf()
            currentHeight = 0
            currentFirstBlock = nextBlockIndex
        }
    }

    fun appendSlice(slice: PageSlice, sliceHeight: Int, blockIndex: Int) {
        val gap = if (slice is PageSlice.Paragraph && currentSlices.lastOrNull().isSourceFor(blockIndex)) pairGapPx else gapPx
        val add = if (currentSlices.isEmpty()) sliceHeight else sliceHeight + gap
        if (currentSlices.isNotEmpty() && currentHeight + add > pageLimit) {
            flushPage(blockIndex)
        }
        if (currentSlices.isEmpty()) currentFirstBlock = blockIndex
        currentSlices.add(slice)
        currentHeight += if (currentSlices.size == 1) sliceHeight else sliceHeight + gap
    }

    val originalHeadingHeight = if (originalTitle != null) {
        measurer.measure(
            text = originalTitle,
            style = TextStyle(
                fontSize = (fontSize + 1).sp,
                fontWeight = FontWeight.Medium,
                fontFamily = originalFontFamily,
                lineHeight = ((fontSize + 1) * 1.4f).sp,
            ),
            constraints = Constraints(maxWidth = (maxWidth - with(density) { originalInset.roundToPx() }).coerceAtLeast(1)),
        ).size.height + with(density) { 4.dp.roundToPx() }
    } else {
        0
    }
    val headingResult = measurer.measure(
        text = title,
        style = TextStyle(
            fontSize = (fontSize + 6).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = fontFamily,
            lineHeight = (fontSize + 14).sp,
        ),
        constraints = Constraints(maxWidth = maxWidth),
    )
    val headingHeight = originalHeadingHeight + headingResult.size.height + with(density) { 36.dp.roundToPx() }
    appendSlice(PageSlice.Heading(title, originalTitle, author), headingHeight, 0)

    val imgPadYPx = with(density) { 12.dp.roundToPx() }
    val minImgContentH = with(density) { 72.dp.roundToPx() }
    val maxImgContentH = (pageLimit - imgPadYPx).coerceAtLeast(minImgContentH)

    fun appendBlock(index: Int, block: NovelBlock, original: Boolean) {
        val textStyle = if (original) sourceStyle else bodyStyle
        val paired = !bilingual[index].isNullOrBlank()
        val textWidth = if (paired) (maxWidth - with(density) { originalInset.roundToPx() }).coerceAtLeast(1) else maxWidth
        when (block) {
            is NovelBlock.PageBreak -> {
                if (currentSlices.isNotEmpty()) flushPage(index + 1)
            }

            is NovelBlock.Chapter -> {
                val res = measurer.measure(
                    text = block.title,
                    style = TextStyle(
                        fontSize = (fontSize + 4).sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                        lineHeight = ((fontSize + 4) * 1.4f).sp,
                    ),
                    constraints = Constraints(maxWidth = (maxWidth - with(density) { 14.dp.roundToPx() }).coerceAtLeast(1)),
                )
                val h = res.size.height + with(density) { 20.dp.roundToPx() }
                appendSlice(PageSlice.Chapter(index, block.title), h, index)
            }

            is NovelBlock.Image -> {
                val ratio = block.image?.imageId?.let { imageRatios[it] } ?: imageRatios[block.imageId]
                val contentH = if (ratio != null && ratio > 0f) {
                    (maxWidth / ratio).roundToInt().coerceIn(minImgContentH, maxImgContentH)
                } else {
                    (maxWidth * 0.62f).roundToInt().coerceIn(minImgContentH, maxImgContentH)
                }
                appendSlice(PageSlice.Image(index, block.image, contentH), contentH + imgPadYPx, index)
            }

            is NovelBlock.Paragraph -> {
                val source = originals[index] as? NovelBlock.Paragraph
                val indentPrefix = if (paired) source?.pairedIndent(indent, hasExplicitAuthorIndent).orEmpty()
                else NovelBlocks.resolveIndentPrefix(
                    paragraph = block,
                    indentSetting = indent,
                    hasExplicitAuthorIndent = hasExplicitAuthorIndent,
                )
                val rendered = buildRenderedParagraph(
                    paragraph = block,
                    indentPrefix = indentPrefix,
                    fontSizeSp = textStyle.fontSize.value.toInt(),
                    baseWeight = baseWeight,
                    bodyStyle = textStyle,
                    accent = accent,
                    jumpPageFormatter = jumpPageFormatter,
                    density = density,
                    measurer = measurer,
                    onJumpPage = onJumpPage,
                    onJumpUri = onJumpUri,
                    showRuby = showRuby,
                )
                if (rendered.text.isEmpty()) return
                val layout = measurer.measure(
                    text = rendered.text,
                    style = textStyle,
                    placeholders = rendered.placeholders,
                    constraints = Constraints(maxWidth = textWidth),
                )
                // Keep compact dialogue together. Measure the reply only near a page edge.
                if (original && source != null && layout.lineCount <= 2 && currentSlices.isNotEmpty()) {
                    val remaining = pageLimit - currentHeight - gapPx
                    val replyLimit = with(density) { (bodyStyle.lineHeight.toPx() * 3).roundToInt() }
                    if (remaining < layout.size.height + pairGapPx + replyLimit) {
                        val reply = measurer.measure(
                            text = indentPrefix + bilingual.getValue(index),
                            style = bodyStyle,
                            constraints = Constraints(maxWidth = textWidth),
                            maxLines = 3,
                        )
                        val pairHeight = layout.size.height + pairGapPx + reply.size.height
                        if (pairHeight > remaining && pairHeight <= pageLimit) flushPage(index)
                    }
                }
                var lineStart = 0
                while (lineStart < layout.lineCount) {
                    val gap = if (currentSlices.lastOrNull().isSourceFor(index)) pairGapPx else gapPx
                    val available = pageLimit - (if (currentSlices.isEmpty()) 0 else currentHeight + gap)
                    if (available < with(density) { textStyle.lineHeight.toPx() } && currentSlices.isNotEmpty()) {
                        flushPage(index)
                        continue
                    }
                    val startTop = layout.getLineTop(lineStart)
                    var lineEnd = lineStart
                    while (lineEnd + 1 < layout.lineCount &&
                        layout.getLineBottom(lineEnd + 1) - startTop <= available
                    ) {
                        lineEnd++
                    }
                    val charStart = layout.getLineStart(lineStart)
                    val charEnd = layout.getLineEnd(lineEnd, visibleEnd = false).coerceAtLeast(charStart)
                    val chunk = rendered.text.subSequence(charStart, charEnd)
                    val chunkHeight = (layout.getLineBottom(lineEnd) - startTop).roundToInt().coerceAtLeast(1)
                    val slice = PageSlice.Paragraph(
                        index, chunk, rendered.text.text, charStart, rendered.inlineContent,
                        original, paired, chunkHeight, lineEnd - lineStart + 1,
                    )
                    appendSlice(slice, chunkHeight, index)
                    lineStart = lineEnd + 1
                    if (lineStart < layout.lineCount) flushPage(index)
                }
            }
        }
    }

    blocks.forEachIndexed { index, block ->
        if (index == breakBefore && index > 0) flushPage(index)
        val translated = bilingual[index]?.takeIf { it.isNotBlank() }
        if (translated == null) {
            appendBlock(index, block, false)
        } else {
            val source = originals[index]
            val original = if (source is NovelBlock.Chapter) NovelBlock.Paragraph(source.title, first = true) else source
            appendBlock(index, original, true)
            appendBlock(index, translatedBlock(source, translated), false)
        }
    }

    if (hasSeriesEnd) {
        val seriesReserve = with(density) { 216.dp.roundToPx() }
        appendSlice(PageSlice.SeriesEnd, seriesReserve, (blocks.lastIndex).coerceAtLeast(0))
    }

    flushPage(blocks.size)
    return pages
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
