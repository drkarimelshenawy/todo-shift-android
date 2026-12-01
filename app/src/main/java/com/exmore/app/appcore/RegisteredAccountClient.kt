package com.exmore.app.appcore

import android.content.Context
import com.exmore.app.BuildConfig
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** Explicit per-action opt-in only. Never use the anonymous installation identity. Call on IO. */
object RegisteredAccountClient {
    private const val NAME = "exmore-appcore-account-admin"
    private const val PROJECT = "appcore-2026"
    private const val APP_ID = "1:316863421809:android:65ce4eb0f7ea7bd34f2ad0"
    private const val ENDPOINT = "https://appcore-poc.dr-karimelshenawy.workers.dev/api/v1/apps/exmore/registered-account"

    @Synchronized
    fun execute(context: Context, googleIdToken: String, expectedEmail: String, delete: Boolean): String {
        if (!BuildConfig.REGISTERED_ACCOUNTS_ENABLED || context.packageName != "com.exmore.app") return "not-enabled"
        if (googleIdToken.isBlank() || expectedEmail.isBlank()) return "unconfirmed"
        val base = FirebaseApp.getInstance()
        if (base.options.projectId != PROJECT || base.options.applicationId != APP_ID) return "not-enabled"
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == NAME }
            ?: FirebaseApp.initializeApp(context, base.options, NAME)
        if (app.options.projectId != PROJECT || app.options.applicationId != APP_ID) return "not-enabled"
        val auth = FirebaseAuth.getInstance(app)
        try {
            auth.signOut()
            val check = FirebaseAppCheck.getInstance(app)
            check.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            // Verify app availability before creating a Firebase user session.
            val appToken = Tasks.await(check.getAppCheckToken(false), 25, TimeUnit.SECONDS).token
            if (appToken.isBlank()) return "unconfirmed"
            // The dedicated session is held until the Firebase task completes, then always signed out.
            val user = Tasks.await(auth.signInWithCredential(GoogleAuthProvider.getCredential(googleIdToken, null))).user
                ?: return "unconfirmed"
            if (user.isAnonymous || !user.isEmailVerified || !expectedEmail.equals(user.email, ignoreCase = true)) return "account-mismatch"
            if (!user.uid.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return "unconfirmed"
            if (delete) {
                val db = FirebaseFirestore.getInstance(app)
                val record = db.collection("registeredAccounts").document("exmore").collection("items").document(user.uid)
                val marker = db.collection("registeredAccountDeletionMarkers").document("exmore").collection("items").document(user.uid)
                val batch = db.batch()
                batch.set(marker, mapOf("deletedAt" to FieldValue.serverTimestamp()))
                batch.delete(record)
                Tasks.await(batch.commit(), 25, TimeUnit.SECONDS)
                val remaining = Tasks.await(record.get(Source.SERVER), 20, TimeUnit.SECONDS)
                val blocked = Tasks.await(marker.get(Source.SERVER), 20, TimeUnit.SECONDS)
                return if (!remaining.exists() && blocked.exists()) "deleted" else "unconfirmed"
            }
            val token = Tasks.await(user.getIdToken(false), 20, TimeUnit.SECONDS).token ?: return "unconfirmed"
            val body = JSONObject().put("versionCode", BuildConfig.VERSION_CODE).put("consent", true).toString().toByteArray(Charsets.UTF_8)
            val connection = URL(ENDPOINT).openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = "POST"
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.useCaches = false
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("X-Firebase-AppCheck", appToken)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                val code = connection.responseCode
                if (code == 403 || code == 503) return "not-enabled"
                if (code != 200) return "unconfirmed"
                val bytes = connection.inputStream.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val b = ByteArray(512)
                    while (true) {
                        val n = stream.read(b)
                        if (n < 0) break
                        require(out.size() + n <= 1024)
                        out.write(b, 0, n)
                    }
                    out.toByteArray()
                }
                val result = JSONObject(String(bytes, Charsets.UTF_8)).optString("status")
                return if (result == "registered" || result == "already_registered") result else "unconfirmed"
            } finally { connection.disconnect() }
        } catch (_: Exception) { return "unconfirmed" }
        finally { auth.signOut() }
    }
}
