package com.exmore.app.appcore

import android.content.Context
import com.exmore.app.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Process-scoped state, independent of dialogs/activities. Partial files survive process restart. */
object AppCoreUpdateSession {
    enum class Stage { IDLE, CONNECTING, DOWNLOADING, DOWNLOADED, HASH, COMPATIBILITY, READY,
        CHECKING_POLICY, INSTALL_PERMISSION, INSTALLER_OPENED, WAITING_INSTALL, CANCELLED, ERROR }
    data class State(val release: AppCorePolicyV2.Release? = null, val stage: Stage = Stage.IDLE,
        val received: Long = 0, val total: Long = 0, val speed: Long? = null, val remainingSeconds: Long? = null,
        val file: File? = null) {
        val busy get() = stage in setOf(Stage.CONNECTING,Stage.DOWNLOADING,Stage.DOWNLOADED,Stage.HASH,Stage.COMPATIBILITY,Stage.CHECKING_POLICY)
    }
    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var control = AppCoreApkDownload.Control()
    private val installing = AtomicBoolean(false)
    @Synchronized fun start(context: Context, release: AppCorePolicyV2.Release) {
        if (job?.isActive == true || installing.get()) return
        val app = context.applicationContext
        control = AppCoreApkDownload.Control()
        val currentControl = control
        mutable.value = State(release,Stage.CONNECTING,total=release.bytes)
        job = scope.launch {
            try {
                val active = requireNotNull(AppCorePolicyV2.check(BuildConfig.VERSION_CODE).release)
                require(active.code == release.code && active.sha256 == release.sha256 && active.url == release.url &&
                    active.bytes == release.bytes && active.signerSha256 == release.signerSha256)
                val file = AppCoreApkDownload.download(app,release,currentControl,
                    phase = { p -> mutable.value = mutable.value.copy(stage=Stage.valueOf(p.name)) },
                    progress = { count,total,elapsed,initial ->
                        val speed = if(elapsed >= 2000 && count > initial) (count-initial)*1000/elapsed else null
                        mutable.value = mutable.value.copy(received=count,total=total,speed=speed,
                            remainingSeconds=if(speed != null && speed > 0) (total-count)/speed else null)
                    })
                mutable.value = mutable.value.copy(file=file,stage=Stage.READY)
            } catch (_: java.util.concurrent.CancellationException) {
                mutable.value = mutable.value.copy(stage=Stage.CANCELLED)
            } catch (_: Exception) { AppCoreEventCounters.event(app,"updatesFailed"); mutable.value = mutable.value.copy(stage=Stage.ERROR) }
        }
    }
    fun cancel() { control.cancel() }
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
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { mutable.value = mutable.value.copy(stage=Stage.ERROR,file=null); null }
        finally { installing.set(false) }
    }
    fun permissionRequired() { mutable.value = mutable.value.copy(stage=Stage.INSTALL_PERMISSION) }
    fun installerOpened() { mutable.value = mutable.value.copy(stage=Stage.INSTALLER_OPENED) }
    fun waitingForInstaller() { if(mutable.value.stage==Stage.INSTALLER_OPENED) mutable.value=mutable.value.copy(stage=Stage.WAITING_INSTALL) }
}
