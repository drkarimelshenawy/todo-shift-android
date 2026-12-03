package com.exmore.app.vault

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VaultFinalRecordFieldsTest {
    private fun field(id:String,name:String,kind:String,value:String)=
        JSONObject().put("id",id).put("name",name).put("kind",kind).put("value",value)

    @Test fun unmappedCardFieldsAndMetadataStayUntouched() {
        val name=field("legacy_cardholder","Cardholder","TEXT","Fixture Holder").put("future",true)
        val pan=field("legacy_number","Card number","SECRET","0000 0000 0000 1234").put("future",7)
        val card=VaultFinalRecordFields(JSONObject().put("fields",JSONArray().put(name).put(pan)),VaultTemplate.CARD)
        assertEquals("0000 0000 0000 1234",card.value(VaultFinalRole.NUMBER))
        val written=card.write(mapOf(VaultFinalRole.NUMBER to card.value(VaultFinalRole.NUMBER)))
        assertEquals(name.toString(),written.getJSONObject(0).toString())
        assertEquals("legacy_number",written.getJSONObject(1).getString("id"))
        assertEquals(7,written.getJSONObject(1).getInt("future"))
        assertEquals(VaultFinalRole.NUMBER.id,written.getJSONObject(1).getString("role"))
        assertEquals(2,written.length()) // No optional CVC stored.
    }

    @Test fun legacyBankWalletIdentifierKeepsItsFieldIdentity() {
        val raw=field("legacy_n","Card number","SECRET","fixture.payment")
        val wallet=VaultFinalRecordFields(JSONObject().put("fields",JSONArray().put(raw)),VaultTemplate.WALLET)
        assertEquals("fixture.payment",wallet.value(VaultFinalRole.WALLET_ID))
        val written=wallet.write(mapOf(VaultFinalRole.WALLET_ID to "fixture.other"))
        assertEquals(1,written.length())
        assertEquals("legacy_n",written.getJSONObject(0).getString("id"))
        assertEquals("fixture.other",written.getJSONObject(0).getString("value"))
        assertEquals("wallet_id",written.getJSONObject(0).getString("role"))
    }

    @Test fun accountFieldRemainsCustomEvenIfItsNameMatchesAPredefinedRole() {
        val custom=field("keep","Password","URL","fixture").put("role","custom")
        val password=field("fixed","Login","SECRET","test-secret")
        val raw=JSONObject().put("fields",JSONArray().put(custom).put(password))
        val account=VaultFinalRecordFields(raw,VaultTemplate.ACCOUNT)
        assertEquals("test-secret",account.value(VaultFinalRole.PASSWORD))
        assertEquals("keep",account.accountFields().single().id)
        val written=account.write(mapOf(VaultFinalRole.PASSWORD to "fixture-new"),account.accountFields())
        assertEquals("URL",written.getJSONObject(0).getString("kind"))
        assertEquals("password",written.getJSONObject(1).getString("role"))
    }

    @Test fun olderAccountValueRemainsAnEditableSecretRatherThanDisappearing() {
        val account=VaultFinalRecordFields(JSONObject().put("value","fixture-old"),VaultTemplate.ACCOUNT)
        assertTrue(account.consumesLegacyAccountValue)
        val custom=account.accountFields().single()
        assertTrue(custom.secret)
        assertEquals("fixture-old",custom.value)
        assertEquals("fixture-old",account.write(emptyMap(),listOf(custom)).getJSONObject(0).getString("value"))
    }

    @Test fun previewContainsOnlyTrailingFourDigitsAndHidesShortInputs() {
        val masked=vaultMaskedCardNumber("0123 4567 8901 2345")
        assertTrue(masked.endsWith("2345"))
        assertFalse(masked.contains("0123"))
        assertFalse(vaultMaskedCardNumber("1234").contains("1234"))
    }
}
