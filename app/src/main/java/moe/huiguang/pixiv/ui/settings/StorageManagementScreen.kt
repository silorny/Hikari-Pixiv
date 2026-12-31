/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.components.ArcLoadingSpinner
import moe.huiguang.pixiv.design.components.NextChevron
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberWindowWidthTier
import moe.huiguang.pixiv.storage.StorageCategoryKind
import moe.huiguang.pixiv.storage.StorageUsageInspector
import moe.huiguang.pixiv.storage.StorageUsageSnapshot
import moe.huiguang.pixiv.storage.formatStorageBytes
import moe.huiguang.pixiv.ui.common.SecondaryTopBar

private val StorageBarShape = CouiShape(10.dp, 3f)

/**
 * Storage Management screen displaying accurate, mutually-exclusive cache distribution
 * with a stacked segmented bar, per-category inspection/cleaning, and a floating primary Clean button.
 */
@Composable
fun StorageManagementScreen(
    inspector: StorageUsageInspector,
    onBack: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val bodyBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val overscroll = rememberCouiOverscrollEffect()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val isLargeScreen = rememberWindowWidthTier() != WindowWidthTier.Compact

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var snapshot by remember { mutableStateOf<StorageUsageSnapshot?>(null) }
    var busy by remember { mutableStateOf(false) }

    var confirmCleanAllVisible by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var infoDialogVisible by rememberSaveable { mutableStateOf(false) }
    val selectedCategory = selectedCategoryName?.let { name ->
        StorageCategoryKind.entries.firstOrNull { it.name == name }
    }

    LaunchedEffect(inspector) {
        snapshot = inspector.inspect()
    }

    val totalBytes = snapshot?.totalBytes ?: 0L
    val releasableBytes = snapshot?.releasableBytes ?: 0L
    val cacheKinds = remember {
        listOf(
            StorageCategoryKind.IMAGE_CACHE,
            StorageCategoryKind.FEED_AND_MEMORY_CACHE,
            StorageCategoryKind.UPDATE_PACKAGES,
            StorageCategoryKind.OTHER_TEMP_CACHE,
        )
    }
    val appDataKinds = remember {
        listOf(
            StorageCategoryKind.TRANSLATION_CACHE,
            StorageCategoryKind.OFFLINE_METADATA,
            StorageCategoryKind.APP_DATA_SYSTEM,
        )
    }

    val barProgress by animateFloatAsState(
        targetValue = if (snapshot != null && totalBytes > 0L) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f),
        label = "storageBarReveal",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(bodyBackdrop)
                .background(colors.background),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
                    .padding(top = statusTop + 56.dp + 12.dp, bottom = navBottom + 108.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                        .fillMaxWidth(),
                ) {
                    // Hero total readout + segmented distribution bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText(
                                text = if (snapshot == null) "--" else formatStorageBytes(totalBytes),
                                style = androidx.compose.ui.text.TextStyle(
                                    color = colors.title,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                            Text(
                                text = if (snapshot == null) {
                                    stringResource(R.string.storage_scanning)
                                } else {
                                    "| ${stringResource(R.string.storage_releasable_fmt, formatStorageBytes(releasableBytes))}"
                                },
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                                modifier = Modifier.padding(bottom = 5.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Segmented stacked bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .clip(StorageBarShape)
                                .background(if (dark) Color(0xFF232428) else Color(0xFFE2E4E8)),
                        ) {
                            val activeSegments = snapshot?.categories
                                ?.filter { it.sizeBytes > 0L }
                                .orEmpty()
                            if (activeSegments.isNotEmpty() && totalBytes > 0L && barProgress > 0.01f) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth(barProgress)
                                        .fillMaxHeight(),
                                ) {
                                    activeSegments.forEach { seg ->
                                        val weight = (seg.sizeBytes.toFloat() / totalBytes.toFloat())
                                            .coerceAtLeast(0.018f)
                                        Box(
                                            modifier = Modifier
                                                .weight(weight)
                                                .fillMaxHeight()
                                                .background(Color(seg.kind.colorHex)),
                                        )
                                    }
                                }
                            } else if (snapshot == null) {
                                Box(
                                    Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ArcLoadingSpinner(
                                        color = colors.accent.copy(alpha = 0.7f),
                                        size = 14.dp,
                                        strokeWidth = 1.8.dp,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Releasable caches
                    Group(title = stringResource(R.string.storage_group_caches)) {
                        cacheKinds.forEachIndexed { idx, kind ->
                            if (idx > 0) Divider(startIndent = 38.dp)
                            val usage = snapshot?.usageOf(kind)
                            val topExtra = if (idx == 0) 2.dp else 0.dp
                            val bottomExtra = if (idx == cacheKinds.lastIndex) 2.dp else 0.dp
                            StorageCategoryRow(
                                kind = kind,
                                sizeText = if (usage == null) "--" else formatStorageBytes(usage.sizeBytes),
                                interactive = !busy && (usage?.sizeBytes ?: 0L) > 0L,
                                showChevron = true,
                                topExtra = topExtra,
                                bottomExtra = bottomExtra,
                                onClick = { selectedCategoryName = kind.name },
                            )
                        }
                    }

                    // App & protected user data
                    Group(title = stringResource(R.string.storage_group_app_data)) {
                        appDataKinds.forEachIndexed { idx, kind ->
                            if (idx > 0) Divider(startIndent = 38.dp)
                            val usage = snapshot?.usageOf(kind)
                            val topExtra = if (idx == 0) 2.dp else 0.dp
                            val bottomExtra = if (idx == appDataKinds.lastIndex) 2.dp else 0.dp
                            StorageCategoryRow(
                                kind = kind,
                                sizeText = if (usage == null) "--" else formatStorageBytes(usage.sizeBytes),
                                interactive = !busy,
                                showChevron = !kind.isUserProtected,
                                showInfo = kind.isUserProtected,
                                topExtra = topExtra,
                                bottomExtra = bottomExtra,
                                onClick = {
                                    if (kind.isUserProtected) {
                                        infoDialogVisible = true
                                    } else if ((usage?.sizeBytes ?: 0L) > 0L) {
                                        selectedCategoryName = kind.name
                                    }
                                },
                            )
                        }
                    }

                    Group(title = stringResource(R.string.storage_group_recommend)) {
                        val canClean = !busy && releasableBytes > 0L
                        Item(
                            enabled = canClean,
                            onClick = touchAction { if (canClean) confirmCleanAllVisible = true },
                            title = {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.storage_optimize_title),
                                        kind = CouiTextKind.ItemTitle,
                                        color = if (canClean) colors.title else colors.disabled,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    if (canClean) {
                                        Text(
                                            text = formatStorageBytes(releasableBytes),
                                            kind = CouiTextKind.ItemValue,
                                            color = colors.accent,
                                        )
                                        NextChevron()
                                    }
                                }
                            },
                            summary = {
                                val message = when {
                                    snapshot == null -> R.string.storage_scanning
                                    busy -> R.string.storage_cleaning
                                    canClean -> R.string.storage_optimize_summary
                                    else -> R.string.storage_optimize_clean
                                }
                                Text(
                                    text = stringResource(message),
                                    kind = CouiTextKind.ItemSummary,
                                    color = if (canClean) colors.summary else colors.disabled,
                                )
                            },
                        )
                    }
                }
            }
        }

        SecondaryTopBar(
            title = stringResource(R.string.storage_title),
            backdrop = bodyBackdrop,
            onBack = onBack,
        )

        // Floating primary clean button (sibling of bodyBackdrop, never self-sampled)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = navBottom + 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                modifier = Modifier
                    .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                    .fillMaxWidth()
                    .height(48.dp),
                onClick = touchAction(HapticFeedbackType.Confirm) { confirmCleanAllVisible = true },
                enabled = !busy && releasableBytes > 0L,
                backdrop = bodyBackdrop,
                style = CouiButtonStyle.Primary,
            ) {
                Text(
                    text = if (busy) {
                        stringResource(R.string.storage_cleaning)
                    } else {
                        stringResource(R.string.storage_action_clean)
                    },
                    kind = CouiTextKind.Button,
                    maxLines = 1,
                )
            }
        }

        val dialogMaterial = if (CouiDialogDefaults.isMaterialSupported() && windowBackdrop != null) {
            CouiDialogDefaults.material(dark)
        } else {
            null
        }
        val destructiveColors = CouiDialogDefaults.primaryActionColors(
            CouiDialogDefaults.colors(dark).destructive,
        )

        Dialog(
            visible = confirmCleanAllVisible,
            onDismissRequest = { confirmCleanAllVisible = false },
            title = stringResource(R.string.storage_clean_all_title),
            message = stringResource(
                R.string.storage_clean_all_message,
                formatStorageBytes(releasableBytes),
            ),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.storage_action_clean),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    confirmCleanAllVisible = false
                    busy = true
                    val freed = releasableBytes
                    scope.launch {
                        snapshot = inspector.clearAllReleasable()
                        busy = false
                        Toast.makeText(
                            context,
                            resources.getString(R.string.storage_cleaned_toast, formatStorageBytes(freed)),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { confirmCleanAllVisible = false },
            ),
        )

        val modalKind = selectedCategory ?: StorageCategoryKind.IMAGE_CACHE
        val modalUsage = snapshot?.usageOf(modalKind)
        Dialog(
            visible = selectedCategory != null,
            onDismissRequest = { selectedCategoryName = null },
            title = stringResource(categoryLabelRes(modalKind)),
            message = stringResource(
                categoryDescRes(modalKind),
                formatStorageBytes(modalUsage?.sizeBytes ?: 0L),
                modalUsage?.itemCount ?: 0,
            ),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.storage_action_clean),
                onClick = touchAction(HapticFeedbackType.Confirm) {
                    val target = selectedCategory ?: return@touchAction
                    val freed = snapshot?.usageOf(target)?.sizeBytes ?: 0L
                    selectedCategoryName = null
                    busy = true
                    scope.launch {
                        snapshot = inspector.clearCategory(target)
                        busy = false
                        Toast.makeText(
                            context,
                            resources.getString(R.string.storage_cleaned_toast, formatStorageBytes(freed)),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                style = CouiDialogActionStyle.Primary,
                colors = destructiveColors,
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = touchAction { selectedCategoryName = null },
            ),
        )

        Dialog(
            visible = infoDialogVisible,
            onDismissRequest = { infoDialogVisible = false },
            title = stringResource(R.string.storage_cat_system),
            message = stringResource(R.string.storage_cat_system_info),
            placement = rememberAdaptiveDialogPlacement(),
            material = dialogMaterial,
            backdrop = windowBackdrop,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.action_confirm),
                onClick = touchAction(HapticFeedbackType.Confirm) { infoDialogVisible = false },
                style = CouiDialogActionStyle.Primary,
            ),
        )
    }
}

@Composable
private fun StorageCategoryRow(
    kind: StorageCategoryKind,
    sizeText: String,
    interactive: Boolean,
    showChevron: Boolean,
    showInfo: Boolean = false,
    topExtra: androidx.compose.ui.unit.Dp = 0.dp,
    bottomExtra: androidx.compose.ui.unit.Dp = 0.dp,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Item(
        modifier = Modifier.defaultMinSize(
            minHeight = CouiPageDefaults.rowMinHeight + topExtra + bottomExtra,
        ),
        enabled = interactive,
        onClick = touchAction(action = onClick),
        contentPadding = PaddingValues(
            start = CouiPageDefaults.rowPadding,
            end = CouiPageDefaults.rowPadding,
            top = CouiPageDefaults.contentPadding + topExtra,
            bottom = CouiPageDefaults.contentPadding + bottomExtra,
        ),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(kind.colorHex)),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(categoryLabelRes(kind)),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showInfo) {
                    Spacer(Modifier.width(6.dp))
                    Image(
                        imageVector = CouiIcons.Outlined.Info,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.summary),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = sizeText,
                    kind = CouiTextKind.ItemValue,
                    color = colors.summary,
                    maxLines = 1,
                )
                if (showChevron) {
                    NextChevron()
                }
            }
        },
    )
}

private fun categoryLabelRes(kind: StorageCategoryKind): Int = when (kind) {
    StorageCategoryKind.IMAGE_CACHE -> R.string.storage_cat_image
    StorageCategoryKind.TRANSLATION_CACHE -> R.string.storage_cat_translation
    StorageCategoryKind.FEED_AND_MEMORY_CACHE -> R.string.storage_cat_feed_memory
    StorageCategoryKind.UPDATE_PACKAGES -> R.string.storage_cat_updates
    StorageCategoryKind.OTHER_TEMP_CACHE -> R.string.storage_cat_other_cache
    StorageCategoryKind.OFFLINE_METADATA -> R.string.storage_cat_offline_meta
    StorageCategoryKind.APP_DATA_SYSTEM -> R.string.storage_cat_system
}

private fun categoryDescRes(kind: StorageCategoryKind): Int = when (kind) {
    StorageCategoryKind.IMAGE_CACHE -> R.string.storage_cat_image_desc
    StorageCategoryKind.TRANSLATION_CACHE -> R.string.storage_cat_translation_desc
    StorageCategoryKind.FEED_AND_MEMORY_CACHE -> R.string.storage_cat_feed_memory_desc
    StorageCategoryKind.UPDATE_PACKAGES -> R.string.storage_cat_updates_desc
    StorageCategoryKind.OTHER_TEMP_CACHE -> R.string.storage_cat_other_cache_desc
    StorageCategoryKind.OFFLINE_METADATA -> R.string.storage_cat_offline_meta_desc
    StorageCategoryKind.APP_DATA_SYSTEM -> R.string.storage_cat_system_info
}
