/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarDefaults
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.switch.CouiSwitchDefaults
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.ViewerToolbarAction
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.ui.common.LocalShowSecondaryBackButton
import moe.huiguang.pixiv.design.components.GlowSurface
import moe.huiguang.pixiv.design.components.LiquidDockFusion
import moe.huiguang.pixiv.design.components.LiquidDockPanel
import moe.huiguang.pixiv.design.components.LiquidDockSurface
import moe.huiguang.pixiv.design.components.ProceduralAnimeArtwork
import moe.huiguang.pixiv.design.components.artworkDockIsDark
import moe.huiguang.pixiv.design.components.dockButtonLink
import moe.huiguang.pixiv.design.components.dockField
import moe.huiguang.pixiv.design.components.dockRamp
import moe.huiguang.pixiv.design.components.landingProgress
import moe.huiguang.pixiv.design.components.rememberDockTouch
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.rememberWindowWidthTier


private val BarHeight = CouiFloatingToolbarDefaults.height
private val BarEdgeInset = 6.dp
private val BarIconSize = 24.dp
private val SatelliteButtonSize = 48.dp
private val SatelliteButtonGap = 16.dp
private val OrbBaseSize = 48.dp
private val OrbLiftOffsetY = (-18).dp
private val TrayItemWidth = 58.dp
private val TrayItemSpacing = 10.dp
private val TrayHeight = 68.dp

/** Full-screen interactive viewer toolbar customization canvas (fixed bottom-centered layout). */
@Composable
fun ViewerToolbarSettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val state by settings.state.collectAsState()
    val dark = CouiTheme.isDark
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact
    val dialogPlacement = rememberAdaptiveDialogPlacement()

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var editMode by rememberSaveable { mutableStateOf(true) }
    var resetDialogVisible by rememberSaveable { mutableStateOf(false) }

    val dockDark = remember(activeTab) { artworkDockIsDark(if (activeTab == 0) 7 else 21) }
    val colors = CouiPageDefaults.themeColors(dockDark)
    val activeActions = if (activeTab == 0) state.viewerToolbarActions else state.mangaToolbarActions
    val allowedActions = if (activeTab == 0) {
        ViewerToolbarAction.ILLUST_AVAILABLE_ACTIONS
    } else {
        ViewerToolbarAction.MANGA_AVAILABLE_ACTIONS
    }

    val savedOrder = if (activeTab == 0) state.viewerTrayOrder else state.mangaTrayOrder
    val trayOrder = remember(activeActions, allowedActions, savedOrder) {
        ViewerToolbarAction.trayOrder(allowedActions, activeActions, savedOrder)
    }
    fun save(result: DualZoneCommitResult) {
        if (activeTab == 0) settings.setViewerToolbarActions(result.toolbarActions, result.trayActions)
        else settings.setMangaToolbarActions(result.toolbarActions, result.trayActions)
    }

    var dragSession by remember { mutableStateOf<DragSession?>(null) }
    val controls by rememberUpdatedState(
        if (editMode && dragSession == null) DockControls(DualZoneCommitResult(activeActions, trayOrder), dockDark) { save(it) }
        else null,
    )
    val hits = remember { DockHits { controls } }
    val cancelDrag: () -> Unit = { dragSession = null }

    // System back / predictive back closes the edit drawer before leaving the screen.
    BackHandler(enabled = editMode) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        editMode = false
        cancelDrag()
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBottomPx = with(density) { navBottom.toPx() }
    val restBottomMarginPx = with(density) { 16.dp.toPx() }
    val editorGapPx = with(density) { 12.dp.toPx() }
    val fallbackSheetHeightPx = with(density) { 216.dp.toPx() + navBottom.toPx() }
    val barHeightPx = with(density) { BarHeight.toPx() }
    val satelliteSizePx = with(density) { SatelliteButtonSize.toPx() }
    val satelliteGapPx = with(density) { SatelliteButtonGap.toPx() }
    val satelliteHalfPx = satelliteSizePx * 0.5f
    val orbVisualSizePx = with(density) { OrbBaseSize.toPx() }
    val orbRadiusPx = orbVisualSizePx * 0.5f
    val liftTargetYPx = with(density) { OrbLiftOffsetY.toPx() }

    val trayStepPx = with(density) { (TrayItemWidth + TrayItemSpacing).toPx() }
    val canvasBackdrop = rememberCouiBackdrop()

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var sheetSizePx by remember { mutableStateOf(IntSize.Zero) }
    val trayScrollState = rememberScrollState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val direction = if (rtl) -1f else 1f
    val barTouch = rememberDockTouch(dragSession == null, dockDark)
    val buttonSource = remember { MutableInteractionSource() }
    val buttonPressed by buttonSource.collectIsPressedAsState()
    val buttonPull by animateFloatAsState(
        if (buttonPressed) 1f else 0f,
        spring(dampingRatio = 0.9f, stiffness = 460f), label = "dockButtonPull",
    )
    val buttonTouch = rememberDockTouch(dragSession == null, dockDark)
    val deformTx = barTouch.dx
    val deformTy = barTouch.dy
    val deformScaleX = barTouch.sx
    val deformScaleY = barTouch.sy

    // Single-driver progress state controlling drawer translation, toolbar lift, satellite lift,
    // and glass bounds in the same frame.
    val sheetMotion by animateFloatAsState(
        targetValue = if (editMode) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "viewerSheetProgress",
    )

    val sheetProgress = sheetMotion.coerceIn(0f, 1f)
    val liftedSession = dragSession
    val preview = remember(activeActions, trayOrder, liftedSession?.action, liftedSession?.hoverZone, liftedSession?.hoverIndex) {
        liftedSession?.preview() ?: DualZoneCommitResult(activeActions, trayOrder)
    }
    val effectiveToolbarCount = preview.toolbarActions.size
    val effectiveTrayCount = preview.trayActions.size
    val compact = effectiveToolbarCount == ViewerToolbarAction.MAX_ACTIONS
    val slotSpacingDp = if (compact) 2.dp else 4.dp
    val edgeInsetDp = if (effectiveToolbarCount <= 1) 0.dp else BarEdgeInset
    val slotMainSizeDp = with(density) {
        val available = canvasSize.width.toDp() - SatelliteButtonSize - SatelliteButtonGap - edgeInsetDp * 2 - 24.dp
        val preferred = if (compact) 40.dp else 44.dp
        if (canvasSize.width == 0) preferred
        else dockSlotWidth(available.value, effectiveToolbarCount, preferred.value, slotSpacingDp.value).dp
    }
    val slotStepPx = with(density) { (slotMainSizeDp + slotSpacingDp).toPx() }
    val slotMainPx = with(density) { slotMainSizeDp.toPx() }
    val edgeInsetPx = with(density) { edgeInsetDp.toPx() }

    val targetBarWidthDp = when {
        effectiveToolbarCount <= 1 -> BarHeight
        else -> edgeInsetDp * 2 + slotMainSizeDp * effectiveToolbarCount + slotSpacingDp * (effectiveToolbarCount - 1)
    }
    val animatedBarWidthDp by animateDpAsState(
        targetValue = targetBarWidthDp,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "dualZoneBarWidth",
    )
    val barWidthPx = with(density) { animatedBarWidthDp.toPx() }
    val barHalfW = barWidthPx * 0.5f
    val barHalfH = barHeightPx * 0.5f

    val tabLabels = listOf(
        stringResource(R.string.viewer_toolbar_tab_illust),
        stringResource(R.string.viewer_toolbar_tab_manga),
    )

    val liftProgress by animateFloatAsState(
        targetValue = if (liftedSession != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "dockSelection",
    )

    val satTintColor by animateColorAsState(
        targetValue = if (editMode) {
            if (dockDark) Color(0xFF65E794) else Color(0xFF06713C)
        } else {
            CouiTheme.colorSchemeFor(dockDark).accent
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "dockActionColor",
    )

    val canvasDimAlpha by animateFloatAsState(
        targetValue = if (editMode) (if (dark) 0.14f else 0.06f) else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "viewerCanvasDimAlpha",
    )

    val topBarTint = if (dark) Color.White else CouiPresets.Light.onSurface
    val switchColors = CouiSwitchDefaults.colors(CouiTheme.colorSchemeFor(dockDark).controlAccent, dockDark)
    val contentColor = CouiFloatingToolbarDefaults.style(dockDark).contentColor

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .onGloballyPositioned { coords -> rootOrigin = coords.boundsInRoot().topLeft },
    ) {
        val canvasW = canvasSize.width.toFloat()
        val canvasH = canvasSize.height.toFloat()
        val sheetHeightF = if (sheetSizePx.height > 0) sheetSizePx.height.toFloat() else fallbackSheetHeightPx
        val sheetWidthF = if (sheetSizePx.width > 0) sheetSizePx.width.toFloat() else canvasW

        val sheetTopY = computeSheetTopY(canvasH, sheetHeightF, sheetProgress)
        val sheetLeftX = (canvasW - sheetWidthF) * 0.5f
        val pairTotalW = barWidthPx + satelliteGapPx + satelliteSizePx
        val barCenterX = (canvasW - pairTotalW) * 0.5f + barHalfW + deformTx
        val barCenterY = computeBottomDockCenterY(
            canvasHeightPx = canvasH,
            dockHeightPx = barHeightPx,
            navBottomPx = navBottomPx,
            restBottomMarginPx = restBottomMarginPx,
            sheetHeightPx = sheetHeightF,
            sheetGapPx = editorGapPx,
            sheetProgress = sheetProgress,
        ) + deformTy

        val barRectLocal = if (canvasW > 0f && canvasH > 0f && (activeActions.isNotEmpty() || editMode)) {
            Rect(
                left = barCenterX - barHalfW * deformScaleX,
                top = barCenterY - barHalfH * deformScaleY,
                right = barCenterX + barHalfW * deformScaleX,
                bottom = barCenterY + barHalfH * deformScaleY,
            )
        } else {
            Rect.Zero
        }
        val barBoundsRoot = if (barRectLocal.width > 0f) {
            Rect(barRectLocal.topLeft + rootOrigin, barRectLocal.size)
        } else {
            Rect.Zero
        }

        val satCenterX = (canvasW - pairTotalW) * 0.5f + barWidthPx + satelliteGapPx + satelliteHalfPx
        val satCenterY = computeBottomDockCenterY(
            canvasHeightPx = canvasH,
            dockHeightPx = barHeightPx,
            navBottomPx = navBottomPx,
            restBottomMarginPx = restBottomMarginPx,
            sheetHeightPx = sheetHeightF,
            sheetGapPx = editorGapPx,
            sheetProgress = sheetProgress,
        )
        val satCenterLocal = Offset(satCenterX + buttonTouch.dx, satCenterY + buttonTouch.dy)
        val satCenterRoot = satCenterLocal + rootOrigin

        // A translated graphics layer does not guarantee another onGloballyPositioned callback.
        // Drive hit testing from the same sheet progress as the pixels, even during entry.
        val trayViewportRectRoot = with(density) {
            val x = rootOrigin.x + sheetLeftX + 16.dp.toPx()
            val y = rootOrigin.y + sheetTopY + 14.dp.toPx()
            Rect(x, y, x + sheetWidthF - 32.dp.toPx(), y + TrayHeight.toPx())
        }
        val satelliteBounds = Rect(satCenterRoot, satelliteHalfPx)
        fun first(rect: Rect, inset: Float) = if (rtl) rect.right - inset else rect.left + inset
        fun currentDock() = DockLayout(
            bar = DockRow(barBoundsRoot, first(barBoundsRoot, edgeInsetPx + slotMainPx / 2),
                direction * slotStepPx, 0, effectiveToolbarCount),
            tray = DockRow(trayViewportRectRoot,
                first(trayViewportRectRoot, with(density) { TrayItemWidth.toPx() / 2 } - trayScrollState.value),
                direction * trayStepPx, 0, effectiveTrayCount),
            margin = with(density) { 26.dp.toPx() },
        )
        val release = liftedSession?.release
        val target = liftedSession?.takeIf { release != null }?.let { session ->
            val dock = currentDock()
            val row = dock.row(session.hoverZone)
            val center = row.center(session.hoverIndex)
            val y = if (row === dock.tray) row.bounds.top + with(density) { 20.dp.toPx() } else center.y
            Offset(center.x.coerceIn(row.bounds.left, row.bounds.right), y)
        } ?: Offset.Zero
        val landing = landingProgress(release, target, liftedSession?.velocity ?: Offset.Zero, cancelDrag)
        val liftedOrbCenterRoot = when {
            release != null -> release + (target - release) * landing
            liftedSession != null -> liftedSession.center(liftTargetYPx)
            else -> null
        }
        val liftedOrbLocal = liftedOrbCenterRoot?.minus(rootOrigin)
        fun moveTo(point: Offset) {
            val session = dragSession ?: return
            val previous = DualZoneHoverTarget(session.hoverZone, session.hoverIndex)
            val center = session.center(liftTargetYPx, point)
            val next = currentDock().target(center, previous)
            val zone = next?.zone ?: previous.zone
            val size = if (zone == DragZone.TRAY) session.snapshot.trayActions.size else session.snapshot.toolbarActions.size
            val maxIndex = size - if (zone == session.originZone) 1 else 0
            if (session.blockedByLimit(zone) || satelliteBounds.contains(center)) {
                dragSession = session.copy(fingerRoot = point, hoverZone = session.originZone,
                    hoverIndex = session.originIndex, valid = false)
                return
            }
            val index = (next?.index ?: previous.index).coerceIn(0, maxIndex)
            if (zone != previous.zone || index != previous.index) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            dragSession = session.copy(fingerRoot = point, hoverZone = zone, hoverIndex = index,
                valid = next != null)
        }
        val latestMove by rememberUpdatedState<(Offset) -> Unit> { moveTo(it) }
        LaunchedEffect(liftedSession?.action, release) {
            if (release != null) return@LaunchedEffect
            while (true) {
                val current = dragSession ?: break
                val pt = current.center(liftTargetYPx)
                val rect = trayViewportRectRoot
                if (rect.contains(pt)) {
                    val edge = trayStepPx * 0.55f
                    val amount = ((pt.x - rect.right + edge).coerceAtLeast(0f) -
                        (rect.left + edge - pt.x).coerceAtLeast(0f)) * direction * 0.16f
                    if (amount != 0f && trayScrollState.scrollBy(amount) != 0f) {
                        withFrameNanos { }
                        dragSession?.let { latestMove(it.fingerRoot) }
                    }
                }
                delay(16)
            }
        }
        Box(Modifier.fillMaxSize().dockGestures(
            enabled = editMode && !resetDialogVisible && release == null,
            tab = activeTab,
            hits = hits,
            origin = rootOrigin,
            onLift = { hit, point ->
                val list = if (hit.zone == DragZone.TOOLBAR) activeActions else trayOrder
                val index = list.indexOf(hit.action)
                if (index >= 0) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val dock = currentDock()
                    val row = dock.row(hit.zone)
                    val slot = row.center(index)
                    val center = if (row === dock.tray) slot.copy(y = row.bounds.top + with(density) { 20.dp.toPx() }) else slot
                    dragSession = DragSession(hit.action, hit.zone, index, point, originCenter = center,
                        snapshot = DualZoneCommitResult(activeActions, trayOrder))
                }
            },
            onMove = { moveTo(it) },
            onDrop = { velocity ->
                val session = dragSession
                if (session != null && !session.valid && session.blockedByLimit(DragZone.TOOLBAR) &&
                    barBoundsRoot.contains(session.center(liftTargetYPx))
                ) Toast.makeText(context, R.string.viewer_toolbar_full, Toast.LENGTH_SHORT).show()
                if (session != null && session.valid && session.snapshot == DualZoneCommitResult(activeActions, trayOrder)) {
                    val result = session.preview()
                    if (result != session.snapshot) {
                        save(result)
                    }
                }
                if (session != null) {
                    dragSession = session.settle(session.center(liftTargetYPx), velocity)
                }
            },
            onCancel = {
                dragSession?.takeIf { it.release == null }?.let {
                    dragSession = it.settle(it.center(liftTargetYPx), Offset.Zero, cancel = true)
                }
            },
        )) {
            // Layer 1: isolated full-screen artwork backdrop source (never self-sampled).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .couiBackdrop(canvasBackdrop)
                    .background(colors.background),
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { dir * (it / 5) } +
                            scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 1.03f) +
                            fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -dir * (it / 7) } +
                                fadeOut(tween(180)))
                    },
                    label = "viewerCanvasArtwork",
                ) { tab ->
                    ProceduralAnimeArtwork(
                        seed = if (tab == 0) 7 else 21,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (canvasDimAlpha > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = canvasDimAlpha)),
                )
            }

            val buttonPlacement = Modifier
                .align(AbsoluteAlignment.TopLeft)
                .absoluteOffset {
                    IntOffset((satCenterLocal.x - satelliteHalfPx).roundToInt(), (satCenterLocal.y - satelliteHalfPx).roundToInt())
                }
                .size(SatelliteButtonSize)
                .graphicsLayer { scaleX = buttonTouch.sx; scaleY = buttonTouch.sx }
            if (canvasW > 0f && canvasH > 0f) {
                val tray = Rect(sheetLeftX, sheetTopY, sheetLeftX + sheetWidthF, sheetTopY + sheetHeightF)
                val button = Rect(satCenterLocal, satelliteHalfPx * buttonTouch.sx)
                val field = if (liftedOrbLocal != null) {
                    dockField(liftedOrbLocal, orbRadiusPx, barRectLocal, tray,
                        with(density) { CouiSheetDefaults.cornerRadius.toPx() }, button,
                        (1f - dockRamp((landing - 0.58f) / 0.42f)) * liftProgress.coerceIn(0f, 1f))
                } else {
                    val transition = 4f * sheetProgress * (1f - sheetProgress)
                    dockButtonLink(barRectLocal, tray, button, maxOf(buttonPull, transition))
                }
                LiquidDockFusion(canvasBackdrop, dockDark, field) {
                    if (sheetProgress > 0f) {
                        LiquidDockPanel(canvasBackdrop, dockDark, Modifier
                            .align(AbsoluteAlignment.TopLeft)
                            .absoluteOffset { IntOffset(sheetLeftX.roundToInt(), sheetTopY.roundToInt()) }
                            .width(with(density) { sheetWidthF.toDp() })
                            .height(with(density) { sheetHeightF.toDp() } + CouiSheetDefaults.cornerRadius))
                    }
                    LiquidDockSurface(canvasBackdrop, dockDark, barRectLocal, button, Modifier.fillMaxSize())
                    // Keep the preset highlight inside the glass pass so its rim dissolves with the button.
                    Box(buttonPlacement.then(buttonTouch.spotlight))
                }
            }

            // Layer 3: transparent foregrounds cleanly layered above the unified glass surface.
            if (canvasW > 0f && canvasH > 0f) {
                // Dual-zone spring-slot toolbar foreground (stable keys, zero mid-drag flicker).
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset {
                            IntOffset(
                                x = (barCenterX - barHalfW).roundToInt(),
                                y = (barCenterY - barHalfH).roundToInt(),
                            )
                        }
                        .width(animatedBarWidthDp)
                        .height(BarHeight)
                        .graphicsLayer {
                            scaleX = deformScaleX
                            scaleY = deformScaleY
                        }
                        .then(barTouch.input).then(barTouch.spotlight),
                ) {
                    preview.toolbarActions.forEachIndexed { visualIdx, action ->
                        if (action == liftedSession?.action) return@forEachIndexed
                        key(action) {
                            val targetX = edgeInsetPx + visualIdx * slotStepPx
                            val animX by animateFloatAsState(
                                targetValue = targetX,
                                animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
                                label = "toolbarSlotX_${action.name}",
                            )
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(animX.roundToInt(), 0) }
                                    .width(slotMainSizeDp)
                                    .height(BarHeight)
                                    .dockSlot(hits, action, DragZone.TOOLBAR),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = actionIcon(action),
                                    contentDescription = stringResource(actionLabelRes(action)),
                                    tint = contentColor,
                                    modifier = Modifier.size(BarIconSize),
                                )
                            }
                        }
                    }
                }

                // Keep button artwork out of the backdrop.
                val satDesc = stringResource(
                    if (editMode) R.string.viewer_toolbar_done_button_desc
                    else R.string.viewer_toolbar_edit_button_desc,
                )
                val satRotation by animateFloatAsState(
                    targetValue = if (editMode) 0f else -90f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                    label = "satIconRotation",
                )
                Box(
                    modifier = buttonPlacement
                        .then(buttonTouch.input)
                        .clickable(
                            interactionSource = buttonSource,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                val next = !editMode
                                editMode = next
                                if (!next) cancelDrag()
                            },
                        )
                        .semantics { contentDescription = satDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = editMode,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                initialScale = 0.55f,
                            )) togetherWith (fadeOut(tween(120)) + scaleOut(
                                animationSpec = tween(120),
                                targetScale = 0.55f,
                            ))
                        },
                        label = "satIconSwitch",
                    ) { editing ->
                        Icon(
                            imageVector = if (editing) LucideThin.Check else CouiIcons.Outlined.Pen,
                            contentDescription = null,
                            tint = satTintColor,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { rotationZ = if (editing) satRotation else satRotation + 90f },
                        )
                    }
                }
            }

            // Minimal floating top bar (Back, title capsule, Reset).
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (LocalShowSecondaryBackButton.current) {
                    CircleTopBarButton(
                        icon = CouiIcons.Filled.Back,
                        contentDescription = stringResource(R.string.action_back),
                        onClick = touchAction(action = onBack),
                        backdrop = canvasBackdrop,
                        dark = dark,
                    )
                }

                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    GlowSurface(
                        backdrop = canvasBackdrop,
                        dark = dark,
                        modifier = Modifier.height(40.dp),
                        shape = CouiCapsuleShape,
                        cornerWeight = 2f,
                        preset = SpotlightPreset.OpaqueSmall2,
                        whiteMaterial = !dark,
                        interactive = false,
                        foregroundComposition = true,
                    ) {
                        Text(
                            text = stringResource(R.string.viewer_toolbar_title),
                            kind = CouiTextKind.ItemTitle,
                            color = topBarTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                CircleTopBarButton(
                    icon = LucideThin.RotateCcw,
                    contentDescription = stringResource(R.string.viewer_toolbar_reset),
                    onClick = touchAction { resetDialogVisible = true },
                    backdrop = canvasBackdrop,
                    dark = dark,
                )
            }

            // Permanently composed 3-row transparent bottom drawer foreground:
            // Row 1: Unified spring icon tray | Row 2: Illust/Manga | Row 3: Non-immersive switch.
            val drawerA11yModifier = if (editMode) {
                Modifier
            } else {
                Modifier
                    .clearAndSetSemantics {}
                    .focusProperties { canFocus = false }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = CouiSheetDefaults.maxWidth)
                    .fillMaxWidth()
                    .onSizeChanged { sheetSizePx = it }
                    .graphicsLayer {
                        translationY = (1f - sheetProgress) * sheetHeightF
                        alpha = (sheetProgress * 2.2f).coerceIn(0f, 1f)
                    }
                    .then(drawerA11yModifier)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Row 1: Unified spring tray (identical stable-key spring parting engine).
                val trayWidthDp = when {
                    effectiveTrayCount <= 0 -> TrayItemWidth
                    else -> TrayItemWidth * effectiveTrayCount + TrayItemSpacing * (effectiveTrayCount - 1)
                }
                val animatedTrayWidthDp by animateDpAsState(
                    targetValue = trayWidthDp,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                    label = "trayRowWidth",
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrayHeight)
                        .horizontalScroll(trayScrollState, enabled = editMode && dragSession == null),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (effectiveTrayCount == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(TrayHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.viewer_toolbar_pool_empty_hint),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .width(animatedTrayWidthDp)
                                .height(TrayHeight),
                        ) {
                            preview.trayActions.forEachIndexed { visualIdx, action ->
                                if (action == liftedSession?.action) return@forEachIndexed
                                key(action) {
                                    val targetX = visualIdx * trayStepPx
                                    val animX by animateFloatAsState(
                                        targetValue = targetX,
                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
                                        label = "traySlotX_${action.name}",
                                    )
                                    TraySpringActionItem(
                                        action = action,
                                        colors = colors,
                                        modifier = Modifier.offset { IntOffset(animX.roundToInt(), 0) },
                                        hits = hits,
                                    )
                                }
                            }
                        }
                    }
                }

                // Row 2: Illust / Manga segmented control.
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth(),
                    labels = tabLabels,
                    selectedIndex = activeTab,
                    onSelected = touchSelection {
                        if (!editMode) return@touchSelection
                        cancelDrag()
                        activeTab = it
                    },
                    dark = dockDark,
                )

                // Row 3: compact non-immersive toolbar switch.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CouiShape(12.dp, 3f))
                        .clickable(
                            enabled = editMode,
                            role = Role.Switch,
                            onClick = {
                                settings.setViewerToolbarNonImmersive(!state.viewerToolbarNonImmersive)
                            },
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.viewer_toolbar_non_immersive),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        modifier = Modifier.padding(start = 12.dp),
                        checked = state.viewerToolbarNonImmersive,
                        onCheckedChange = if (editMode) settings::setViewerToolbarNonImmersive else null,
                        dark = dockDark,
                        colors = switchColors,
                    )
                }
            }

            // Layer 4: 100% crisp unmasked dragged vector icon drawn strictly above glass.
            if (liftedSession != null && liftedOrbLocal != null && liftedOrbLocal.isFinite) {
                val buttonDistance = (liftedOrbLocal - satCenterLocal).getDistance() / satelliteHalfPx
                val inTray = dockRamp((liftedOrbLocal.y - sheetTopY + orbRadiusPx) / (2f * orbRadiusPx))
                val iconBoxHalfPx = with(density) { 14.dp.toPx() }
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset {
                            IntOffset(
                                x = (liftedOrbLocal.x - iconBoxHalfPx).roundToInt(),
                                y = (liftedOrbLocal.y - iconBoxHalfPx).roundToInt(),
                            )
                        }
                        .size(28.dp)
                        .graphicsLayer {
                            alpha = dockRamp((buttonDistance - 0.45f) / 0.82f)
                            val scale = (1f - inTray / 6f) * (1f + 0.08f * (1f - landing) * liftProgress)
                            scaleX = scale
                            scaleY = scale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = actionIcon(liftedSession.action),
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.lerp(contentColor, colors.title, inTray),
                        modifier = Modifier.size(BarIconSize),
                    )
                }
            }
        }
    }

    Dialog(
        visible = resetDialogVisible,
        onDismissRequest = { resetDialogVisible = false },
        title = stringResource(R.string.viewer_toolbar_reset),
        message = stringResource(R.string.viewer_toolbar_reset_confirm_message),
        placement = dialogPlacement,
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.action_confirm),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                resetDialogVisible = false
                settings.resetViewerToolbarConfig()
                cancelDrag()
                Toast.makeText(
                    context,
                    resources.getString(R.string.viewer_toolbar_reset_done),
                    Toast.LENGTH_SHORT,
                ).show()
            },
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive),
        ),
        dismissAction = CouiDialogAction(
            text = stringResource(R.string.action_cancel),
            onClick = touchAction { resetDialogVisible = false },
            style = CouiDialogActionStyle.Secondary,
        ),
    )
}

@Composable
private fun TraySpringActionItem(
    action: ViewerToolbarAction,
    colors: com.itos.coui.layout.CouiPageColors,
    modifier: Modifier = Modifier,
    hits: DockHits,
) {
    Column(
        modifier = modifier.width(TrayItemWidth).dockSlot(hits, action, DragZone.TRAY),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = actionIcon(action),
                contentDescription = null,
                tint = colors.title,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = stringResource(actionLabelRes(action)),
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun actionIcon(action: ViewerToolbarAction): ImageVector = when (action) {
    ViewerToolbarAction.FAVORITE -> CouiIcons.Outlined.Favorite
    ViewerToolbarAction.DOWNLOAD -> LucideThin.Download
    ViewerToolbarAction.DOWNLOAD_ALL -> LucideThin.Folder
    ViewerToolbarAction.COMMENTS -> LucideThin.MessageCircle
    ViewerToolbarAction.SHARE -> CouiIcons.Outlined.Share
    ViewerToolbarAction.COPY_LINK -> CouiIcons.Outlined.CloudLink
    ViewerToolbarAction.OPEN_BROWSER -> LucideThin.ExternalLink
    ViewerToolbarAction.VIEW_MODE -> CouiIcons.Outlined.LayoutSpliced
    ViewerToolbarAction.CANVAS_BG -> CouiIcons.Outlined.DarkLight
    ViewerToolbarAction.DETAIL -> CouiIcons.Outlined.Info
    ViewerToolbarAction.MANGA_PAGES -> CouiIcons.Filled.Grid
    ViewerToolbarAction.MANGA_SETTINGS -> CouiIcons.Outlined.Setting
}

private fun actionLabelRes(action: ViewerToolbarAction): Int = when (action) {
    ViewerToolbarAction.FAVORITE -> R.string.viewer_toolbar_action_favorite
    ViewerToolbarAction.DOWNLOAD -> R.string.viewer_toolbar_action_download
    ViewerToolbarAction.DOWNLOAD_ALL -> R.string.viewer_toolbar_action_download_all
    ViewerToolbarAction.COMMENTS -> R.string.viewer_toolbar_action_comments
    ViewerToolbarAction.SHARE -> R.string.viewer_toolbar_action_share
    ViewerToolbarAction.COPY_LINK -> R.string.viewer_toolbar_action_copy_link
    ViewerToolbarAction.OPEN_BROWSER -> R.string.viewer_toolbar_action_open_browser
    ViewerToolbarAction.VIEW_MODE -> R.string.viewer_toolbar_action_view_mode
    ViewerToolbarAction.CANVAS_BG -> R.string.viewer_toolbar_action_canvas_bg
    ViewerToolbarAction.DETAIL -> R.string.viewer_toolbar_action_detail
    ViewerToolbarAction.MANGA_PAGES -> R.string.viewer_toolbar_action_manga_pages
    ViewerToolbarAction.MANGA_SETTINGS -> R.string.viewer_toolbar_action_manga_settings
}
