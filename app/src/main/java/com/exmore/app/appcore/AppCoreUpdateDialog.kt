package com.exmore.app.appcore

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.exmore.app.BuildConfig
import com.exmore.app.R
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.NeoLanguage
import com.exmore.app.v11.ui.neoColorScheme
import com.exmore.app.v11.ui.neoInkOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

object AppCoreUpdateDialog {
    private var displayedCode = 0
    private var showing: java.lang.ref.WeakReference<ComponentDialog>? = null
    private fun arabic(context: android.content.Context): Boolean = when(NeoAppearanceStore(context).load().language) {
        NeoLanguage.ARABIC -> true
        NeoLanguage.ENGLISH -> false
        else -> java.util.Locale.getDefault().language == "ar"
    }
    /** True only when the requested version was presented (or is already on screen). */
    fun show(activity: Activity, requestedRelease: AppCorePolicyV2.Release): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if(showing?.get()?.isShowing == true) return displayedCode == requestedRelease.code
        // Keep controls attached to the actual active transfer; an idle manual check can discover a replacement policy.
        AppCoreUpdateSession.restore(activity.applicationContext,requestedRelease)
        val session=AppCoreUpdateSession.state.value
        val release=if(session.busy) session.release ?: requestedRelease else requestedRelease
        displayedCode = release.code
        val dialog = ComponentDialog(activity); showing = java.lang.ref.WeakReference(dialog)
        val lifecycle=(activity as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer=androidx.lifecycle.LifecycleEventObserver { _,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_DESTROY) dialog.dismiss()
        }
        lifecycle?.addObserver(observer)
        dialog.setOnDismissListener {
            lifecycle?.removeObserver(observer)
            if(showing?.get()===dialog) showing=null
        }
        dialog.setContentView(ComposeView(activity).apply { setContent {
            val appearance = remember { NeoAppearanceStore(activity).load() }
            val ar = arabic(activity)
            fun label(arabic: String, english: String) = if(ar) arabic else english
            MaterialTheme(colorScheme=neoColorScheme(appearance, androidx.compose.foundation.isSystemInDarkTheme())) {
                val buttonColors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.primary,
                    contentColor=neoInkOn(MaterialTheme.colorScheme.primary))
                val textButtonColors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.primary)
                CompositionLocalProvider(LocalLayoutDirection provides if(ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    val session by AppCoreUpdateSession.state.collectAsState()
                    val s = if(session.release?.sha256 == release.sha256) session else AppCoreUpdateSession.State(release,total=release.bytes)
                    var clock by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
                    LaunchedEffect(s.stage) {
                        while (s.stage == AppCoreUpdateSession.Stage.DOWNLOADING) {
                            clock = android.os.SystemClock.elapsedRealtime()
                            delay(500)
                        }
                    }
                    val scope = rememberCoroutineScope()
                    var installError by remember { mutableStateOf(false) }
                    Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                        Column(Modifier.widthIn(max=440.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Image(painterResource(R.drawable.exmore_header_icon),null,Modifier.size(56.dp))
                            Text("ExMore",style=MaterialTheme.typography.titleLarge)
                            Text(release.title.ifBlank { label("إصدار جديد متاح","New version available") },style=MaterialTheme.typography.titleMedium)
                            Text(label("الإصدار الحالي: ","Current version: ")+BuildConfig.VERSION_NAME)
                            Text(label("الإصدار الجديد: ","New version: ")+release.version)
                            Text(DownloadDisplay.size(release.bytes))
                            if(release.message.isNotBlank()) Text(release.message)
                            if(release.notes.isNotBlank()) Text(release.notes.take(4000))
                            Text(when(s.stage) {
                                AppCoreUpdateSession.Stage.CONNECTING -> label("جارٍ الاتصال بخادم التنزيل…","Connecting to download server…")
                                AppCoreUpdateSession.Stage.WAITING_NETWORK -> label("التنزيل محفوظ. بنحاول نكمل لما الاتصال يرجع…","Download saved. Retrying when connected…")
                                AppCoreUpdateSession.Stage.DOWNLOADING -> label("جارٍ تنزيل التحديث…","Downloading update…")
                                AppCoreUpdateSession.Stage.DOWNLOADED -> label("اكتمل تنزيل الملف","Download completed")
                                AppCoreUpdateSession.Stage.HASH -> label("جارٍ التحقق من سلامة الملف…","Verifying file integrity…")
                                AppCoreUpdateSession.Stage.COMPATIBILITY -> label("جارٍ التحقق من التوقيع والتوافق…","Verifying signature and compatibility…")
                                AppCoreUpdateSession.Stage.READY -> label("التحديث جاهز للتثبيت","Update ready to install")
                                AppCoreUpdateSession.Stage.CHECKING_POLICY -> label("جارٍ التأكد من استمرار إتاحة التحديث…","Checking update is still available…")
                                AppCoreUpdateSession.Stage.INSTALL_PERMISSION -> label("اسمح لهذا التطبيق بطلب التثبيت من إعدادات Android، ثم ارجع واضغط تثبيت. لن يتم التثبيت دون موافقتك.","Allow this app to request installation in Android settings, then return and tap Install. Installation requires your consent.")
                                AppCoreUpdateSession.Stage.INSTALLER_OPENED, AppCoreUpdateSession.Stage.WAITING_INSTALL -> label("بانتظار التثبيت. يُؤكد النجاح بعد تشغيل الإصدار الجديد.","Waiting for installation. Success is confirmed after the new version runs.")
                                AppCoreUpdateSession.Stage.CANCELLED -> label("تم إيقاف التنزيل مؤقتًا. الجزء المُنزّل محفوظ.","Download paused. Downloaded data is retained.")
                                AppCoreUpdateSession.Stage.ERROR -> label("تعذر إتمام التحديث. تحقق من الاتصال والمساحة وإتاحة الإصدار ثم أعد المحاولة.","Unable to complete update. Check connection, storage and release availability, then retry.")
                                else -> label("يمكنك متابعة استخدام التطبيق أثناء التنزيل","You can keep using the app while downloading")
                            })
                            if(s.stage == AppCoreUpdateSession.Stage.DOWNLOADING || s.stage == AppCoreUpdateSession.Stage.WAITING_NETWORK || (s.received > 0L && s.file == null && !s.busy)) {
                                if(s.total > 0) {
                                    LinearProgressIndicator(progress={ (s.received.toDouble()/s.total).coerceIn(0.0,1.0).toFloat() },modifier=Modifier.fillMaxWidth())
                                    Text("${s.received*100/s.total}% • ${DownloadDisplay.size(s.received)} / ${DownloadDisplay.size(s.total)}")
                                } else LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (s.stage == AppCoreUpdateSession.Stage.DOWNLOADING) {
                                    val reading = s.rate.reading(maxOf(clock, android.os.SystemClock.elapsedRealtime()),s.received,s.total)
                                    val speed = reading.bytesPerSecond?.let(DownloadDisplay::speed) ?: "—"
                                    Text(label("سرعة التنزيل: ","Download speed: ")+"\u2066"+speed+"\u2069")
                                    reading.remainingSeconds?.let { seconds ->
                                        Text(label("الوقت المتبقي تقريبيًا: ","Estimated remaining: ")+seconds+label(" ثانية"," s"))
                                    }
                                }
                            } else if(s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if(release.required) Text(label("يلزم التحديث للخدمات المتصلة. بياناتك ووظائفك المحلية تظل متاحة.","An update is required for connected services. Local data and functions remain available."))
                            if(installError) Text(label("تعذر فتح التثبيت. أعد المحاولة.","Unable to open installation. Try again."),color=MaterialTheme.colorScheme.error)
                            if(s.stage == AppCoreUpdateSession.Stage.INSTALL_PERMISSION) {
                                Button(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),colors=buttonColors,onClick={ runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))) }.onFailure { installError=true } }) {
                                    Text(label("فتح إذن التثبيت","Open installation permission"))
                                }
                            }
                            if(s.file != null && !s.busy) Button(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),colors=buttonColors,onClick={
                                scope.launch {
                                    installError=false
                                    val file=AppCoreUpdateSession.prepareInstall(activity.applicationContext) ?: return@launch
                                    if(!activity.packageManager.canRequestPackageInstalls()) { AppCoreUpdateSession.permissionRequired(); return@launch }
                                    val uri=FileProvider.getUriForFile(activity,"${activity.packageName}.attachments",file)
                                    runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                                        .onSuccess {
                                            activity.getSharedPreferences("appcore_update_receipt",0).edit().putInt("pendingCode",release.code).apply()
                                            AppCoreUpdateSession.installerOpened()
                                        }.onFailure { installError=true }
                                }
                            }) { Text(label("تثبيت التحديث","Install update")) }
                            if(!s.busy && s.file == null) Button(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),colors=buttonColors,onClick={ AppCoreUpdateSession.start(activity.applicationContext,release) }) {
                                Text(if(s.stage == AppCoreUpdateSession.Stage.CANCELLED || s.stage == AppCoreUpdateSession.Stage.ERROR) label("استئناف / إعادة المحاولة","Resume / Retry") else label("تحديث الآن","Update now"))
                            }
                            if(s.busy && s.stage != AppCoreUpdateSession.Stage.CHECKING_POLICY) TextButton(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),colors=textButtonColors,onClick={ AppCoreUpdateSession.cancel(activity.applicationContext) }) { Text(label("إيقاف مؤقت","Pause download")) }
                            TextButton(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(10.dp),colors=textButtonColors,onClick={ dialog.dismiss() }) { Text(if(s.busy) label("كمّل في الخلفية","Continue in background") else if(release.required) label("الوظائف المحلية","Local functions") else label("لاحقًا","Later")) }
                        }
                    }
                }
            }
        } })
        try {
            dialog.show()
        } catch (_: android.view.WindowManager.BadTokenException) {
            lifecycle?.removeObserver(observer)
            if (showing?.get() === dialog) showing = null
            return false
        }
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        return displayedCode == requestedRelease.code
    }
    fun confirmInstalled(context: android.content.Context) {
        AppCoreUpdateSession.waitingForInstaller()
        val p=context.getSharedPreferences("appcore_update_receipt",0)
        if(p.getInt("pendingCode",-1)==BuildConfig.VERSION_CODE) {
            p.edit().remove("pendingCode").putInt("confirmedCode",BuildConfig.VERSION_CODE).apply()
            AppCoreEventCounters.event(context,"updatesSucceeded")
            Toast.makeText(context,if(arabic(context)) "تم تحديث التطبيق بنجاح" else "Application updated successfully",Toast.LENGTH_LONG).show()
            AppCoreRegistry.heartbeat(context,BuildConfig.VERSION_CODE)
        }
    }
}
