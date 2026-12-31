/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import moe.huiguang.pixiv.ui.AppRoot

/** One-shot navigation directive passed into [MainActivity] from widgets or shortcuts. */
data class MainLaunchDirective(
    val tab: Int,
    val homeSection: Int? = null,
    val focusSearch: Boolean = false,
    val nonce: Long = SystemClock.elapsedRealtimeNanos(),
)

/**
 * The tab shell. Everything pushed on top of a tab is a real [PageActivity],
 * so this Activity never owns a back stack.
 */
class MainActivity : HikariActivity() {

    private var pendingDirective by mutableStateOf<MainLaunchDirective?>(null)

    override fun shouldFinishEarlyOnCreate(): Boolean =
        !isTaskRoot &&
            intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true &&
            intent?.action == Intent.ACTION_MAIN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingDirective = extractDirective(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDirective(intent)?.let { pendingDirective = it }
    }

    @Composable
    override fun Page() {
        AppRoot(
            container = (application as App).container,
            launchDirective = pendingDirective,
            onLaunchDirectiveConsumed = { consumed ->
                if (pendingDirective?.nonce == consumed.nonce) {
                    pendingDirective = null
                }
            },
        )
    }

    private fun extractDirective(intent: Intent?): MainLaunchDirective? {
        if (intent == null || !intent.hasExtra(EXTRA_TAB)) return null
        val tab = intent.getIntExtra(EXTRA_TAB, TAB_HOME).coerceIn(TAB_HOME, TAB_PROFILE)
        val homeSection = if (intent.hasExtra(EXTRA_HOME_SECTION)) {
            intent.getIntExtra(EXTRA_HOME_SECTION, 0).coerceIn(0, 2)
        } else {
            null
        }
        val focusSearch = intent.getBooleanExtra(EXTRA_FOCUS_SEARCH, false)
        return MainLaunchDirective(
            tab = tab,
            homeSection = homeSection,
            focusSearch = focusSearch,
        )
    }

    companion object {
        const val TAB_HOME = 0
        const val TAB_SEARCH = 1
        const val TAB_PROFILE = 2

        private const val EXTRA_TAB = "moe.huiguang.pixiv.EXTRA_TAB"
        private const val EXTRA_HOME_SECTION = "moe.huiguang.pixiv.EXTRA_HOME_SECTION"
        private const val EXTRA_FOCUS_SEARCH = "moe.huiguang.pixiv.EXTRA_FOCUS_SEARCH"

        fun launchIntent(
            context: Context,
            tab: Int,
            homeSection: Int? = null,
            focusSearch: Boolean = false,
        ): Intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_TAB, tab)
            if (homeSection != null) putExtra(EXTRA_HOME_SECTION, homeSection)
            if (focusSearch) putExtra(EXTRA_FOCUS_SEARCH, true)
        }
    }
}
