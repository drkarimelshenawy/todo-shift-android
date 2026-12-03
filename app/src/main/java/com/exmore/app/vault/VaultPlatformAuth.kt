package com.exmore.app.vault

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Independent per-use authenticated key wrappers. Never combines credential and biometric authenticators. */
internal object VaultPlatformAuth {
    enum class Method { BIOMETRIC, DEVICE }
    private fun prefs(c:Context)=c.getSharedPreferences("exmore_vault_platform_wrap_v1",0)
    private fun alias(m:Method)="exmore-vault-auth-v1-"+m.name
    private fun keys()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    fun enabled(c:Context,m:Method)=prefs(c).contains(m.name)
    @RequiresApi(30) private fun mask(m:Method)=when(m){
        Method.BIOMETRIC->BiometricManager.Authenticators.BIOMETRIC_STRONG
        Method.DEVICE->BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
    fun supported(c:Context,m:Method):Boolean=Build.VERSION.SDK_INT>=30 && runCatching {
        c.getSystemService(BiometricManager::class.java)?.canAuthenticate(mask(m))==BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)
    fun disable(c:Context,m:Method) {
        check(prefs(c).edit().remove(m.name).commit())
        keys().deleteEntry(alias(m))
    }
    fun disableAll(c:Context){Method.entries.forEach{disable(c,it)}}
    @RequiresApi(30) private fun newKey(m:Method):SecretKey {
        val auth=if(m==Method.BIOMETRIC)KeyProperties.AUTH_BIOMETRIC_STRONG else KeyProperties.AUTH_DEVICE_CREDENTIAL
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias(m),KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true).setUserAuthenticationParameters(0,auth)
                .setInvalidatedByBiometricEnrollment(m==Method.BIOMETRIC).build())
        }.generateKey()
    }
    @RequiresApi(30) private fun prompt(c:Context,m:Method,cipher:Cipher,title:String,cancel:String,signal:CancellationSignal,
        success:(Cipher)->Unit,failure:()->Unit) {
        val builder=BiometricPrompt.Builder(c).setTitle(title).setAllowedAuthenticators(mask(m))
        if(m==Method.BIOMETRIC)builder.setNegativeButton(cancel,c.mainExecutor){_,_->failure()}
        builder.build().authenticate(BiometricPrompt.CryptoObject(cipher),signal,c.mainExecutor,
            object:BiometricPrompt.AuthenticationCallback(){
                override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){
                    val authorized=result.cryptoObject?.cipher
                    if(signal.isCanceled||authorized==null)failure() else success(authorized)
                }
                override fun onAuthenticationError(errorCode:Int,errString:CharSequence){failure()}
            })
    }
    @RequiresApi(30) fun enroll(c:Context,m:Method,title:String,cancel:String,signal:CancellationSignal,
        activeKey:()->ByteArray?,done:(Boolean)->Unit){
        try{
            require(supported(c,m));require(!enabled(c,m))
            val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,newKey(m))}
            prompt(c,m,cipher,title,cancel,signal,{ authorized->
                val key=activeKey()
                val ok=key!=null && runCatching{
                    authorized.updateAAD(alias(m).toByteArray())
                    val sealed=authorized.iv+authorized.doFinal(key)
                    check(prefs(c).edit().putString(m.name,Base64.encodeToString(sealed,Base64.NO_WRAP)).commit())
                }.isSuccess
                if(!ok)runCatching{disable(c,m)}
                done(ok)
            },{runCatching{disable(c,m)};done(false)})
        }catch(_:Exception){runCatching{disable(c,m)};done(false)}
    }
    @RequiresApi(30) fun unlock(c:Context,m:Method,title:String,cancel:String,signal:CancellationSignal,done:(ByteArray?)->Unit){
        try{
            require(supported(c,m))
            val sealed=Base64.decode(requireNotNull(prefs(c).getString(m.name,null)),Base64.NO_WRAP)
            require(sealed.size==60)
            val secret=keys().getKey(alias(m),null) as SecretKey
            val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{
                init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,sealed.copyOfRange(0,12)))
            }
            prompt(c,m,cipher,title,cancel,signal,{ authorized->
                val key=runCatching{authorized.updateAAD(alias(m).toByteArray());authorized.doFinal(sealed,12,sealed.size-12)}.getOrNull()
                if(key==null){done(null);return@prompt}
                if(runCatching{VaultStore(c).verifyKey(key)}.isSuccess)done(key)
                else{key.fill(0);done(null)}
            },{done(null)})
        }catch(_:Exception){done(null)}
    }
}
