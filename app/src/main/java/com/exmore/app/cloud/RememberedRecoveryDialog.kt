package com.exmore.app.cloud
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.v11.ui.BackupExportPasswordDialog

/** Remember only a device-wrapped recovery passphrase. */
@Composable
internal fun RememberedRecoveryDialog(email: String? = null, onDismiss: () -> Unit, onSecret: (CharArray) -> Unit) {
    val context=LocalContext.current.applicationContext
    val latest by rememberUpdatedState(onSecret)
    val cached=remember(email) { RecoveryKeyStore.load(context,email) }
    if(cached!=null) {
        LaunchedEffect(cached) { latest(cached) }
    } else BackupExportPasswordDialog(onDismiss=onDismiss) { secret ->
        try { RecoveryKeyStore.save(context,secret,email) }
        catch(e:Exception) { secret.fill('\u0000');onDismiss();return@BackupExportPasswordDialog }
        latest(secret)
    }
}
