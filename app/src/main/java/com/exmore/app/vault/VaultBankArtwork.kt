package com.exmore.app.vault

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.util.Locale

/** Stable bank IDs and historical aliases; display assets live in the offline logo catalog. */
internal enum class VaultBankArtwork(val arabic:String,val english:String,val mark:String,val tint:Long) {
    NBE("البنك الأهلي المصري","National Bank of Egypt","NBE",0xff145740),
    MISR("بنك مصر","Banque Misr","BM",0xff871633),
    CIB("البنك التجاري الدولي","CIB","CIB",0xff15488E),
    QNB("بنك قطر الوطني","QNB","QNB",0xff842145),
    ABK("الأهلي الكويتي","ABK–Egypt","ABK",0xff184A85),
    AAIB("البنك العربي الأفريقي الدولي","Arab African International Bank","AAIB",0xff244D48),
    ARAB("البنك العربي","Arab Bank","AB",0xff115E79),
    SAIB("بنك saib","saib","saib",0xff232A67),
    CAIRO("بنك القاهرة","Banque du Caire","BDC",0xff77243C),
    ALEX("بنك الإسكندرية","ALEXBANK","ALEX",0xff23598C),
    ADIB("مصرف أبو ظبي الإسلامي","ADIB Egypt","ADIB",0xff125B86),
    ADCB("بنك أبو ظبي التجاري","ADCB Egypt","ADCB",0xffA62842),
    FAB("بنك أبو ظبي الأول مصر","FABMISR","FAB",0xff23346D),
    ENBD("الإمارات دبي الوطني","Emirates NBD Egypt","ENBD",0xff224865),
    HSBC("إتش إس بي سي مصر","HSBC Egypt","HSBC",0xffBF2132),
    SC("ستاندرد تشارترد","Standard Chartered","SC",0xff086C61),
    EG("إي جي بنك","EGBANK","EG",0xff272035),
    CREDIT_AGRICOLE("كريدي أجريكول مصر","Crédit Agricole Egypt","CA",0xff007052),
    NBK("بنك الكويت الوطني","NBK Egypt","NBK",0xff1C4C82),
    HOUSING("بنك التعمير والإسكان","Housing & Development Bank","HDB",0xff236850),
    FAYSAL("بنك فيصل الإسلامي","Faisal Islamic Bank","FIB",0xff653929),
    EALB("البنك العقاري المصري العربي","Egyptian Arab Land Bank","EALB",0xff353B83),
    EXPORT("البنك المصري لتنمية الصادرات","EBank","EB",0xff24596D),
    AGRICULTURAL("البنك الزراعي المصري","Agricultural Bank of Egypt","ABE",0xff2E602F),
    SUEZ("بنك قناة السويس","Suez Canal Bank","SCB",0xff29629A),
    UNITED("المصرف المتحد","The United Bank","UB",0xff23533D),
    ABC("بنك ABC مصر","Bank ABC Egypt","ABC",0xff343863),
    ATTIJARI("التجاري وفا بنك إيجيبت","Attijariwafa Bank Egypt","AWB",0xff8B5415),
    MASHREQ("بنك المشرق","Mashreq Egypt","MQ",0xffA74C22),
    MED("ميد بنك","MIDBANK","MID",0xff14504D),
    NASSER("بنك ناصر الاجتماعي","Nasser Social Bank","NSB",0xff785622),
    AL_BARAKA("بنك البركة مصر","Al Baraka Bank Egypt","ALB",0xff3A4036),
    AIB("البنك العربي الدولي","Arab International Bank","AIB",0xff705321),
    CITI("سيتي بنك مصر","Citi Egypt","CITI",0xff185A87),
    BANKNXT("بنك نكست","Bank NXT","NXT",0xff26414B),
    IDB("بنك التنمية الصناعية","Industrial Development Bank","IDB",0xff20538C);

    companion object {
        fun resolve(record:JSONObject):VaultBankArtwork? {
            if(record.has("bankArtwork"))return entries.firstOrNull{it.name==record.optString("bankArtwork")}
            val fields=record.optJSONArray("fields")
            val name=(0 until (fields?.length()?:0)).mapNotNull{fields?.optJSONObject(it)}
                .firstOrNull { it.optString("name").lowercase(Locale.ROOT) in setOf("bank","البنك") }?.optString("value")
                ?.trim().orEmpty()
            if(name.isBlank()) return null
            return entries.firstOrNull{it.arabic.equals(name,true)||it.english.equals(name,true)||it.mark.equals(name,true)}
        }
    }
}

@Composable internal fun VaultBankArtworkBadge(record:JSONObject,modifier:Modifier=Modifier) {
    VaultBankIcon(VaultBankArtwork.resolve(record),modifier)
}

@Composable internal fun VaultBankIcon(bank:VaultBankArtwork?,modifier:Modifier=Modifier){
    val logo = bank?.officialLogoRes()
    Box(modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(
        if (logo != null) Color.White else if(premiumDark())Color(0xff243F55)else Color(0xffF5E6C5)
    ),contentAlignment=Alignment.Center) {
        if(logo != null) Image(painterResource(logo),null,Modifier.size(36.dp))
        else Icon(Icons.Rounded.AccountBalance,null,tint=premiumAccent(),modifier=Modifier.size(24.dp))
    }
}
