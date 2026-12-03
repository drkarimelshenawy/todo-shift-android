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
                                    listOf(Triple(VaultTemplate.ACCOUNT,VaultArtwork.GMAIL,label("حساب بريد تجريبي","Sample email")),
                                        Triple(VaultTemplate.CARD,VaultArtwork.CREDIT,label("بطاقة تجريبية","Sample card")),
                                        Triple(VaultTemplate.WALLET,VaultArtwork.INSTAPAY,label("محفظة تجريبية","Sample wallet"))).mapIndexed{idx,(kind,art,title)->
                                        JSONObject().put("id","sample-$idx").put("type",kind.name).put("title",title).put("artwork",art.name)
                                    }
                                }
                                Box(Modifier.weight(1f)){
                                    VaultDashboard(sample,::label,{vaultTemplateLabel(it,::label)},false,false,false,true,"",
                                        back={finish()},lock={finish()},settings={},backup={},recovery={},add={},open={},attach={},toggleDeleted={})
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
