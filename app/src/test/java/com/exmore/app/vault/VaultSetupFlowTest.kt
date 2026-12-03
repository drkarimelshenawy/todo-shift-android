package com.exmore.app.vault

import org.junit.Assert.*
import org.junit.Test

class VaultSetupFlowTest {
    private val key=VaultCrypto.recoveryKey()
    private fun allowed(step:Int,secret:String="4821",confirm:String="4821",length:Int=4,
        saved:Boolean=true,entered:String=key,newVault:Boolean=true,recovery:String="",
        setup:Boolean=true,kind:VaultCredential=VaultCredential.PIN)=
        VaultSetupFlow.canContinue(kind,secret,confirm,length,setup,newVault,step,recovery,key,saved,entered)

    @Test fun fourDigitSetupRequiresTheChosenLengthAndIndependentConfirmation(){
        assertTrue(allowed(0))
        assertFalse(allowed(0,secret="482"))
        assertFalse(allowed(0,length=6))
        assertFalse(allowed(1,confirm="4822"))
        assertTrue(allowed(1))
        assertFalse(allowed(2,saved=false))
        assertTrue(allowed(2))
        assertFalse(allowed(3,entered=""))
        assertFalse(allowed(3,entered=VaultCrypto.recoveryKey()))
        assertFalse(allowed(3,confirm="4822"))
        assertTrue(allowed(3,entered=key.replace("-","").lowercase()))
    }

    @Test fun unlockAcceptsExistingLongerPinsWithoutRequiringSetupLength(){
        assertTrue(allowed(0,secret="12345678",setup=false,length=4))
        assertFalse(allowed(0,secret="123",setup=false))
    }

    @Test fun recoveryRequiresRealKeyFormatAndNewCredentialConfirmation(){
        assertFalse(allowed(0,newVault=false))
        assertTrue(allowed(0,newVault=false,recovery=key))
        assertFalse(allowed(1,newVault=false,recovery=key,confirm="4822"))
        assertTrue(allowed(1,newVault=false,recovery=key))
        assertFalse(allowed(3,newVault=false,recovery=key))
    }

    @Test fun patternMustBeDistinctAndConfirmed(){
        assertFalse(allowed(0,kind=VaultCredential.PATTERN,secret="012343"))
        assertTrue(allowed(0,kind=VaultCredential.PATTERN,secret="012345"))
        assertTrue(allowed(0,kind=VaultCredential.PATTERN,secret="0123"))
        assertFalse(allowed(0,kind=VaultCredential.PATTERN,secret="012"))
        assertTrue(allowed(1,kind=VaultCredential.PATTERN,secret="0123",confirm="0123"))
        assertFalse(allowed(1,kind=VaultCredential.PATTERN,secret="0123",confirm="0124"))
        assertFalse(allowed(1,kind=VaultCredential.PATTERN,secret="012345",confirm="012346"))
        assertTrue(allowed(1,kind=VaultCredential.PATTERN,secret="012345",confirm="012345"))
    }
}
