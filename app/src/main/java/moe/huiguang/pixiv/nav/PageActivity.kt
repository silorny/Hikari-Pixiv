/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import coil3.memory.MemoryCache
import moe.huiguang.pixiv.App
import moe.huiguang.pixiv.HikariActivity
import moe.huiguang.pixiv.ui.PageContent

/**
 * Hosts every secondary page, exactly like the COUI demo's
 * `DemoSecondaryActivity`: the page identity travels in an Intent extra, the
 * page itself is the Activity body, and `finish()` is the back action.
 *
 * The Activity stack is the back stack. Nothing here intercepts back, so the
 * ROM plays its predictive back animation when the gesture starts.
 */
class PageActivity : HikariActivity() {

    private var route: Route? = null
    internal var coverPreviewKey: MemoryCache.Key? = null
        private set
    internal var visibleViewerPage: Int? = null
        private set
    internal var viewerVisualReady: Boolean = true
        private set

    private var settledViewerPage: Int? = null

    private fun matchesViewer(workId: String): Boolean = when (val current = route) {
        is Route.Viewer -> current.illustId == workId
        is Route.NovelImageViewer -> "novel_${current.novelId}" == workId
        else -> false
    }

    internal fun reportViewerPage(workId: String, page: Int, settled: Boolean) {
        if (!matchesViewer(workId)) return
        visibleViewerPage = page
        if (settled && settledViewerPage != page) {
            settledViewerPage = page
            ArtworkWindowTransition.viewerPageChanged(this, page)
        }
    }

    internal fun reportViewerVisualReady(workId: String, ready: Boolean) {
        if (!matchesViewer(workId)) return
        viewerVisualReady = ready
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val decoded = RouteCodec.decode(intent.getStringExtra(EXTRA_ROUTE).orEmpty())
        if (decoded == null || !Route.isPage(decoded)) {
            super.onCreate(savedInstanceState)
            finish()
            return
        }
        route = decoded
        coverPreviewKey = (application as App).container.pendingCover.take(decoded, SystemClock.elapsedRealtime())
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun Page() {
        val current = route ?: return
        PageContent(
            container = (application as App).container,
            route = current,
            onOpen = { next -> open(this, next) },
            onBack = { finish() },
        )
    }

    override fun finish() {
        if (!isFinishing) ArtworkWindowTransition.beforeFinish(this)
        super.finish()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) ArtworkWindowTransition.release(this)
        super.onDestroy()
    }

    companion object {

        private const val EXTRA_ROUTE = "moe.huiguang.pixiv.ROUTE"

        /** Builds an [Intent] targeting [PageActivity] for the given page [route]. */
        fun intent(context: Context, route: Route): Intent {
            require(Route.isPage(route)) { "tab routes belong to MainActivity: $route" }
            return Intent(context, PageActivity::class.java)
                .putExtra(EXTRA_ROUTE, RouteCodec.encode(route))
        }

        /** Starts [route] as a new Activity in the current task. */
        fun open(context: Context, route: Route) {
            val intent = intent(context, route)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val onboarding = route is Route.DevMockPage && route.page == "onboarding"
            if (!onboarding && context is HikariActivity && context.motionEnabled && context.artworkMotion.supported) {
                val motion = context.artworkMotion
                val source = motion.source
                motion.source = null
                motion.open(context, route, source) { context.startActivity(intent) }
            } else {
                context.startActivity(intent)
            }
        }
    }
}
