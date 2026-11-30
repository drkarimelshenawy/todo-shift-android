package com.exmore.app.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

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
    if (message.isNotBlank()) Text(message)
    if (!store.configured()) Text(label("تسجيل Google غير مهيأ لهذا الإصدار", "Google sign-in is not configured for this build"))
}
