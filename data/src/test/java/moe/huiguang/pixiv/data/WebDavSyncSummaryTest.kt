/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.sync.WebDavSyncSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebDavSyncSummaryTest {

    @Test
    fun `canonical encode and parse round-trip sync and restore`() {
        val cases = listOf(
            WebDavSyncSummary.Synced(0, 0) to "sync:0:0",
            WebDavSyncSummary.Synced(8, 0) to "sync:8:0",
            WebDavSyncSummary.Synced(8, 1) to "sync:8:1",
            WebDavSyncSummary.Synced(8, 8) to "sync:8:8",
            WebDavSyncSummary.Restored(5) to "restore:5",
        )
        for ((summary, expected) in cases) {
            assertEquals(expected, summary.encode())
            assertEquals(summary, WebDavSyncSummary.parse(expected))
        }
    }

    @Test
    fun `parse recognizes legacy full sync strings across all 5 locales`() {
        val expected = WebDavSyncSummary.Synced(8, 3)
        val inputs = listOf(
            "已同步 8 个模块（其中 3 个已端到端加密）",
            "已同步 8 個模組（其中 3 個已端對端加密）",
            "Synced 8 modules (3 E2E encrypted)",
            "8 モジュールを同期しました（うち 3 件を暗号化）",
            "تمت مزامنة 8 وحدة (3 مشفّرة بالكامل)",
            "تمت مزامنة ٨ وحدة (٣ مشفّرة بالكامل)",
        )
        for (input in inputs) {
            assertEquals("Failed for: $input", expected, WebDavSyncSummary.parse(input))
        }
    }

    @Test
    fun `parse recognizes legacy restore strings across all 5 locales`() {
        val expected = WebDavSyncSummary.Restored(5)
        val inputs = listOf(
            "已从备份恢复 5 个模块",
            "已從備份還原 5 個模組",
            "Restored 5 modules from backup",
            "5 モジュールを復元しました",
            "تمت استعادة 5 وحدة من النسخة الاحتياطية",
            "تمت استعادة ٥ وحدة من النسخة الاحتياطية",
        )
        for (input in inputs) {
            assertEquals("Failed for: $input", expected, WebDavSyncSummary.parse(input))
        }
    }

    @Test
    fun `parse recognizes legacy shortened sync strings across all 5 locales`() {
        val encrypted = WebDavSyncSummary.Synced(6, 6)
        val encryptedInputs = listOf(
            "已同步 6 个模块（已加密）",
            "已同步 6 個模組（已加密）",
            "Modules synced: 6 (encrypted)",
            "6 件のモジュールを同期（暗号化済み）",
            "الوحدات المتزامنة: 6 (مشفّرة)",
        )
        for (input in encryptedInputs) {
            assertEquals("Failed for: $input", encrypted, WebDavSyncSummary.parse(input))
        }

        val plain = WebDavSyncSummary.Synced(6, 0)
        val plainInputs = listOf(
            "已同步 6 个模块",
            "已同步 6 個模組",
            "Modules synced: 6",
            "6 件のモジュールを同期",
            "الوحدات المتزامنة: 6",
        )
        for (input in plainInputs) {
            assertEquals("Failed for: $input", plain, WebDavSyncSummary.parse(input))
        }
    }

    @Test
    fun `parse returns null for blank or unknown strings`() {
        assertNull(WebDavSyncSummary.parse(""))
        assertNull(WebDavSyncSummary.parse("   "))
        assertNull(WebDavSyncSummary.parse("Custom message 42"))
        assertNull(WebDavSyncSummary.parse("sync:8"))
        assertNull(WebDavSyncSummary.parse("sync:-1:0"))
        assertNull(WebDavSyncSummary.parse("restore:abc"))
    }
}
