package com.exmore.app.vault

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VaultRecordReadModelTest {
    private val english:(String,String)->String={_,en->en}
    private fun row(role:String,name:String,kind:String,value:String)=
        JSONObject().put("role",role).put("name",name).put("kind",kind).put("value",value)
    private fun record(vararg fields:JSONObject)=JSONObject().put("title","Test Fixture").put("fields",JSONArray().apply{
        fields.forEach{put(it)}
    })

    @Test fun maskedCredentialOnlyRevealsByExplicitActionAndSkipsEmptyFields(){
        val doc=record(row("password","Password","SECRET","test-secret"),
            row("custom","Label","TEXT","sample value"),row("custom","Unused","TEXT"," "),
            row("notes","Notes","TEXT",""))
        val before=doc.toString()
        val data=vaultReadData(doc,VaultTemplate.ACCOUNT,english)
        assertEquals(listOf("title","password","custom_0"),data.map{it.id})
        assertEquals("••••••••",data[1].display(false))
        assertEquals("test-secret",data[1].display(true))
        assertFalse(data[1].toString().contains("test-secret"))
        assertEquals("sample value",data.last().display(false))
        assertEquals(before,doc.toString())
    }

    @Test fun cardHeroProjectionCannotIncludeRawPan(){
        assertEquals("2345",vaultReadCardLastFour("0123 4567 8901 2345"))
        assertEquals("••••",vaultReadCardLastFour("1234"))
        assertEquals("••••",vaultReadCardLastFour("no PAN"))
        val view=vaultReadData(record(row("card_number","Card number","SECRET","0123 4567 8901 2345"),
            row("card_expiry","Expiry","DATE","08/29"),row("card_cvc","CVC","SECRET","111")),VaultTemplate.CARD,english)
        assertEquals(listOf("card_number","card_expiry","card_cvc"),view.filter{it.sensitive}.map{it.id})
    }

    @Test fun walletKeepsCurrentIdentifierUnified(){
        val view=vaultReadData(record(row("wallet_id","Wallet ID","SECRET","fixture.wallet"),
            row("wallet_pin","PIN","SECRET","222")),VaultTemplate.WALLET,english)
        assertEquals(listOf("provider","wallet_id","wallet_pin"),view.map{it.id})
        assertTrue(view[1].sensitive)
        val branded = record(row("wallet_id","Wallet ID","SECRET","fixture.wallet"))
            .put("artwork","INSTAPAY")
        assertEquals("InstaPay", vaultReadData(branded,VaultTemplate.WALLET,english).first().value)
    }

    @Test fun walletShowsDistinctLegacyIdentifiersWithoutDuplication(){
        val view=vaultReadData(record(row("wallet_id","Wallet ID","SECRET","fixture.id"),
            row("payment_id","Payment ID","SECRET","fixture.id"),row("wallet_number","Wallet number","SECRET","555-0100")),
            VaultTemplate.WALLET,english)
        assertEquals(listOf("provider","wallet_id","wallet_number"),view.map{it.id})
        assertEquals(listOf("fixture.id","555-0100"),view.filter{it.sensitive}.map{it.value})
    }

    @Test fun legacyWalletFieldsWithoutRoleArePreservedForReadOnly(){
        val view=vaultReadData(record(row("","Wallet number","PHONE","555-0100").apply{remove("role")},
            row("","Payment ID","TEXT","fixture.id").apply{remove("role")}),VaultTemplate.WALLET,english)
        assertEquals(listOf("provider","wallet_number","payment_id"),view.map{it.id})
        assertTrue(view.filter{it.id!="provider"}.all{it.sensitive})
    }
}
