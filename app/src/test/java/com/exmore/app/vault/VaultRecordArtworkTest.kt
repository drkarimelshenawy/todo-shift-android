package com.exmore.app.vault

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VaultRecordArtworkTest {
    @Test fun knownProviderIsInferredFromTitleButExplicitChoiceWins() {
        val record=JSONObject().put("type","ACCOUNT").put("title","حساب Gmail")
        assertEquals(VaultArtwork.GMAIL,record.vaultArtwork())
        assertEquals(VaultArtwork.X,record.put("artwork","X").vaultArtwork())
        assertNull(record.put("artwork","").vaultArtwork())
    }

    @Test fun walletAndCardChoicesStayDistinctWithSafeFallbacks() {
        assertTrue(VaultArtwork.CREDIT in VaultArtwork.choices(VaultTemplate.CARD))
        assertTrue(VaultArtwork.DEBIT in VaultArtwork.choices(VaultTemplate.CARD))
        assertTrue(VaultArtwork.WE in VaultArtwork.choices(VaultTemplate.WALLET))
        assertFalse(VaultArtwork.WE in VaultArtwork.choices(VaultTemplate.CARD))
        val legacy = JSONObject().put("type", "CARD").put("artwork", "WE")
        assertEquals(VaultTemplate.WALLET, legacy.vaultFinalType())
        assertEquals(VaultArtwork.WE, legacy.vaultArtwork())
        assertEquals("CARD", legacy.optString("type"))
        assertNull(JSONObject().put("type","NOTE").put("artwork","CREDIT").vaultArtwork())
        assertNull(JSONObject().put("type","CARD").put("artwork","future").vaultArtwork())
    }

    @Test fun privateFieldsNeverDetermineWhichBrandIsShown() {
        val record=JSONObject().put("type","ACCOUNT").put("title","Private")
            .put("value","private@gmail.com").put("category","Hidden")
        assertNull(record.vaultArtwork())
    }
    @Test fun brandedChoicesUseDistinctOfflineLogosWithoutReplacingGenericChoices() {
        val accounts = VaultArtwork.choices(VaultTemplate.ACCOUNT).filter { !it.isWallet && it != VaultArtwork.EMAIL }
        val wallets = VaultArtwork.choices(VaultTemplate.WALLET).filter { it != VaultArtwork.WALLET }
        val logoIds = (accounts + wallets).map { it.officialLogoRes() }
        assertTrue(logoIds.none { it == null })
        assertEquals(logoIds.size, logoIds.toSet().size)
        assertNull(VaultArtwork.EMAIL.officialLogoRes())
        assertNull(VaultArtwork.WALLET.officialLogoRes())
        assertNull(VaultArtwork.CREDIT.officialLogoRes())

        val bankLogos = VaultBankArtwork.entries.mapNotNull { it.officialLogoRes() }
        assertEquals(VaultBankArtwork.entries.size, bankLogos.size)
        assertEquals(bankLogos.size, bankLogos.toSet().size)
        listOf(VaultBankArtwork.NBE, VaultBankArtwork.MISR, VaultBankArtwork.CIB).forEach {
            assertNotNull(it.officialLogoRes())
            assertEquals(it, VaultBankArtwork.resolve(JSONObject().put("bankArtwork", it.name)))
        }
    }
}
