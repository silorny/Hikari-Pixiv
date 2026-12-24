/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.media

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.huiguang.pixiv.data.model.HistoryEntry
import moe.huiguang.pixiv.data.model.IllustDetail
import moe.huiguang.pixiv.data.model.IllustPage
import moe.huiguang.pixiv.data.model.NovelDetail
import moe.huiguang.pixiv.data.net.PixivApi
import moe.huiguang.pixiv.data.net.PixivException
import moe.huiguang.pixiv.data.net.sanitizeUserFacingError
import moe.huiguang.pixiv.data.store.SettingsStore
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

sealed interface DownloadPageTarget {
    val pageIndex: Int

    data class RemoteImage(
        override val pageIndex: Int,
        val url: String,
    ) : DownloadPageTarget

    data class TextFile(
        override val pageIndex: Int = 0,
        val content: String,
        val extension: String = "txt",
    ) : DownloadPageTarget
}

data class DownloadWorkRequest(
    val workId: String,
    val kind: String,
    val illustType: Int = 0,
    val title: String,
    val userName: String,
    val userId: String = "",
    val thumbUrl: String = "",
    val xRestrict: Int = 0,
    val aiType: Int = 0,
    val typeLabel: String,
    val items: List<DownloadPageTarget>,
    val offlineIllust: IllustDetail? = null,
    val offlinePages: List<IllustPage> = emptyList(),
    val offlineNovel: NovelDetail? = null,
    val allPages: Boolean = false,
    val forceRedownload: Boolean = false,
)

data class DownloadTaskSnapshot(
    val id: String,
    val request: DownloadWorkRequest,
    val status: DownloadTaskStatus,
    val completedIndices: Set<Int> = emptySet(),
    val progressFraction: Float = 0f,
    val bytesPerSecond: Long = 0L,
    val savedUris: List<String> = emptyList(),
    val lastSavedPath: String = "",
    val error: String = "",
    val createdAt: Long,
    val pageFingerprints: Map<Int, VerifiedFileFingerprint> = emptyMap(),
) {
    val completedCount: Int get() = completedIndices.size
    val totalCount: Int get() = request.items.size
}

/**
 * Process-scoped download coordinator backing all artwork/novel exports and
 * driving the Download Center screen (live progress, speed, pause/resume/cancel/retry,
 * subfolder rules, custom naming templates, concurrency limit, offline snapshots, and persisted history).
 */
class DownloadManager(
    context: Context,
    private val downloader: ImageDownloader,
    private val settings: SettingsStore,
    private val offlineStore: OfflineWorkStore = OfflineWorkStore(context),
    private val onTaskEnqueued: ((DownloadWorkRequest) -> Unit)? = null,
    private val refreshPages: suspend (String) -> List<IllustPage> = { emptyList() },
    private val onQueueActive: (() -> Unit)? = null,
    private val onTaskTerminal: ((DownloadTaskSnapshot) -> Unit)? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val appContext = context.applicationContext
    private val stateMutex = Mutex()
    private val _currentTask = MutableStateFlow<DownloadTaskSnapshot?>(null)
    val currentTask: StateFlow<DownloadTaskSnapshot?> = _currentTask.asStateFlow()
    private val _offlineRevision = MutableStateFlow(0)
    val offlineRevision: StateFlow<Int> = _offlineRevision.asStateFlow()
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val waiters = mutableMapOf<String, CompletableDeferred<DownloadTaskSnapshot>>()
    private val pendingQueue = ArrayDeque<DownloadTaskSnapshot>()
    private var activeJob: Job? = null
    private val lastOnlineVerifyRateLimitedAt = AtomicLong(0L)

    suspend fun loadOfflineIllust(workId: String): OfflineIllustRecord? = withContext(Dispatchers.IO) {
        offlineStore.loadVerifiedIllust(workId) ?: recoverOfflineIllustFromHistory(workId)
    }

    suspend fun loadOfflineNovel(workId: String): OfflineNovelRecord? = withContext(Dispatchers.IO) {
        offlineStore.loadVerifiedNovel(workId) ?: recoverOfflineNovelFromHistory(workId)
    }

    private var account = settings.current.session?.userId.orEmpty()
    private var store = DownloadQueueStore(appContext.noBackupFilesDir, account)

    init {
        scope.launch {
            restoreQueue()
            for (command in commands) command()
        }
    }

    private fun checkpointLocked() {
        val active = _currentTask.value?.takeIf {
            it.status == DownloadTaskStatus.DOWNLOADING || it.status == DownloadTaskStatus.PAUSED
        }
        runCatching { store.save(listOfNotNull(active) + pendingQueue) }
            .onFailure { android.util.Log.w("DownloadQueue", "Unable to save download checkpoint") }
    }

    private suspend fun restoreQueue() {
        val cfg = settings.current
        val retained = cfg.accounts.map { it.userId }.toSet() + account
        runCatching { DownloadQueueStore.pruneRemovedAccounts(appContext.noBackupFilesDir, retained) }
        val saved = store.load()
        val head = saved.firstOrNull() ?: return
        val checked = if (head.status == DownloadTaskStatus.PAUSED) verifyPages(head) else head
        stateMutex.withLock {
            pendingQueue.addAll(saved.drop(1))
            if (checked.status == DownloadTaskStatus.PAUSED) _currentTask.value = checked
            else startSnapshotLocked(checked)
        }
    }

    private fun verifyPages(task: DownloadTaskSnapshot) = task.verifiedPages { fp ->
        runCatching {
            DownloadSecurity.verifyContentUri(appContext, fp.uri, fp.sha256, fp.byteSize,
                task.request.kind == HistoryEntry.KIND_NOVEL).status == SingleFileVerifyStatus.VERIFIED
        }.getOrDefault(false)
    }

    fun onAccountChanged() {
        commands.trySend {
            val next = settings.current.session?.userId.orEmpty()
            if (next == account) {
                val retained = settings.current.accounts.map { it.userId }.toSet() + account
                runCatching { DownloadQueueStore.pruneRemovedAccounts(appContext.noBackupFilesDir, retained) }
                return@trySend
            }
            val previous = stateMutex.withLock {
                activeJob?.cancel()
                _currentTask.value = null
                pendingQueue.clear()
                waiters.values.forEach { it.cancel() }
                waiters.clear()
                activeJob
            }
            previous?.join()
            account = next
            store = DownloadQueueStore(appContext.noBackupFilesDir, account)
            restoreQueue()
        }
    }

    fun enqueue(request: DownloadWorkRequest): String = submit(request, null)

    suspend fun enqueueAndAwait(request: DownloadWorkRequest): DownloadTaskSnapshot {
        val result = CompletableDeferred<DownloadTaskSnapshot>()
        submit(request, result)
        return result.await()
    }

    private fun submit(request: DownloadWorkRequest, waiter: CompletableDeferred<DownloadTaskSnapshot>?): String {
        val task = DownloadTaskSnapshot(UUID.randomUUID().toString(), request,
            DownloadTaskStatus.DOWNLOADING, createdAt = System.currentTimeMillis())
        val submittedBy = settings.current.session?.userId.orEmpty()
        commands.trySend {
            if (submittedBy != account || submittedBy != settings.current.session?.userId.orEmpty()) {
                waiter?.cancel()
                return@trySend
            }
            stateMutex.withLock {
                if (waiter != null) waiters[task.id] = waiter
                when (_currentTask.value?.status) {
                    DownloadTaskStatus.DOWNLOADING, DownloadTaskStatus.PAUSED -> {
                        pendingQueue.addLast(task)
                        checkpointLocked()
                    }
                    else -> startSnapshotLocked(task)
                }
            }
            runCatching { onTaskEnqueued?.invoke(request) }
        }.getOrThrow()
        return task.id
    }

    fun pause() {
        commands.trySend {
            stateMutex.withLock {
                val cur = _currentTask.value ?: return@withLock
                if (cur.status != DownloadTaskStatus.DOWNLOADING) return@withLock
                // GIF jobs yield between reads/frames so resume keeps both the ZIP and encoder.
                if (cur.request.illustType != 2) {
                    activeJob?.cancel()
                }
                _currentTask.value = cur.copy(
                    status = DownloadTaskStatus.PAUSED,
                    bytesPerSecond = 0L,
                )
                checkpointLocked()
            }
        }
    }

    fun resume() {
        commands.trySend {
            stateMutex.withLock {
                val cur = _currentTask.value ?: return@withLock
                if (cur.status != DownloadTaskStatus.PAUSED) return@withLock
                resumeLocked(cur)
            }
        }
    }

    private fun resumeLocked(cur: DownloadTaskSnapshot) {
        val resumed = cur.copy(status = DownloadTaskStatus.DOWNLOADING, error = "")
        if (cur.request.illustType == 2 && activeJob?.isActive == true) {
            _currentTask.value = resumed
            checkpointLocked()
        } else startSnapshotLocked(resumed)
    }

    fun cancel() {
        commands.trySend {
            stateMutex.withLock {
                val cur = _currentTask.value ?: return@withLock
                if (cur.status != DownloadTaskStatus.DOWNLOADING && cur.status != DownloadTaskStatus.PAUSED) {
                    return@withLock
                }
                val writer = activeJob
                writer?.cancel()
                val dir = store.parts
                activeJob = scope.launch {
                    writer?.join()
                    if (cur.request.illustType == 2) downloader.ugoira.discard(dir, cur.request.workId)
                    else cur.request.items.filterIsInstance<DownloadPageTarget.RemoteImage>().forEach {
                        ResumableTransfer(dir, it.url, DownloadSecurity.MAX_IMAGE_FILE_BYTES).discard()
                    }
                }
                finishLocked(cur.copy(status = DownloadTaskStatus.CANCELLED, bytesPerSecond = 0L))
            }
        }
    }

    fun retry() {
        commands.trySend {
            stateMutex.withLock {
                val cur = _currentTask.value ?: return@withLock
                if (cur.status == DownloadTaskStatus.DOWNLOADING) return@withLock
                if (cur.status == DownloadTaskStatus.PAUSED) return@withLock resumeLocked(cur)
                val restartAll = cur.status == DownloadTaskStatus.COMPLETED
                val next = if (restartAll) {
                    val now = System.currentTimeMillis()
                    cur.copy(
                        id = UUID.randomUUID().toString(),
                        request = cur.request.copy(forceRedownload = true),
                        status = DownloadTaskStatus.DOWNLOADING,
                        completedIndices = emptySet(),
                        progressFraction = 0f,
                        bytesPerSecond = 0L,
                        savedUris = emptyList(),
                        lastSavedPath = "",
                        error = "",
                        createdAt = now,
                        pageFingerprints = emptyMap(),
                    )
                } else {
                    cur.copy(
                        status = DownloadTaskStatus.DOWNLOADING,
                        bytesPerSecond = 0L,
                        error = "",
                    )
                }
                startSnapshotLocked(next)
            }
        }
    }

    private fun startSnapshotLocked(initial: DownloadTaskSnapshot) {
        _currentTask.value = initial
        checkpointLocked()
        runCatching { onQueueActive?.invoke() }
        // A cancelled writer must close its streams before a new attempt can own the same page.
        val previous = activeJob
        activeJob = scope.launch {
            withContext(kotlinx.coroutines.NonCancellable) { previous?.join() }
            currentCoroutineContext().ensureActive()
            val error = try {
                val req = initial.request
                val checked = if (req.items.any { it is DownloadPageTarget.RemoteImage }) {
                    initial.prepareArtwork(offlineStore.readIllustRaw(req.workId), ::verifyPages) {
                        retryDownload { refreshPages(req.workId) }
                    }
                } else verifyPages(initial)
                stateMutex.withLock {
                    if (activeJob !== coroutineContext.job) return@launch
                    _currentTask.value = checked.copy(status = _currentTask.value?.status ?: checked.status)
                    checkpointLocked()
                }
                runTask(checked, coroutineContext.job)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                sanitizeUserFacingError(e.message, "Download failed")
            }
            val owner = coroutineContext.job
            val finished = stateMutex.withLock {
                if (activeJob !== owner || !owner.isActive) return@launch
                val cur = _currentTask.value ?: return@launch
                val done = cur.completedCount == cur.totalCount && cur.totalCount > 0
                cur.copy(
                    status = if (done) DownloadTaskStatus.COMPLETED else DownloadTaskStatus.FAILED,
                    error = if (done) "" else error.ifBlank { "Download failed" },
                    progressFraction = cur.completedCount.toFloat() / cur.totalCount.coerceAtLeast(1),
                    bytesPerSecond = 0L,
                ).also(::finishLocked)
            }
            runCatching { onTaskTerminal?.invoke(finished) }
        }
    }

    private fun finishLocked(task: DownloadTaskSnapshot) {
        _currentTask.value = task
        val status = when (task.status) {
            DownloadTaskStatus.COMPLETED -> DownloadHistoryRecord.STATUS_COMPLETED
            DownloadTaskStatus.CANCELLED -> DownloadHistoryRecord.STATUS_CANCELLED
            else -> DownloadHistoryRecord.STATUS_FAILED
        }
        runCatching { recordHistory(task, status) }
        waiters.remove(task.id)?.complete(task)
        _offlineRevision.value++
        pendingQueue.removeFirstOrNull()?.let(::startSnapshotLocked) ?: checkpointLocked()
    }

    private suspend fun runTask(initial: DownloadTaskSnapshot, owner: Job): String {
        val req = initial.request
        req.offlineIllust?.let { d ->
            offlineStore.saveIllustMetadata(d, req.offlinePages)
        }
        req.offlineNovel?.let { n ->
            offlineStore.saveNovelMetadata(n)
        }
        val parts = store.parts
        val cfg = settings.current
        val concurrency = cfg.downloadConcurrency
            .coerceIn(SettingsStore.MIN_DOWNLOAD_CONCURRENCY, SettingsStore.MAX_DOWNLOAD_CONCURRENCY)
        val subfolder = DownloadNameFormatter.subfolderSegments(
            autoCreateFolder = cfg.downloadAutoFolder,
            rule = cfg.downloadFolderRule,
            workId = req.workId,
            title = req.title,
            userId = req.userId,
            userName = req.userName,
            typeLabel = req.typeLabel,
            timestampMs = initial.createdAt,
        )

        val completedSet = initial.completedIndices.toMutableSet()
        val uriList = initial.savedUris.toMutableList()
        val fingerprintMap = initial.pageFingerprints.toMutableMap()
        var lastPath = initial.lastSavedPath
        val itemFractions = ConcurrentHashMap<Int, Float>()
        completedSet.forEach { itemFractions[it] = 1f }

        val windowBytes = AtomicLong(0L)
        val totalItems = req.items.size.coerceAtLeast(1)
        var firstError = ""

        val speedJob = scope.launch {
            var lastTickAt = System.currentTimeMillis()
            var smoothedBps = 0.0
            while (true) {
                delay(250L)
                val now = System.currentTimeMillis()
                val elapsedMs = (now - lastTickAt).coerceAtLeast(1L)
                lastTickAt = now
                val bytes = windowBytes.getAndSet(0L)
                val instantBps = bytes * 1000.0 / elapsedMs
                smoothedBps = if (smoothedBps <= 0.0) {
                    instantBps
                } else {
                    smoothedBps * 0.55 + instantBps * 0.45
                }
                val avgFraction = (0 until req.items.size)
                    .sumOf { idx -> (itemFractions[req.items[idx].pageIndex] ?: 0f).toDouble() }
                    .toFloat() / totalItems
                stateMutex.withLock {
                    val cur = _currentTask.value
                    if (cur != null && activeJob === owner && cur.status == DownloadTaskStatus.DOWNLOADING) {
                        _currentTask.value = cur.copy(
                            completedIndices = completedSet.toSet(),
                            progressFraction = avgFraction.coerceIn(0f, 1f),
                            bytesPerSecond = smoothedBps.toLong().coerceAtLeast(0L),
                            savedUris = uriList.toList(),
                            lastSavedPath = lastPath,
                        )
                    }
                }
            }
        }

        suspend fun savePage(target: DownloadPageTarget): DownloadSavedFile = when (target) {
            is DownloadPageTarget.RemoteImage -> {
                val gif = req.illustType == 2
                val ext = if (gif) "gif" else DownloadNameFormatter.extensionOfUrl(target.url)
                val fileName = DownloadNameFormatter.formatFileName(
                    template = cfg.downloadNameFormat,
                    workId = req.workId,
                    pageIndex = target.pageIndex,
                    title = req.title,
                    userId = req.userId,
                    userName = req.userName,
                    extension = ext,
                )
                if (gif) {
                    downloader.saveGif(appContext, req.workId, fileName, subfolder,
                        partsDir = parts,
                        paused = { _currentTask.value?.status == DownloadTaskStatus.PAUSED },
                    ) { delta, fraction ->
                        windowBytes.addAndGet(delta)
                        itemFractions[target.pageIndex] = fraction
                    }
                } else downloader.downloadWithProgress(
                    context = appContext,
                    url = target.url,
                    partsDir = parts,
                    fileName = fileName,
                    subfolderSegments = subfolder,
                ) { delta, totalRead, contentLength ->
                    windowBytes.addAndGet(delta)
                    if (contentLength > 0L) {
                        itemFractions[target.pageIndex] =
                            (totalRead.toFloat() / contentLength).coerceIn(0f, 0.99f)
                    }
                }
            }

            is DownloadPageTarget.TextFile -> {
                val fileName = DownloadNameFormatter.formatFileName(
                    template = cfg.downloadNameFormat,
                    workId = req.workId,
                    pageIndex = target.pageIndex,
                    title = req.title,
                    userId = req.userId,
                    userName = req.userName,
                    extension = target.extension,
                )
                downloader.saveTextWithResult(
                    context = appContext,
                    fileName = fileName,
                    text = target.content,
                    subfolderSegments = subfolder,
                )
            }
        }

        val remaining = req.items.filterNot { it.pageIndex in completedSet }
        val semaphore = Semaphore(concurrency)
        try {
            coroutineScope {
                remaining.map { target ->
                    async {
                        try {
                            val result = retryDownload {
                                semaphore.withPermit { savePage(target) }
                            }
                            stateMutex.withLock {
                                if (activeJob !== owner || !owner.isActive) return@withLock
                                completedSet += target.pageIndex
                                itemFractions[target.pageIndex] = 1f
                                result.contentUri?.let { uri ->
                                    val meta = DownloadSecurity.queryContentMetadata(appContext.contentResolver, Uri.parse(uri))
                                    val fp = if (result.sha256.isNotBlank() && result.byteSize > 0L) {
                                        VerifiedFileFingerprint(
                                            uri = uri,
                                            sha256 = result.sha256,
                                            byteSize = result.byteSize,
                                            mimeType = result.mimeType,
                                            lastModifiedSec = meta.second,
                                        )
                                    } else {
                                        null
                                    }
                                    if (uri !in uriList) uriList += uri
                                    if (fp != null) fingerprintMap[target.pageIndex] = fp
                                    if (req.kind == HistoryEntry.KIND_NOVEL) {
                                        req.offlineNovel?.let { n -> offlineStore.saveNovelMetadata(n, uri, fp) }
                                    } else {
                                        offlineStore.recordIllustPageUris(
                                            workId = req.workId,
                                            fallbackDetail = req.offlineIllust,
                                            fallbackPages = req.offlinePages,
                                            newPageUris = mapOf(target.pageIndex to uri),
                                            newPageFingerprints = if (fp != null) mapOf(target.pageIndex to fp) else emptyMap(),
                                        )
                                    }
                                    _offlineRevision.value = _offlineRevision.value + 1
                                }
                                lastPath = result.displayPath
                                val cur = _currentTask.value
                                if (cur != null && cur.id == initial.id) {
                                    val frac = completedSet.size.toFloat() / totalItems
                                    _currentTask.value = cur.copy(
                                        completedIndices = completedSet.toSet(),
                                        progressFraction = frac.coerceIn(0f, 1f),
                                        savedUris = uriList.toList(),
                                        lastSavedPath = lastPath,
                                        pageFingerprints = fingerprintMap.toMap(),
                                    )
                                    checkpointLocked()
                                }
                            }
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            stateMutex.withLock {
                                if (firstError.isEmpty()) firstError = sanitizeUserFacingError(e.message, "Download failed")
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            speedJob.cancel()
        }
        return firstError
    }

    private fun recordHistory(snapshot: DownloadTaskSnapshot, status: String) {
        val req = snapshot.request
        val fps = snapshot.pageFingerprints.toSortedMap().values.toList()
        val integrity = if (status == DownloadHistoryRecord.STATUS_COMPLETED && fps.isNotEmpty()) {
            DownloadHistoryRecord.INTEGRITY_VERIFIED
        } else {
            DownloadHistoryRecord.INTEGRITY_UNCHECKED
        }
        settings.recordDownloadHistory(
            DownloadHistoryRecord(
                id = snapshot.id,
                workId = req.workId,
                kind = req.kind,
                illustType = req.illustType,
                title = req.title,
                userName = req.userName,
                userId = req.userId,
                thumbUrl = req.thumbUrl,
                xRestrict = req.xRestrict,
                aiType = req.aiType,
                completedCount = snapshot.completedCount,
                totalCount = snapshot.totalCount,
                status = status,
                savedUris = snapshot.savedUris,
                lastPath = snapshot.lastSavedPath,
                error = snapshot.error,
                createdAt = snapshot.createdAt,
                fileFingerprints = fps,
                integrityState = integrity,
            ),
        )
    }

    /**
     * Performs an incremental (size + mtime) or deep (SHA-256) sync check against the
     * configured download directory.
     *
     * Security guarantee: makes **0 Pixiv API calls** regardless of how many fake files
     * are present in the directory. Unknown files are strictly returned in
     * [DownloadSyncReport.unverifiedFiles] and never written to `OfflineWorkStore`.
     */
    suspend fun syncDownloadRecords(
        deepHashCheck: Boolean = false,
        onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> },
    ): DownloadSyncReport = withContext(Dispatchers.IO) {
        val scanned = scanDownloadDirectory()
        val scannedByUri = scanned.files.associateBy { it.uri }
        val hashSemaphore = Semaphore(2)
        val records = settings.current.downloadHistory
        val recordsWithFiles = records.filter { it.savedUris.isNotEmpty() }
        val totalWork = recordsWithFiles.size
        var checkedCount = 0
        var verifiedCount = 0
        var missingCount = 0
        var modifiedCount = 0
        val knownUris = ConcurrentHashMap.newKeySet<String>()

        val updatedRecords = coroutineScope {
            records.map { record ->
                if (record.savedUris.isEmpty()) {
                    return@map async { record }
                }
                async {
                    val fpByUri = record.fileFingerprints.filter { it.uri.isNotBlank() }.associateBy { it.uri }
                    var anyMissing = false
                    var anyModified = false
                    var allVerified = true
                    var anyPresent = false
                    val refreshedFps = ArrayList<VerifiedFileFingerprint>()

                    record.savedUris.forEachIndexed { idx, uriStr ->
                        knownUris += uriStr
                        val existingFp = fpByUri[uriStr] ?: record.fileFingerprints.getOrNull(idx)
                        val scannedMeta = scannedByUri[uriStr]
                        val fallbackMeta by lazy {
                            DownloadSecurity.queryContentMetadata(appContext.contentResolver, Uri.parse(uriStr))
                        }
                        val metaSize = scannedMeta?.byteSize ?: fallbackMeta.first
                        val metaModSec = scannedMeta?.lastModifiedSec ?: fallbackMeta.second
                        val readable = scannedMeta != null || OfflineWorkStore.isContentUriReadable(appContext, uriStr)
                        if (!readable) {
                            anyMissing = true
                            allVerified = false
                            if (existingFp != null) refreshedFps += existingFp
                            return@forEachIndexed
                        }
                        anyPresent = true

                        val fastPathMatches = !deepHashCheck &&
                            existingFp != null &&
                            existingFp.sha256.isNotBlank() &&
                            metaSize > 0L &&
                            metaSize == existingFp.byteSize &&
                            (existingFp.lastModifiedSec <= 0L || metaModSec == existingFp.lastModifiedSec)

                        if (fastPathMatches) {
                            refreshedFps += if (existingFp.lastModifiedSec <= 0L && metaModSec > 0L) {
                                existingFp.copy(lastModifiedSec = metaModSec)
                            } else {
                                existingFp
                            }
                            return@forEachIndexed
                        }

                        val verify = hashSemaphore.withPermit {
                            DownloadSecurity.verifyContentUri(
                                context = appContext,
                                uriString = uriStr,
                                expectedSha256 = existingFp?.sha256,
                                expectedSize = existingFp?.byteSize,
                                expectNovelText = record.kind == HistoryEntry.KIND_NOVEL,
                            )
                        }
                        when (verify.status) {
                            SingleFileVerifyStatus.VERIFIED -> {
                                refreshedFps += VerifiedFileFingerprint(
                                    uri = uriStr,
                                    sha256 = verify.sha256,
                                    byteSize = verify.byteSize,
                                    mimeType = verify.detectedMime,
                                    lastModifiedSec = verify.lastModifiedSec,
                                )
                            }
                            SingleFileVerifyStatus.MISSING -> {
                                anyMissing = true
                                allVerified = false
                                if (existingFp != null) refreshedFps += existingFp
                            }
                            SingleFileVerifyStatus.MODIFIED,
                            SingleFileVerifyStatus.UNSAFE_FORMAT,
                            SingleFileVerifyStatus.TOO_LARGE -> {
                                anyModified = true
                                allVerified = false
                                if (existingFp != null) refreshedFps += existingFp
                            }
                            SingleFileVerifyStatus.UNVERIFIED_NO_HASH -> {
                                allVerified = false
                            }
                        }
                    }

                    val nextIntegrity = when {
                        anyModified -> DownloadHistoryRecord.INTEGRITY_MODIFIED
                        !anyPresent || (anyMissing && record.savedUris.size == 1) -> DownloadHistoryRecord.INTEGRITY_MISSING
                        anyMissing -> DownloadHistoryRecord.INTEGRITY_MISSING
                        allVerified -> DownloadHistoryRecord.INTEGRITY_VERIFIED
                        else -> DownloadHistoryRecord.INTEGRITY_UNCHECKED
                    }
                    synchronized(this@DownloadManager) {
                        checkedCount++
                        when (nextIntegrity) {
                            DownloadHistoryRecord.INTEGRITY_VERIFIED -> verifiedCount++
                            DownloadHistoryRecord.INTEGRITY_MISSING -> missingCount++
                            DownloadHistoryRecord.INTEGRITY_MODIFIED -> modifiedCount++
                        }
                        onProgress(checkedCount, totalWork)
                    }
                    record.copy(
                        fileFingerprints = if (refreshedFps.isNotEmpty()) refreshedFps else record.fileFingerprints,
                        integrityState = nextIntegrity,
                    )
                }
            }.awaitAll()
        }

        // Attempt reinstall recovery from WebDAV trusted hash manifest (zero network).
        val manifestBySize = settings.trustedDownloadManifest().groupBy { it.byteSize }
        val restoredRecords = ArrayList<DownloadHistoryRecord>()
        val unverifiedFiles = ArrayList<DiscoveredExternalFile>()
        var restoredFromManifestCount = 0

        for (file in scanned.files) {
            if (file.uri in knownUris) continue
            if (DownloadSecurity.hasDangerousFilenameChars(file.displayName)) {
                unverifiedFiles += file
                continue
            }
            val sizeCandidates = manifestBySize[file.byteSize]
            if (!sizeCandidates.isNullOrEmpty()) {
                val verify = hashSemaphore.withPermit {
                    DownloadSecurity.verifyContentUri(
                        context = appContext,
                        uriString = file.uri,
                        expectedSha256 = null,
                        expectedSize = null,
                        expectNovelText = null,
                    )
                }
                val matched = if (verify.sha256.isNotEmpty() &&
                    (verify.status == SingleFileVerifyStatus.UNVERIFIED_NO_HASH || verify.status == SingleFileVerifyStatus.VERIFIED)
                ) {
                    sizeCandidates.firstOrNull { DownloadSecurity.hashesEqual(it.sha256, verify.sha256) }
                } else {
                    null
                }
                if (matched != null) {
                    knownUris += file.uri
                    restoredFromManifestCount++
                    val fp = VerifiedFileFingerprint(
                        uri = file.uri,
                        sha256 = verify.sha256,
                        byteSize = verify.byteSize,
                        mimeType = verify.detectedMime,
                        lastModifiedSec = verify.lastModifiedSec,
                    )
                    restoredRecords += DownloadHistoryRecord(
                        id = "restored_${matched.kind}_${matched.workId}_${matched.pageIndex}_${verify.sha256.take(8)}",
                        workId = matched.workId,
                        kind = matched.kind,
                        illustType = matched.illustType,
                        title = matched.title.ifBlank { matched.workId },
                        userName = matched.userName,
                        userId = matched.userId,
                        xRestrict = matched.xRestrict,
                        aiType = matched.aiType,
                        completedCount = 1,
                        totalCount = matched.totalCount.coerceAtLeast(1),
                        status = DownloadHistoryRecord.STATUS_COMPLETED,
                        savedUris = listOf(file.uri),
                        lastPath = file.relativePath.ifBlank { file.displayName },
                        createdAt = matched.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        fileFingerprints = listOf(fp),
                        integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                    )
                    continue
                }
            }
            unverifiedFiles += file
        }

        settings.updateDownloadHistoryRecords { _ ->
            (restoredRecords + updatedRecords).distinctBy { it.id }
        }
        if (restoredFromManifestCount > 0) {
            _offlineRevision.value = _offlineRevision.value + 1
        }

        DownloadSyncReport(
            checkedCount = checkedCount,
            verifiedCount = verifiedCount,
            missingCount = missingCount,
            modifiedCount = modifiedCount,
            restoredFromManifestCount = restoredFromManifestCount,
            unverifiedFiles = unverifiedFiles,
            truncated = scanned.truncated,
            needsDirectoryAccess = scanned.usedMediaStoreFallback,
        )
    }

    /**
     * Explicit, single-item online verification triggered ONLY by user confirmation.
     * Protects against account DoS via a 5-minute 429/403 cooldown, strict local
     * pre-screening, and lightweight metadata checks before fetching novel bodies.
     */
    suspend fun verifySingleExternalFileWithPixiv(
        file: DiscoveredExternalFile,
        api: PixivApi,
    ): ExternalOnlineVerifyOutcome = withContext(Dispatchers.IO) {
        val lastLimited = lastOnlineVerifyRateLimitedAt.get()
        if (lastLimited > 0L && System.currentTimeMillis() - lastLimited < DownloadSecurity.ONLINE_VERIFY_COOLDOWN_MS) {
            return@withContext ExternalOnlineVerifyOutcome.RATE_LIMITED
        }
        if (DownloadSecurity.hasDangerousFilenameChars(file.displayName)) {
            return@withContext ExternalOnlineVerifyOutcome.UNSAFE_LOCAL_FILE
        }
        val localCheck = DownloadSecurity.verifyContentUri(
            context = appContext,
            uriString = file.uri,
            expectNovelText = null,
        )
        if (localCheck.status != SingleFileVerifyStatus.UNVERIFIED_NO_HASH &&
            localCheck.status != SingleFileVerifyStatus.VERIFIED
        ) {
            return@withContext ExternalOnlineVerifyOutcome.UNSAFE_LOCAL_FILE
        }
        val workId = file.inferredWorkId?.takeIf { it.isNotBlank() }
            ?: return@withContext ExternalOnlineVerifyOutcome.NOT_FOUND_ON_PIXIV

        try {
            if (localCheck.detectedMime == "text/plain") {
                val localText = runCatching {
                    appContext.contentResolver.openInputStream(Uri.parse(file.uri))?.use { input ->
                        DownloadSecurity.readBoundedUtf8Text(input)
                    }
                }.getOrNull() ?: return@withContext ExternalOnlineVerifyOutcome.UNSAFE_LOCAL_FILE
                val normalizedLocal = DownloadSecurity.normalizeNovelTextForCompare(localText)

                // Lightweight metadata check before fetching full novel text.
                val preview = api.novelPreview(workId)
                    ?: return@withContext ExternalOnlineVerifyOutcome.NOT_FOUND_ON_PIXIV
                if (preview.textCount > 0) {
                    val delta = kotlin.math.abs(normalizedLocal.length - preview.textCount)
                    val tolerance = maxOf(500, (preview.textCount * 0.35).toInt())
                    if (delta > tolerance) {
                        return@withContext ExternalOnlineVerifyOutcome.CONTENT_MISMATCH
                    }
                }
                val detail = api.novel(workId)
                    ?: return@withContext ExternalOnlineVerifyOutcome.NOT_FOUND_ON_PIXIV
                val normalizedRemote = DownloadSecurity.normalizeNovelTextForCompare(detail.content)
                if (normalizedLocal != normalizedRemote) {
                    return@withContext ExternalOnlineVerifyOutcome.CONTENT_MISMATCH
                }

                val fp = VerifiedFileFingerprint(
                    uri = file.uri,
                    sha256 = localCheck.sha256,
                    byteSize = localCheck.byteSize,
                    mimeType = localCheck.detectedMime,
                    lastModifiedSec = localCheck.lastModifiedSec,
                )
                offlineStore.saveNovelMetadata(detail, file.uri, fp)
                val now = System.currentTimeMillis()
                settings.recordDownloadHistory(
                    DownloadHistoryRecord(
                        id = "verified_novel_${workId}_$now",
                        workId = workId,
                        kind = HistoryEntry.KIND_NOVEL,
                        title = detail.title,
                        userName = detail.userName,
                        userId = detail.userId,
                        thumbUrl = detail.coverUrl,
                        xRestrict = detail.xRestrict,
                        aiType = detail.aiType,
                        completedCount = 1,
                        totalCount = 1,
                        status = DownloadHistoryRecord.STATUS_COMPLETED,
                        savedUris = listOf(file.uri),
                        lastPath = file.relativePath.ifBlank { file.displayName },
                        createdAt = now,
                        fileFingerprints = listOf(fp),
                        integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                    ),
                )
                settings.addTrustedDownloadManifestEntries(
                    listOf(
                        TrustedDownloadManifestEntry(
                            workId = workId,
                            kind = HistoryEntry.KIND_NOVEL,
                            title = detail.title,
                            userName = detail.userName,
                            userId = detail.userId,
                            xRestrict = detail.xRestrict,
                            aiType = detail.aiType,
                            totalCount = 1,
                            createdAt = now,
                            sha256 = fp.sha256,
                            byteSize = fp.byteSize,
                            mimeType = fp.mimeType,
                            pageIndex = 0,
                        ),
                    ),
                )
                _offlineRevision.value = _offlineRevision.value + 1
                ExternalOnlineVerifyOutcome.VERIFIED_IMPORTED
            } else {
                val bounds = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                val decoded = runCatching {
                    appContext.contentResolver.openInputStream(Uri.parse(file.uri))?.use { input ->
                        android.graphics.BitmapFactory.decodeStream(input, null, bounds)
                        true
                    } ?: false
                }.getOrDefault(false)
                if (!decoded || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@withContext ExternalOnlineVerifyOutcome.UNSAFE_LOCAL_FILE
                }
                val preview = api.illustPreview(workId)
                    ?: return@withContext ExternalOnlineVerifyOutcome.NOT_FOUND_ON_PIXIV
                if (!DownloadSecurity.isImageDimensionsCompatible(
                        localWidth = bounds.outWidth,
                        localHeight = bounds.outHeight,
                        remoteWidth = preview.width,
                        remoteHeight = preview.height,
                        pageIndex = file.inferredPageIndex,
                        remotePageCount = preview.pageCount,
                    )
                ) {
                    return@withContext ExternalOnlineVerifyOutcome.CONTENT_MISMATCH
                }
                val fp = VerifiedFileFingerprint(
                    uri = file.uri,
                    sha256 = localCheck.sha256,
                    byteSize = localCheck.byteSize,
                    mimeType = localCheck.detectedMime,
                    lastModifiedSec = localCheck.lastModifiedSec,
                )
                val now = System.currentTimeMillis()
                val illustType = if (preview.category.name == "MANGA") 1 else 0
                settings.recordDownloadHistory(
                    DownloadHistoryRecord(
                        id = "verified_illust_${workId}_$now",
                        workId = workId,
                        kind = HistoryEntry.KIND_ILLUST,
                        illustType = illustType,
                        title = preview.title,
                        userName = preview.userName,
                        userId = preview.userId,
                        thumbUrl = preview.thumbUrl,
                        xRestrict = preview.xRestrict,
                        aiType = preview.aiType,
                        completedCount = 1,
                        totalCount = preview.pageCount.coerceAtLeast(1),
                        status = DownloadHistoryRecord.STATUS_COMPLETED,
                        savedUris = listOf(file.uri),
                        lastPath = file.relativePath.ifBlank { file.displayName },
                        createdAt = now,
                        fileFingerprints = listOf(fp),
                        integrityState = DownloadHistoryRecord.INTEGRITY_VERIFIED,
                    ),
                )
                settings.addTrustedDownloadManifestEntries(
                    listOf(
                        TrustedDownloadManifestEntry(
                            workId = workId,
                            kind = HistoryEntry.KIND_ILLUST,
                            illustType = illustType,
                            title = preview.title,
                            userName = preview.userName,
                            userId = preview.userId,
                            xRestrict = preview.xRestrict,
                            aiType = preview.aiType,
                            totalCount = preview.pageCount.coerceAtLeast(1),
                            createdAt = now,
                            sha256 = fp.sha256,
                            byteSize = fp.byteSize,
                            mimeType = fp.mimeType,
                            pageIndex = file.inferredPageIndex ?: 0,
                        ),
                    ),
                )
                _offlineRevision.value = _offlineRevision.value + 1
                ExternalOnlineVerifyOutcome.VERIFIED_IMPORTED
            }
        } catch (e: PixivException) {
            if (e.code == 429 || e.code == 403) {
                lastOnlineVerifyRateLimitedAt.set(System.currentTimeMillis())
                ExternalOnlineVerifyOutcome.RATE_LIMITED
            } else {
                ExternalOnlineVerifyOutcome.NETWORK_ERROR
            }
        } catch (_: Exception) {
            ExternalOnlineVerifyOutcome.NETWORK_ERROR
        }
    }

    private data class ScanDirectoryResult(
        val files: List<DiscoveredExternalFile>,
        val truncated: Boolean,
        val usedMediaStoreFallback: Boolean,
    )

    /** Returns `true` when the app holds a persisted SAF read grant for scanning downloads. */
    fun hasPersistedScanTreeAccess(): Boolean = resolvePersistedScanTreeUri() != null

    private fun resolvePersistedScanTreeUri(): Uri? {
        val granted = runCatching {
            appContext.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        }.getOrDefault(emptyList())
        if (granted.isEmpty()) return null
        val candidates = listOf(
            settings.current.downloadTreeUri.trim(),
            settings.current.downloadScanTreeUri.trim(),
        ).filter { it.isNotEmpty() }
        for (raw in candidates) {
            val match = granted.firstOrNull { it.toString() == raw }
            if (match != null) return match
        }
        return null
    }

    private fun scanDownloadDirectory(): ScanDirectoryResult {
        val safTree = resolvePersistedScanTreeUri()
        if (safTree != null) {
            return scanSafTreeBounded(safTree)
        }
        return scanMediaStoreBounded()
    }

    private fun scanMediaStoreBounded(): ScanDirectoryResult {
        val resolver = appContext.contentResolver
        val prefix = "${ImageDownloader.DEFAULT_MEDIA_STORE_DIR}/"
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$prefix%")
        val out = ArrayList<DiscoveredExternalFile>()
        var truncated = false
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val relCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                while (cursor.moveToNext()) {
                    if (out.size >= DownloadSecurity.MAX_SCAN_FILES) {
                        truncated = true
                        break
                    }
                    val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    if (name.isBlank()) continue
                    val rel = if (relCol >= 0) cursor.getString(relCol).orEmpty() else ""
                    val subPath = rel.removePrefix(prefix).trim('/')
                    val depth = if (subPath.isEmpty()) 0 else subPath.count { it == '/' } + 1
                    if (depth > DownloadSecurity.MAX_SCAN_DEPTH) continue
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val mod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol).coerceAtLeast(0L) else 0L
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    val uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString()).toString()
                    val (inferredId, inferredKind, inferredPage) = DownloadSecurity.inferWorkIdentityFromFileName(name)
                    out += DiscoveredExternalFile(
                        uri = uri,
                        displayName = name,
                        relativePath = if (subPath.isEmpty()) name else "$subPath/$name",
                        byteSize = size,
                        lastModifiedSec = mod,
                        mimeType = mime,
                        inferredWorkId = inferredId,
                        inferredKind = inferredKind,
                        inferredPageIndex = inferredPage,
                    )
                }
            }
        }
        return ScanDirectoryResult(out, truncated, usedMediaStoreFallback = true)
    }

    private fun scanSafTreeBounded(treeUri: Uri): ScanDirectoryResult {
        val resolver = appContext.contentResolver
        val out = ArrayList<DiscoveredExternalFile>()
        var truncated = false
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return ScanDirectoryResult(emptyList(), false, usedMediaStoreFallback = false)
        val queue = ArrayDeque<Triple<String, String, Int>>()
        queue.addLast(Triple(rootDocId, "", 0))
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (queue.isNotEmpty() && !truncated) {
            val (parentDocId, relPrefix, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                        if (name.isBlank()) continue
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                        val relPath = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < DownloadSecurity.MAX_SCAN_DEPTH) {
                                queue.addLast(Triple(docId, relPath, depth + 1))
                            }
                            continue
                        }
                        if (out.size >= DownloadSecurity.MAX_SCAN_FILES) {
                            truncated = true
                            break
                        }
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val modSec = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol).coerceAtLeast(0L) / 1000L else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                        val (inferredId, inferredKind, inferredPage) = DownloadSecurity.inferWorkIdentityFromFileName(name)
                        out += DiscoveredExternalFile(
                            uri = docUri,
                            displayName = name,
                            relativePath = relPath,
                            byteSize = size,
                            lastModifiedSec = modSec,
                            mimeType = mime,
                            inferredWorkId = inferredId,
                            inferredKind = inferredKind,
                            inferredPageIndex = inferredPage,
                        )
                    }
                }
            }
        }
        return ScanDirectoryResult(out, truncated, usedMediaStoreFallback = false)
    }

    private fun recoverOfflineIllustFromHistory(workId: String): OfflineIllustRecord? {
        val candidates = settings.current.downloadHistory.filter {
            it.workId == workId && it.kind != HistoryEntry.KIND_NOVEL && it.savedUris.isNotEmpty()
        }
        val record = candidates.firstOrNull { it.status == DownloadHistoryRecord.STATUS_COMPLETED }
            ?: candidates.firstOrNull()
            ?: return null
        val fpByUri = record.fileFingerprints.filter { it.uri.isNotBlank() }.associateBy { it.uri }
        val readable = record.savedUris.filterIndexed { idx, uriStr ->
            val fp = fpByUri[uriStr] ?: record.fileFingerprints.getOrNull(idx)
            val check = DownloadSecurity.verifyContentUri(
                context = appContext,
                uriString = uriStr,
                expectedSha256 = fp?.sha256,
                expectedSize = fp?.byteSize,
                expectNovelText = false,
            )
            if (fp != null) check.status == SingleFileVerifyStatus.VERIFIED
            else check.status == SingleFileVerifyStatus.UNVERIFIED_NO_HASH ||
                check.status == SingleFileVerifyStatus.VERIFIED
        }
        if (readable.isEmpty()) return null
        val indexed = indexUrisByPage(readable) { queryDisplayName(it) }
        val maxIdx = indexed.keys.maxOrNull() ?: return null
        val firstUri = indexed[0] ?: indexed.values.first()
        val pages = (0..maxIdx).map { idx ->
            val u = indexed[idx] ?: ""
            IllustPage(
                regularUrl = u,
                originalUrl = u,
                width = 0,
                height = 0,
                smallUrl = u,
            )
        }
        val detail = IllustDetail(
            id = record.workId,
            title = record.title.ifBlank { record.workId },
            userId = record.userId,
            userName = record.userName,
            thumbUrl = record.thumbUrl.ifBlank { firstUri },
            previewUrl = firstUri,
            originalUrl = firstUri,
            pageCount = maxOf(record.totalCount, pages.size),
            illustType = record.illustType,
            xRestrict = record.xRestrict,
            width = 0,
            height = 0,
            tags = emptyList(),
            bookmarkCount = 0,
            likeCount = 0,
            viewCount = 0,
            createDate = "",
            smallUrl = firstUri,
            aiType = record.aiType,
        )
        offlineStore.recordIllustPageUris(workId, detail, pages, indexed)
        return OfflineIllustRecord(
            detail = detail,
            pages = pages,
            localPageUris = indexed,
            updatedAt = record.createdAt,
        )
    }

    private fun recoverOfflineNovelFromHistory(workId: String): OfflineNovelRecord? {
        val candidates = settings.current.downloadHistory.filter {
            it.workId == workId && it.kind == HistoryEntry.KIND_NOVEL && it.savedUris.isNotEmpty()
        }
        val record = candidates.firstOrNull { it.status == DownloadHistoryRecord.STATUS_COMPLETED }
            ?: candidates.firstOrNull()
            ?: return null
        val fpByUri = record.fileFingerprints.filter { it.uri.isNotBlank() }.associateBy { it.uri }
        val manifestForWork = settings.trustedDownloadManifest().filter {
            it.workId == workId && it.kind == HistoryEntry.KIND_NOVEL
        }
        var matchedFp: VerifiedFileFingerprint? = null
        val localUri = record.savedUris.firstOrNull { uriStr ->
            val localFp = fpByUri[uriStr] ?: record.fileFingerprints.firstOrNull()
            if (localFp != null) {
                val check = DownloadSecurity.verifyContentUri(
                    context = appContext,
                    uriString = uriStr,
                    expectedSha256 = localFp.sha256,
                    expectedSize = localFp.byteSize,
                    expectNovelText = true,
                )
                if (check.status == SingleFileVerifyStatus.VERIFIED) {
                    matchedFp = localFp
                    true
                } else false
            } else if (manifestForWork.isNotEmpty()) {
                val check = DownloadSecurity.verifyContentUri(
                    context = appContext,
                    uriString = uriStr,
                    expectNovelText = true,
                )
                val hit = if (check.status == SingleFileVerifyStatus.UNVERIFIED_NO_HASH) {
                    manifestForWork.firstOrNull { DownloadSecurity.hashesEqual(it.sha256, check.sha256) }
                } else null
                if (hit != null) {
                    matchedFp = VerifiedFileFingerprint(
                        uri = uriStr,
                        sha256 = check.sha256,
                        byteSize = check.byteSize,
                        mimeType = check.detectedMime,
                        lastModifiedSec = check.lastModifiedSec,
                    )
                    true
                } else false
            } else {
                // Never silently trust an unhashed public .txt file in ReaderScreen.
                false
            }
        } ?: return null
        val text = runCatching {
            appContext.contentResolver.openInputStream(Uri.parse(localUri))?.use { input ->
                DownloadSecurity.readBoundedUtf8Text(input)
            }
        }.getOrNull() ?: return null
        val detail = NovelDetail(
            id = record.workId,
            title = record.title.ifBlank { record.workId },
            userId = record.userId,
            userName = record.userName,
            coverUrl = record.thumbUrl,
            description = "",
            content = text,
            embeddedImages = emptyMap(),
            tags = emptyList(),
            xRestrict = record.xRestrict,
            isLoginOnly = false,
            characterCount = text.length,
            readingTime = 0,
            bookmarkCount = 0,
            likeCount = 0,
            viewCount = 0,
            createDate = "",
            aiType = record.aiType,
        )
        offlineStore.saveNovelMetadata(detail, localUri, matchedFp)
        return OfflineNovelRecord(
            detail = detail,
            localFileUri = localUri,
            updatedAt = record.createdAt,
            localFileFingerprint = matchedFp,
        )
    }

    private fun queryDisplayName(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (col >= 0) cursor.getString(col) else null
                    } else null
                }
        }.getOrNull()
    }

    companion object {
        private val PAGE_INDEX_IN_NAME = Regex("""[_-]p(\d+)(?:\.[A-Za-z0-9]+)?$""")

        internal fun parsePageIndexFromFileName(name: String?): Int? {
            if (name.isNullOrBlank()) return null
            val match = PAGE_INDEX_IN_NAME.find(name) ?: return null
            return match.groupValues.getOrNull(1)?.toIntOrNull()
        }

        internal fun indexUrisByPage(
            uris: List<String>,
            resolveDisplayName: (String) -> String?,
        ): Map<Int, String> {
            val indexed = linkedMapOf<Int, String>()
            val unindexed = mutableListOf<String>()
            uris.forEach { uri ->
                val pageIdx = parsePageIndexFromFileName(resolveDisplayName(uri))
                if (pageIdx != null && pageIdx >= 0 && pageIdx !in indexed) {
                    indexed[pageIdx] = uri
                } else {
                    unindexed += uri
                }
            }
            var nextSlot = 0
            unindexed.forEach { uri ->
                while (nextSlot in indexed) nextSlot++
                indexed[nextSlot] = uri
                nextSlot++
            }
            return indexed
        }

        fun formatSpeed(bytesPerSecond: Long): String {
            if (bytesPerSecond <= 0L) return "0 B/s"
            val kb = bytesPerSecond / 1024.0
            if (kb < 1024.0) {
                return if (kb < 1.0) "${bytesPerSecond} B/s" else String.format(Locale.US, "%.0f KB/s", kb)
            }
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.1f MB/s", mb)
        }
    }
}
