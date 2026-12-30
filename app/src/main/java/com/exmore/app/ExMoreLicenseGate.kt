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
    val ar=java.util.Locale.getDefault().language=="ar"
    fun refresh(){verified=LicenseIdentity.verifiedUid(activity)!=null;active=ExMoreLicenseRuntime.active(activity)}
    fun authorize(value:String){
        if(busy)return
        busy=true;error=false
        scope.launch{
            try{withContext(Dispatchers.IO){ExMoreLicenseRuntime.authorize(activity,value)}}
            catch(e:CancellationException){throw e}
            catch(_:Exception){error=true}
            finally{busy=false;refresh()}
        }
    }
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)refresh()}
        owner.lifecycle.addObserver(observer)
        val subscription=store.observeSession{activity.runOnUiThread{refresh()}}
        onDispose{subscription.close();owner.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(verified,active){
        if(verified&&!active&&attempted!=store.session()){
            attempted=store.session()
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
    Surface(Modifier.fillMaxSize()){
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Image(painterResource(R.drawable.exmore_header_icon),"ExMore",Modifier.size(84.dp))
            Text(if(ar)"تفعيل ExMore" else "Activate ExMore",style=MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            if(!verified)Button(enabled=!busy,onClick={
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
                TextButton(enabled=!busy,onClick={scope.launch{try{store.signOut()}finally{refresh()}}}){Text(if(ar)"تسجيل الخروج" else "Sign out")}
            }
            if(busy)CircularProgressIndicator(Modifier.size(28.dp))
            if(error)Text(if(ar)"تعذر التحقق. تحقق من الاتصال أو الترخيص وحاول مجددًا. بياناتك محفوظة." else "Verification failed. Check your connection or license and retry. Your data is preserved.",color=MaterialTheme.colorScheme.error)
        }
    }
}
