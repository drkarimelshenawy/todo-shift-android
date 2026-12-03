package com.exmore.app.vault

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.exmore.app.R
import org.json.JSONObject

/** Existing record, display only. No state in this renderer is saveable across Vault lock. */
@Composable
internal fun VaultRecordReadScreen(
    record: JSONObject,
    l: (String, String) -> String,
    busy: Boolean,
    message: String,
    onBack: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onCopy: (String, Boolean) -> Unit,
) {
    val kind = record.vaultFinalType()
    val deleted = record.optLong("deleted", 0) > 0
    val heading = when (kind) {
        VaultTemplate.ACCOUNT, VaultTemplate.PASSWORD -> l("عرض الحساب", "Account details")
        VaultTemplate.CARD -> l("عرض البطاقة", "Card details")
        VaultTemplate.WALLET -> l("عرض المحفظة", "Wallet details")
        VaultTemplate.NOTE -> l("الملاحظة السرية", "Secure note")
        VaultTemplate.IDENTITY -> l("عرض المستند", "Document details")
        else -> l("عرض السجل", "Record details")
    }
    var menu by remember(record) { mutableStateOf(false) }
    var confirmDelete by remember(record) { mutableStateOf(false) }
    var attachmentIndex by remember(record) { mutableStateOf<Int?>(null) }
    val attachments = remember(record) { vaultReadAttachments(record) }

    Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().testTag("vault_record_read")) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !busy, modifier = Modifier.testTag("vault_read_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, l("رجوع", "Back"), tint = premiumAccent())
            }
            Image(painterResource(R.drawable.exmore_vault_glyph), null, Modifier.size(39.dp))
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text("ExMore Vault", style = MaterialTheme.typography.titleMedium,
                    color = premiumAccent(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l("الخزنة المشفّرة", "Encrypted vault"), color = premiumMuted(),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!deleted && onEdit != null) {
                IconButton(onClick = onEdit, enabled = !busy, modifier = Modifier.testTag("vault_read_edit")) {
                    Icon(Icons.Rounded.Edit, l("تعديل السجل", "Edit record"), tint = premiumAccent())
                }
            }
            if (onDelete != null) Box {
                IconButton(onClick = { menu = true }, enabled = !busy, modifier = Modifier.testTag("vault_read_menu")) {
                    Icon(Icons.Rounded.MoreVert, l("خيارات السجل", "Record actions"), tint = premiumAccent())
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (deleted) l("استعادة", "Restore") else l("نقل إلى المهملات", "Move to trash")) },
                        leadingIcon = { Icon(if (deleted) Icons.Rounded.Restore else Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; if (deleted) onDelete() else confirmDelete = true },
                        modifier = Modifier.testTag("vault_read_delete"),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 3.dp, bottom = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = premiumInk())
            Row(
                Modifier.border(1.dp, premiumAccent().copy(alpha = .72f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Visibility, null, Modifier.size(14.dp), tint = premiumAccent())
                Text(l("عرض فقط", "View only"), color = premiumAccent(), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.error)
        val body = Modifier.weight(1f).fillMaxWidth()
        when (kind) {
            VaultTemplate.ACCOUNT, VaultTemplate.PASSWORD, VaultTemplate.CARD, VaultTemplate.WALLET ->
                VaultStructuredRecordView(record, l, onCopy, body)
            VaultTemplate.IDENTITY -> VaultDocumentReadBody(record, l, onCopy, body)
            VaultTemplate.NOTE -> Column(body.verticalScroll(rememberScrollState()).padding(14.dp)) {
                VaultRichNoteReadBody(record, l, onOpenAttachment = { file ->
                    attachments.indexOfFirst { it === file || it.toString() == file.toString() }
                        .takeIf { it >= 0 }?.let { attachmentIndex = it }
                }, modifier = Modifier.fillMaxWidth(), onCopy = { onCopy(it, true) })
            }
            else -> VaultLegacyReadBody(record, l, onCopy, body)
        }
    }
    if (confirmDelete && !busy) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(l("نقل إلى المهملات؟", "Move to trash?")) },
        text = { Text(l("يمكنك استعادة السجل من المهملات قبل الحذف التلقائي.", "You can restore this record from trash before it is automatically removed.")) },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; onDelete?.invoke() },
                modifier = Modifier.testTag("vault_read_delete_confirm")) { Text(l("نقل", "Move")) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(l("إلغاء", "Cancel")) } },
    )
    attachmentIndex?.let { index ->
        VaultReadAttachmentDialog(attachments, index, l, onDismiss = { attachmentIndex = null })
    }
}

internal fun vaultReadAttachments(record: JSONObject): List<JSONObject> {
    val array = record.optJSONArray("attachments") ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

/** A non-migrating reader for previously supported records outside the five create choices. */
@Composable
private fun VaultLegacyReadBody(
    record: JSONObject, l: (String, String) -> String, onCopy: (String, Boolean) -> Unit, modifier: Modifier,
) {
    val fields = remember(record) {
        runCatching { VaultField.initial(record) }.getOrDefault(emptyList()).filter { it.value.isNotBlank() }
    }
    val title = record.optString("title")
    val attachments = remember(record) { vaultReadAttachments(record) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotBlank()) PremiumPanel(Modifier.fillMaxWidth(), highlight = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = premiumInk(), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { onCopy(title, false) }) { Icon(Icons.Rounded.ContentCopy, l("نسخ العنوان", "Copy title")) }
            }
        }
        fields.forEach { field ->
            key(field.id) {
                var shown by remember { mutableStateOf(false) }
                val secret = field.kind == VaultFieldType.SECRET
                PremiumPanel(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(field.name, color = premiumMuted(), style = MaterialTheme.typography.labelMedium)
                            Text(if (secret && !shown) "••••••••" else field.value, color = premiumInk())
                        }
                        if (secret) IconButton(onClick = { shown = !shown }) {
                            Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                if (shown) l("إخفاء", "Hide") else l("إظهار", "Reveal"))
                        }
                        IconButton(onClick = { onCopy(field.value, secret) }) { Icon(Icons.Rounded.ContentCopy, l("نسخ", "Copy")) }
                    }
                }
            }
        }
        if (attachments.isNotEmpty()) VaultReadAttachmentGallery(attachments, l, Modifier.fillMaxWidth())
    }
}
