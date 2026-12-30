package com.exmore.app.appcore

import android.content.Context
import com.exmore.app.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Presentation state only; WorkManager owns the foreground transfer and persistent request. */
object AppCoreUpdateSession {
    enum class Stage { IDLE, CONNECTING, WAITING_NETWORK, DOWNLOADING, DOWNLOADED, HASH, COMPATIBILITY, READY,
        CHECKING_POLICY, INSTALL_PERMISSION, INSTALLER_OPENED, WAITING_INSTALL, CANCELLED, ERROR }
    data class State(val release: AppCorePolicyV2.Release? = null, val stage: Stage = Stage.IDLE,
        val received: Long = 0, val total: Long = 0, val speed: Long? = null, val remainingSeconds: Long? = null,
        val file: File? = null) {
        val busy get() = stage in setOf(Stage.CONNECTING,Stage.WAITING_NETWORK,Stage.DOWNLOADING,Stage.DOWNLOADED,Stage.HASH,Stage.COMPATIBILITY,Stage.CHECKING_POLICY)
    }
    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workerId: UUID? = null
    private val installing = AtomicBoolean(false)

    @Synchronized fun start(context: Context, release: AppCorePolicyV2.Release) {
        if (mutable.value.busy || installing.get()) return
        val app = context.applicationContext
        val initial = runCatching { AppCoreApkDownload.retainedBytes(app,release) }.getOrDefault(0L)
        mutable.value = State(release,Stage.CONNECTING,received=initial,total=release.bytes)
        val request = AppCoreUpdateWorker.request(release)
        try {
            val work = WorkManager.getInstance(app)
            val operation = work.enqueueUniqueWork(AppCoreUpdateWorker.UNIQUE_WORK,ExistingWorkPolicy.KEEP,request)
            scope.launch {
                try {
                    operation.result.get(15,TimeUnit.SECONDS)
                    val active = activeWork(work)
                    synchronized(this@AppCoreUpdateSession) {
                        // A duplicate notification/manual tap joins the same durable job. A job for
                        // an older policy cannot be replaced while it is writing.
                        if (active != null && AppCoreUpdateWorker.tag(release) in active.tags &&
                            AppCoreUpdateWorker.same(mutable.value.release,release) && mutable.value.busy) {
                            if (workerId != active.id) workerId = active.id
                            if (active.state != WorkInfo.State.RUNNING && mutable.value.stage == Stage.CONNECTING)
                                mutable.value = mutable.value.copy(stage=Stage.WAITING_NETWORK)
                        } else if (active != null && AppCoreUpdateWorker.same(mutable.value.release,release) &&
                            mutable.value.stage == Stage.CONNECTING) {
                            mutable.value = mutable.value.copy(stage=Stage.ERROR)
                        }
                    }
                } catch (_: Exception) {
                    synchronized(this@AppCoreUpdateSession) {
                        if (AppCoreUpdateWorker.same(mutable.value.release,release) && mutable.value.stage == Stage.CONNECTING)
                            mutable.value = mutable.value.copy(stage=Stage.ERROR)
                    }
                }
            }
        } catch (_: Exception) { mutable.value = mutable.value.copy(stage=Stage.ERROR) }
    }

    private fun activeWork(work: WorkManager) = work.getWorkInfosForUniqueWork(AppCoreUpdateWorker.UNIQUE_WORK)
        .get(5,TimeUnit.SECONDS).firstOrNull { !it.state.isFinished }

    /** Reattach after process restart to WorkManager's persisted job or verify an already downloaded file. */
    fun restore(context: Context, release: AppCorePolicyV2.Release) {
        val app = context.applicationContext
        scope.launch {
            val current = mutable.value
            if (current.busy || (AppCoreUpdateWorker.same(current.release,release) && current.file != null)) return@launch
            val partialBytes = runCatching { AppCoreApkDownload.retainedBytes(app,release) }.getOrDefault(0L)
            val active = runCatching { activeWork(WorkManager.getInstance(app)) }.getOrNull()
            if (active != null && AppCoreUpdateWorker.tag(release) in active.tags) {
                synchronized(this@AppCoreUpdateSession) {
                    if (!mutable.value.busy && mutable.value.file == null) {
                        workerId = active.id
                        mutable.value = State(release,Stage.WAITING_NETWORK,received=partialBytes,total=release.bytes)
                    }
                }
                return@launch
            }
            val file = runCatching { AppCoreApkDownload.completedFile(app,release) }.getOrNull() ?: return@launch
            val verified = file.isFile && runCatching {
                AppCoreApkDownload.verify(app,file,release,AppCoreApkDownload.Control()) {}
            }.isSuccess
            synchronized(this@AppCoreUpdateSession) {
                if (!mutable.value.busy && (mutable.value.file == null || !AppCoreUpdateWorker.same(mutable.value.release,release))) {
                    if (verified) mutable.value = State(release,Stage.READY,release.bytes,release.bytes,file=file)
                    else if (partialBytes > 0) mutable.value = State(release,Stage.CANCELLED,partialBytes,release.bytes)
                }
            }
        }
    }

    @Synchronized internal fun workerStarted(id: UUID, release: AppCorePolicyV2.Release, retained: Long): Boolean {
        if (mutable.value.stage == Stage.CANCELLED && AppCoreUpdateWorker.same(mutable.value.release,release)) return false
        workerId = id
        val uiRelease = mutable.value.release?.takeIf { AppCoreUpdateWorker.same(it,release) } ?: release
        mutable.value = State(uiRelease,Stage.CONNECTING,received=retained,total=release.bytes)
        return true
    }
    @Synchronized internal fun workerPhase(id: UUID, phase: AppCoreApkDownload.Phase) {
        if (workerId != id || mutable.value.stage == Stage.CANCELLED) return
        // READY is published only with its verified File in workerReady.
        if (phase != AppCoreApkDownload.Phase.READY) mutable.value = mutable.value.copy(stage=Stage.valueOf(phase.name))
    }
    @Synchronized internal fun workerProgress(id: UUID, count: Long, total: Long, elapsed: Long, initial: Long) {
        if (workerId != id || mutable.value.stage == Stage.CANCELLED) return
        val speed = if(elapsed >= 2000 && count > initial) (count-initial)*1000/elapsed else null
        mutable.value = mutable.value.copy(received=count,total=total,speed=speed,
            remainingSeconds=if(speed != null && speed > 0) (total-count)/speed else null)
    }
    @Synchronized internal fun workerReady(id: UUID, file: File) {
        if (workerId != id || mutable.value.stage == Stage.CANCELLED) return
        mutable.value = mutable.value.copy(file=file,stage=Stage.READY,received=mutable.value.total,speed=null,remainingSeconds=null)
    }
    @Synchronized internal fun workerWaiting(id: UUID, retained: Long?) {
        if (workerId != id) return
        if (mutable.value.stage == Stage.CANCELLED) {
            if (retained != null) mutable.value = mutable.value.copy(received=retained)
            return
        }
        if (!mutable.value.busy) return
        mutable.value = mutable.value.copy(stage=Stage.WAITING_NETWORK,received=retained ?: mutable.value.received,
            speed=null,remainingSeconds=null)
    }
    @Synchronized internal fun workerFailed(id: UUID, retained: Long) {
        if (workerId != id || mutable.value.stage == Stage.CANCELLED) return
        mutable.value = mutable.value.copy(stage=Stage.ERROR,received=retained,speed=null,remainingSeconds=null)
    }
    @Synchronized fun cancel(context: Context) {
        if (!mutable.value.busy || mutable.value.stage == Stage.CHECKING_POLICY) return
        mutable.value = mutable.value.copy(stage=Stage.CANCELLED,speed=null,remainingSeconds=null)
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(AppCoreUpdateWorker.UNIQUE_WORK)
    }
    suspend fun prepareInstall(context: Context): File? = withContext(Dispatchers.IO) {
        if(!installing.compareAndSet(false,true)) return@withContext null
        try {
            val previous = mutable.value
            val r = requireNotNull(previous.release); val file = requireNotNull(previous.file)
            mutable.value = previous.copy(stage=Stage.CHECKING_POLICY)
            val current = requireNotNull(AppCorePolicyV2.check(BuildConfig.VERSION_CODE).release)
            require(current.code == r.code && current.sha256 == r.sha256 && current.signerSha256 == r.signerSha256 &&
                current.url == r.url && current.bytes == r.bytes) { "Policy is no longer available" }
            AppCoreApkDownload.verify(context.applicationContext,file,current,AppCoreApkDownload.Control()) { phase ->
                mutable.value = mutable.value.copy(stage=Stage.valueOf(phase.name))
            }
            mutable.value = mutable.value.copy(stage=Stage.READY)
            file
        } catch (e: kotlinx.coroutines.CancellationException) {
            mutable.value = mutable.value.copy(stage=if (mutable.value.file != null) Stage.READY else Stage.CANCELLED)
            throw e
        }
        catch (_: Exception) { mutable.value = mutable.value.copy(stage=Stage.ERROR,file=null); null }
        finally { installing.set(false) }
    }
    fun permissionRequired() { mutable.value = mutable.value.copy(stage=Stage.INSTALL_PERMISSION) }
    fun installerOpened() { mutable.value = mutable.value.copy(stage=Stage.INSTALLER_OPENED) }
    fun waitingForInstaller() { if(mutable.value.stage==Stage.INSTALLER_OPENED) mutable.value=mutable.value.copy(stage=Stage.WAITING_INSTALL) }
}
