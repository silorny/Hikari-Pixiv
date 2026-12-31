/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import moe.huiguang.pixiv.design.components.movingHeader
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.ShareFormatter
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.components.touchSelection
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.design.shape.g2CornerMask
import moe.huiguang.pixiv.ui.common.LocalShowSecondaryBackButton

private val ShareCardShape = CachedCouiShape(20.dp, 3f)

private data class ShareVariableOption(
    val labelRes: Int,
    val token: String,
)

private val WORK_VARIABLES = listOf(
    ShareVariableOption(R.string.share_var_title, "{title}"),
    ShareVariableOption(R.string.share_var_user_name, "{user_name}"),
    ShareVariableOption(R.string.share_var_user_id, "{user_id}"),
    ShareVariableOption(R.string.share_var_illust_id, "{illust_id}"),
    ShareVariableOption(R.string.share_var_work_url, "{url}"),
    ShareVariableOption(R.string.share_var_tags, "{tags}"),
)

private val AUTHOR_VARIABLES = listOf(
    ShareVariableOption(R.string.share_var_user_name, "{user_name}"),
    ShareVariableOption(R.string.share_var_user_id, "{user_id}"),
    ShareVariableOption(R.string.share_var_author_url, "{url}"),
)

private val TAG_VARIABLES = listOf(
    ShareVariableOption(R.string.share_var_tag, "{tag}"),
    ShareVariableOption(R.string.share_var_translation, "{translation}"),
    ShareVariableOption(R.string.share_var_count, "{count}"),
    ShareVariableOption(R.string.share_var_tag_url, "{url}"),
    ShareVariableOption(R.string.share_var_pixpedia_url, "{pixpedia_url}"),
)

@Composable
fun ShareFormatScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val backdrop = rememberCouiBackdrop()
    // Flat sibling backdrop so ChipTab components never form a cyclic render graph.
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by settings.state.collectAsState()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val defaultWork = stringResource(R.string.share_format_default_work)
    val defaultAuthor = stringResource(R.string.share_format_default_author)

    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val tab = pagerState.targetPage
    var confirmReset by remember { mutableStateOf(false) }

    val initialWork = remember { state.workShareFormat.ifBlank { defaultWork } }
    val initialAuthor = remember { state.authorShareFormat.ifBlank { defaultAuthor } }
    val workState = rememberTextFieldState(
        initialText = initialWork,
        initialSelection = TextRange(initialWork.length),
    )
    val authorState = rememberTextFieldState(
        initialText = initialAuthor,
        initialSelection = TextRange(initialAuthor.length),
    )
    var ignoreWorkSyncText by remember { mutableStateOf<String?>(null) }
    var ignoreAuthorSyncText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(workState) {
        snapshotFlow { workState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { text ->
                if (ignoreWorkSyncText == text) {
                    ignoreWorkSyncText = null
                } else {
                    ignoreWorkSyncText = null
                    settings.setWorkShareFormat(text)
                }
            }
    }
    LaunchedEffect(authorState) {
        snapshotFlow { authorState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { text ->
                if (ignoreAuthorSyncText == text) {
                    ignoreAuthorSyncText = null
                } else {
                    ignoreAuthorSyncText = null
                    settings.setAuthorShareFormat(text)
                }
            }
    }
    val tagState = rememberTextFieldState(initialText = state.tagShareFormat.ifBlank { ShareFormatter.DEFAULT_TAG_TEMPLATE })
    LaunchedEffect(tagState) {
        snapshotFlow { tagState.text.toString() }.drop(1).collect { text ->
            settings.setTagShareFormat(if (text == ShareFormatter.DEFAULT_TAG_TEMPLATE) "" else text)
        }
    }
    val focusRequesters = remember { List(3) { FocusRequester() } }
    val imeInsets = rememberCouiImeInsets()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(imeInsets),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(staticBackdrop)
                .background(colors.background),
        )
        Box(
            Modifier
                .fillMaxSize()
                .couiBackdrop(backdrop)
                .background(colors.background),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val pageScroll = rememberScrollState()
                val pageOverscroll = rememberCouiOverscrollEffect()
                val pageState = listOf(workState, authorState, tagState)[pageIndex]
                val variables = listOf(WORK_VARIABLES, AUTHOR_VARIABLES, TAG_VARIABLES)[pageIndex]
                val previewText = if (pageIndex == 0) {
                    ShareFormatter.formatWork(
                        template = workState.text.toString(),
                        title = ShareFormatter.SAMPLE_TITLE,
                        userName = ShareFormatter.SAMPLE_USER_NAME,
                        userId = ShareFormatter.SAMPLE_USER_ID,
                        illustId = ShareFormatter.SAMPLE_ILLUST_ID,
                        url = ShareFormatter.SAMPLE_WORK_URL,
                        tags = ShareFormatter.SAMPLE_TAGS,
                        fallbackTemplate = "",
                    )
                } else if (pageIndex == 1) {
                    ShareFormatter.formatAuthor(
                        template = authorState.text.toString(),
                        userName = ShareFormatter.SAMPLE_USER_NAME,
                        userId = ShareFormatter.SAMPLE_USER_ID,
                        url = ShareFormatter.SAMPLE_AUTHOR_URL,
                        fallbackTemplate = "",
                    )
                } else {
                    ShareFormatter.formatTag(tagState.text.toString(), "夕焼け", stringResource(R.string.share_tag_sample), 1234)
                }

                fun insertPageVariable(token: String) {
                    pageState.edit {
                        val start = minOf(selection.start, selection.end).coerceIn(0, length)
                        val end = maxOf(selection.start, selection.end).coerceIn(0, length)
                        replace(start, end, token)
                        selection = TextRange(start + token.length)
                    }
                    runCatching { focusRequesters[pageIndex].requestFocus() }
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .couiVerticalScroll(pageScroll, overscrollEffect = pageOverscroll)
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = statusTop + 56.dp + 12.dp,
                            bottom = navBottom + 32.dp,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier
                            .widthIn(max = AdaptiveTokens.ReadableMaxWidth)
                            .fillMaxWidth(),
                    ) {
                        SectionSubtitle(
                        text = stringResource(R.string.share_format_section_edit),
                        color = colors.summary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 128.dp)
                            .background(colors.card, ShareCardShape)
                            .g2CornerMask(ShareCardShape, colors.background),
                    ) {
                        TextField(
                            state = pageState,
                            minLines = 4,
                            maxLines = 8,
                            dark = dark,
                            contentPadding = PaddingValues(16.dp),
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 128.dp)
                                .focusRequester(focusRequesters[pageIndex]),
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    SectionSubtitle(
                        text = stringResource(R.string.share_format_section_vars),
                        color = colors.summary,
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        variables.forEach { option ->
                            TagButton(
                                text = stringResource(option.labelRes),
                                onClick = { insertPageVariable(option.token) },
                                backdrop = staticBackdrop,
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    SectionSubtitle(
                        text = stringResource(R.string.share_format_section_preview),
                        color = colors.summary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .background(colors.card, ShareCardShape)
                            .g2CornerMask(ShareCardShape, colors.background)
                            .padding(16.dp),
                    ) {
                        BasicText(
                            text = previewText,
                            style = TextStyle(
                                color = colors.title,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    }
                }
            }
        }

        ShareFormatTopBar(
            backdrop = backdrop,
            dark = effectDark,
            backgroundColor = colors.background,
            selectedTab = tab,
            onSelectTab = { target ->
                // A drag can interrupt the previous animation after currentPage has rounded
                // to the new target. Always finish the remaining fractional offset.
                scope.launch { pagerState.animateScrollToPage(target) }
            },
            onBack = onBack,
            onRequestReset = { confirmReset = true },
        )
    }

    val dialogMaterial = if (windowBackdrop != null) CouiDialogDefaults.material(dark) else null
    val destructiveColors = CouiDialogDefaults.primaryActionColors(CouiDialogDefaults.colors(dark).destructive)
    Dialog(
        visible = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = stringResource(R.string.share_format_reset_title),
        placement = rememberAdaptiveDialogPlacement(),
        message = stringResource(
            when (tab) {
                0 -> R.string.share_format_reset_work_message
                1 -> R.string.share_format_reset_author_message
                else -> R.string.share_format_reset_tag_message
            },
        ),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.share_format_reset),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                if (tab == 0) {
                    if (workState.text.toString() != defaultWork) {
                        ignoreWorkSyncText = defaultWork
                    }
                    settings.resetWorkShareFormat()
                    workState.setTextAndPlaceCursorAtEnd(defaultWork)
                } else if (tab == 1) {
                    if (authorState.text.toString() != defaultAuthor) {
                        ignoreAuthorSyncText = defaultAuthor
                    }
                    settings.resetAuthorShareFormat()
                    authorState.setTextAndPlaceCursorAtEnd(defaultAuthor)
                } else {
                    settings.setTagShareFormat("")
                    tagState.setTextAndPlaceCursorAtEnd(ShareFormatter.DEFAULT_TAG_TEMPLATE)
                }
                confirmReset = false
                Toast.makeText(context, resources.getString(R.string.share_format_reset_done), Toast.LENGTH_SHORT).show()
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

@Composable
private fun SectionSubtitle(
    text: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = text,
        kind = CouiTextKind.ItemSummary,
        color = color,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ShareFormatTopBar(
    backdrop: CouiBackdrop,
    dark: Boolean,
    backgroundColor: androidx.compose.ui.graphics.Color,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onBack: () -> Unit,
    onRequestReset: () -> Unit,
) {
    val restartIcon = LucideThin.RotateCcw
    TopAppBarSurface(
        modifier = Modifier.movingHeader().fillMaxWidth(),
        backdrop = backdrop,
        backgroundAlpha = 1f,
        gradientColor = backgroundColor,
        dark = dark,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (LocalShowSecondaryBackButton.current) {
                CircleTopBarButton(
                    icon = CouiIcons.Filled.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                    backdrop = backdrop,
                    dark = dark,
                    blurRadius = 20f,
                )
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                SegmentedControl(
                    modifier = Modifier
                        .widthIn(max = AdaptiveTokens.SwitcherMaxWidth)
                        .fillMaxWidth(),
                    labels = listOf(
                        stringResource(R.string.share_format_tab_work),
                        stringResource(R.string.share_format_tab_author),
                    stringResource(R.string.share_format_tab_tag),
                    ),
                    selectedIndex = selectedTab,
                    onSelected = touchSelection(onSelectTab),
                    backdrop = backdrop,
                    dark = dark,
                    enabled = true,
                )
            }
            CircleTopBarButton(
                icon = restartIcon,
                contentDescription = stringResource(R.string.share_format_reset),
                onClick = onRequestReset,
                backdrop = backdrop,
                dark = dark,
                blurRadius = 20f,
            )
        }
    }
}
