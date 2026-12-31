package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.exmore.app.ExMoreLicenseRuntime
import com.exmore.app.licensing.LicenseStatusContract.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Read only signed, locally bound claims; status checks never renew a lease. */
@Composable internal fun ExMoreLicenseSettings(onBack:()->Unit){
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val en=LocalNeoEnglish.current
    var info by remember{mutableStateOf(ExMoreLicenseRuntime.settingsInfo(context))}
    var checking by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf<Outcome?>(null)}
    var activating by remember{mutableStateOf(false)}
    var activationResult by remember{mutableStateOf<Boolean?>(null)}
    var code by remember{mutableStateOf("")}
    LaunchedEffect(context){
        while(true){
            info=withContext(Dispatchers.IO){ExMoreLicenseRuntime.settingsInfo(context)}
            delay(1000L)
        }
    }
    val format=remember(en){DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT,if(en)Locale.ENGLISH else Locale("ar"))}
    Column(Modifier.fillMaxSize().testTag("exmore_license_settings").verticalScroll(rememberScrollState()).padding(neoSpacing()),
        verticalArrangement=Arrangement.spacedBy(12.dp)){
        NeoPageHeader(neoLabel("الترخيص والتفعيل","License and activation"),onBack)
        val current=info
        if(current==null){
            Text(neoLabel("لا يوجد ترخيص صالح يمكن عرضه حاليًا.","No valid license is currently available."))
        }else{
            val lease=current.lease
            val tier=when{
                lease.automaticTrial->neoLabel("تجربة مجانية","Free trial")
                lease.tier=="trial"->neoLabel("ترخيص تجريبي","Trial license")
                lease.permanent->neoLabel("ترخيص دائم","Permanent license")
                else->neoLabel("ترخيص كامل","Full license")
            }
            Card(Modifier.fillMaxWidth()){
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(neoLabel("الترخيص نشط","License active"),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary)
                    LicenseDetail(neoLabel("نوع الترخيص","License type"),tier)
                    LicenseDetail(neoLabel("الحساب المرتبط","Linked account"),current.email)
                    LicenseDetail(neoLabel("صالح حتى","Valid until"),if(lease.permanent)neoLabel("دائم","Permanent") else format.format(Date(lease.licenseExpiresAt)))
                    if(!lease.permanent){
                        val minutes=lease.remainingMillis()/60000L
                        LicenseDetail(neoLabel("المدة المتبقية","Time remaining"),neoLabel("${minutes/1440} يوم، ${minutes%1440/60} ساعة، ${minutes%60} دقيقة","${minutes/1440}d ${minutes%1440/60}h ${minutes%60}m"))
                    }
                    LicenseDetail(neoLabel("صلاحية العمل دون اتصال","Offline authorization until"),format.format(Date(lease.offlineUntil)))
                    LicenseDetail(neoLabel("آخر حالة مؤكدة من الخادم","Last confirmed server status"),
                        if(current.lastConfirmed==Outcome.ACTIVE)neoLabel("نشط","Active") else neoLabel("لم تُؤكد في هذه الجلسة","Not confirmed in this session"))
                }
            }
            OutlinedButton(enabled=!checking&&!activating,onClick={
                checking=true;result=null
                scope.launch{
                    try{
                        result=withContext(Dispatchers.IO){ExMoreLicenseRuntime.pollStatus(context)}
                        info=withContext(Dispatchers.IO){ExMoreLicenseRuntime.settingsInfo(context)}
                    }finally{checking=false}
                }
            },modifier=Modifier.fillMaxWidth()){
                Text(if(checking)neoLabel("جاري الفحص…","Checking…") else neoLabel("فحص حالة الترخيص","Check license status"))
            }
            if(result==Outcome.UNKNOWN)Text(neoLabel("لم يتم تأكيد حالة جديدة الآن. قد يكون الفحص الأخير قريبًا أو الاتصال غير متاح؛ لا تتغير صلاحية الترخيص بسبب ذلك.","No new status confirmed. A recent check or unavailable connection may be the reason; license validity is unchanged."),style=MaterialTheme.typography.bodySmall)
            if(result==Outcome.ACTIVE)Text(neoLabel("أكد الخادم أن الترخيص نشط.","The server confirmed the license is active."),style=MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(neoLabel("تفعيل كود جديد","Activate a new code"),style=MaterialTheme.typography.titleMedium)
            OutlinedTextField(value=code,onValueChange={code=it.take(128);activationResult=null},
                singleLine=true,enabled=!activating&&!checking,modifier=Modifier.fillMaxWidth(),
                label={Text(neoLabel("كود التفعيل","Activation code"))})
            Button(enabled=code.isNotBlank()&&!activating&&!checking,onClick={
                val submitted=code.trim()
                activating=true;activationResult=null;result=null
                scope.launch{
                    try{
                        activationResult=withContext(Dispatchers.IO){ExMoreLicenseRuntime.authorize(context,submitted)}
                        if(activationResult==true)code=""
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){activationResult=false}
                    finally{
                        activating=false
                        // The existing lease is preserved on a failed new-code activation.
                        info=ExMoreLicenseRuntime.settingsInfo(context)
                    }
                }
            },modifier=Modifier.fillMaxWidth()){
                Text(if(activating)neoLabel("جاري التفعيل…","Activating…") else neoLabel("تفعيل","Activate"))
            }
            if(activating)LinearProgressIndicator(Modifier.fillMaxWidth())
            when(activationResult){
                true->Text(neoLabel("تم التفعيل بنجاح.","Activation successful."),color=MaterialTheme.colorScheme.primary)
                false->Text(neoLabel("تعذر تفعيل الكود. راجع الكود والاتصال وحاول مجددًا.","Unable to activate the code. Check the code and connection and retry."),color=MaterialTheme.colorScheme.error)
                null->Unit
            }
        }
    }
}

@Composable private fun LicenseDetail(label:String,value:String){
    Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=MaterialTheme.typography.bodyLarge)
    }
}
