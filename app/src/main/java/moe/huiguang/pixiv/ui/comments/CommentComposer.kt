/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.comments

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.MutableWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.drawCouiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.rememberCouiMaterialEffect
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.messageinput.CouiMessageInputBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.COMMENT_TEXT_LIMIT
import moe.huiguang.pixiv.data.model.CommentStamp
import moe.huiguang.pixiv.design.CenteredReadableBox
import moe.huiguang.pixiv.design.components.RetryableImage
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape

private val DefaultImePanelHeight = 304.dp
private val ImeTopCornerRadius = 20.dp
private val ExpressionPanelShape = RoundedCornerShape(topStart = ImeTopCornerRadius, topEnd = ImeTopCornerRadius)
private val ComposerStampShape = CachedCouiShape(8.dp, 3f)
private val ActionSize = 48.dp
private val ActionIconSize = 24.dp
private val ActionEndPadding = 2.dp
private val ActionBottomPadding = 1.dp
private val ActionSpacing = (-10).dp
private val TextEndWithActions = 16.dp
private val TextActionSpacing = 8.dp
private val InputTextVerticalPadding = 14.dp
private val InputGradientTop = 6.dp
private val PanelBlurRadius = 64.dp

private object ImeHeightCache {
    var key: String? = null
    var heightPx: Int = 0
}

/** In the COUI Scaffold bottom slot, the input bar and glass picker share one unified IME/panel slot. */
@Composable
internal fun CommentComposer(
    comments: CommentsState,
    backdrop: CouiBackdrop?,
    imeInsets: WindowInsets,
    onLoadEmojis: () -> Unit,
    onLoadStamps: () -> Unit,
    onSelectStamp: (CommentStamp?) -> Unit,
    onCancelReply: () -> Unit,
    onSubmit: () -> Unit,
    onFocusHandled: () -> Unit,
) {
    val state = comments.draft
    val enabled = comments.canWrite
    val replyLabel = when {
        comments.pendingReplyId != null -> stringResource(if (comments.main.loading) R.string.search_loading else R.string.comments_no_target)
        comments.replyTo?.deleted == true -> stringResource(R.string.comments_no_target)
        else -> comments.replyTo?.let {
            stringResource(R.string.comments_reply_to, it.name.ifBlank { stringResource(R.string.unknown_author) })
        }
    }
    val hasReplyTarget = comments.replyTo != null || comments.pendingReplyId != null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val defaultHeightPx = with(density) { DefaultImePanelHeight.roundToPx() }
    val navBottomPx = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val minSettledImePx = with(density) { 120.dp.roundToPx() } + navBottomPx
    val cacheKey = remember(configuration.orientation, density.density) {
        "${configuration.orientation}:${density.density}"
    }
    var rememberedImePx by rememberSaveable(cacheKey) {
        mutableIntStateOf(
            if (ImeHeightCache.key == cacheKey && ImeHeightCache.heightPx > minSettledImePx) {
                ImeHeightCache.heightPx
            } else {
                defaultHeightPx
            },
        )
    }
    LaunchedEffect(imeBottomPx, minSettledImePx, cacheKey) {
        if (imeBottomPx > minSettledImePx) {
            delay(120)
            rememberedImePx = imeBottomPx
            ImeHeightCache.key = cacheKey
            ImeHeightCache.heightPx = imeBottomPx
        }
    }
    var pickerOpen by remember(state) { mutableStateOf(false) }
    var waitingForIme by remember(state) { mutableStateOf(false) }
    var slotActive by remember(state) { mutableStateOf(false) }
    var pickerTab by remember(state) { mutableStateOf(CommentPickerTab.Emoji) }
    val slotHeightPx = remember { Animatable(0f) }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val placeholder = replyLabel ?: stringResource(R.string.comments_placeholder)
    val text = state.text.trim()
    val length = Character.codePointCount(text, 0, text.length)
    val hasStamp = comments.stamp != null
    val canSend = enabled && comments.pendingReplyId == null && comments.replyTo?.deleted != true &&
        (hasStamp || (length > 0 && length <= COMMENT_TEXT_LIMIT))
    val targetSlotPx = rememberedImePx.coerceAtLeast(minSettledImePx)

    fun showToast(resId: Int) {
        Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
    }

    val submit: () -> Unit = {
        if (canSend) {
            pickerOpen = false
            waitingForIme = false
            onSubmit()
        }
    }

    fun loadActiveTab(tab: CommentPickerTab) {
        if (tab == CommentPickerTab.Emoji) onLoadEmojis() else onLoadStamps()
    }

    fun togglePickerOrKeyboard() {
        if (pickerOpen) {
            if (hasStamp) {
                showToast(R.string.comments_stamp_blocks_text)
                return
            }
            waitingForIme = true
            pickerOpen = false
            slotActive = true
            scope.launch { slotHeightPx.snapTo(targetSlotPx.toFloat()) }
            if (focus.requestFocus()) keyboard?.show()
        } else {
            slotActive = true
            if (imeBottomPx > navBottomPx) {
                scope.launch { slotHeightPx.snapTo(targetSlotPx.toFloat()) }
            }
            focusManager.clearFocus()
            keyboard?.hide()
            waitingForIme = false
            pickerOpen = true
            loadActiveTab(pickerTab)
        }
    }

    BackHandler(enabled = pickerOpen) {
        pickerOpen = false
        waitingForIme = false
    }
    BackHandler(enabled = !pickerOpen && hasReplyTarget && imeBottomPx <= navBottomPx) {
        onCancelReply()
    }
    LaunchedEffect(hasStamp) {
        if (hasStamp) {
            focusManager.clearFocus()
            keyboard?.hide()
            waitingForIme = false
        }
    }
    LaunchedEffect(focused) {
        if (focused && pickerOpen) {
            if (hasStamp) {
                focusManager.clearFocus()
                keyboard?.hide()
                showToast(R.string.comments_stamp_blocks_text)
            } else {
                waitingForIme = true
                pickerOpen = false
                slotActive = true
                slotHeightPx.snapTo(targetSlotPx.toFloat())
            }
        }
    }
    LaunchedEffect(imeBottomPx, waitingForIme, targetSlotPx) {
        if (waitingForIme && imeBottomPx >= (targetSlotPx - with(density) { 24.dp.roundToPx() })) {
            waitingForIme = false
        }
    }
    LaunchedEffect(waitingForIme) {
        if (waitingForIme) {
            delay(450)
            waitingForIme = false
        }
    }
    LaunchedEffect(pickerOpen, waitingForIme, targetSlotPx, navBottomPx) {
        if (pickerOpen) {
            slotActive = true
            if (imeBottomPx > navBottomPx) {
                slotHeightPx.snapTo(targetSlotPx.toFloat())
            } else {
                if (slotHeightPx.value < navBottomPx) {
                    slotHeightPx.snapTo(navBottomPx.toFloat())
                }
                slotHeightPx.animateTo(targetSlotPx.toFloat(), spring(stiffness = Spring.StiffnessMediumLow))
            }
        } else if (waitingForIme) {
            slotActive = true
            slotHeightPx.snapTo(targetSlotPx.toFloat())
        } else if (slotActive) {
            if (imeBottomPx > navBottomPx) {
                slotHeightPx.snapTo(0f)
                slotActive = false
            } else {
                slotHeightPx.animateTo(navBottomPx.toFloat(), spring(stiffness = Spring.StiffnessMediumLow))
                slotActive = false
                slotHeightPx.snapTo(0f)
            }
        }
    }
    LaunchedEffect(comments.focusComposer, enabled) {
        if (!enabled) {
            pickerOpen = false
            waitingForIme = false
        }
        if (comments.focusComposer && enabled) {
            if (hasStamp) {
                focusManager.clearFocus()
                keyboard?.hide()
            } else {
                if (pickerOpen) {
                    waitingForIme = true
                    pickerOpen = false
                    slotActive = true
                    slotHeightPx.snapTo(targetSlotPx.toFloat())
                }
                if (focus.requestFocus()) keyboard?.show()
            }
            onFocusHandled()
        }
    }

    val panelSurfaceModifier = rememberExpressionPanelModifier(
        backdrop = backdrop,
        dark = dark,
        pageBackground = colors.background,
        fallbackSurface = CouiSheetDefaults.colors(dark).surface,
    )
    val showCounter = !hasStamp && length >= COMMENT_TEXT_LIMIT - 20
    val consumeNavForBottomSlot = slotActive || imeBottomPx > navBottomPx
    CenteredReadableBox {
        Column(Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = showCounter,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom, clip = false),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom, clip = false),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiPageDefaults.horizontalMargin + 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "\u2066$length / $COMMENT_TEXT_LIMIT\u2069",
                        color = if (length > COMMENT_TEXT_LIMIT) colors.accent else colors.summary,
                        kind = CouiTextKind.GroupFooter,
                    )
                }
            }
            CommentInputBar(
                state = state,
                stamp = comments.stamp,
                emojiMap = comments.emojiMap,
                enabled = enabled,
                dark = dark,
                backdrop = backdrop,
                placeholder = placeholder,
                pickerOpen = pickerOpen,
                canSend = canSend,
                consumeNavigationBar = consumeNavForBottomSlot,
                focusRequester = focus,
                interactionSource = interaction,
                onTapLockedInput = { showToast(R.string.comments_stamp_blocks_text) },
                onClearStamp = { onSelectStamp(null) },
                onTogglePicker = ::togglePickerOrKeyboard,
                onSubmit = submit,
            )
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                    if (slotActive || pickerOpen || waitingForIme) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(panelSurfaceModifier)
                                .clipToBounds(),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            Spacer(
                                modifier = Modifier
                                    .matchParentSize()
                                    .blockSurfacePassThrough(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .requiredHeight(with(density) { targetSlotPx.toDp() }),
                            ) {
                                CommentPicker(
                                    tab = pickerTab,
                                    onTabChange = { next ->
                                        pickerTab = next
                                        loadActiveTab(next)
                                    },
                                    emojis = comments.emojis,
                                    emojisFailed = comments.emojisFailed,
                                    onRetryEmojis = onLoadEmojis,
                                    onEmoji = { emoji ->
                                        if (!enabled || !pickerOpen) return@CommentPicker
                                        if (comments.stamp != null) {
                                            showToast(R.string.comments_stamp_blocks_text)
                                        } else {
                                            state.edit {
                                                val start = selection.min
                                                replace(start, selection.max, emoji.slug)
                                                selection = TextRange(start + emoji.slug.length)
                                            }
                                        }
                                    },
                                    stamps = comments.stamps,
                                    stampsFailed = comments.stampsFailed,
                                    onRetryStamps = onLoadStamps,
                                    onStamp = { stamp ->
                                        if (!enabled || !pickerOpen) return@CommentPicker
                                        if (state.text.isNotEmpty()) {
                                            showToast(R.string.comments_text_blocks_stamp)
                                        } else {
                                            onSelectStamp(stamp)
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val imePx = imeInsets.getBottom(this).coerceAtLeast(0)
                val animPx = if (slotActive) slotHeightPx.value.roundToInt().coerceAtLeast(0) else 0
                val totalBottomPx = maxOf(imePx, animPx)
                val panelPx = if (slotActive) (totalBottomPx - imePx).coerceAtLeast(0) else 0
                val panelPlaceable = measurables.firstOrNull()?.measure(
                    constraints.copy(minHeight = panelPx, maxHeight = panelPx),
                )
                layout(constraints.maxWidth, totalBottomPx) {
                    panelPlaceable?.placeRelative(0, 0)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentInputBar(
    state: TextFieldState,
    stamp: CommentStamp?,
    emojiMap: Map<String, String>,
    enabled: Boolean,
    dark: Boolean,
    backdrop: CouiBackdrop?,
    placeholder: String,
    pickerOpen: Boolean,
    showPickerButton: Boolean = true,
    canSend: Boolean,
    consumeNavigationBar: Boolean,
    focusRequester: FocusRequester,
    interactionSource: MutableInteractionSource,
    onTapLockedInput: () -> Unit,
    onClearStamp: () -> Unit,
    onTogglePicker: () -> Unit,
    onSubmit: () -> Unit,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val fontScale = configuration.fontScale
    val barColors = CouiMessageInputBarDefaults.colors(dark)
    val contentColor = if (enabled) barColors.content else barColors.content.copy(alpha = barColors.content.alpha * 0.38f)
    val resolvedTextStyle = CouiMessageInputBarDefaults.textStyle().copy(color = contentColor)
    val resolvedPlaceholderStyle = CouiMessageInputBarDefaults.placeholderStyle().copy(color = barColors.hint)
    val shape = CouiMessageInputBarDefaults.shape
    val contour = LocalCouiContourGlowEnabled.current
    val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
    val contentLayer = rememberGraphicsLayer()
    var boundsSize by remember { mutableStateOf(IntSize.Zero) }
    var multiline by remember(state) { mutableStateOf(false) }
    val textPadding = with(density) {
        val base = InputTextVerticalPadding.roundToPx()
        when {
            fontScale <= 1f -> base
            multiline -> (base * fontScale).toInt()
            else -> 0
        }.toDp()
    }
    val primaryPresence by animateFloatAsState(
        targetValue = if (canSend) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "CommentSendPresence",
    )
    val textEnd by animateDpAsState(
        targetValue = when {
            showPickerButton && canSend -> ActionEndPadding + ActionSize * 2 + ActionSpacing + TextActionSpacing
            showPickerButton -> ActionEndPadding + ActionSize + TextActionSpacing
            canSend -> ActionEndPadding + ActionSize + TextActionSpacing
            else -> TextEndWithActions
        },
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "CommentTextEnd",
    )

    val navigation = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    val remaining = remember(navigation) { MutableWindowInsets(navigation) }
    val scrimColors = remember(dark) {
        if (dark) listOf(Color.Transparent, Color(0xCC19191A))
        else listOf(Color(0x00F0F1F2), Color(0xFFF0F1F2))
    }
    val navModifier = if (consumeNavigationBar) {
        Modifier.consumeWindowInsets(navigation)
    } else {
        Modifier
    }

    val capsuleSurface: Modifier = if (Build.VERSION.SDK_INT >= 34 && backdrop != null && renderer != null) {
        val surfaceBackdrop = rememberCouiBackdrop(parent = backdrop)
        val material = CouiMessageInputBarDefaults.material(dark).copy(themeTint = CouiTheme.materialTintFor(dark))
        val shadow = CouiMessageInputBarDefaults.shadow(dark, density.density, contour)
        Box(
            modifier = navModifier
                .fillMaxWidth()
                .onConsumedWindowInsetsChanged { remaining.insets = navigation.exclude(it) },
        ) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .blockSurfacePassThrough()
                    .couiBackdrop(surfaceBackdrop)
                    .drawWithCache {
                        val gap = remaining.getBottom(this).toFloat().coerceAtMost(size.height)
                        val bottom = size.height - gap
                        val top = InputGradientTop.toPx().coerceAtMost(bottom)
                        val gradient = Brush.verticalGradient(scrimColors, startY = top, endY = bottom)
                        onDrawBehind {
                            if (bottom > top) {
                                drawRect(gradient, topLeft = Offset(0f, top), size = Size(size.width, bottom - top))
                            }
                            if (gap > 0f) {
                                drawRect(scrimColors.last(), topLeft = Offset(0f, bottom), size = Size(size.width, gap))
                            }
                        }
                    },
            )
            Box(Modifier.windowInsetsPadding(navigation)) {
                Box(
                    Modifier
                        .padding(CouiMessageInputBarDefaults.surfacePadding)
                        .fillMaxWidth()
                        .heightIn(min = CouiMessageInputBarDefaults.minHeight)
                        .onSizeChanged { boundsSize = it }
                        .couiFloatingSurface(
                            backdrop = surfaceBackdrop,
                            renderer = renderer,
                            material = material,
                            shadow = shadow,
                            shape = shape,
                            contentLayer = contentLayer,
                            contourGlowEnabled = contour,
                            foregroundComposition = true,
                            beforeContent = null,
                        ) {
                            CouiFloatingSurface(
                                Rect(Offset.Zero, boundsSize.toSize()),
                                cornerWeight = shape.cornerWeight,
                                cornerRadius = with(density) { shape.radius.toPx() },
                            )
                        },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .drawWithContent { contentLayer.record { this@drawWithContent.drawContent() } }
                            .clip(shape),
                    ) {
                        InputCapsuleContent(
                            state = state,
                            stamp = stamp,
                            emojiMap = emojiMap,
                            enabled = enabled,
                            dark = dark,
                            placeholder = placeholder,
                            pickerOpen = pickerOpen,
                            showPickerButton = showPickerButton,
                            canSend = canSend,
                            textPadding = textPadding,
                            textEnd = textEnd,
                            primaryPresence = primaryPresence,
                            textStyle = resolvedTextStyle,
                            placeholderStyle = resolvedPlaceholderStyle,
                            barColors = barColors,
                            focusRequester = focusRequester,
                            interactionSource = interactionSource,
                            onMultilineChanged = { multiline = it },
                            onTapLockedInput = onTapLockedInput,
                            onClearStamp = onClearStamp,
                            onTogglePicker = onTogglePicker,
                            onSubmit = onSubmit,
                        )
                    }
                }
            }
        }
        return
    } else {
        val fallbackBg = if (dark) Color(0xFA1E1E1E) else Color(0xFFFAFAFA)
        Modifier
            .fillMaxWidth()
            .then(navModifier)
            .background(scrimColors.last())
            .windowInsetsPadding(navigation)
            .padding(CouiMessageInputBarDefaults.surfacePadding)
            .clip(shape)
            .background(fallbackBg)
    }

    Box(modifier = capsuleSurface) {
        Spacer(Modifier.matchParentSize().blockSurfacePassThrough())
        InputCapsuleContent(
            state = state,
            stamp = stamp,
            emojiMap = emojiMap,
            enabled = enabled,
            dark = dark,
            placeholder = placeholder,
            pickerOpen = pickerOpen,
            showPickerButton = showPickerButton,
            canSend = canSend,
            textPadding = textPadding,
            textEnd = textEnd,
            primaryPresence = primaryPresence,
            textStyle = resolvedTextStyle,
            placeholderStyle = resolvedPlaceholderStyle,
            barColors = barColors,
            focusRequester = focusRequester,
            interactionSource = interactionSource,
            onMultilineChanged = { multiline = it },
            onTapLockedInput = onTapLockedInput,
            onClearStamp = onClearStamp,
            onTogglePicker = onTogglePicker,
            onSubmit = onSubmit,
        )
    }
}

@Composable
private fun InputCapsuleContent(
    state: TextFieldState,
    stamp: CommentStamp?,
    emojiMap: Map<String, String>,
    enabled: Boolean,
    dark: Boolean,
    placeholder: String,
    pickerOpen: Boolean,
    showPickerButton: Boolean = true,
    canSend: Boolean,
    textPadding: androidx.compose.ui.unit.Dp,
    textEnd: androidx.compose.ui.unit.Dp,
    primaryPresence: Float,
    textStyle: androidx.compose.ui.text.TextStyle,
    placeholderStyle: androidx.compose.ui.text.TextStyle,
    barColors: com.itos.coui.messageinput.CouiMessageInputBarColors,
    focusRequester: FocusRequester,
    interactionSource: MutableInteractionSource,
    onMultilineChanged: (Boolean) -> Unit,
    onTapLockedInput: () -> Unit,
    onClearStamp: () -> Unit,
    onTogglePicker: () -> Unit,
    onSubmit: () -> Unit,
) {
    val density = LocalDensity.current
    val hasStamp = stamp != null
    val textScroll = rememberScrollState()
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentText = state.text.toString()
    val emojiMatches = remember(currentText, emojiMap) { findEmojiMatches(currentText, emojiMap) }

    val inputTransformation = remember(emojiMap, hasStamp) {
        InputTransformation {
            if (hasStamp) {
                revertAllChanges()
                return@InputTransformation
            }
            if (changes.changeCount == 1 && emojiMap.isNotEmpty()) {
                val originalRange = changes.getOriginalRange(0)
                val replacedRange = changes.getRange(0)
                if (replacedRange.length == 0 && !originalRange.collapsed) {
                    val cleanup = emojiBackspaceCleanupRange(
                        before = originalText,
                        deletedStart = originalRange.min,
                        deletedEnd = originalRange.max,
                        emojiMap = emojiMap,
                    )
                    if (cleanup != null) {
                        replace(cleanup.first, cleanup.last + 1, "")
                        selection = TextRange(cleanup.first)
                    }
                }
            }
        }
    }

    val outputTransformation = remember(emojiMap) {
        OutputTransformation {
            val matches = findEmojiMatches(asCharSequence(), emojiMap)
            if (matches.isNotEmpty()) {
                var shift = 0
                for (match in matches) {
                    val start = match.start - shift
                    val end = match.end - shift
                    replace(start, end, "\u3000")
                    addStyle(SpanStyle(color = Color.Transparent, letterSpacing = 2.sp), start, start + 1)
                    shift += (match.end - match.start) - 1
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = textEnd)
                .heightIn(min = CouiMessageInputBarDefaults.minHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (stamp != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CouiMessageInputBarDefaults.minHeight)
                        .softClickable(enabled = enabled, dark = dark, shape = CouiCapsuleShape, onClick = onTapLockedInput)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.size(width = 48.dp, height = 42.dp)) {
                        RetryableImage(
                            url = stamp.url,
                            contentDescription = stringResource(R.string.comments_stamp_number, stamp.id),
                            contentScale = ContentScale.Fit,
                            maxDecodeSizePx = COMMENT_STAMP_DECODE_PX,
                            cacheKey = commentStampCacheKey(stamp.url),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .size(38.dp)
                                .clip(ComposerStampShape),
                        )
                        val clearDescription = stringResource(R.string.comments_clear_stamp)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                                .clip(CouiCapsuleShape)
                                .background(if (dark) Color(0xE03A3A3C) else Color(0xD8202022))
                                .softClickable(
                                    dark = true,
                                    enabled = enabled,
                                    role = Role.Button,
                                    onClick = onClearStamp,
                                )
                                .semantics { contentDescription = clearDescription },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = LucideThin.X,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                    if (placeholder.isNotEmpty()) {
                        BasicText(
                            text = placeholder,
                            style = placeholderStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                BasicTextField(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    enabled = enabled,
                    textStyle = textStyle,
                    interactionSource = interactionSource,
                    cursorBrush = SolidColor(barColors.cursor),
                    scrollState = textScroll,
                    inputTransformation = inputTransformation,
                    outputTransformation = outputTransformation,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
                    onTextLayout = { resultProvider ->
                        val layout = resultProvider()
                        textLayout = layout
                        onMultilineChanged((layout?.lineCount ?: 1) > 1)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    onKeyboardAction = { if (enabled) onSubmit() },
                    decorator = { field ->
                        Box(
                            modifier = Modifier.heightIn(min = CouiMessageInputBarDefaults.minHeight),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = textPadding)
                                    .clipToBounds(),
                            ) {
                                field()
                                val layout = textLayout
                                if (layout != null && emojiMatches.isNotEmpty()) {
                                    val renderedText = layout.layoutInput.text
                                    val layoutLen = renderedText.length
                                    val emojiSizeDp = with(density) { textStyle.fontSize.toDp() } * 1.15f
                                    val emojiSizePx = with(density) { emojiSizeDp.toPx() }
                                    val scrollY = textScroll.value.toFloat()
                                    emojiMatches.forEach { match ->
                                        if (match.transformedOffset in 0 until layoutLen &&
                                            renderedText[match.transformedOffset] == '\u3000'
                                        ) {
                                            val box = layout.getBoundingBox(match.transformedOffset)
                                            val cx = (box.left + box.right) / 2f
                                            val cy = (box.top + box.bottom) / 2f - scrollY
                                            AsyncImage(
                                                model = match.url,
                                                contentDescription = match.slug,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                                                    .absoluteOffset {
                                                        IntOffset(
                                                            (cx - emojiSizePx / 2f).roundToInt(),
                                                            (cy - emojiSizePx / 2f).roundToInt(),
                                                        )
                                                    }
                                                    .size(emojiSizeDp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                                BasicText(
                                    text = placeholder,
                                    modifier = Modifier.graphicsLayer {
                                        translationY = (-0.5).dp.toPx()
                                    },
                                    style = placeholderStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .width(textEnd)
                .heightIn(min = CouiMessageInputBarDefaults.minHeight)
                .clipToBounds(),
        ) {
            if (showPickerButton) {
                AnimatedSwitchAction(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                        .padding(end = ActionEndPadding, bottom = ActionBottomPadding)
                        .offset(x = -(ActionSize + ActionSpacing) * primaryPresence)
                        .size(ActionSize),
                    icon = if (pickerOpen) LucideThin.Keyboard else LucideThin.Smile,
                    contentDescription = stringResource(if (pickerOpen) R.string.comments_keyboard else R.string.comments_emoji),
                    color = barColors.content,
                    enabled = enabled,
                    onClick = onTogglePicker,
                )
            }
            SendActionButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                    .padding(end = ActionEndPadding, bottom = ActionBottomPadding)
                    .size(ActionSize),
                icon = CouiIcons.Filled.Send,
                contentDescription = stringResource(R.string.comments_send),
                color = barColors.content,
                enabled = canSend,
                visible = canSend,
                presence = primaryPresence,
                onClick = onSubmit,
            )
        }
    }
}

@Composable
private fun AnimatedSwitchAction(
    modifier: Modifier,
    icon: ImageVector,
    contentDescription: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (enabled) color else color.copy(alpha = color.alpha * 0.38f)
    Box(
        modifier = modifier
            .softClickable(enabled = enabled, role = Role.Button, shape = CouiCapsuleShape, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = tween(150))) togetherWith
                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.8f, animationSpec = tween(120)))
            },
            label = "ComposerModeIcon",
        ) { targetIcon ->
            Icon(
                imageVector = targetIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(ActionIconSize),
            )
        }
    }
}

@Composable
private fun SendActionButton(
    modifier: Modifier,
    icon: ImageVector,
    contentDescription: String,
    color: Color,
    enabled: Boolean,
    visible: Boolean,
    presence: Float,
    onClick: () -> Unit,
) {
    if (!visible && presence == 0f) return
    val tint = if (enabled) color else color.copy(alpha = color.alpha * 0.38f)
    val clickModifier = if (visible) {
        Modifier
            .softClickable(
                enabled = enabled, role = Role.Button, shape = CouiCapsuleShape,
                haptic = HapticFeedbackType.Confirm, onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
    } else {
        Modifier.clearAndSetSemantics {}
    }
    Box(modifier = modifier.then(clickModifier), contentAlignment = Alignment.Center) {
        val scale = 0.8f + 0.2f * presence
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(ActionIconSize)
                .graphicsLayer {
                    alpha = presence
                    scaleX = scale
                    scaleY = scale
                },
        )
    }
}

@Composable
private fun rememberExpressionPanelModifier(
    backdrop: CouiBackdrop?,
    dark: Boolean,
    pageBackground: Color,
    fallbackSurface: Color,
): Modifier {
    val density = LocalDensity.current
    val blurPx = with(density) { PanelBlurRadius.toPx() }
    val material = CouiSheetDefaults.material(dark)
    val themeTint = CouiTheme.materialTintFor(dark)
    val materialEffect = if (Build.VERSION.SDK_INT >= 33) {
        rememberCouiMaterialEffect(
            mix = material.mix,
            blend = material.blend,
            blendMode = material.blendMode,
            themeTint = themeTint,
        )
    } else {
        null
    }
    return if (backdrop != null && Build.VERSION.SDK_INT >= 33 && materialEffect != null) {
        Modifier.drawCouiBackdrop(
            backdrop = backdrop,
            shape = { ExpressionPanelShape },
            effects = {
                blur(blurPx)
                val current = renderEffect?.asAndroidRenderEffect()
                renderEffect = (
                    if (current != null) {
                        android.graphics.RenderEffect.createChainEffect(materialEffect, current)
                    } else {
                        materialEffect
                    }
                ).asComposeRenderEffect()
            },
            onDrawSurface = {
                drawRect(if (dark) Color(0x521E1E20) else Color(0xA6F4F5F7))
                val radiusPx = ImeTopCornerRadius.toPx().coerceAtMost(size.width / 2f).coerceAtMost(size.height)
                val strokePx = 1.dp.toPx()
                val edgeColor = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f)
                val path = Path().apply {
                    arcTo(Rect(0f, 0f, radiusPx * 2f, radiusPx * 2f), 180f, 90f, false)
                    lineTo(size.width - radiusPx, 0f)
                    arcTo(Rect(size.width - radiusPx * 2f, 0f, size.width, radiusPx * 2f), 270f, 90f, false)
                }
                drawPath(path = path, color = edgeColor, style = Stroke(width = strokePx))
            },
            onDrawBackdrop = { drawSource ->
                // Fill the blur padding gutter with the opaque page background so left/right edges never smear transparent black inward.
                drawRect(
                    color = pageBackground,
                    topLeft = Offset(-blurPx, -blurPx),
                    size = Size(size.width + blurPx * 2f, size.height + blurPx * 2f),
                )
                drawSource()
            },
        )
    } else {
        Modifier
            .clip(ExpressionPanelShape)
            .background(fallbackSurface)
    }
}

/** Plain-text COUI comment composer reusing [CommentInputBar] without Pixiv emoji/stamp picker. */
@Composable
internal fun PlainCommentComposer(
    state: TextFieldState,
    backdrop: CouiBackdrop?,
    imeInsets: WindowInsets,
    enabled: Boolean,
    placeholder: String,
    replyLabel: String?,
    maxLength: Int = 1000,
    focusRequestKey: Int = 0,
    onCancelReply: () -> Unit,
    onSubmit: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val focus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val text = state.text.trim()
    val length = Character.codePointCount(text, 0, text.length)
    val canSend = enabled && length in 1..maxLength
    val showCounter = length >= maxLength - 50

    BackHandler(enabled = replyLabel != null && imeBottomPx <= navBottomPx) {
        onCancelReply()
    }
    LaunchedEffect(focusRequestKey, enabled) {
        if (focusRequestKey > 0 && enabled) {
            if (focus.requestFocus()) keyboard?.show()
        }
    }

    CenteredReadableBox {
        Column(Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = replyLabel != null,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom, clip = false),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom, clip = false),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = CouiPageDefaults.horizontalMargin + 6.dp,
                            vertical = 4.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = replyLabel.orEmpty(),
                        color = colors.summary,
                        kind = CouiTextKind.GroupFooter,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val cancelDesc = stringResource(R.string.comments_cancel_reply)
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CouiCapsuleShape)
                            .background(colors.divider.copy(alpha = if (dark) 0.55f else 0.7f))
                            .softClickable(dark = dark, role = Role.Button, onClick = onCancelReply)
                            .semantics { contentDescription = cancelDesc },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = LucideThin.X,
                            contentDescription = null,
                            tint = colors.summary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = showCounter,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom, clip = false),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom, clip = false),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiPageDefaults.horizontalMargin + 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "\u2066$length / $maxLength\u2069",
                        color = if (length > maxLength) colors.accent else colors.summary,
                        kind = CouiTextKind.GroupFooter,
                    )
                }
            }
            CommentInputBar(
                state = state,
                stamp = null,
                emojiMap = emptyMap(),
                enabled = enabled,
                dark = dark,
                backdrop = backdrop,
                placeholder = placeholder,
                pickerOpen = false,
                showPickerButton = false,
                canSend = canSend,
                consumeNavigationBar = imeBottomPx > navBottomPx,
                focusRequester = focus,
                interactionSource = interaction,
                onTapLockedInput = {},
                onClearStamp = {},
                onTogglePicker = {},
                onSubmit = {
                    if (canSend) onSubmit()
                },
            )
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {},
            ) { _, constraints ->
                val imePx = imeInsets.getBottom(this).coerceAtLeast(0)
                layout(constraints.maxWidth, imePx) {}
            }
        }
    }
}

private fun Modifier.blockSurfacePassThrough(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
        }
    }
}
