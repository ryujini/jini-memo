package com.jinisoft.jinimemo.sync

import com.jinisoft.jinimemo.auth.DriveConsentRequired
import com.jinisoft.jinimemo.data.NoteSync
import com.jinisoft.jinimemo.data.NotesJson
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.drive.DriveClient
import com.jinisoft.jinimemo.drive.DriveException
import com.jinisoft.jinimemo.net.NetworkGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 화면에 보여 줄 동기화 상태. */
enum class SyncState { IDLE, SYNCING, SYNCED, ERROR }

/**
 * 폰의 메모와 사용자 Google 드라이브의 `appDataFolder/jinimemo_notes.json` 을 맞춥니다.
 *
 * - 로그인하면 양쪽을 한 번 합칩니다(폰에만 있던 메모는 드라이브로 올라갑니다).
 * - 폰에서 고치면 잠시 뒤 드라이브에 올립니다(연속 입력은 한 번으로 모아 올림).
 * - 20초마다 드라이브를 살펴 다른 폰에서 바뀐 내용을 내려받습니다.
 * - 지운 메모는 `deleted = true` 로 남겨 두어 다른 폰에도 삭제가 전달됩니다.
 */
class DriveNotesSync(
    private val store: NotesLocalStore,
    private val drive: DriveClient,
    private val onLocalChanged: () -> Unit,
    private val onState: (SyncState, String?) -> Unit,
    /** 외부 인터넷 연결이 허용되어 있는지(설정 › 인터넷). 꺼져 있으면 드라이브를 건드리지 않습니다. */
    private val online: () -> Boolean = { NetworkGate.isAllowed },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private var fileId: String? = null
    private var lastModified: String? = null
    private var pollJob: Job? = null
    private var uploadJob: Job? = null
    /** 로그인해 동기화를 켜 둔 상태인지. 로그아웃하면 false 가 되어 드라이브를 건드리지 않습니다. */
    private var active = false

    fun start() {
        stop()
        if (!online()) {
            onState(SyncState.IDLE, NETWORK_OFF_MESSAGE)
            return
        }
        active = true
        pollJob = scope.launch {
            onState(SyncState.SYNCING, null)
            try {
                merge(force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onState(SyncState.ERROR, driveMessage(e))
            }
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (!online()) continue
                try {
                    merge()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onState(SyncState.ERROR, driveMessage(e))
                }
            }
        }
    }

    fun stop() {
        active = false
        pollJob?.cancel()
        uploadJob?.cancel()
        pollJob = null
        uploadJob = null
        fileId = null
        lastModified = null
        onState(SyncState.IDLE, null)
    }

    /** 폰에서 저장한 뒤 부릅니다. 잠깐 모았다가 한 번에 올립니다. */
    fun publish() {
        if (!active || !online()) return
        uploadJob?.cancel()
        uploadJob = scope.launch {
            delay(UPLOAD_DELAY_MS)
            try {
                mutex.withLock { uploadLocked() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onState(SyncState.ERROR, driveMessage(e))
            }
        }
    }

    /** 다른 폰에서 온 변경을 지금 당장 확인합니다(앱을 다시 열었을 때 등). */
    fun pullNow() {
        if (!online()) return
        scope.launch {
            try {
                merge()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onState(SyncState.ERROR, driveMessage(e))
            }
        }
    }

    private suspend fun merge(force: Boolean = false) = mutex.withLock {
        if (!online()) {
            onState(SyncState.IDLE, NETWORK_OFF_MESSAGE)
            return@withLock
        }
        onState(SyncState.SYNCING, null)
        val id = fileId ?: drive.findFile(NotesJson.FILE_NAME)
        if (id == null) {
            // 드라이브에 아직 파일이 없으면 지금 폰의 메모로 만듭니다.
            uploadLocked()
            return@withLock
        }
        fileId = id
        val file = drive.download(id)
        if (!force && file.modifiedTime == lastModified) {
            onState(SyncState.SYNCED, null)
            return@withLock
        }
        lastModified = file.modifiedTime

        val remote = NotesJson.decode(file.json)?.notes.orEmpty()
        val plan = NoteSync.plan(store.loadAll(), remote.associateBy { it.id })
        if (plan.toLocal.isNotEmpty()) {
            store.upsertAll(plan.toLocal)
            onLocalChanged()
        }
        if (plan.toRemote.isNotEmpty()) {
            uploadLocked()
        } else {
            onState(SyncState.SYNCED, null)
        }
    }

    private suspend fun uploadLocked() {
        val json = NotesJson.encode(store.loadAll(), System.currentTimeMillis())
        val existing = fileId
        val saved = if (existing == null) {
            drive.create(NotesJson.FILE_NAME, json)
        } else {
            try {
                drive.update(existing, json)
            } catch (e: DriveException) {
                // 다른 곳에서 파일을 지운 경우를 대비해 한 번 새로 만듭니다.
                if (e.code == 404) drive.create(NotesJson.FILE_NAME, json) else throw e
            }
        }
        fileId = saved.id
        lastModified = saved.modifiedTime
        onState(SyncState.SYNCED, null)
    }

    /** 권한 문제는 사용자가 설정에서 고칠 수 있게 안내합니다. */
    private fun driveMessage(e: Throwable): String = when {
        e is DriveConsentRequired -> "드라이브 접근 권한이 필요합니다. 설정에서 '드라이브 다시 연결'을 눌러 주세요."
        e is DriveException && e.code == 403 -> "드라이브 권한이 없습니다. 설정에서 '드라이브 다시 연결'을 눌러 주세요."
        else -> e.message ?: "동기화 중 문제가 생겼습니다."
    }

    private companion object {
        const val UPLOAD_DELAY_MS = 900L
        const val POLL_INTERVAL_MS = 20_000L

        /** '외부 인터넷 연결 허용'이 꺼져 있을 때 설정 화면에 보여 줄 한 줄. */
        val NETWORK_OFF_MESSAGE = NetworkGate.blockedMessage("드라이브 동기화")
    }
}
