package com.exmore.app.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/** A user-selected persistent Android document tree, not an assumed raw filesystem path. */
internal object LocalBackupFolder {
    private fun prefs(c: Context) = c.getSharedPreferences("exmore_local_backup_folder",0)
    fun current(c: Context): Uri? {
        val raw=prefs(c).getString("tree",null) ?: AutomaticDocumentBackup.prefs(c).getString("tree",null) ?: return null
        val uri=Uri.parse(raw)
        return uri.takeIf { candidate -> candidate.authority=="com.android.externalstorage.documents" && c.contentResolver.persistedUriPermissions.any {
            it.uri==candidate && it.isReadPermission && it.isWritePermission
        } }
    }
    fun select(c: Context,uri: Uri) {
        require(uri.scheme=="content" && uri.authority=="com.android.externalstorage.documents" && DocumentsContract.isTreeUri(uri))
        c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        check(prefs(c).edit().putString("tree",uri.toString()).commit())
    }
    fun label(uri: Uri): String = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault(uri.toString())
    fun initial(): Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Documents")
    fun create(c: Context,tree: Uri): Uri {
        require(current(c)==tree)
        val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        return requireNotNull(DocumentsContract.createDocument(c.contentResolver,parent,"application/octet-stream",
            "ExMore-${System.currentTimeMillis()}.tdsb"))
    }
    fun record(c: Context,uri: Uri) {
        val location=runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault(uri.toString())
        prefs(c).edit().putString("lastLocation",location).apply()
    }
    fun lastLocation(c: Context): String? = prefs(c).getString("lastLocation",null)
}
