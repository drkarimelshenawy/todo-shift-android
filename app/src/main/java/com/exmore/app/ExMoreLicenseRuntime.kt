package com.exmore.app

import android.content.Context
import com.exmore.app.licensing.*
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.io.File
import android.util.AtomicFile
import org.json.JSONObject

internal enum class LicenseCheckStep { GOOGLE_IDENTITY, APP_INTEGRITY, DEVICE_AND_SERVER, SIGNED_LEASE }

/** Single local license gate. Normal business actions never call the server. */
internal object ExMoreLicenseRuntime {
    private val lock=Any()
    // Never allow two activation/renewal requests to race for the same local signed anchor.
    private val authorizationLock=java.util.concurrent.locks.ReentrantLock()
    private data class Identity(val uid:String,val epoch:String)
    private data class Session(val identity:Identity,val storage:AndroidLeaseSupport,val gate:LeaseGate,
        val device:AndroidDeviceKey,var deviceId:String?,var anchor:LeaseGate.Anchor?,var denied:Boolean=false,var lastPoll:Long=-1,var statusInFlight:Boolean=false,var confirmedStatus:LicenseStatusContract.Outcome=LicenseStatusContract.Outcome.UNKNOWN)
    private var session:Session?=null
    private fun raw(c:Context)=c.applicationContext
    fun configured()=BuildConfig.LICENSING_KID.isNotBlank()&&BuildConfig.LICENSING_SPKI.isNotBlank()
    private fun identity(c:Context):Identity? {
        val uid=LicenseIdentity.verifiedUid(raw(c))?:return null
        val epoch=LicenseIdentity.epoch(raw(c))?:return null
        return Identity(uid,epoch)
    }
    private fun resolve(c:Context):Session? {
        val key=identity(c)?:run{session=null;return null}
        if(!configured())return null
        session?.takeIf{it.identity==key}?.let{return it}
        return runCatching{
            val storage=AndroidLeaseSupport(raw(c));val publicKey=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getUrlDecoder().decode(BuildConfig.LICENSING_SPKI)))
            val device=AndroidDeviceKey()
            Session(key,storage,LeaseGate(mapOf(BuildConfig.LICENSING_KID to publicKey),storage),device,runCatching{device.deviceId()}.getOrNull(),storage.load()).also{session=it}
        }.getOrNull()
    }
    private fun binding(s:Session)=LeaseGate.Binding("exmore",s.identity.uid,checkNotNull(s.deviceId),BuildConfig.VERSION_CODE.toLong())
    fun active(c:Context):Boolean=synchronized(lock){
        runCatching{
            val s=resolve(raw(c))?:return@synchronized false
            val local=s.gate.check(s.anchor,binding(s),s.storage.clock())
            LicenseAccessPolicy.decide(identity(c)==s.identity,local,if(s.denied)LicenseAccessPolicy.Remote.AUTHORITATIVE_DENIED else LicenseAccessPolicy.Remote.UNAVAILABLE)==LicenseAccessPolicy.Decision.ALLOW
        }.getOrDefault(false)
    }
    fun requireActive(c:Context){check(active(c)){"ExMore license required"}}
    // This hint NEVER authorizes access. It only identifies the server license to renew
    // after suspension/resume or sign-out, which still demands a fresh hardware proof.
    private fun hint(c:Context,s:Session)=AtomicFile(File(raw(c).noBackupFilesDir,"exmore_license_hint_"+java.security.MessageDigest.getInstance("SHA-256").digest(s.identity.uid.toByteArray()).joinToString(""){"%02x".format(it)}))
    private fun readHint(c:Context,s:Session):String?=runCatching{
        val f=hint(c,s);require(f.baseFile.length() in 1..4096)
        val j=JSONObject(String(f.readFully(),Charsets.UTF_8))
        require(j.getString("device")==s.deviceId)
        j.getString("license").takeIf{it.matches(Regex("[A-Za-z0-9_-]{32}"))}
    }.getOrNull()
    private fun writeHint(c:Context,s:Session,id:String){
        val value=JSONObject().put("license",id).put("device",s.deviceId).toString().toByteArray(Charsets.UTF_8)
        val f=hint(c,s);val out=f.startWrite();try{out.write(value);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}
    }
    /** Use only a confirmed denial for the same verified account and exact-bound lease. */
    private fun denyCurrent(s:Session){
        s.denied=true;s.anchor=null;s.storage.clear()
    }
    /** IO thread only. Old account responses cannot commit an anchor after account switch. */
    fun authorize(c:Context,code:String,onStep:(LicenseCheckStep)->Unit={}):Boolean {
        check(authorizationLock.tryLock()){"authorization_in_progress"}
        try{return authorizeLocked(c,code,onStep)}finally{authorizationLock.unlock()}
    }
    private fun authorizeLocked(c:Context,code:String,onStep:(LicenseCheckStep)->Unit):Boolean {
        onStep(LicenseCheckStep.GOOGLE_IDENTITY)
        val context=raw(c)
        val s=synchronized(lock){resolve(context)?:error("licensing_not_configured")}
        val account=LicenseIdentity.current(context)?:error("google_account_required")
        val previous=synchronized(lock){runCatching{s.gate.boundLicenseId(s.anchor,binding(s))}.getOrNull()?:readHint(context,s)}
        val renew=code.isBlank()&&previous!=null
        val api=LicenseApi(LicenseApi.EXPECTED_ENDPOINT,s.gate,s.storage,s.device,PlayIntegrityToken(context))
        val email=account.email?.takeIf{it.isNotBlank()}?:error("google_account_required")
        val token=LicenseIdentity.token(context,email)
        onStep(LicenseCheckStep.APP_INTEGRITY)
        val appCheck=LicenseIdentity.appCheckToken(context)
        onStep(LicenseCheckStep.DEVICE_AND_SERVER)
        val anchor=try{api.authorize(if(renew)"renew" else "activate",code.trim(),previous,s.identity.uid,BuildConfig.VERSION_CODE.toLong(),token,appCheck)}
        catch(e:LicenseApi.HttpFailure){
            // A failed new activation never clears an unrelated existing license. A transport failure never revokes.
            if(renew&&LicenseAccessPolicy.authoritativeDenial(e.status,e.code))synchronized(lock){if(identity(context)==s.identity&&session===s)denyCurrent(s)}
            throw e
        }
        onStep(LicenseCheckStep.SIGNED_LEASE)
        val verifiedDeviceId=s.device.deviceId()
        synchronized(lock){
            check(identity(context)==s.identity&&session===s){"account_changed"}
            s.deviceId=verifiedDeviceId
            check(s.gate.check(anchor,binding(s),s.storage.clock())==LeaseGate.Status.ACTIVE)
            s.storage.save(anchor);s.anchor=anchor;s.denied=false;s.confirmedStatus=LicenseStatusContract.Outcome.UNKNOWN;s.lastPoll=-1
            runCatching{writeHint(context,s,checkNotNull(s.gate.boundLicenseId(anchor,binding(s))))}
        }
        return active(context)
    }
    /** No renewal or new attestation. The server sees only an existing signed lease and
     * a fresh proof of its persistent key. All failed HTTP/parse/transport attempts are UNKNOWN. */
    fun pollStatus(c:Context):LicenseStatusContract.Outcome {
        val context=raw(c)
        val request=synchronized(lock){
            val s=resolve(context)?:return LicenseStatusContract.Outcome.UNKNOWN
            val anchor=s.anchor?:return LicenseStatusContract.Outcome.UNKNOWN
            val now=android.os.SystemClock.elapsedRealtime()
            if(s.denied||s.statusInFlight||(s.lastPoll>=0&&now-s.lastPoll<30000L))return LicenseStatusContract.Outcome.UNKNOWN
            val snapshot=runCatching{s.gate.statusSnapshot(anchor,binding(s),s.storage.clock())}.getOrNull()?:return LicenseStatusContract.Outcome.UNKNOWN
            s.statusInFlight=true;s.lastPoll=now
            Triple(s,anchor,snapshot)
        }
        val (s,anchor,snapshot)=request
        val outcome=try{
            val account=LicenseIdentity.current(context)?:error("google_account_required")
            val email=account.email?.takeIf{it.isNotBlank()}?:error("google_account_required")
            val token=LicenseIdentity.token(context,email,false)
            val appCheck=LicenseIdentity.appCheckToken(context)
            val api=LicenseApi(LicenseApi.EXPECTED_ENDPOINT,s.gate,s.storage,s.device,null)
            api.checkStatus(snapshot,token,appCheck)
        }catch(e:Exception){LicenseStatusContract.Outcome.UNKNOWN}
        synchronized(lock){
            s.statusInFlight=false
            // A reply from an old account, old lease or replaced session is not authoritative.
            if(identity(context)!=s.identity||session!==s||s.anchor!==anchor)return LicenseStatusContract.Outcome.UNKNOWN
            if(outcome.confirmedDenial()){
                s.confirmedStatus=outcome
                // Set the in-memory denial before storage invalidation; no business data is touched.
                runCatching{denyCurrent(s)}
            } else if(outcome==LicenseStatusContract.Outcome.ACTIVE){s.confirmedStatus=outcome}
            // ACTIVE proves only state; it does not refresh expiration, anchor, or lease.
            return outcome
        }
    }
    fun confirmedStatus(c:Context)=synchronized(lock){resolve(raw(c))?.confirmedStatus?:LicenseStatusContract.Outcome.UNKNOWN}
    data class SettingsInfo(val email:String,val lease:LeaseGate.DisplayInfo,val lastConfirmed:LicenseStatusContract.Outcome)
    /** Passive read. The gate remains authoritative; no renewal, network request or anchor mutation. */
    fun settingsInfo(c:Context):SettingsInfo?=synchronized(lock){
        runCatching{
            val context=raw(c)
            val s=resolve(context)?:return@synchronized null
            if(s.denied)return@synchronized null
            val account=LicenseIdentity.current(context)?:return@synchronized null
            val info=s.gate.displayInfo(s.anchor,binding(s),s.storage.clock())?:return@synchronized null
            if(identity(context)!=s.identity||session!==s)return@synchronized null
            val email=account.email?.takeIf{it.isNotBlank()}?:return@synchronized null
            SettingsInfo(email,info,s.confirmedStatus)
        }.getOrNull()
    }
    fun clearForSignOut(c:Context){synchronized(lock){
        session?.let{it.denied=true;it.anchor=null};session=null
        AndroidLeaseSupport(raw(c)).clear()
    }}
}
