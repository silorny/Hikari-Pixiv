/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.net.TagNameSuggestion
import moe.huiguang.pixiv.data.net.TranslationConfig
import moe.huiguang.pixiv.data.net.TranslationService
import moe.huiguang.pixiv.data.store.TagNameEdits
import moe.huiguang.pixiv.design.WindowWidthTier
import moe.huiguang.pixiv.design.rememberAdaptiveDialogPlacement
import moe.huiguang.pixiv.design.components.softClickable
import moe.huiguang.pixiv.design.components.touchAction
import moe.huiguang.pixiv.design.rememberWindowWidthTier

@Composable
internal fun TagNameEditor(
    visible: Boolean,
    tag: String,
    target: String,
    currentName: String,
    edited: Boolean,
    service: TranslationService,
    config: TranslationConfig?,
    abstract: String,
    dismiss: () -> Unit,
) {
    var draft by remember(tag, target) { mutableStateOf(currentName) }
    var searching by remember(tag, target) { mutableStateOf(false) }
    var useEntities by remember(tag, target) { mutableStateOf(false) }
    var failed by remember(tag, target) { mutableStateOf(false) }
    var candidate by remember(tag, target) { mutableStateOf<TagNameSuggestion?>(null) }
    var confirmSourceVisible by remember(tag, target) { mutableStateOf(false) }
    var pendingSourceUrl by remember(tag, target) { mutableStateOf("") }
    val locale = LocalLocale.current.platformLocale.toLanguageTag()
    val context = LocalContext.current
    val resources = LocalResources.current
    val colors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val ready = config?.isCustomLlmReady == true
    LaunchedEffect(visible, tag, target) {
        if (visible) {
            draft = currentName
            searching = false
            useEntities = false
            failed = false
            candidate = null
            confirmSourceVisible = false
            pendingSourceUrl = ""
        } else {
            searching = false
            confirmSourceVisible = false
        }
    }
    LaunchedEffect(visible, tag, target, searching) {
        if (!visible || !searching) return@LaunchedEffect
        try {
            candidate = if (useEntities) {
                service.lookupTagEntity(tag, target, config, abstract)
            } else {
                service.searchTagName(tag, requireNotNull(config), locale)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            searching = false
        }
    }
    val backdrop = rememberCouiWindowBackdrop()
    val large = rememberWindowWidthTier() != WindowWidthTier.Compact
    val material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
        CouiDialogDefaults.material(CouiTheme.isDark)
    } else null
    val cancel = CouiDialogAction(text = stringResource(R.string.action_cancel), onClick = touchAction(action = dismiss))
    val save = CouiDialogAction(
        text = stringResource(R.string.tag_save_name),
        enabled = draft.isNotBlank() && draft.trim() != currentName && !draft.trim().equals(tag, true),
        style = CouiDialogActionStyle.Primary,
        onClick = touchAction(HapticFeedbackType.Confirm) {
            service.tagEdits.save(tag, target, draft)
            dismiss()
        },
    )
    @Composable
    fun lookupAction(entities: Boolean): CouiDialogAction {
        val label = when {
            searching && useEntities == entities -> R.string.tag_searching_name
            entities -> R.string.tag_entity_lookup
            else -> R.string.tag_search_name
        }
        return CouiDialogAction(
            text = stringResource(label),
            enabled = (entities || ready) && !searching,
            onClick = touchAction {
                candidate = null
                failed = false
                useEntities = entities
                searching = true
            },
        )
    }
    val search = lookupAction(false)
    val entitySearch = lookupAction(true)
    val restore = CouiDialogAction(
        text = stringResource(R.string.tag_restore_name),
        onClick = touchAction {
            service.tagEdits.save(tag, target, null)
            dismiss()
        },
    )
    Dialog(
        visible = visible,
        onDismissRequest = dismiss,
        title = stringResource(R.string.tag_edit_name),
        message = "#$tag\n${resolvedTranslationTargetLabel(target)}",
        backdrop = backdrop,
        material = material,
        placement = rememberAdaptiveDialogPlacement(),
        actionRows = buildList {
            if (config?.isEnabled == true) {
                add(listOf(search))
                add(listOf(entitySearch))
            }
            if (edited) add(listOf(restore))
            add(listOf(cancel, save))
        },
    ) {
        UnderlinedTextField(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CouiDialogDefaults.contentPadding),
            value = draft,
            onValueChange = { value ->
                if (value.length <= TagNameEdits.MAX_LENGTH && value.none { it.isISOControl() }) draft = value
            },
            contentPadding = PaddingValues(top = 10.dp, bottom = 18.dp),
        )
        val inset = Modifier.padding(horizontal = CouiDialogDefaults.contentPadding)
        if ((!ready || failed) && candidate == null && !searching) {
            val hint = when {
                failed && useEntities -> R.string.tag_entity_missing
                failed -> R.string.tag_search_failed
                else -> R.string.tag_no_model
            }
            Text(
                text = stringResource(hint),
                kind = CouiTextKind.GroupFooter,
                color = colors.summary,
                modifier = inset.padding(bottom = 12.dp),
            )
        }
        candidate?.let { result ->
            Text(
                text = result.name,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
                modifier = inset,
            )
            Text(
                text = "${stringResource(R.string.tag_name_source)} · ${result.sourceHost}",
                kind = CouiTextKind.GroupFooter,
                color = colors.accent,
                modifier = inset.softClickable(role = Role.Button) {
                    pendingSourceUrl = result.sourceUrl
                    confirmSourceVisible = true
                }
                    .padding(vertical = 8.dp),
            )
            if (draft != result.name) {
                Text(
                    text = stringResource(R.string.tag_use_name),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.accent,
                    modifier = inset.softClickable(role = Role.Button) { draft = result.name }.padding(vertical = 10.dp),
                )
            }
        }
    }
    ExternalLinkConfirmDialog(
        visible = confirmSourceVisible,
        url = pendingSourceUrl,
        dark = dark,
        colors = colors,
        material = material,
        backdrop = backdrop,
        onDismiss = { confirmSourceVisible = false },
        onCopyUrl = {
            copyPlainText(
                context = context,
                label = "tag_source_link",
                text = pendingSourceUrl,
                toastMessage = resources.getString(R.string.detail_link_copied),
            )
            confirmSourceVisible = false
        },
        onOpenUrl = {
            val url = pendingSourceUrl
            confirmSourceVisible = false
            openExternalUrl(context, url)
        },
    )
}
