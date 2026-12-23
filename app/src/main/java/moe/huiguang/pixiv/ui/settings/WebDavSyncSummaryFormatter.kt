/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.ui.settings

import android.content.res.Resources
import moe.huiguang.pixiv.R
import moe.huiguang.pixiv.data.sync.WebDavSyncSummary

internal fun Resources.formatWebDavSyncSummary(rawSummary: String, compact: Boolean): String {
    if (rawSummary.isBlank()) {
        return if (compact) getString(R.string.webdav_entry_configured) else ""
    }
    return when (val parsed = WebDavSyncSummary.parse(rawSummary)) {
        is WebDavSyncSummary.Synced -> when {
            compact && parsed.moduleCount > 0 && parsed.encryptedCount == parsed.moduleCount ->
                getString(R.string.webdav_synced_encrypted, parsed.moduleCount)
            compact && parsed.encryptedCount == 0 ->
                getString(R.string.webdav_synced_count, parsed.moduleCount)
            else ->
                getString(R.string.webdav_sync_success_fmt, parsed.moduleCount, parsed.encryptedCount)
        }
        is WebDavSyncSummary.Restored ->
            getString(R.string.webdav_restore_success, parsed.moduleCount)
        null -> rawSummary
    }
}
