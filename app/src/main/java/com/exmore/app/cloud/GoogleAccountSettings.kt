package com.exmore.app.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GoogleAccountSettings(arabic: Boolean) {
    val context = LocalContext.current
    val store = remember { GoogleAccountStore(context.applicationContext) }
    var account by remember { mutableStateOf(store.account()) }
    DisposableEffect(store) {
        val subscription=store.observeSession { account=store.account() }
        onDispose { subscription.close() }
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun label(ar: String, en: String) = if (arabic) ar else en
    Text(label("حسابي", "My account"), style = MaterialTheme.typography.titleMedium)
    var advanced by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }
    val photoUrl=store.photo()
    var photo by remember(photoUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(photoUrl) {
        photo=withContext(Dispatchers.IO) { runCatching {
            val url=java.net.URL(photoUrl?:return@runCatching null)
            require(url.protocol=="https" && url.userInfo==null && url.port in setOf(-1,443) && (url.host=="googleusercontent.com" || url.host.endsWith(".googleusercontent.com")))
            val c=url.openConnection() as javax.net.ssl.HttpsURLConnection
            try {
                c.connectTimeout=5000;c.readTimeout=5000;c.instanceFollowRedirects=false
                require(c.responseCode==200)
                val out=java.io.ByteArrayOutputStream()
                c.inputStream.use { stream -> val b=ByteArray(4096);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=2*1024*1024);out.write(b,0,n)} }
                val bytes=out.toByteArray();val bounds=android.graphics.BitmapFactory.Options().apply {inJustDecodeBounds=true}
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192)
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,android.graphics.BitmapFactory.Options().apply {inSampleSize=maxOf(1,maxOf(bounds.outWidth,bounds.outHeight)/128)})
            } finally {c.disconnect()}
        }.getOrNull() }
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            val image=photo
            if(image!=null) Image(image.asImageBitmap(),null,Modifier.size(56.dp).clip(CircleShape))
            else Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer,CircleShape),contentAlignment=Alignment.Center) {
                Text(account?.displayName?.take(1) ?: "G",style=MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f)) {
                Text(account?.displayName ?: label("استخدام بدون حساب","Use without an account"),style=MaterialTheme.typography.titleMedium)
                account?.email?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                Text(if(account==null)label("غير مسجل","Signed out") else label("تم تسجيل الدخول","Signed in"),style=MaterialTheme.typography.labelMedium)
            }
        }
    }
    Button(enabled = !busy && store.configured() && context is android.app.Activity, onClick = {
        busy = true; message = ""
        scope.launch {
            try { account = store.signIn(context as android.app.Activity) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { message = label("لم يكتمل تسجيل الدخول. تحقق من الاتصال أو حاول لاحقًا.", "Sign-in did not complete. Check your connection or try later.") }
            finally { account=store.account(); busy = false }
        }
    }) { Text(if (account == null) label("تسجيل الدخول باستخدام Google", "Sign in with Google") else label("تبديل الحساب", "Switch account")) }
    if (account != null) TextButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            try { store.signOut(); account = null }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { message = label("تعذر تسجيل الخروج، حاول مرة أخرى", "Unable to sign out, try again") }
            finally { busy = false }
        }
    }) { Text(label("تسجيل الخروج", "Sign out")) }
    if(account!=null) {
        TextButton(onClick={advanced=!advanced}) {Text(label("إعدادات الحساب المتقدمة","Advanced account settings"))}
        if(advanced) TextButton(enabled=!busy,onClick={confirmUnlink=true}) {Text(label("إلغاء ارتباط ExMore بحساب Google","Unlink ExMore from Google"),color=MaterialTheme.colorScheme.error)}
    }
    if(confirmUnlink) AlertDialog(onDismissRequest={confirmUnlink=false},title={Text(label("إلغاء ارتباط الحساب؟","Unlink account?"))},
        text={Text(label("تُسحب صلاحية Drive ويُسجل الخروج. لا نطلب حذف بيانات الهاتف أو النسخ أو سجل AppCore.","Drive access is revoked and you are signed out. No deletion of local data, backups or the AppCore record is requested."))},
        confirmButton={TextButton(onClick={confirmUnlink=false;busy=true;scope.launch {
            try { store.revokeDrive();store.signOut();account=null;message=label("تم إلغاء الارتباط","Account unlinked") }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){message=label("لم يتأكد إلغاء صلاحية Google؛ حاول مرة أخرى","Google revocation not confirmed; retry")}
            finally{busy=false}
        }}){Text(label("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={confirmUnlink=false}){Text(label("إلغاء","Cancel"))}})
    if (advanced && com.exmore.app.BuildConfig.REGISTERED_ACCOUNTS_ENABLED && account != null) {
        var confirmShare by remember { mutableStateOf(false) }
        Text(label("تسجيل الحساب في AppCore اختياري", "Optional AppCore account registration"), style = MaterialTheme.typography.titleSmall)
        Text(label(
            "بموافقتك فقط، يحفظ AppCore اسمك وبريدك الموثقين والتطبيق والمنصة والإصدار وتاريخ أول وآخر تسجيل. لا تُرسل رسائل Gmail أو ملفات Drive أو البيانات المالية والملاحظات. يمكنك رفض المشاركة دون التأثير على استخدام التطبيق.",
            "Only with your consent, AppCore stores your verified name and email, app, platform, version and first/last registration dates. No Gmail, Drive files, finance or notes are sent. Declining does not affect normal app use."))
        TextButton(enabled = !busy && context is android.app.Activity, onClick = { confirmShare = true }) { Text(label("الموافقة وتسجيل الحساب", "Consent and register account")) }
        if (confirmShare) {
            AlertDialog(onDismissRequest = { confirmShare = false },
                title = { Text(label("مشاركة الحساب مع AppCore؟", "Share account with AppCore?")) },
                text = { Text(label("سنطلب التحقق من حساب Google نفسه لتسجيل البيانات الموضحة أعلاه لدى مدير AppCore.", "Reauthenticate the same Google account to register the information described above with the AppCore owner.")) },
                confirmButton = { TextButton(onClick = {
                    confirmShare = false; busy = true; message = ""
                    scope.launch {
                        try {
                            message = when (store.registeredAccountAction(context as android.app.Activity)) {
                                "registered", "already_registered" -> label("تم تسجيل الحساب", "Account registered")
                                "account-mismatch" -> label("اختر حساب Google المرتبط نفسه", "Select the same linked Google account")
                                "not-enabled" -> label("خدمة الحسابات غير مفعلة", "Account registration is not enabled")
                                else -> label("لم يتأكد تنفيذ العملية. بياناتك المحلية لم تتغير.", "Operation not confirmed. Local data is unchanged.")
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { message = label("تعذر تأكيد العملية", "Operation could not be confirmed") }
                        finally { busy = false }
                    }
                }) { Text(label("تأكيد", "Confirm")) } },
                dismissButton = { TextButton(onClick = { confirmShare = false }) { Text(label("إلغاء", "Cancel")) } })
        }
    }
    if (message.isNotBlank()) Text(message)
    if (!store.configured()) Text(label("تسجيل Google غير مهيأ لهذا الإصدار", "Google sign-in is not configured for this build"))
}
