/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv

import android.app.Application
import coil3.SingletonImageLoader
import moe.huiguang.pixiv.nav.ExternalLinkIntegration
import moe.huiguang.pixiv.notifications.AppUpdateCheckWorker
import moe.huiguang.pixiv.notifications.PixivNotificationPollWorker
import moe.huiguang.pixiv.ui.settings.cleanupResidualWebViewSessionIfNeeded
import moe.huiguang.pixiv.widget.WidgetRefreshWorker

/** Application entry point: builds the one and only [AppContainer]. */
class App : Application() {

    lateinit var container: AppContainer
        private set

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) container.flushTranslations()
    }

    override fun onCreate() {
        super.onCreate()
        cleanupResidualWebViewSessionIfNeeded(this)
        container = AppContainer(this)
        container.notifications.ensureChannels()
        val settingsState = container.settings.current
        if (settingsState.welcomeAccepted) {
            AppUpdateCheckWorker.syncSchedule(this, settingsState)
            PixivNotificationPollWorker.syncSchedule(this, settingsState)
            WidgetRefreshWorker.syncSchedule(this)
        }
        ExternalLinkIntegration.sync(
            context = this,
            processTextEnabled = settingsState.processTextEnabled,
            externalAppLinksEnabled = settingsState.externalAppLinksEnabled,
        )
        // Coil must fetch through the API client so every image request carries
        // the `Referer: https://www.pixiv.net/` header that i.pximg.net demands.
        SingletonImageLoader.setSafe { container.imageLoader }
    }
}
