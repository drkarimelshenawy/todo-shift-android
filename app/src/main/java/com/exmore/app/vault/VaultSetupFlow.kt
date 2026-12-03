package com.exmore.app.vault

/** Shared gate policy: no create action before a verified credential and recovery proof. */
internal object VaultSetupFlow {
    fun canContinue(kind:VaultCredential,secret:String,confirm:String,pinLength:Int,
        setup:Boolean,newVault:Boolean,step:Int,recovery:String,generated:String,
        saved:Boolean,recoveryConfirm:String):Boolean {
        val chars=secret.toCharArray()
        val credentialValid=try {
            kind.valid(chars)&&(!setup||kind!=VaultCredential.PIN||secret.length==pinLength)
        }finally{chars.fill('\u0000')}
        if(!setup)return credentialValid
        val recoveryValid=newVault||runCatching{VaultCrypto.decodeRecovery(recovery).fill(0)}.isSuccess
        return when(step){
            0->credentialValid&&recoveryValid
            1->credentialValid&&secret==confirm&&recoveryValid
            2->newVault&&credentialValid&&secret==confirm&&generated.isNotEmpty()&&saved
            3->newVault&&credentialValid&&secret==confirm&&saved&&VaultCrypto.recoveryMatches(generated,recoveryConfirm)
            else->false
        }
    }
}
