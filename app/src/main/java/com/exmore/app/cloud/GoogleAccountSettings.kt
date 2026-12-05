package com.exmore.app.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
    val registrationAvailable = com.exmore.app.BuildConfig.REGISTERED_ACCOUNTS_ENABLED
    val canSignIn = !busy && store.configured() && context is android.app.Activity
    fun signIn(registerAccount: Boolean) {
        busy = true; message = ""
        scope.launch {
            try { account = store.signIn(context as android.app.Activity, registerAccount = registerAccount) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { message = label("لم يكتمل تسجيل الدخول. تحقق من الاتصال أو حاول لاحقًا.", "Sign-in did not complete. Check your connection or try later.") }
            finally { account=store.account(); busy = false }
        }
    }
    var shareAccountForSupport by rememberSaveable(account?.email) { mutableStateOf(false) }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    var privacyText by remember(arabic) { mutableStateOf<String?>(null) }
    Text(
        label("اربط حساب Google لتسهيل النسخ الاحتياطي والمزامنة. يُستخدم بريدك الإلكتروني للتعريف بحسابك وتقديم الدعم الفني.",
            "Link your Google Account to make backup and sync easier. Your email address is used to identify your account and provide support."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = { showPrivacy = !showPrivacy }) {
        Text(label("سياسة الخصوصية", "Privacy policy"))
    }
    if (showPrivacy) {
        LaunchedEffect(arabic) {
            privacyText = withContext(Dispatchers.IO) {
                val lang = if (arabic) "ar" else "en"
                runCatching { context.assets.open("legal/privacy.$lang.txt").bufferedReader().use { it.readText() } }
                    .getOrElse { label("المستند غير متاح", "Document unavailable") }
            }
        }
        privacyText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    if (registrationAvailable) {
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = shareAccountForSupport,
                enabled = canSignIn,
                role = Role.Checkbox,
                onValueChange = { shareAccountForSupport = it },
            ).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = shareAccountForSupport, onCheckedChange = null, enabled = canSignIn)
            Column(Modifier.weight(1f)) {
                Text(label("مشاركة بيانات التعريف بحسابي لأغراض الدعم (اختياري)",
                    "Share my account details for support (optional)"), style = MaterialTheme.typography.bodyMedium)
                Text(label("يشمل الاسم والبريد الموثّق ومعلومات التسجيل فقط. يمكنك المتابعة دون المشاركة.",
                    "Includes your name, verified email and registration details only. You can continue without sharing."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Button(enabled = canSignIn, onClick = { signIn(registrationAvailable && shareAccountForSupport) }) {
        Text(if (account == null) label("تسجيل الدخول باستخدام Google", "Sign in with Google") else label("تبديل الحساب", "Switch account"))
    }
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
        text={Text(label("تُسحب صلاحية Drive ويُسجل الخروج. لا تُحذف بيانات الهاتف أو النسخ المحفوظة.","Drive access is revoked and you are signed out. Local data, and saved backups are not deleted."))},
        confirmButton={TextButton(onClick={confirmUnlink=false;busy=true;scope.launch {
            try { store.revokeDrive();store.signOut();account=null;message=label("تم إلغاء الارتباط","Account unlinked") }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){message=label("لم يتأكد إلغاء صلاحية Google؛ حاول مرة أخرى","Google revocation not confirmed; retry")}
            finally{busy=false}
        }}){Text(label("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={confirmUnlink=false}){Text(label("إلغاء","Cancel"))}})
    if (message.isNotBlank()) Text(message)
    if (!store.configured()) Text(label("تسجيل Google غير مهيأ لهذا الإصدار", "Google sign-in is not configured for this build"))
}
