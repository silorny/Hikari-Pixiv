/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.download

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarSurface
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.media.DownloadNameFormatter
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.design.AdaptiveTokens
import moe.huiguang.pixiv.design.components.CircleTopBarButton
import moe.huiguang.pixiv.design.components.TagButton
import moe.huiguang.pixiv.design.components.isDarkBackdrop
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.icons.LucideThin
import moe.huiguang.pixiv.design.shape.CachedCouiShape
import moe.huiguang.pixiv.design.shape.g2CornerMask

private val FormatCardShape = CachedCouiShape(20.dp, 3f)

private data class DownloadVarOption(
    val labelRes: Int,
    val token: String,
)

private val DOWNLOAD_VARIABLES = listOf(
    DownloadVarOption(R.string.download_var_illust_id, "{illust_id}"),
    DownloadVarOption(R.string.download_var_page, "{page}"),
    DownloadVarOption(R.string.share_var_title, "{title}"),
    DownloadVarOption(R.string.share_var_user_id, "{user_id}"),
    DownloadVarOption(R.string.share_var_user_name, "{user_name}"),
)

/** Secondary settings page for customizing downloaded filename format templates. */
@Composable
fun DownloadNameFormatScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val effectDark = isDarkBackdrop(colors.background)
    val backdrop = rememberCouiBackdrop()
    val staticBackdrop = rememberCouiBackdrop()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by settings.state.collectAsState()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scroll = rememberScrollState()
    val overscroll = rememberCouiOverscrollEffect()
    val focusRequester = remember { FocusRequester() }
    var confirmReset by remember { mutableStateOf(false) }

    val defaultTemplate = DownloadNameFormatter.DEFAULT_TEMPLATE
    val initialTemplate = remember { state.downloadNameFormat.ifBlank { defaultTemplate } }
    val templateState = rememberTextFieldState(
        initialText = initialTemplate,
        initialSelection = TextRange(initialTemplate.length),
    )
    var ignoreSyncText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(templateState) {
        snapshotFlow { templateState.text.toString() }
            .drop(1)
            .distinctUntilChanged()
            .collect { text ->
                if (ignoreSyncText == text) {
                    ignoreSyncText = null
                } else {
                    ignoreSyncText = null
                    settings.setDownloadNameFormat(text)
                }
            }
    }

    fun insertVariable(token: String) {
        templateState.edit {
            val start = minOf(selection.start, selection.end).coerceIn(0, length)
            val end = maxOf(selection.start, selection.end).coerceIn(0, length)
            replace(start, end, token)
            selection = TextRange(start + token.length)
        }
        runCatching { focusRequester.requestFocus() }
    }

    val previewName = DownloadNameFormatter.formatFileName(
        template = templateState.text.toString(),
        workId = DownloadNameFormatter.SAMPLE_WORK_ID,
        pageIndex = DownloadNameFormatter.SAMPLE_PAGE,
        title = DownloadNameFormatter.SAMPLE_TITLE,
        userId = DownloadNameFormatter.SAMPLE_USER_ID,
        userName = DownloadNameFormatter.SAMPLE_USER_NAME,
        extension = "jpg",
    )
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
            Column(
                Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scroll, overscrollEffect = overscroll)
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
                    Text(
                        text = stringResource(R.string.share_format_section_edit),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 128.dp)
                            .background(colors.card, FormatCardShape)
                            .g2CornerMask(FormatCardShape, colors.background),
                    ) {
                        TextField(
                            state = templateState,
                            minLines = 4,
                            maxLines = 8,
                            dark = dark,
                            contentPadding = PaddingValues(16.dp),
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 128.dp)
                                .focusRequester(focusRequester),
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.share_format_section_vars),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DOWNLOAD_VARIABLES.forEach { option ->
                            TagButton(
                                text = stringResource(option.labelRes),
                                onClick = { insertVariable(option.token) },
                                backdrop = staticBackdrop,
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.share_format_section_preview),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp)
                            .background(colors.card, FormatCardShape)
                            .g2CornerMask(FormatCardShape, colors.background)
                            .padding(16.dp),
                    ) {
                        BasicText(
                            text = previewName,
                            style = TextStyle(
                                color = colors.title,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        DownloadNameFormatTopBar(
            backdrop = backdrop,
            dark = effectDark,
            backgroundColor = colors.background,
            titleColor = colors.title,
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
        message = stringResource(R.string.download_name_format_reset_message),
        placement = rememberAdaptiveDialogPlacement(),
        material = dialogMaterial,
        backdrop = windowBackdrop,
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.share_format_reset),
            onClick = touchAction(HapticFeedbackType.Confirm) {
                if (templateState.text.toString() != defaultTemplate) {
                    ignoreSyncText = defaultTemplate
                }
                settings.resetDownloadNameFormat()
                templateState.setTextAndPlaceCursorAtEnd(defaultTemplate)
                confirmReset = false
                Toast.makeText(
                    context,
                    resources.getString(R.string.share_format_reset_done),
                    Toast.LENGTH_SHORT,
                ).show()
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
private fun DownloadNameFormatTopBar(
    backdrop: CouiBackdrop,
    dark: Boolean,
    backgroundColor: androidx.compose.ui.graphics.Color,
    titleColor: androidx.compose.ui.graphics.Color,
    onBack: () -> Unit,
    onRequestReset: () -> Unit,
) {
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
            CircleTopBarButton(
                icon = CouiIcons.Filled.Back,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
                backdrop = backdrop,
                dark = dark,
                blurRadius = 20f,
            )
            Text(
                text = stringResource(R.string.download_name_format_title),
                kind = CouiTextKind.TopBar,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CircleTopBarButton(
                icon = LucideThin.RotateCcw,
                contentDescription = stringResource(R.string.share_format_reset),
                onClick = onRequestReset,
                backdrop = backdrop,
                dark = dark,
                blurRadius = 20f,
            )
        }
    }
}
