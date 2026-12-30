package com.exmore.app.cloud

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.exmore.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Optional account registration uses the fresh credential, never a restored local session. */
class GoogleAccountStore(private val context: Context) {
    private companion object {
        // Application lifetime, not the screen's: leaving the account page does not cancel
        // a fresh authorized submission, and registry latency does not delay local sign-in.
        val registrationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    private val prefs = context.getSharedPreferences("exmore_google_profile", Context.MODE_PRIVATE)
    fun account(): CloudAccount? = prefs.getString("email", null)?.let {
        CloudAccount(it, it, prefs.getString("name", null))
    }
    fun photo(): String? = prefs.getString("photo", null)
    fun driveLinked(): Boolean = account()!=null && prefs.getBoolean("driveLinked",false)
    fun markDriveLinked(value: Boolean) { check(prefs.edit().putBoolean("driveLinked",value).commit()) }
    // A new local session invalidates in-memory Drive tokens, even if the same email returns.
    fun session(): String? = account()?.let { prefs.getString("session", null) ?: "legacy:" + it.email }
    fun observeSession(listener: () -> Unit): AutoCloseable {
        val observer = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "email" || key == "session") listener()
        }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        return AutoCloseable { prefs.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    private fun clientId(): String {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) return BuildConfig.GOOGLE_WEB_CLIENT_ID
        val resource = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (resource == 0) "" else context.getString(resource)
    }
    fun configured() = clientId().endsWith(".apps.googleusercontent.com")
    suspend fun signIn(activity: android.app.Activity, registerAccount: Boolean = false): CloudAccount {
        check(configured()) { "Google sign-in is not configured" }
        val option = GetSignInWithGoogleOption.Builder(clientId()).build()
        val result = CredentialManager.create(activity).getCredential(activity,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        // id is the Google-selected account email. Never inspect a JWT as server authorization.
        require(google.id.isNotBlank())
        kotlinx.coroutines.withContext(Dispatchers.IO) { com.exmore.app.LicenseIdentity.signIn(context,google.idToken,google.id) }
        if (account()?.email != google.id) {
            account()?.email?.let { RecoveryKeyStore.clear(context,it) }
            AutomaticDriveBackup.disable(context); AutomaticUserSync.disable(context)
            com.exmore.app.vault.VaultSync.setEnabled(context,false)
            markDriveLinked(false)
        }
        val newSession = java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString("email", google.id).putString("name", google.displayName)
            .putString("photo", google.profilePictureUri?.toString()).putString("session", newSession).commit())
        com.exmore.app.appcore.AppCoreDiagnostics.operationalEvent(context,"google_sign_in_completed")
        val signedIn = requireNotNull(account())
        // Do not persist or retry an identity token. The gateway verifies Google/Firebase
        // identity and App Check again; this predicate only limits stale local jobs.
        if (registerAccount && BuildConfig.REGISTERED_ACCOUNTS_ENABLED) {
            val token = google.idToken
            val selectedEmail = google.id
            registrationScope.launch {
                runCatching {
                    com.exmore.app.appcore.RegisteredAccountClient.execute(
                        context.applicationContext, token, selectedEmail, registrationAuthorized = registerAccount,
                        isSessionCurrent = { session() == newSession && account()?.email == selectedEmail },
                    )
                }
            }
        }
        return signedIn
    }
    /** Revoke only the app's Drive scope, not the Google account on the phone or AppCore registry. */
    suspend fun revokeDrive() {
        val email = requireNotNull(account()?.email)
        val originalSession = requireNotNull(session())
        markDriveLinked(false)
        RecoveryKeyStore.clear(context,email)
        AutomaticDriveBackup.disable(context)
        AutomaticUserSync.disable(context)
        com.exmore.app.vault.VaultSync.setEnabled(context,false)
        check(prefs.edit().putString("session",java.util.UUID.randomUUID().toString()).commit())
        val invalidatedSession = session()
        check(invalidatedSession != originalSession)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val request=com.google.android.gms.auth.api.identity.RevokeAccessRequest.builder()
                .setAccount(android.accounts.Account(email,"com.google"))
                .setScopes(listOf(com.google.android.gms.common.api.Scope(CloudScope.DRIVE_APPDATA))).build()
            com.google.android.gms.tasks.Tasks.await(com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(context).revokeAccess(request),30,java.util.concurrent.TimeUnit.SECONDS)
        }
        check(session()==invalidatedSession && account()?.email==email)
    }
    suspend fun signOut() {
        com.exmore.app.ExMoreLicenseRuntime.clearForSignOut(context)
        com.exmore.app.LicenseIdentity.signOut(context)
        account()?.email?.let { RecoveryKeyStore.clear(context,it) }
        AutomaticDriveBackup.disable(context)
        AutomaticUserSync.disable(context)
        com.exmore.app.vault.VaultSync.setEnabled(context,false)
        // Complete local logout even if the credential provider is offline.
        check(prefs.edit().clear().commit())
        try { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { /* Local logout is complete; provider cleanup may be unavailable. */ }
        // Local planner/financial storage is intentionally untouched.
    }
}
