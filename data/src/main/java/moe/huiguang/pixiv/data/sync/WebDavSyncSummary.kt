/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.sync

/**
 * Locale-independent representation of the persisted WebDAV last-sync summary.
 *
 * New saves store compact canonical tokens (`sync:<modules>:<encrypted>` / `restore:<modules>`).
 * [parse] also recognizes legacy localized strings saved by earlier builds across all 5 app
 * locales so switching languages immediately re-renders old records in the active language.
 */
sealed interface WebDavSyncSummary {
    data class Synced(val moduleCount: Int, val encryptedCount: Int) : WebDavSyncSummary
    data class Restored(val moduleCount: Int) : WebDavSyncSummary

    fun encode(): String = when (this) {
        is Synced -> "sync:$moduleCount:$encryptedCount"
        is Restored -> "restore:$moduleCount"
    }

    companion object {
        private val CANONICAL_SYNC = Regex("""^sync:(\d+):(\d+)$""")
        private val CANONICAL_RESTORE = Regex("""^restore:(\d+)$""")

        private val LEGACY_SYNC_PATTERNS = listOf(
            Regex("""^已同步 (\d+) 个模块（其中 (\d+) 个已端到端加密）$"""),
            Regex("""^已同步 (\d+) 個模組（其中 (\d+) 個已端對端加密）$"""),
            Regex("""^Synced (\d+) modules \((\d+) E2E encrypted\)$"""),
            Regex("""^(\d+) モジュールを同期しました（うち (\d+) 件を暗号化）$"""),
            Regex("""^تمت مزامنة (\d+) وحدة \((\d+) مشفّرة بالكامل\)$"""),
        )

        private val LEGACY_RESTORE_PATTERNS = listOf(
            Regex("""^已从备份恢复 (\d+) 个模块$"""),
            Regex("""^已從備份還原 (\d+) 個模組$"""),
            Regex("""^Restored (\d+) modules from backup$"""),
            Regex("""^(\d+) モジュールを復元しました$"""),
            Regex("""^تمت استعادة (\d+) وحدة من النسخة الاحتياطية$"""),
        )

        private val LEGACY_SYNC_ENCRYPTED_SHORT_PATTERNS = listOf(
            Regex("""^已同步 (\d+) 个模块（已加密）$"""),
            Regex("""^已同步 (\d+) 個模組（已加密）$"""),
            Regex("""^Modules synced: (\d+) \(encrypted\)$"""),
            Regex("""^(\d+) 件のモジュールを同期（暗号化済み）$"""),
            Regex("""^الوحدات المتزامنة: (\d+) \(مشفّرة\)$"""),
        )

        private val LEGACY_SYNC_COUNT_SHORT_PATTERNS = listOf(
            Regex("""^已同步 (\d+) 个模块$"""),
            Regex("""^已同步 (\d+) 個模組$"""),
            Regex("""^Modules synced: (\d+)$"""),
            Regex("""^(\d+) 件のモジュールを同期$"""),
            Regex("""^الوحدات المتزامنة: (\d+)$"""),
        )

        fun parse(raw: String): WebDavSyncSummary? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val normalized = normalizeDigits(trimmed)

            CANONICAL_SYNC.matchEntire(normalized)?.let { m ->
                val total = m.groupValues[1].toIntOrNull() ?: return null
                val encrypted = m.groupValues[2].toIntOrNull() ?: return null
                return Synced(total, encrypted)
            }
            CANONICAL_RESTORE.matchEntire(normalized)?.let { m ->
                val count = m.groupValues[1].toIntOrNull() ?: return null
                return Restored(count)
            }

            for (pattern in LEGACY_SYNC_PATTERNS) {
                pattern.matchEntire(normalized)?.let { m ->
                    val total = m.groupValues[1].toIntOrNull() ?: return null
                    val encrypted = m.groupValues[2].toIntOrNull() ?: return null
                    return Synced(total, encrypted)
                }
            }
            for (pattern in LEGACY_RESTORE_PATTERNS) {
                pattern.matchEntire(normalized)?.let { m ->
                    val count = m.groupValues[1].toIntOrNull() ?: return null
                    return Restored(count)
                }
            }
            for (pattern in LEGACY_SYNC_ENCRYPTED_SHORT_PATTERNS) {
                pattern.matchEntire(normalized)?.let { m ->
                    val count = m.groupValues[1].toIntOrNull() ?: return null
                    return Synced(count, count)
                }
            }
            for (pattern in LEGACY_SYNC_COUNT_SHORT_PATTERNS) {
                pattern.matchEntire(normalized)?.let { m ->
                    val count = m.groupValues[1].toIntOrNull() ?: return null
                    return Synced(count, 0)
                }
            }

            return null
        }

        private fun normalizeDigits(input: String): String {
            var changed = false
            val out = StringBuilder(input.length)
            for (ch in input) {
                val mapped = when (ch) {
                    in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660')).also { changed = true }
                    in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0')).also { changed = true }
                    else -> ch
                }
                out.append(mapped)
            }
            return if (changed) out.toString() else input
        }
    }
}
