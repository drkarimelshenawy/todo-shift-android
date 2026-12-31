package com.exmore.app

import android.content.Context
import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.exmore.app.v11.ui.neoLabel
import com.exmore.app.v11.ui.LocalNeoAppearance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal data class PostUpdateNotice(val versionCode:Long,val versionName:String,val enabled:Boolean,val body:String,val developerIntro:Boolean)
internal object PostUpdatePolicy {
    const val MAX_BUILD=2100000000L
    /** An existing install is an upgrade even when its older APK did not know about this feature. */
    fun pending(previous:Long,installed:Long,firstInstall:Long,lastUpdate:Long,existingPending:Long):Long {
        if(installed !in 1..MAX_BUILD)return 0
        if(firstInstall>0&&lastUpdate<=firstInstall)return 0
        if(previous==installed)return existingPending.takeIf{it==installed}?:0
        if(previous>installed)return 0
        return if(previous in 1 until installed || (previous==0L&&firstInstall>0&&lastUpdate>firstInstall))installed else 0
    }
    fun parse(fields:JSONObject,expected:Long,expectedName:String?=null):PostUpdateNotice {
        fun num(k:String)=fields.getJSONObject(k).getString("integerValue").toLong()
        fun str(k:String)=fields.getJSONObject(k).getString("stringValue")
        fun bool(k:String)=fields.getJSONObject(k).getBoolean("booleanValue")
        require(expected in 1..MAX_BUILD&&num("schemaVersion")==1L&&str("projectId")=="exmore"&&str("platform")=="android"&&str("channel")=="production"&&num("versionCode")==expected)
        val name=str("versionName");val enabled=bool("enabled");val body=str("body");val intro=bool("developerIntro")
        require(name.isNotBlank()&&name.length<=50&&(expectedName==null||name==expectedName)&&body.length<=2000&&if(enabled)body.isNotBlank()else body.isEmpty()&&!intro)
        return PostUpdateNotice(expected,name,enabled,body,intro)
    }
}

internal interface PostUpdateSource {
    fun observeInstall():Long
    fun pending():Long
    fun acknowledge(code:Long):Boolean
    fun claimIntro(code:Long):Boolean = true
    fun cached(code:Long):PostUpdateNotice?
    fun fetch(code:Long):PostUpdateNotice?
}
internal class PostUpdateStore(context:Context):PostUpdateSource {
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("exmore_post_update_v1",Context.MODE_PRIVATE)
    @Synchronized override fun observeInstall():Long {
        val info=app.packageManager.getPackageInfo(app.packageName,0)
        val installed=BuildConfig.VERSION_CODE.toLong()
        val pending=PostUpdatePolicy.pending(prefs.getLong("lastVersion",0),installed,info.firstInstallTime,info.lastUpdateTime,prefs.getLong("pending",0))
        val edit=prefs.edit().putLong("lastVersion",installed).putLong("pending",pending)
        prefs.all.keys.filter{it.startsWith("record_")&&it.removePrefix("record_").toLongOrNull()?.let{n->n<installed}==true}.forEach{edit.remove(it)}
        check(edit.commit())
        return pending
    }
    override fun pending()=prefs.getLong("pending",0)
    @Synchronized override fun claimIntro(code:Long):Boolean =
        pending()==code && prefs.getLong("introShown",0)!=code &&
            prefs.edit().putLong("introShown",code).commit()
    @Synchronized override fun acknowledge(code:Long):Boolean = pending()==code&&prefs.edit().putLong("pending",0).remove("record_"+code).commit()
    override fun cached(code:Long):PostUpdateNotice?=runCatching {
        val raw=prefs.getString("record_"+code,null)?:return null
        PostUpdatePolicy.parse(JSONObject(raw).getJSONObject("fields"),code,BuildConfig.VERSION_NAME)
    }.getOrNull()
    /** Fetch only the exact build's public document. No FCM, tokens or business data. */
    override fun fetch(code:Long):PostUpdateNotice? {
        require(code in 1..PostUpdatePolicy.MAX_BUILD)
        val c=URL("https://firestore.googleapis.com/v1/projects/appcore-2026/databases/(default)/documents/exmorePostUpdateNotices/"+code).openConnection() as HttpsURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=3000;c.readTimeout=5000;c.useCaches=false
            if(c.responseCode!=200)return null
            val raw=c.inputStream.use{input->
                val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096)
                while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=24576);out.write(b,0,n)}
                out.toString("UTF-8")
            }
            val record=PostUpdatePolicy.parse(JSONObject(raw).getJSONObject("fields"),code,BuildConfig.VERSION_NAME)
            // Caching a record must never change the installed-build acknowledgement.
            check(prefs.edit().putString("record_"+code,raw).commit())
            return record
        }finally{c.disconnect()}
    }
}

@Composable internal fun ExMorePostUpdatePopup(eligible:Boolean,onVisibility:(Boolean)->Unit,source:PostUpdateSource?=null){
    val context=LocalContext.current
    val store=remember(context,source){source?:PostUpdateStore(context)}
    var notice by remember{mutableStateOf<PostUpdateNotice?>(null)}
    LaunchedEffect(store,eligible){
        if(!eligible){notice=null;return@LaunchedEffect}
        val build=runCatching{store.observeInstall()}.getOrDefault(0L)
        if(build<=0)return@LaunchedEffect
        // A previous fetch may have cached this exact build before the user acknowledged it.
        // A direct APK update waits silently for the first successful read, never blocking Home.
        while(store.pending()==build){
            val n=withContext(Dispatchers.IO){store.cached(build)?:runCatching{store.fetch(build)}.getOrNull()}
            if(n!=null){
                if(n.enabled){notice=n;break}
                if(store.acknowledge(build))break
            }
            delay(60_000L)
        }
    }
    val shown=eligible&&notice!=null
    LaunchedEffect(shown){onVisibility(shown)}
    notice?.takeIf{shown}?.let{n->
        ExMoreAccessAppearance {
        val motionAllowed=!LocalNeoAppearance.current.reduceMotion && ValueAnimator.areAnimatorsEnabled()
        var intro by androidx.compose.runtime.saveable.rememberSaveable(n.versionCode){mutableStateOf(n.developerIntro&&motionAllowed)}
        Dialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false)){
            Surface(shape=RoundedCornerShape(22.dp),color=if(intro)Color(0xFF0A1723) else MaterialTheme.colorScheme.surface,modifier=Modifier.fillMaxWidth().widthIn(max=420.dp)){
                if(intro){
                    LaunchedEffect(n.versionCode){if(store.claimIntro(n.versionCode))delay(2150L);intro=false}
                    Column(Modifier.fillMaxWidth().heightIn(min=260.dp).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        KAIntroAnimation()
                        Text("Developed by K.A",style=MaterialTheme.typography.titleMedium,color=Color(0xFFE6C17A),textAlign=TextAlign.Center)
                    }
                }else Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.primaryContainer){Box(Modifier.size(60.dp),contentAlignment=Alignment.Center){Text("✓",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)}}
                    Text(neoLabel("الجديد في هذا التحديث","What’s new"),style=MaterialTheme.typography.titleLarge,textAlign=TextAlign.Center)
                    Text(neoLabel("الإصدار ","Version ")+n.versionName,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.fillMaxWidth().heightIn(max=280.dp).verticalScroll(rememberScrollState())){
                        Text(n.body,style=MaterialTheme.typography.bodyMedium)
                    }
                    Button(onClick={if(store.acknowledge(n.versionCode))notice=null},modifier=Modifier.fillMaxWidth()){Text(neoLabel("تم","Done"))}
                }
            }
        }
        }
    }
}

@Composable private fun KAIntroAnimation(){
    val progress=remember{Animatable(0f)}
    LaunchedEffect(Unit){progress.animateTo(1f,tween(1900))}
    Image(painterResource(R.drawable.ka_dark),"K.A",Modifier.size(150.dp).graphicsLayer{
        alpha=progress.value; scaleX=.9f+.1f*progress.value;scaleY=scaleX
    })
}
