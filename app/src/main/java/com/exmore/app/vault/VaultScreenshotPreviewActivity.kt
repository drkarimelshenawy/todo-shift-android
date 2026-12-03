package com.exmore.app.vault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONArray

/**
 * A separate, non-exported window. It intentionally has no access to VaultStore, credentials
 * or session state. The real VaultActivity stays FLAG_SECURE and locks when this opens.
 */
class VaultScreenshotPreviewActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        if(!com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED){finish();return}
        if(android.os.Build.VERSION.SDK_INT>=33) setRecentsScreenshotEnabled(false)
        val ar=intent.getBooleanExtra("arabic",false)
        val dark=intent.getBooleanExtra("dark",true)
        fun label(a:String,e:String)=if(ar)a else e
        window.statusBarColor=if(dark)0xFF071625.toInt() else 0xFFF2F6FC.toInt()
        window.navigationBarColor=window.statusBarColor
        androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=!dark
            isAppearanceLightNavigationBars=!dark
        }
        setContent {
            MaterialTheme(colorScheme=if(dark)darkColorScheme(primary=VaultGold,onPrimary=VaultDeep,background=VaultDeep)
                else lightColorScheme(primary=VaultNavy,background=Color(0xFFF2F6FC))) {
                CompositionLocalProvider(LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface(Modifier.fillMaxSize()) {
                        var setup by remember { mutableStateOf(false) }
                        var opened by remember { mutableStateOf<JSONObject?>(null) }
                        androidx.activity.compose.BackHandler(opened!=null) { opened=null }
                        val current=opened
                        if(current!=null){
                            VaultRecordReadScreen(current,::label,false,"",{opened=null},null,null,{_,_->})
                            return@Surface
                        }
                        Column {
                            if(setup) {
                                var kind by remember { mutableStateOf(VaultCredential.PIN) }
                                Column(Modifier.weight(1f).fillMaxWidth().premiumSurface().statusBarsPadding().verticalScroll(rememberScrollState()).padding(14.dp),
                                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                    PremiumHero(label("معاينة إعداد الخزنة","Vault setup preview"),label("مسموح بالتصوير • لا تدخل أي رمز حقيقي","Screenshots allowed • no credentials"),artHeight=100.dp)
                                    PremiumPanel(Modifier.fillMaxWidth()){
                                        Text(label("اختر طريقة القفل","Choose lock method"),style=MaterialTheme.typography.titleMedium)
                                        VaultMethodTiles(kind,true,::label){kind=it}
                                    }
                                    TextButton(onClick={finish()}){Text(label("إنهاء المعاينة","End preview"))}
                                }
                            } else {
                                val sample=remember {
                                    fun row(role:String,value:String,secret:Boolean=false,name:String=role)=
                                        JSONObject().put("id",role).put("role",role).put("name",name)
                                            .put("kind",if(secret)"SECRET" else "TEXT").put("value",value)
                                    fun fixture(id:String,kind:VaultTemplate,title:String,vararg fields:JSONObject)=
                                        JSONObject().put("id","sample-$id").put("type",kind.name).put("title",title)
                                            .put("fields",JSONArray().apply{fields.forEach{put(it)}})
                                    listOf(
                                        fixture("account",VaultTemplate.ACCOUNT,label("حساب بريد تجريبي","Sample email"),
                                            row("password","fixture-example-password",true),
                                            row("custom","demo.account@example.invalid",name=label("البريد الإلكتروني","Email")),
                                            row("notes",label("بيانات تجريبية للتصوير فقط.","Sample data for screenshots only.")))
                                            .put("artwork",VaultArtwork.GMAIL.name),
                                        fixture("card",VaultTemplate.CARD,label("بطاقة تجريبية","Sample card"),
                                            row("card_number","0000000000004587",true),row("card_expiry","12/29"),
                                            row("notes",label("بطاقة غير حقيقية.","Not a real card.")))
                                            .put("bankArtwork",VaultBankArtwork.NBE.name).put("cardKind","DEBIT")
                                            .put("cardStyle","WAVE").put("cardPalette","NAVY"),
                                        fixture("wallet",VaultTemplate.WALLET,label("محفظة تجريبية","Sample wallet"),
                                            row("wallet_id","demo@payment.invalid"),row("wallet_pin","0000",true),
                                            row("notes",label("بيانات تجريبية للتصوير فقط.","Sample data for screenshots only.")))
                                            .put("artwork",VaultArtwork.INSTAPAY.name),
                                    )
                                }
                                Box(Modifier.weight(1f)){
                                    VaultDashboard(sample,::label,{vaultTemplateLabel(it,::label)},false,false,false,true,"",
                                        back={finish()},lock={finish()},settings={},backup={},recovery={},add={},open={opened=it},toggleDeleted={})
                                }
                            }
                            TextButton(modifier=Modifier.fillMaxWidth().navigationBarsPadding(),onClick={setup=!setup}){
                                Text(if(setup)label("معاينة الواجهة الرئيسية","Preview dashboard") else label("معاينة رموز الإعداد","Preview setup icons"))
                            }
                        }
                    }
                }
            }
        }
    }
}
