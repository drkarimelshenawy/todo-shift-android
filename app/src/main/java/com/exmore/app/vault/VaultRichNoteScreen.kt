package com.exmore.app.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.exmore.app.v11.ui.LocalNeoEnglish
import com.exmore.app.v11.ui.NeoNoteQuickBar
import com.exmore.app.v11.ui.NeoNoteFormatSheet
import com.exmore.app.v11.ui.NeoRichEditorState
import com.exmore.app.v11.ui.NeoRuledNoteEditor
import org.json.JSONArray
import org.json.JSONObject

// Keep legacy and moved-in formats intact, including source archives and unrecognized fields.
internal object VaultRichNoteRecord {
    private const val BODY_ID="vault-note-body-v1"

    private fun bodyIndex(fields:JSONArray?):Int {
        if(fields==null)return -1
        fun find(predicate:(JSONObject)->Boolean)=(0 until fields.length()).firstOrNull{fields.optJSONObject(it)?.let(predicate)==true}
        return find{it.optString("id")==BODY_ID} ?: find{
            it.optString("name").lowercase(java.util.Locale.ROOT) in
                setOf("note","content","ملاحظة","الملاحظة","المحتوى")
        } ?: -1
    }

    fun content(record:JSONObject):String {
        val fields=record.optJSONArray("fields")
        val index=bodyIndex(fields)
        return if(index>=0) fields?.optJSONObject(index)?.optString("value").orEmpty() else
            record.optString("value",record.optJSONObject("sourceArchive")?.optString("details").orEmpty())
    }

    fun attachments(record:JSONObject):List<JSONObject> = record.optJSONArray("attachments")?.let{arr->
        (0 until arr.length()).mapNotNull(arr::optJSONObject)
    }.orEmpty()

    fun build(record:JSONObject,title:String,content:String,direction:String,attachments:List<JSONObject>,ruled:Boolean=true):JSONObject {
        val out=JSONObject(record.toString())
        val fields=out.optJSONArray("fields")?:JSONArray()
        val existing=bodyIndex(fields)
        val field=if(existing>=0) requireNotNull(fields.optJSONObject(existing)) else
            JSONObject().put("id",BODY_ID).put("name","Note").put("kind","SECRET")
        field.put("value",content)
        if(existing<0){
            fields.put(field)
            // This legacy value is now represented by the editable note body.
            out.remove("value")
        }
        return out.put("title",title).put("fields",fields)
            .put("vaultNoteRuled",ruled)
            .put("vaultNoteDirection",direction.takeIf{it=="rtl"||it=="ltr"}?:"auto")
            .put("attachments",JSONArray().apply{attachments.forEach{put(it)}})
    }
}

/** Protect native text selection/keyboard copy with the same timed clipboard as Record fields. */
@Suppress("DEPRECATION")
@Composable internal fun VaultTimedClipboard(onCopy:(String)->Unit,content:@Composable ()->Unit) {
    val normal=LocalClipboardManager.current
    val latest by rememberUpdatedState(onCopy)
    val protected=remember(normal) {
        object:ClipboardManager {
            override fun getText()=normal.getText()
            override fun hasText()=normal.hasText()
            override fun setText(annotatedString:AnnotatedString) { latest(annotatedString.text) }
        }
    }
    CompositionLocalProvider(LocalClipboardManager provides protected,content=content)
}

/**
 * Uses the same editor, formatting toolbar and serialization as ordinary ExMore notes.
 * This screen deliberately takes no NoteStore, attachment store, file path, autosave, or navigation hook.
 * The caller commits only encrypted vault records and hands off imported files only after unlock.
 */
@Composable internal fun VaultRichNoteScreen(
    record:JSONObject,l:(String,String)->String,busy:Boolean,onSave:(JSONObject)->Unit,
    onCancel:()->Unit,onCopy:(String)->Unit,onPickAttachments:(JSONObject)->Unit
) {
    val source=remember(record){VaultRichNoteRecord.content(record)}
    var title by remember(record){mutableStateOf(record.optString("title"))}
    var direction by remember(record){mutableStateOf(record.optString("vaultNoteDirection","auto"))}
    var revealed by remember(record){mutableStateOf(source.isEmpty())}
    var showFormatting by remember(record){mutableStateOf(false)}
    var ruled by remember(record){mutableStateOf(record.optBoolean("vaultNoteRuled",true))}
    var changed by remember(record){mutableStateOf(false)}
    var active by remember(record){mutableStateOf(NeoRichEditorState.open(source))}
    val history=remember(record){mutableStateListOf<NeoRichEditorState>()}
    val redo=remember(record){mutableStateListOf<NeoRichEditorState>()}
    val contextEnglish=l("ar","en")=="en"
    val focus=remember(record){FocusRequester()}
    var preview by remember(record){mutableStateOf<JSONObject?>(null)}
    val attachments=remember(record){mutableStateListOf<JSONObject>().apply{addAll(VaultRichNoteRecord.attachments(record))}}
    var error by remember(record){mutableStateOf(false)}
    fun edit(next:NeoRichEditorState) {
        val updates=next.value.text!=active.value.text||next.characters!=active.characters||
            next.hidden!=active.hidden||next.paragraphs!=active.paragraphs
        if(updates){
            if(next.value.text.length>maxOf(source.length,300_000)){error=true;return}
            if(next.value.composition==null&&active.value.composition==null){
                history.add(active)
                if(history.size>25||history.sumOf{it.value.text.length}>450_000)history.removeAt(0)
                redo.clear()
            }
            changed=true
            error=false
        }
        active=next
    }
    fun draft():JSONObject? {
        val body=if(changed)active.stored() else source
        if(body.length>maxOf(source.length,300_000)){error=true;return null}
        return VaultRichNoteRecord.build(record,title.trim(),body,direction,attachments,ruled)
    }
    val keyboardOptions=remember{KeyboardOptions(autoCorrectEnabled=false,keyboardType=KeyboardType.Password)}
    BackHandler(enabled=!busy && preview==null,onBack=onCancel)
    CompositionLocalProvider(LocalNeoEnglish provides contextEnglish) {
        VaultTimedClipboard(onCopy){
            Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().testTag("vault_final_form_NOTE")) {
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=onCancel,enabled=!busy){Icon(Icons.AutoMirrored.Rounded.ArrowBack,l("رجوع","Back"))}
                    Text(l("ملاحظة سرية","Secret note"),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,color=premiumInk())
                    val showOrHide=if(revealed) l("إخفاء محتوى الملاحظة","Hide note content") else l("إظهار محتوى الملاحظة","Show note content")
                    IconButton(onClick={revealed=!revealed},enabled=!busy){Icon(if(revealed)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,showOrHide,tint=premiumAccent())}
                    IconButton(onClick={onCopy(active.value.text)},enabled=!busy&&revealed&&active.value.text.isNotEmpty()){
                        Icon(Icons.Rounded.ContentCopy,l("نسخ الملاحظة","Copy note"),tint=premiumAccent())
                    }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=14.dp,vertical=4.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title,{title=it.take(maxOf(200,record.optString("title").length))},
                        label={Text(l("العنوان *","Title *"))},singleLine=true,enabled=!busy,keyboardOptions=keyboardOptions,
                        modifier=Modifier.fillMaxWidth().testTag("vault_final_title"))
                    PremiumPanel(Modifier.fillMaxWidth(),padding=6.dp){
                        if(revealed){
                            val textDirection=when(direction){
                                "rtl"->TextDirection.Rtl;"ltr"->TextDirection.Ltr
                                else->{
                                    val first=active.value.text.firstOrNull{Character.getDirectionality(it) in
                                        listOf(Character.DIRECTIONALITY_LEFT_TO_RIGHT,Character.DIRECTIONALITY_RIGHT_TO_LEFT,Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC)}
                                    if(first?.let(Character::getDirectionality)==Character.DIRECTIONALITY_LEFT_TO_RIGHT || (first==null&&contextEnglish))
                                        TextDirection.Ltr else TextDirection.Rtl
                                }
                            }
                            if(!busy){
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                                    IconButton(enabled=history.isNotEmpty(),onClick={
                                        redo.add(active);active=history.removeAt(history.lastIndex);changed=true
                                    }){Icon(Icons.Rounded.Undo,l("تراجع","Undo"))}
                                    IconButton(enabled=redo.isNotEmpty(),onClick={
                                        history.add(active);active=redo.removeAt(redo.lastIndex);changed=true
                                    }){Icon(Icons.Rounded.Redo,l("إعادة","Redo"))}
                                }
                                NeoNoteQuickBar(active,::edit,{showFormatting=true})
                            }
                            if(!busy)NeoRuledNoteEditor(active.value,{edit(active.input(it))},textDirection,focus,
                                modifier=Modifier.fillMaxWidth().height(235.dp),
                                styles=active.characters,onChecklistToggle={line->
                                    if(active.value.composition==null)edit(active.toggleChecklistAtLine(line))
                                },ruled=ruled,keyboardOptions=keyboardOptions)
                            else Box(Modifier.fillMaxWidth().height(235.dp))
                        }else{
                            Text(l("المحتوى مخفي. اضغط رمز العين لعرضه.","Note content is hidden. Tap the eye to reveal it."),
                                Modifier.padding(12.dp),color=premiumMuted())
                        }
                    }
                    if(error)Text(l("الملاحظة أكبر من الحد المسموح.","This note exceeds the supported size."),color=MaterialTheme.colorScheme.error)
                    PremiumPanel(Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(l("المرفقات المشفرة","Encrypted attachments"),Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=premiumInk())
                            IconButton(enabled=!busy&&attachments.size<4,onClick={draft()?.let(onPickAttachments)},modifier=Modifier.testTag("vault_final_pick_files")){
                                Icon(Icons.Rounded.AttachFile,l("إضافة ملفات أو صور","Attach files or photos"),tint=premiumAccent())
                            }
                        }
                        attachments.forEachIndexed{index,entry->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                TextButton(enabled=!busy,onClick={preview=entry},modifier=Modifier.weight(1f)){
                                    Text(entry.optString("name"),maxLines=2,overflow=TextOverflow.Ellipsis)
                                }
                                IconButton(enabled=!busy,onClick={attachments.removeAt(index)}){
                                    Icon(Icons.Rounded.DeleteOutline,l("إزالة المرفق","Remove attachment"))
                                }
                            }
                        }
                    }
                    val archive=record.optJSONObject("sourceArchive")
                    if(archive!=null){
                        var archiveVisible by remember(record){mutableStateOf(false)}
                        TextButton(enabled=!busy,onClick={archiveVisible=true}){Text(l("الأصل وسجل التعديلات المشفّر","Encrypted original and revisions"))}
                        if(archiveVisible)AlertDialog(onDismissRequest={archiveVisible=false},
                            properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
                            title={Text(l("الأصل وسجل التعديلات","Original and revisions"))},
                            text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
                                Text(archive.optString("title"));Text(archive.optString("details"))
                                val history=archive.optJSONArray("history")?:JSONArray()
                                for(i in 0 until history.length())history.optJSONObject(i)?.let{entry->
                                    HorizontalDivider();Text(entry.optString("title"));Text(entry.optString("details"))
                                }
                            }},confirmButton={TextButton(onClick={archiveVisible=false}){Text(l("إغلاق","Close"))}})
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    PremiumGoldButton(l("حفظ في الخزنة","Save in vault"),{draft()?.let(onSave)},Modifier.weight(2f).testTag("vault_final_save"),enabled=!busy&&title.isNotBlank())
                    OutlinedButton(onClick=onCancel,enabled=!busy,modifier=Modifier.weight(1f)){Text(l("إلغاء","Cancel"))}
                }
                if(showFormatting&&revealed&&!busy)NeoNoteFormatSheet(active,onChange=::edit,direction=direction,
                    onDirectionChange={direction=it},ruledPaper=ruled,onRulingChange={ruled=it},
                    onDefaultRuling={ruled=true},onNoteAppearance={},onPageColor={},privateVault=true,
                    onDismiss={showFormatting=false})
                preview?.let{attachment->
                    AlertDialog(onDismissRequest={preview=null},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
                        title={Text(attachment.optString("name"))},text={VaultAttachmentPreview(attachment,l("المعاينة غير متاحة لهذا الملف. يظل مشفّرًا.","No preview for this file. It remains encrypted."))},
                        confirmButton={TextButton(onClick={preview=null}){Text(l("إغلاق","Close"))}})
                }
            }
        }
    }
}
