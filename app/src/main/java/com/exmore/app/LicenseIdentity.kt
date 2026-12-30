package com.exmore.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.exmore.app.cloud.GoogleAccountStore
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import java.util.concurrent.TimeUnit

internal object LicenseIdentity {
    @Synchronized private fun app(c:Context):FirebaseApp {
        val base=FirebaseApp.getInstance()
        check(base.options.projectId=="appcore-2026" && base.options.applicationId=="1:316863421809:android:65ce4eb0f7ea7bd34f2ad0")
        return FirebaseApp.getApps(c).firstOrNull{it.name=="exmore-licensing"}
            ?: FirebaseApp.initializeApp(c.applicationContext,base.options,"exmore-licensing")
    }
    private fun auth(c:Context)=FirebaseAuth.getInstance(app(c))
    fun current(c:Context)=GoogleAccountStore(c).account()
    private fun verified(c:Context)=runCatching{
        val email=current(c)?.email?.takeIf{it.isNotBlank()}?:return@runCatching null
        auth(c).currentUser?.takeIf{!it.isAnonymous&&it.isEmailVerified&&!it.email.isNullOrBlank()&&it.email.equals(email,true)&&it.providerData.any{p->p.providerId=="google.com"}}
    }.getOrNull()
    fun verifiedUid(c:Context)=verified(c)?.uid
    fun epoch(c:Context)=if(verifiedUid(c)!=null)GoogleAccountStore(c).session() else null
    fun signIn(c:Context,googleToken:String,email:String){
        val user=Tasks.await(auth(c).signInWithCredential(GoogleAuthProvider.getCredential(googleToken,null)),30,TimeUnit.SECONDS).user
        check(user!=null&&!user.isAnonymous&&user.isEmailVerified&&user.email.equals(email,true)&&user.providerData.any{it.providerId=="google.com"})
    }
    fun token(c:Context,email:String,forceRefresh:Boolean=true):String{
        val user=checkNotNull(verified(c));check(user.email.equals(email,true))
        val result=Tasks.await(user.getIdToken(forceRefresh),20,TimeUnit.SECONDS)
        check(result.claims["email_verified"]==true&&verifiedUid(c)==user.uid)
        return checkNotNull(result.token)
    }
    fun appCheckToken(c:Context):String{
        val check=FirebaseAppCheck.getInstance(app(c))
        check.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        return Tasks.await(check.getAppCheckToken(false),25,TimeUnit.SECONDS).token
    }
    fun signOut(c:Context){auth(c).signOut()}
    fun redirect(a:Activity){
        if(a.isFinishing||a.isDestroyed)return
        a.startActivity(Intent(a,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        a.finish()
    }
}
