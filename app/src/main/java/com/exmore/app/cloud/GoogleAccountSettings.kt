package com.exmore.app.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GoogleAccountSettings(arabic: Boolean) {
    val context = LocalContext.current
    val store = remember { GoogleAccountStore(context.applicationContext) }
    var account by remember { mutableStateOf(store.account()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun label(ar: String, en: String) = if (arabic) ar else en
    Text(label("حسابي", "My account"), style = MaterialTheme.typography.titleMedium)
    Text(account?.displayName ?: label("استخدام بدون حساب", "Use without an account"))
    account?.email?.let { Text(it) }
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
    photo?.let { Image(it.asImageBitmap(),null,Modifier.size(56.dp)) }
    Text(label("بياناتك محفوظة على جهازك. تسجيل الدخول اختياري ولا يمنح إذن Drive تلقائيًا.",
        "Your data stays on your device. Sign-in is optional and does not automatically grant Drive access."))
    Button(enabled = !busy && store.configured() && context is android.app.Activity, onClick = {
        busy = true; message = ""
        scope.launch {
            try { account = store.signIn(context as android.app.Activity) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { message = label("لم يكتمل تسجيل الدخول. تحقق من الاتصال أو حاول لاحقًا.", "Sign-in did not complete. Check your connection or try later.") }
            finally { busy = false }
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
    if (com.exmore.app.BuildConfig.REGISTERED_ACCOUNTS_ENABLED && account != null) {
        var confirmAction by remember { mutableStateOf<String?>(null) }
        Text(label("تسجيل الحساب في AppCore اختياري", "Optional AppCore account registration"), style = MaterialTheme.typography.titleSmall)
        Text(label(
            "بموافقتك فقط، يحفظ AppCore اسمك وبريدك الموثقين والتطبيق والمنصة والإصدار وتاريخ أول وآخر تسجيل. لا تُرسل رسائل Gmail أو ملفات Drive أو البيانات المالية والملاحظات. يمكنك حذف السجل دون التأثير على بياناتك؛ يبقى مؤشر حذف محدود لمنع إعادة التسجيل بموافقة قديمة.",
            "Only with your consent, AppCore stores your verified name and email, app, platform, version and first/last registration dates. No Gmail, Drive files, finance or notes are sent. You can delete the record without affecting your data; a minimal deletion marker prevents old consent from recreating it."))
        TextButton(enabled = !busy, onClick = { confirmAction = "share" }) { Text(label("الموافقة وتسجيل الحساب", "Consent and register account")) }
        TextButton(enabled = !busy, onClick = { confirmAction = "delete" }) { Text(label("حذف سجل حساب AppCore", "Delete AppCore account record")) }
        confirmAction?.let { selected ->
            AlertDialog(onDismissRequest = { confirmAction = null },
                title = { Text(if (selected == "delete") label("حذف سجل الحساب؟", "Delete account record?") else label("مشاركة الحساب مع AppCore؟", "Share account with AppCore?")) },
                text = { Text(if (selected == "delete") label("سنطلب التحقق من حساب Google نفسه. لن نحذف حساب Google أو بيانات التطبيق أو Drive.", "Reauthenticate the same Google account. Google, local and Drive data are not deleted.") else label("سنطلب التحقق من حساب Google نفسه لتسجيل البيانات الموضحة أعلاه لدى مدير AppCore.", "Reauthenticate the same Google account to register the information described above with the AppCore owner.")) },
                confirmButton = { TextButton(onClick = {
                    confirmAction = null; busy = true; message = ""
                    scope.launch {
                        try {
                            message = when (store.registeredAccountAction(context as android.app.Activity, selected == "delete")) {
                                "registered", "already_registered" -> label("تم تسجيل الحساب", "Account registered")
                                "deleted" -> label("تم حذف سجل الحساب", "Account record deleted")
                                "account-mismatch" -> label("اختر حساب Google المرتبط نفسه", "Select the same linked Google account")
                                "not-enabled" -> label("خدمة الحسابات غير مفعلة", "Account registration is not enabled")
                                else -> label("لم يتأكد تنفيذ العملية. بياناتك المحلية لم تتغير.", "Operation not confirmed. Local data is unchanged.")
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { message = label("تعذر تأكيد العملية", "Operation could not be confirmed") }
                        finally { busy = false }
                    }
                }) { Text(label("تأكيد", "Confirm")) } },
                dismissButton = { TextButton(onClick = { confirmAction = null }) { Text(label("إلغاء", "Cancel")) } })
        }
    }
    if (message.isNotBlank()) Text(message)
    if (!store.configured()) Text(label("تسجيل Google غير مهيأ لهذا الإصدار", "Google sign-in is not configured for this build"))
}
