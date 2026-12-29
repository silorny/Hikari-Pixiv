/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import com.itos.coui.dialog.LoadingDialog
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.MainActivity
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.model.FanboxLinkTarget
import moe.huiguang.pixiv.data.model.parseFanboxUrl
import moe.huiguang.pixiv.data.search.ExternalPixivLinkParser
import moe.huiguang.pixiv.data.search.ExternalPixivTarget
import moe.huiguang.pixiv.data.search.OAuthCallbackResult
import moe.huiguang.pixiv.data.store.ThemeMode
import moe.huiguang.pixiv.design.HikariTheme

/**
 * Entry point for external Pixiv URL clicks (`ACTION_VIEW`) and text selections
 * (`ACTION_PROCESS_TEXT`, "用绘光打开").
 *
 * Resolves direct targets synchronously before setting any Compose tree; only mounts
 * a translucent COUI [LoadingDialog] when resolving `pixiv.me` redirect short links.
 */
open class ExternalLinkActivity : ComponentActivity() {

    private var resolving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        val container = (application as App).container
        val action = incoming?.action
        val settingsState = container.settings.state.value
        if (action == Intent.ACTION_VIEW) {
            ExternalPixivLinkParser.parseOAuthCallback(incoming.dataString)?.let { callback ->
                val hasPendingPkce = container.settings.peekPendingPkceVerifier() != null
                if (!canAcceptOAuthCallback(settingsState.welcomeAccepted, hasPendingPkce)) {
                    Toast.makeText(
                        this,
                        getString(
                            if (!settingsState.welcomeAccepted) R.string.external_link_need_onboarding
                            else R.string.login_missing_verifier,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                    finish()
                    return
                }
                handleOAuthCallback(container, callback)
                return
            }
        }
        if ((action == Intent.ACTION_PROCESS_TEXT && !settingsState.processTextEnabled) ||
            (action == Intent.ACTION_VIEW && !settingsState.externalAppLinksEnabled)
        ) {
            finish()
            return
        }
        if (!settingsState.welcomeAccepted) {
            Toast.makeText(
                this,
                getString(R.string.external_link_need_onboarding),
                Toast.LENGTH_SHORT,
            ).show()
            val main = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(main)
            finish()
            return
        }

        val target = parseIncomingIntent(incoming)
        if (target == null) {
            val fanboxRoute = parseFanboxRouteFromIntent(incoming)
            if (fanboxRoute != null) {
                openResolvedRoute(fanboxRoute)
                return
            }
            if (incoming?.action == Intent.ACTION_VIEW &&
                ExternalPixivLinkParser.isOfficialLandingUrl(incoming.dataString)
            ) {
                val main = Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(main)
                finish()
                return
            }
            Toast.makeText(
                this,
                getString(R.string.external_link_unsupported),
                Toast.LENGTH_SHORT,
            ).show()
            finish()
            return
        }

        if (target is ExternalPixivTarget.ShortLink) {
            resolveShortLink(target.url)
            return
        }

        val route = target.toRoute()
        if (route == null) {
            Toast.makeText(
                this,
                getString(R.string.external_link_unsupported),
                Toast.LENGTH_SHORT,
            ).show()
            finish()
            return
        }

        openResolvedRoute(route)
    }

    private fun parseIncomingIntent(incoming: Intent?): ExternalPixivTarget? {
        if (incoming == null) return null
        return when (incoming.action) {
            Intent.ACTION_VIEW -> {
                ExternalPixivLinkParser.parseUrl(incoming.dataString)
            }

            Intent.ACTION_PROCESS_TEXT -> {
                val selected = incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                    ?: incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ExternalPixivLinkParser.parseSelection(selected)
            }

            else -> null
        }
    }

    private fun parseFanboxRouteFromIntent(incoming: Intent?): Route? {
        if (incoming == null) return null
        val raw = when (incoming.action) {
            Intent.ACTION_VIEW -> incoming.dataString
            Intent.ACTION_PROCESS_TEXT -> incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                ?: incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            else -> null
        } ?: return null
        val direct = parseFanboxUrl(raw)
            ?: FANBOX_URL_TOKEN_REGEX.findAll(raw)
                .mapNotNull { m ->
                    parseFanboxUrl(m.value.trimEnd('.', ',', ';', '!', '?', '"', '\'', ')', ']', '>'))
                }
                .firstOrNull()
            ?: return null
        return when (direct) {
            is FanboxLinkTarget.Creator -> Route.FanboxCreator(direct.creatorId)
            is FanboxLinkTarget.Post -> Route.FanboxPost(direct.postId)
        }
    }

    private fun resolveShortLink(shortUrl: String) {
        val container = (application as App).container
        resolving = true
        setContent {
            val state by container.settings.state.collectAsState()
            val dark = when (state.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            HikariTheme(darkTheme = dark, contourGlow = state.contourGlow, touchHaptics = state.touchHaptics) {
                LoadingDialog(
                    visible = resolving,
                    message = stringResource(R.string.external_link_resolving),
                    onDismissRequest = {
                        resolving = false
                        finish()
                    },
                    dismissOnClickOutside = true,
                )
            }
        }

        lifecycleScope.launch {
            val resolvedUrl = runCatching {
                withTimeoutOrNull(SHORT_LINK_TIMEOUT_MS) {
                    container.api.resolvePixivShortUrl(shortUrl)
                }
            }.getOrNull()

            if (isFinishing || isDestroyed || !resolving) return@launch
            resolving = false

            val resolvedTarget = resolvedUrl?.let(ExternalPixivLinkParser::parseUrl)
            val route = resolvedTarget?.toRoute()
            if (route == null) {
                Toast.makeText(
                    this@ExternalLinkActivity,
                    getString(R.string.external_link_short_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                finish()
            } else {
                openResolvedRoute(route)
            }
        }
    }

    private fun handleOAuthCallback(
        container: moe.huiguang.pixiv.AppContainer,
        callback: OAuthCallbackResult,
    ) {
        container.oauthCallbackRelay.deliver(callback)
        if (container.oauthCallbackRelay.loginScreenActive) {
            val loginIntent = PageActivity.intent(this, Route.Login)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            startActivity(loginIntent)
        } else {
            openResolvedRoute(Route.Login)
        }
        finish()
    }

    private fun openResolvedRoute(route: Route) {
        val mainIntent = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        val pageIntent = PageActivity.intent(this, route)
        startActivities(arrayOf(mainIntent, pageIntent))
        finish()
    }

    private fun ExternalPixivTarget.toRoute(): Route? = when (this) {
        is ExternalPixivTarget.Work -> Route.Detail(kind, id)
        is ExternalPixivTarget.User -> Route.Author(id)
        is ExternalPixivTarget.UserBookmarks -> Route.UserBookmarks(id)
        is ExternalPixivTarget.IllustSeries -> Route.Series("illust", seriesId, "")
        is ExternalPixivTarget.NovelSeries -> Route.Series("novel", seriesId, "")
        is ExternalPixivTarget.Tag -> Route.SearchResults(tag, "tag")
        is ExternalPixivTarget.Pixivision -> Route.Pixivision(id)
        is ExternalPixivTarget.ShortLink -> null
    }

    companion object {
        private const val SHORT_LINK_TIMEOUT_MS = 10_000L
        private val FANBOX_URL_TOKEN_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

        internal fun canAcceptOAuthCallback(
            welcomeAccepted: Boolean,
            hasPendingPkce: Boolean,
        ): Boolean = welcomeAccepted && hasPendingPkce
    }
}

/**
 * Dedicated exported launcher for external HTTP/HTTPS Pixiv links (`autoVerify="true"`).
 * Kept separate from [ExternalLinkActivity] so toggling external web links never disables
 * `pixiv://account/login` OAuth callbacks or `ACTION_PROCESS_TEXT`.
 */
class ExternalWebLinkActivity : ExternalLinkActivity()
