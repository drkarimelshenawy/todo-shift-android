package com.exmore.app

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.exmore.app.cloud.GoogleAccountStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.V11AppTheme
import com.exmore.app.v11.NeoDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.exmore.app.v11.ui.LocalNeoEnglish
import com.exmore.app.v11.NeoLanguage
import com.exmore.app.v11.ui.LocalNeoAppearance
import androidx.compose.ui.platform.LocalConfiguration
import com.exmore.app.v11.ui.V11AppThemeProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag

/** Only the exact signed local lease unlocks the UI; a network error never grants access. */
@Composable internal fun ExMoreLicenseGate(activity:Activity,content:@Composable ()->Unit){
    val store=remember{GoogleAccountStore(activity)}
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var active by remember{mutableStateOf(ExMoreLicenseRuntime.active(activity))}
    var verified by remember{mutableStateOf(LicenseIdentity.verifiedUid(activity)!=null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var code by remember{mutableStateOf("")}
    var attempted by remember{mutableStateOf<String?>(null)}
    var session by remember{mutableStateOf(store.session())}
    val steps=remember{MutableStateFlow<LicenseCheckStep?>(null)}
    val step by steps.collectAsState()
    fun refresh(){
        val next=store.session()
        if(session!=next){session=next;code="";error=false}
        verified=LicenseIdentity.verifiedUid(activity)!=null
        active=ExMoreLicenseRuntime.active(activity)
    }
    fun authorize(value:String){
        if(busy)return
        busy=true;error=false;steps.value=LicenseCheckStep.GOOGLE_IDENTITY
        scope.launch{
            try{
                val accepted=withContext(Dispatchers.IO){ExMoreLicenseRuntime.authorize(activity,value){steps.value=it}}
                error=!accepted
            }
            catch(e:CancellationException){throw e}
            catch(_:Exception){error=true}
            finally{steps.value=null;busy=false;refresh()}
        }
    }
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)refresh()}
        owner.lifecycle.addObserver(observer)
        val subscription=store.observeSession{activity.runOnUiThread{refresh()}}
        onDispose{subscription.close();owner.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(verified,active,busy,session){
        if(active){attempted=null;return@LaunchedEffect}
        if(verified&&!busy&&session!=null&&attempted!=session){
            attempted=session
            authorize("")
        }
    }
    LaunchedEffect(active){
        com.exmore.app.widget.Neo4WidgetRefresh.schedule(activity)
        if(active)while(true){
            withContext(Dispatchers.IO){ExMoreLicenseRuntime.pollStatus(activity)}
            refresh()
            delay(30000L)
        }
    }
    LaunchedEffect(Unit){while(true){delay(1000L);refresh()}}
    if(active){content();return}
    ExMoreAccessAppearance {
    val ar=!LocalNeoEnglish.current
    Surface(Modifier.fillMaxSize()){
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Image(painterResource(R.drawable.exmore_header_icon),"ExMore",Modifier.size(84.dp))
            Text(if(ar)"تفعيل ExMore" else "Activate ExMore",style=MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            if(step!=null){
                LicenseCheckProgress(checkNotNull(step),ar)
            }else if(!verified)Button(enabled=!busy,onClick={
                busy=true;error=false;scope.launch{
                    try{store.signIn(activity);refresh()}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){error=true}
                    finally{busy=false}
                }
            }){Text(if(ar)"تسجيل الدخول بحساب Google" else "Sign in with Google")}
            else{
                Text(store.account()?.email.orEmpty())
                OutlinedTextField(value=code,onValueChange={code=it.take(128)},label={Text(if(ar)"كود التفعيل" else "Activation code")},singleLine=true,enabled=!busy)
                Button(enabled=!busy&&code.isNotBlank(),onClick={authorize(code)}){Text(if(ar)"تفعيل" else "Activate")}
                TextButton(enabled=!busy,onClick={authorize("")}){Text(if(ar)"فحص الترخيص أو التجربة المجانية" else "Check license or free trial")}
                TextButton(enabled=!busy,onClick={busy=true;error=false;scope.launch{try{store.signOut()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{busy=false;refresh()}}}){Text(if(ar)"تسجيل الخروج" else "Sign out")}
            }
            if(busy&&step==null)CircularProgressIndicator(Modifier.size(28.dp))
            if(error)Text(if(ar)"تعذر التحقق. تحقق من الاتصال أو الترخيص وحاول مجددًا. بياناتك محفوظة." else "Verification failed. Check your connection or license and retry. Your data is preserved.",color=MaterialTheme.colorScheme.error)
        }
    }
    }
}

/** Match the saved app appearance without wrapping or overriding the main planner theme. */
@Composable internal fun ExMoreAccessAppearance(content:@Composable ()->Unit){
    val context=LocalContext.current
    val appearance=NeoAppearanceStore(context).load()
    val english=when(appearance.language){
        NeoLanguage.ENGLISH->true
        NeoLanguage.ARABIC->false
        NeoLanguage.SYSTEM->LocalConfiguration.current.locales[0]?.language!="ar"
    }
    val direction=when(appearance.uiDirection){
        NeoDirection.AUTO->if(english)LayoutDirection.Ltr else LayoutDirection.Rtl
        NeoDirection.LTR->LayoutDirection.Ltr
        NeoDirection.RTL->LayoutDirection.Rtl
    }
    CompositionLocalProvider(LocalNeoAppearance provides appearance,LocalNeoEnglish provides english,LocalLayoutDirection provides direction){
        V11AppThemeProvider(V11AppTheme.entries.first(),applySystemBars=false,content=content)
    }
}

@Composable private fun LicenseCheckProgress(step:LicenseCheckStep,ar:Boolean){
    Card(Modifier.fillMaxWidth().testTag("exmore_license_check_progress")){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text(if(ar)"جاري فحص تسجيل الدخول والترخيص" else "Checking sign-in and license",style=MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress={step.ordinal.toFloat()/LicenseCheckStep.entries.size},modifier=Modifier.fillMaxWidth())
            val labels=if(ar)listOf("التحقق من حساب Google","فحص سلامة التطبيق","التحقق من الجهاز والترخيص مع الخادم","التحقق من التوقيع والحفظ الآمن") else listOf("Verify Google account","Check app integrity","Verify device and license with server","Verify signature and save securely")
            LicenseCheckStep.entries.forEachIndexed{index,item->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    when{
                        index<step.ordinal->Text("✓",color=MaterialTheme.colorScheme.primary)
                        item==step->CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                        else->Text("○",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(labels[index],style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
