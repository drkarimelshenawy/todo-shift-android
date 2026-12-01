package com.exmore.app.cloud

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.exmore.app.BuildConfig

/** Normal Google profile sign-in is local. Account administration is a separate, opt-in flow. */
class GoogleAccountStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("exmore_google_profile", Context.MODE_PRIVATE)
    fun account(): CloudAccount? = prefs.getString("email", null)?.let {
        CloudAccount(it, it, prefs.getString("name", null))
    }
    fun photo(): String? = prefs.getString("photo", null)
    private fun clientId(): String {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) return BuildConfig.GOOGLE_WEB_CLIENT_ID
        val resource = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (resource == 0) "" else context.getString(resource)
    }
    fun configured() = clientId().endsWith(".apps.googleusercontent.com")
    suspend fun signIn(activity: android.app.Activity): CloudAccount {
        check(configured()) { "Google sign-in is not configured" }
        val option = GetSignInWithGoogleOption.Builder(clientId()).build()
        val result = CredentialManager.create(activity).getCredential(activity,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        // id is the Google-selected account email. Never inspect a JWT as server authorization.
        require(google.id.isNotBlank())
        if (account()?.email != google.id) { AutomaticDriveBackup.disable(context); AutomaticUserSync.disable(context) }
        prefs.edit().putString("email", google.id).putString("name", google.displayName)
            .putString("photo", google.profilePictureUri?.toString()).commit()
        com.exmore.app.appcore.AppCoreDiagnostics.operationalEvent(context,"google_sign_in_completed")
        return requireNotNull(account())
    }
    /** Reauthenticate the already linked account for a separate, explicitly confirmed registry action. */
    suspend fun registeredAccountAction(activity: android.app.Activity, delete: Boolean): String {
        if (!BuildConfig.REGISTERED_ACCOUNTS_ENABLED || !configured()) return "not-enabled"
        val linked = account()?.email ?: return "not-enabled"
        val option = GetSignInWithGoogleOption.Builder(clientId()).build()
        val result = CredentialManager.create(activity).getCredential(activity,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        if (!linked.equals(google.id, ignoreCase = true) || !linked.equals(account()?.email, ignoreCase = true))
            return "account-mismatch"
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.exmore.app.appcore.RegisteredAccountClient.execute(context, google.idToken, linked, delete)
        }
    }
    suspend fun signOut() {
        AutomaticDriveBackup.disable(context)
        AutomaticUserSync.disable(context)
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        prefs.edit().clear().commit()
        // Local planner/financial storage is intentionally untouched.
    }
}
