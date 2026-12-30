package com.exmore.app.v11.ui

import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.exmore.app.data.Workplace
import com.exmore.app.v11.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

private sealed interface NeoNoteLibraryEntry {
    data class Folder(val value:NeoSmartStore.NoteFolder):NeoNoteLibraryEntry
    data class Note(val value:DayItemV11):NeoNoteLibraryEntry
}

val LocalNeoTaskCompact = staticCompositionLocalOf { true }
val LocalNeoTaskMove = staticCompositionLocalOf<((String,Int)->Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NeoPremiumTasksScreen(db: V11Database, workplaces: List<Workplace>, onChange: (V11Database)->Unit,
    initialAction: String?, initialTaskId: String?, onHandled: ()->Unit,
    initialSharedNoteText:String?=null, fixedNotesTab:Boolean?=null) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    val permission=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    val store=remember { NeoSmartStore(context.applicationContext) }
    val commit=rememberNeoCommit(onChange);val write=LocalNeoEditorWriteState.current
    var vaultMoveNote by remember{mutableStateOf<DayItemV11?>(null)}
    vaultMoveNote?.let{source->
        AlertDialog(onDismissRequest={vaultMoveNote=null},
            title={Text(neoLabel("نقل إلى ExMore Vault","Move to ExMore Vault"))},
            text={Text(neoLabel("بعد فتح الخزنة والتحقق من النسخة المشفرة، سيُحذف الأصل من الملاحظات والتقويم. النسخ القديمة خارج الخزنة لن تُمحى تلقائيًا. افصل المهام المرتبطة واحفظ المسودات أولًا.","After unlocking the vault and verifying the encrypted copy, the original is removed from Notes and Calendar. Old copies outside the vault are not automatically erased. Unlink tasks and save drafts first."))},
            confirmButton={TextButton(onClick={
                vaultMoveNote=null
                val token=com.exmore.app.vault.VaultNoteMove.request(source)
                context.startActivity(android.content.Intent(context,com.exmore.app.vault.VaultActivity::class.java)
                    .putExtra(com.exmore.app.vault.VaultNoteMove.EXTRA,token))
            }){Text(neoLabel("متابعة إلى الخزنة","Continue to vault"))}},
            dismissButton={TextButton(onClick={vaultMoveNote=null}){Text(neoLabel("إلغاء","Cancel"))}})
    }
    val undo=LocalNeoUndo.current;val nav=LocalNeoFeatures.current
    var options by remember { mutableStateOf(NeoTaskListOptions()) }
    var optionsReady by remember { mutableStateOf(false) };var settingsBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { options=withContext(Dispatchers.IO) { NeoTaskListOptions.read(store.snapshot()) };optionsReady=true }
        catch(failure: Exception) { error=failure.message ?: "Unable to load task preferences" }
    }
    fun saveOptions(next: NeoTaskListOptions) {
        if(!optionsReady || settingsBusy) return
        settingsBusy=true
        scope.launch {
            try { withContext(Dispatchers.IO) { store.update { it.put("taskListOptions",next.json()) } };options=next }
            catch(failure: Exception) { error=failure.message }
            finally { settingsBusy=false }
        }
    }
    var notesTab by rememberSaveable {
        mutableStateOf(fixedNotesTab ?: (NeoLaunchPreferences(context).openNotes ||
            initialAction=="new_note" || initialAction=="notes"))
    }
    LaunchedEffect(fixedNotesTab) {if(fixedNotesTab!=null) notesTab=fixedNotesTab else if(initialAction==null) notesTab=NeoLaunchPreferences(context).openNotes}
    LaunchedEffect(initialAction,initialTaskId) {
        if(initialAction=="tasks" || (initialAction=="open" && db.tasks.any {it.id==initialTaskId})) notesTab=false
        if(initialAction=="notes" || initialAction=="new_note" ||
            (initialAction=="open" && db.dayItems.any {it.id==initialTaskId && it.type==DayItemTypeV11.NOTE})) notesTab=true
    }
    val noteSecurity=remember {V11SecurityStore(context.applicationContext)}
    val noteSecuritySettings=noteSecurity.load()
    var taskSectionUnlocked by remember {mutableStateOf(false)}
    var noteSectionUnlocked by remember {mutableStateOf(false)}
    val securityLifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var noteBackgroundAt by remember {mutableLongStateOf(0L)}
    DisposableEffect(securityLifecycle,noteSecuritySettings) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP) {noteBackgroundAt=System.currentTimeMillis();if(noteSecuritySettings.autoLockMinutes==0) {noteSectionUnlocked=false;taskSectionUnlocked=false}}
            if(event==androidx.lifecycle.Lifecycle.Event.ON_START && noteBackgroundAt>0 && System.currentTimeMillis()-noteBackgroundAt>=noteSecuritySettings.autoLockMinutes*60000L) {noteSectionUnlocked=false;taskSectionUnlocked=false}
        }
        securityLifecycle.addObserver(observer);onDispose {securityLifecycle.removeObserver(observer)}
    }
    if(!notesTab&&noteSecuritySettings.protectTasksOnly&&!taskSectionUnlocked) {
        Column {
            TextButton(onClick={notesTab=true}) {Text(neoLabel("الملاحظات","Notes"))}
            V11AccountsUnlockScreen(noteSecuritySettings,noteSecurity) {taskSectionUnlocked=true}
        }
        return
    }
    if(notesTab&&noteSecuritySettings.protectNotes&&!noteSectionUnlocked) {
        Column {
            TextButton(onClick={notesTab=false}) {Text(neoLabel("المهام","Tasks"))}
            V11AccountsUnlockScreen(noteSecuritySettings,noteSecurity) {noteSectionUnlocked=true}
        }
        return
    }
    var preferencesOpen by remember { mutableStateOf(false) }
    var noteEditor by rememberSaveable { mutableStateOf(false) }
    var newNoteDocumentA4 by rememberSaveable {mutableStateOf(false)}
    var newNoteChoice by remember {mutableStateOf(false)}
    var noteId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialNoteTitle by rememberSaveable {mutableStateOf("")}
    var initialNoteBody by rememberSaveable {mutableStateOf("")}
    var noteSearch by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var noteControlsExpanded by rememberSaveable { mutableStateOf(false) }
    var noteFolder by rememberSaveable { mutableStateOf("active") }
    var noteTag by rememberSaveable {mutableStateOf<String?>(null)}

    var activeFolderId by rememberSaveable {mutableStateOf<String?>(null)}
    var noteFolders by remember {mutableStateOf<List<NeoSmartStore.NoteFolder>>(emptyList())}
    var noteFolderAssignments by remember {mutableStateOf<Map<String,String>>(emptyMap())}
    var favoriteNoteIds by remember {mutableStateOf<Set<String>>(emptySet())}
    var folderRefresh by remember {mutableIntStateOf(0)}
    var folderBusy by remember {mutableStateOf(false)}
    var editFolderDialog by remember {mutableStateOf(false)}
    var editingFolderId by remember {mutableStateOf<String?>(null)}
    var folderName by rememberSaveable {mutableStateOf("")}
    var folderColor by rememberSaveable {mutableStateOf("#D8AD55")}
    var folderLocked by rememberSaveable {mutableStateOf(false)}
    var folderParentChoice by rememberSaveable {mutableStateOf<String?>(null)}
    var folderMoveId by remember {mutableStateOf<String?>(null)}
    var pendingUnlockFolder by remember {mutableStateOf<String?>(null)}
    var unlockedFolderIds by remember {mutableStateOf(setOf<String>())}
    val folderColors=listOf("#D8AD55","#388E9C","#5977B9","#8052A5",
        "#BA6580","#4E9479","#C97B42","#64748B")
    val folderSortPrefs=remember(context) {
        context.applicationContext.getSharedPreferences("neo_note_library_v51",
            android.content.Context.MODE_PRIVATE)
    }
    var foldersFirst by rememberSaveable {
        mutableStateOf(folderSortPrefs.getBoolean("folders_first",true))
    }
    var deleteFolderId by remember {mutableStateOf<String?>(null)}
    var moveNotesDialog by remember {mutableStateOf(false)}
    var newNoteFolderTarget by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(folderRefresh) {
        try {
            val (folders,assignments,favorites)=withContext(Dispatchers.IO) {
                Triple(store.noteFolders(),store.noteFolderAssignments(),store.noteFavorites())
            }
            noteFolders=folders
            noteFolderAssignments=assignments
            favoriteNoteIds=favorites
            if(activeFolderId!=null &&
                activeFolderId !in setOf("__all__","__unfiled__") &&
                folders.none{it.id==activeFolderId}) activeFolderId=null
        } catch(failure:Exception) {
            error=failure.message ?: "Could not load note folders"
        }
    }
    var noteSelectionMode by remember {mutableStateOf(false)}
    var selectedNotes by remember {mutableStateOf(setOf<String>())}
    var selectionActionsExpanded by remember {mutableStateOf(false)}
    var pendingPermanentDelete by remember {mutableStateOf<Set<String>>(emptySet())}
    var pendingCardUnlock by remember {mutableStateOf<String?>(null)}
    BackHandler(enabled=notesTab && noteSelectionMode && !noteEditor && !moveNotesDialog && pendingPermanentDelete.isEmpty()) {
        selectedNotes=emptySet();noteSelectionMode=false;selectionActionsExpanded=false
    }
    fun authorizedFolder(id:String?):Boolean {
        if(id==null || id=="__all__" || id=="__unfiled__")return true
        val index=noteFolders.associateBy{it.id}
        var cursor=id
        val seen=mutableSetOf<String>()
        while(cursor!=null && seen.add(cursor)) {
            val item=index[cursor] ?: return false
            if(item.locked && item.id !in unlockedFolderIds)return false
            cursor=item.parentId
        }
        return cursor==null
    }
    fun enterFolder(id:String?) {
        if(!authorizedFolder(id)) { pendingUnlockFolder=id;return }
        activeFolderId=id;noteSearch="";searchExpanded=false
        selectedNotes=emptySet();noteSelectionMode=false
    }
    // Android Back navigates the notes hierarchy before leaving the Tasks/Notes tab.
    BackHandler(enabled=notesTab && !noteEditor && !noteSelectionMode &&
        !moveNotesDialog && pendingPermanentDelete.isEmpty() &&
        (activeFolderId!=null || noteFolder!="active")) {
        when {
            activeFolderId!=null -> {
                val parent=noteFolders.firstOrNull {it.id==activeFolderId}?.parentId
                enterFolder(parent)
            }
            noteFolder!="active" -> {
                noteFolder="active";noteTag=null;enterFolder(null)
            }
        }
    }
    fun initFolderEditor(id:String?) {
        val existing=noteFolders.firstOrNull{it.id==id}
        editingFolderId=id
        folderName=existing?.name.orEmpty()
        folderColor=existing?.color ?: "#D8AD55"
        folderLocked=existing?.locked ?: false
        folderParentChoice=existing?.parentId ?: activeFolderId?.takeUnless{
            it=="__all__"||it=="__unfiled__"
        }
        editFolderDialog=true
    }
    var confirmTrash by remember {mutableStateOf(false)}
    val noteViewPrefs=remember(context) { context.applicationContext.getSharedPreferences("neo_note_view_v45",android.content.Context.MODE_PRIVATE) }
    var noteSort by rememberSaveable { mutableStateOf(noteViewPrefs.getString("sort","updated")?.takeIf { it in setOf("updated","title","date") } ?: "updated") }
    var noteLayout by rememberSaveable { mutableStateOf(noteViewPrefs.getString("layout","details")?.takeIf { it in setOf("list","details","grid","large") } ?: "details") }
    var hiddenAuthorized by remember { mutableStateOf(false) }
    var hiddenUnlock by remember { mutableStateOf(false) }
    val noteLifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(noteLifecycle) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){
            hiddenAuthorized=false;unlockedFolderIds=emptySet()
            if(noteFolder=="hidden")noteFolder="active"
            if(activeFolderId!=null && !authorizedFolder(activeFolderId))activeFolderId=null
        }}
        noteLifecycle.addObserver(observer)
        onDispose {noteLifecycle.removeObserver(observer)}
    }
    var period by rememberSaveable { mutableStateOf(NeoTaskPeriod.TODAY) }
    var status by rememberSaveable { mutableStateOf(NeoTaskStatus.ALL) }
    var search by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf<TaskPriorityV11?>(null) }
    var calendar by rememberSaveable { mutableStateOf<String?>(null) }
    var filters by rememberSaveable { mutableStateOf(false) };var menu by remember { mutableStateOf(false) }
    var taskControlsExpanded by rememberSaveable { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf(false) };var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) };var missing by remember { mutableStateOf(false) }
    var undoCandidate by remember { mutableStateOf<V11Database?>(null) };var notice by remember { mutableStateOf<String?>(null) }
    val today=neoNow().toLocalDate();val date=today.toString()
    val visible=remember(db.tasks,db.calendars) {
        val ids=db.calendars.filter { it.visible }.map { it.id }.toSet()
        db.tasks.filter { it.calendarId==null || it.calendarId in ids }
    }
    val tasks=remember(visible,db.dayItems,period,status,search,priority,calendar,options,date) {
        NeoTaskQueries.select(visible.filter {search.isBlank() || (!it.linkedNotePrivateV11(db) && !(noteSecuritySettings.protectNotes&&it.linkedNoteId!=null))},date,period,status,search,priority,calendar,options)
    }
    fun open(id: String?=null) { editingId=id;editor=true }
    LaunchedEffect(initialAction,initialTaskId,initialSharedNoteText) {
        when(initialAction) {
            "tasks" -> notesTab=false
            "notes" -> notesTab=true
            "new_note" -> {
                notesTab=true
                noteId=null
                newNoteDocumentA4=false
                initialNoteTitle=""
                initialNoteBody=initialSharedNoteText.orEmpty().take(16_000)
                newNoteFolderTarget=null
                noteEditor=true
            }
            "add" -> open()
            "open" -> when {
                db.tasks.any {it.id==initialTaskId} -> open(initialTaskId)
                db.dayItems.any {it.id==initialTaskId && it.type==DayItemTypeV11.NOTE} -> {
                    notesTab=true;noteId=initialTaskId;noteEditor=true
                }
                else -> missing=true
            }
        }
        if(initialAction!=null) onHandled()
    }
    fun changed(next: V11Database, message: String) {
        if(write.pending) return
        commit(next) { undoCandidate=next;notice=message }
    }
    fun purgeNotes(ids:Set<String>,automated:Boolean=false) {
        if(write.pending || ids.isEmpty()) return
        val valid=ids.filter {id-> db.dayItems.any{it.id==id && it.noteTrashed && it.type==DayItemTypeV11.NOTE}}.toSet()
        if(valid.isEmpty()) return
        val next=NeoNoteTrashPolicy.remove(db,valid)
        commit(next) {
            selectedNotes=emptySet();noteSelectionMode=false;pendingPermanentDelete=emptySet()
            notice=if(automated) neoLiteral("تم تنظيف المهملات المنتهية","Expired trash cleaned")
                else neoLiteral("تم الحذف النهائي","Permanently deleted")
            scope.launch(Dispatchers.IO) {
                runCatching {store.moveNotesToFolder(valid,null);store.setNoteFavorites(valid,false)}
                runCatching {NeoNoteHistoryStore(context.applicationContext).remove(valid)}
                runCatching {NeoNoteDraftStore(context.applicationContext).let{drafts->valid.forEach{drafts.remove(it)}}}
                runCatching {NeoAttachmentStore(context.applicationContext).purgeOwners(valid)}
            }
        }
    }
    val trashRetentionDays=NeoLaunchPreferences(context).noteTrashRetentionDays
    LaunchedEffect(db.dayItems,trashRetentionDays,noteEditor,write.pending) {
        if(!noteEditor && !write.pending) {
            val ids=NeoNoteTrashPolicy.expiredIds(db.dayItems,trashRetentionDays,System.currentTimeMillis())
            if(ids.isNotEmpty()) purgeNotes(ids,automated=true)
        }
    }

    fun updateFolder(action:()->Unit,message:String) {
        if(folderBusy||write.pending) return
        folderBusy=true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {action()}
                folderRefresh++
                notice=message
            } catch(failure:Exception) {
                error=failure.message ?: "Folder operation could not be saved"
            } finally {folderBusy=false}
        }
    }
    if(pendingPermanentDelete.isNotEmpty()) AlertDialog(
        onDismissRequest={pendingPermanentDelete=emptySet()},
        title={Text(neoLabel("حذف نهائي؟","Delete permanently?"))},
        text={Text(neoLabel("سيتم حذف الملاحظات المحددة نهائيًا، مع مرفقاتها وسجل تعديلاتها. لا يمكن التراجع.",
            "These notes, attachments and histories will be deleted permanently. This cannot be undone."))},
        confirmButton={TextButton(enabled=!write.pending,onClick={purgeNotes(pendingPermanentDelete)}) {
            Text(neoLabel("حذف نهائي","Delete forever"))}},
        dismissButton={TextButton(onClick={pendingPermanentDelete=emptySet()}) {Text(neoLabel("إلغاء","Cancel"))}})
    pendingCardUnlock?.let{ target ->
        androidx.compose.ui.window.Dialog(onDismissRequest={pendingCardUnlock=null},
            properties=androidx.compose.ui.window.DialogProperties(securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
            val sec=noteSecurity.load()
            if(sec.mode==V11LockMode.NONE && !sec.biometricEnabled) Surface {Text(neoLabel("أعد إعداد PIN أو البصمة أولًا","Set up PIN or biometrics first"),Modifier.padding(20.dp))}
            else V11AccountsUnlockScreen(sec,noteSecurity) {
                changed(db.copy(dayItems=db.dayItems.map{if(it.id==target) it.copy(noteLocked=false,updatedAt=System.currentTimeMillis()) else it}),
                    neoLiteral("تم إلغاء قفل الملاحظة","Note unlocked"))
                pendingCardUnlock=null
            }
        }
    }
    if(confirmTrash) AlertDialog(onDismissRequest={confirmTrash=false;if(!noteSelectionMode)selectedNotes=emptySet()},title={Text(neoLabel("نقل المحدد إلى المهملات؟","Move selected notes to trash?"))},text={Text(neoLabel("يمكن استعادتها من المهملات","You can restore them from Trash"))},confirmButton={TextButton(onClick={changed(db.copy(dayItems=db.dayItems.map {if(it.id in selectedNotes&&!it.noteLocked) it.copy(noteTrashed=true,noteTrashedAt=it.noteTrashedAt ?: System.currentTimeMillis(),updatedAt=System.currentTimeMillis()) else it}),neoLiteral("نُقلت إلى المهملات","Moved to Trash"));selectedNotes=emptySet();noteSelectionMode=false;confirmTrash=false}) {Text(neoLabel("نقل","Move"))}},dismissButton={TextButton(onClick={confirmTrash=false;if(!noteSelectionMode)selectedNotes=emptySet()}) {Text(neoLabel("إلغاء","Cancel"))}})
    if(preferencesOpen) AlertDialog(onDismissRequest={preferencesOpen=false},title={Text(neoLabel("المهام والملاحظات","Tasks & Notes"))},text={Column {NeoLaunchPreferencesUi()}},confirmButton={TextButton(onClick={preferencesOpen=false}) {Text(neoLabel("تم","Done"))}})
    if(missing) AlertDialog(onDismissRequest={missing=false},title={Text(neoLiteral("المهمة غير متاحة","Task unavailable"))},
        confirmButton={TextButton(onClick={missing=false}) {Text(neoLiteral("إغلاق","Close"))}})
    pendingUnlockFolder?.let {target ->
        androidx.compose.ui.window.Dialog(onDismissRequest={pendingUnlockFolder=null}) {
            Surface(shape=MaterialTheme.shapes.large) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(neoLabel("مجلد مقفول","Locked folder"),
                        style=MaterialTheme.typography.titleMedium)
                    if(noteSecuritySettings.mode==V11LockMode.NONE) {
                        Text(neoLabel("فعّل PIN أو النمط من إعدادات الحماية قبل فتح المجلد.",
                            "Configure a PIN or pattern in Security settings to unlock this folder."))
                    } else {
                        V11AccountsUnlockScreen(noteSecuritySettings,noteSecurity) {
                            val index=noteFolders.associateBy{it.id}
                            var cursor:String?=target
                            val unlocked=mutableSetOf<String>()
                            val seen=mutableSetOf<String>()
                            while(cursor!=null && seen.add(cursor)) {
                                unlocked.add(cursor)
                                cursor=index[cursor]?.parentId
                            }
                            unlockedFolderIds=unlockedFolderIds+unlocked
                            pendingUnlockFolder=null
                            enterFolder(target)
                        }
                    }
                    TextButton(onClick={pendingUnlockFolder=null}) {
                        Text(neoLabel("إلغاء","Cancel"))
                    }
                }
            }
        }
    }
    if(editFolderDialog) AlertDialog(
        onDismissRequest={editFolderDialog=false},
        title={Text(if(editingFolderId==null) neoLabel("إنشاء مجلد","New folder")
            else neoLabel("تعديل المجلد","Edit folder"))},
        text={
            Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value=folderName,onValueChange={folderName=it.take(60)},
                    label={Text(neoLabel("اسم المجلد","Folder name"))},singleLine=true
                )
                Text(neoLabel("لون المجلد","Folder color"),
                    style=MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    folderColors.forEach {hex ->
                        FilterChip(
                            selected=folderColor==hex,onClick={folderColor=hex},
                            label={Text("●",color=androidx.compose.ui.graphics.Color(
                                android.graphics.Color.parseColor(hex)))}
                        )
                    }
                }
                val availableParents=(listOf<NeoSmartStore.NoteFolder?>(null)+
                    noteFolders.filter{it.id!=editingFolderId && authorizedFolder(it.id)})
                NeoChoice(
                    neoLabel("المجلد الأب","Inside folder"),
                    availableParents,availableParents.firstOrNull{it?.id==folderParentChoice},
                    {it?.name ?: neoLabel("المكتبة الرئيسية","Library root")},
                    {folderParentChoice=it?.id}
                )
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=folderLocked,onCheckedChange={folderLocked=it})
                    Text(neoLabel("قفل المجلد","Lock folder"))
                }
                Text(neoLabel(
                    "القفل يتطلب PIN أو نمط حماية مفعّلًا. حذف المجلد ينقل محتوياته إلى المجلد الأب.",
                    "Locking requires a configured PIN or pattern. Deleting moves children to the parent."),
                    style=MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton={
            TextButton(enabled=folderName.isNotBlank()&&!folderBusy&&!write.pending,
                onClick={
                    if(folderLocked && noteSecuritySettings.mode==V11LockMode.NONE) {
                        error=neoLiteral("فعّل PIN أو النمط أولًا","Set up PIN or pattern first")
                        return@TextButton
                    }
                    val id=editingFolderId
                    val name=folderName
                    val color=folderColor
                    val locked=folderLocked
                    val parent=folderParentChoice
                    updateFolder({
                        if(id==null) {
                            store.createNoteFolder(name,parent,color,locked)
                        } else {
                            store.moveNoteFolder(id,parent)
                            store.updateNoteFolder(id,name,color,locked)
                        }
                    },neoLiteral("تم حفظ المجلد","Folder saved"))
                    editFolderDialog=false
                }
            ) {Text(neoLabel("حفظ","Save"))}
        },
        dismissButton={TextButton(onClick={editFolderDialog=false}) {
            Text(neoLabel("إلغاء","Cancel"))
        }}
    )
    deleteFolderId?.let {folderId ->
        AlertDialog(
            onDismissRequest={deleteFolderId=null},
            title={Text(neoLabel("حذف المجلد؟","Delete folder?"))},
            text={Text(neoLabel("الملاحظات ستظل محفوظة في كل الملاحظات. لن يُحذف أي محتوى.",
                "Notes stay in All Notes; no content will be deleted."))},
            confirmButton={
                TextButton(enabled=!folderBusy&&!write.pending,onClick={
                    updateFolder({store.removeNoteFolder(folderId)},
                        neoLiteral("تم حذف المجلد والملاحظات محفوظة","Folder deleted; notes preserved"))
                    if(activeFolderId==folderId) activeFolderId=
                        noteFolders.firstOrNull{it.id==folderId}?.parentId
                    deleteFolderId=null
                }) {Text(neoLabel("حذف المجلد","Delete folder"))}
            },
            dismissButton={TextButton(onClick={deleteFolderId=null}) {Text(neoLabel("إلغاء","Cancel"))}}
        )
    }
    folderMoveId?.let {folderId ->
        AlertDialog(
            onDismissRequest={folderMoveId=null},
            title={Text(neoLabel("نقل المجلد","Move folder"))},
            text={
                Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
                    (listOf<NeoSmartStore.NoteFolder?>(null)+
                        noteFolders.filter {it.id!=folderId && authorizedFolder(it.id)}
                    ).forEach {parent ->
                        TextButton(enabled=!folderBusy&&!write.pending,onClick={
                            updateFolder(
                                {store.moveNoteFolder(folderId,parent?.id)},
                                neoLiteral("تم نقل المجلد","Folder moved")
                            )
                            folderMoveId=null
                        }) {
                            Text(parent?.name ?: neoLabel("المكتبة الرئيسية","Library root"))
                        }
                    }
                }
            },
            confirmButton={TextButton(onClick={folderMoveId=null}) {
                Text(neoLabel("إغلاق","Close"))
            }}
        )
    }
    if(moveNotesDialog) AlertDialog(
        onDismissRequest={moveNotesDialog=false;if(!noteSelectionMode)selectedNotes=emptySet()},
        title={Text(neoLabel("نقل الملاحظات إلى مجلد","Move notes to folder"))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (listOf<NeoSmartStore.NoteFolder?>(null)+
                    noteFolders.filter{authorizedFolder(it.id)}).forEach {folder ->
                    TextButton(enabled=!folderBusy&&!write.pending,onClick={
                        val ids=selectedNotes.filter {id ->
                            db.dayItems.any {it.id==id && it.type==DayItemTypeV11.NOTE && !it.noteLocked}
                        }
                        updateFolder({store.moveNotesToFolder(ids,folder?.id)},
                            neoLiteral("تم نقل الملاحظات","Notes moved"))
                        selectedNotes=emptySet()
                        noteSelectionMode=false
                        moveNotesDialog=false
                    }) {Text(folder?.name ?: neoLabel("بدون مجلد","Unfiled"))}
                }
            }
        },
        confirmButton={TextButton(onClick={moveNotesDialog=false;if(!noteSelectionMode)selectedNotes=emptySet()}) {Text(neoLabel("إغلاق","Close"))}}
    )
    if(notesTab && noteControlsExpanded) {
        ModalBottomSheet(onDismissRequest={noteControlsExpanded=false}) {
            val noteTags=db.dayItems.filter {it.type==DayItemTypeV11.NOTE&&!it.noteLocked&&!it.noteHidden &&
                    authorizedFolder(noteFolderAssignments[it.id])}
                .flatMap {it.noteTags.split(",")}.map {it.trim()}.filter {it.isNotBlank()}.distinct().sorted()
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start=16.dp,end=16.dp,bottom=24.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)
            ) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(neoLabel("عرض وتنظيم الملاحظات","Notes display & organization"),
                        modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    TextButton(onClick={noteControlsExpanded=false}) {Text(neoLabel("تم","Done"))}
                }
                Text(neoLabel("القسم","Section"),style=MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "active" to neoLabel("الملاحظات","Notes"),
                        "pinned" to neoLabel("المثبتة","Pinned"),
                        "favorites" to neoLabel("المفضلة","Favorites"),
                        "archive" to neoLabel("الأرشيف","Archive"),
                        "trash" to neoLabel("المهملات","Trash"),
                        "hidden" to neoLabel("المخفية","Hidden")
                    ).forEach { (folder,label) ->
                        FilterChip(selected=noteFolder==folder,onClick={
                            if(folder=="hidden") hiddenAuthorized=true
                            noteFolder=folder
                        },label={Text(label)})
                    }
                }
                if(noteTags.isNotEmpty()) {
                    NeoChoice(
                        neoLabel("التصنيف أو الوسم","Category or tag"),
                        listOf<String?>(null)+noteTags,noteTag,
                        {it ?: neoLabel("الكل","All")},{noteTag=it}
                    )
                }
                HorizontalDivider()
                Text(neoLabel("عرض المجلدات","Folders"),style=MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected=activeFolderId==null,
                        onClick={enterFolder(null);noteControlsExpanded=false},
                        label={Text(neoLabel("المكتبة الرئيسية","Root"))})
                    FilterChip(selected=activeFolderId=="__all__",
                        onClick={enterFolder("__all__");noteControlsExpanded=false},
                        label={Text(neoLabel("كل الملاحظات","All notes"))})
                    FilterChip(selected=activeFolderId=="__unfiled__",
                        onClick={enterFolder("__unfiled__");noteControlsExpanded=false},
                        label={Text(neoLabel("بدون مجلد","Unfiled"))})
                }
                TextButton(onClick={initFolderEditor(null);noteControlsExpanded=false}) {
                    Icon(Icons.Rounded.CreateNewFolder,contentDescription=null)
                    Spacer(Modifier.width(6.dp))
                    Text(neoLabel("مجلد جديد","New folder"))
                }
                NeoSwitch(
                    neoLabel("إظهار الفولدرات أولًا","Folders first"),
                    foldersFirst
                ) {
                    foldersFirst=it
                    folderSortPrefs.edit().putBoolean("folders_first",it).apply()
                }
                HorizontalDivider()
                Text(neoLabel("الترتيب حسب","Sort by"),style=MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "updated" to neoLabel("آخر تعديل","Updated"),
                        "title" to neoLabel("العنوان","Title"),
                        "date" to neoLabel("الإنشاء","Created")
                    ).forEach { (key,label) ->
                        FilterChip(
                            selected=noteSort==key,
                            onClick={noteSort=key;noteViewPrefs.edit().putString("sort",key).apply()},
                            label={Text(label,maxLines=1)},
                            modifier=Modifier.weight(1f)
                        )
                    }
                }
                HorizontalDivider()
                Text(neoLabel("شكل الكروت","Card layout"),style=MaterialTheme.typography.titleSmall)
                listOf(
                    listOf("list" to neoLabel("قائمة","List"),"details" to neoLabel("تفاصيل","Details")),
                    listOf("grid" to neoLabel("شبكة","Grid"),"large" to neoLabel("شبكة كبيرة","Large grid"))
                ).forEach { rowOptions ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        rowOptions.forEach { (key,label) ->
                            FilterChip(
                                selected=noteLayout==key,
                                onClick={noteLayout=key;noteViewPrefs.edit().putString("layout",key).apply()},
                                label={Text(label)},
                                modifier=Modifier.weight(1f)
                            )
                        }
                    }
                }
                TextButton(onClick={noteFolder="active";noteTag=null;enterFolder(null)}) {
                    Text(neoLabel("مسح فلاتر القسم والوسوم","Clear section and tag filters"))
                }
            }
        }
    }
    val visibleNotes=db.dayItems.filter { note ->
                        note.type==DayItemTypeV11.NOTE &&
                        when(noteFolder) {"archive"->note.noteArchived&&!note.noteTrashed&&!note.noteHidden;"trash"->note.noteTrashed&&!note.noteHidden;"hidden"->hiddenAuthorized&&note.noteHidden;"pinned"->note.notePinned&&!note.noteHidden&&!note.noteArchived&&!note.noteTrashed;"favorites"->note.id in favoriteNoteIds&&!note.noteHidden&&!note.noteArchived&&!note.noteTrashed;else->!note.noteArchived&&!note.noteTrashed&&!note.noteHidden} &&
                        (noteFolder=="trash" || authorizedFolder(noteFolderAssignments[note.id])) &&
                        (noteFolder=="trash" || activeFolderId=="__all__" ||
                            ((activeFolderId==null||activeFolderId=="__unfiled__") &&
                                noteFolderAssignments[note.id]==null) ||
                            noteFolderAssignments[note.id]==activeFolderId) &&
                        (noteTag==null || (!note.noteLocked && note.noteTags.split(",").map {it.trim()}.contains(noteTag))) &&
                        (noteSearch.isBlank() || (!note.noteLocked && listOf(note.title,note.details,note.noteTags).any {it.contains(noteSearch,true)}))
                    }.let { notes -> when(noteSort){"title"->notes.sortedBy {if(it.notePrivate) "" else it.title};"date"->notes.sortedByDescending {it.createdAt};else->notes.sortedByDescending {it.updatedAt}} }.sortedByDescending {it.notePinned}
    val displayedFolders=noteFolders.filter { folder ->
        noteFolder=="active" && activeFolderId!="__all__" && activeFolderId!="__unfiled__" &&
        folder.parentId==activeFolderId
    }.filter {folder ->
        noteSearch.isBlank() || folder.name.contains(noteSearch,true)
    }
    val libraryEntries:List<NeoNoteLibraryEntry> =
        (displayedFolders.map{NeoNoteLibraryEntry.Folder(it)}+
            visibleNotes.map{NeoNoteLibraryEntry.Note(it)}).sortedWith(
            compareBy<NeoNoteLibraryEntry> {
                if(foldersFirst && it is NeoNoteLibraryEntry.Folder) 0
                else if(foldersFirst) 1 else 0
            }.thenBy {
                if(it is NeoNoteLibraryEntry.Note && it.value.notePinned) 0 else 1
            }.thenComparator {a,b ->
                when(noteSort) {
                    "title" -> {
                        val nameA=when(a){is NeoNoteLibraryEntry.Folder->a.value.name
                            is NeoNoteLibraryEntry.Note->a.value.title}
                        val nameB=when(b){is NeoNoteLibraryEntry.Folder->b.value.name
                            is NeoNoteLibraryEntry.Note->b.value.title}
                        nameA.lowercase().compareTo(nameB.lowercase())
                    }
                    "date" -> {
                        val ta=when(a){is NeoNoteLibraryEntry.Folder->a.value.createdAt
                            is NeoNoteLibraryEntry.Note->a.value.createdAt}
                        val tb=when(b){is NeoNoteLibraryEntry.Folder->b.value.createdAt
                            is NeoNoteLibraryEntry.Note->b.value.createdAt}
                        tb.compareTo(ta)
                    }
                    else -> {
                        val ta=when(a){is NeoNoteLibraryEntry.Folder->a.value.updatedAt
                            is NeoNoteLibraryEntry.Note->a.value.updatedAt}
                        val tb=when(b){is NeoNoteLibraryEntry.Folder->b.value.updatedAt
                            is NeoNoteLibraryEntry.Note->b.value.updatedAt}
                        tb.compareTo(ta)
                    }
                }
            }
        )
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val slot = LocalNotesHeader.current
    val useNotesHeader = notesTab && fixedNotesTab == true && slot != null
    val pageActions: @Composable () -> Unit = {
        IconButton(onClick={
                searchExpanded=!searchExpanded
                if (notesTab) {
                    if (searchExpanded) scope.launch { listState.scrollToItem(0) }
                    else noteSearch=""
                }
            }) {
            Icon(if(searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                neoLabel("بحث","Search"))
        }
        Box {
            var sharedMenu by remember {mutableStateOf(false)}
            IconButton(onClick={sharedMenu=true}) {
                Icon(Icons.Rounded.MoreVert,neoLabel("الخيارات والفرز","Options and sorting"))
            }
            NeoLocalizedMenu(expanded=sharedMenu,onDismissRequest={sharedMenu=false}) {
                DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.Sort,null)},text={Text(if(notesTab) neoLabel("فرز وعرض الملاحظات","Notes sorting & layout")
                        else neoLabel("فلاتر المهام","Task filters"))},
                    onClick={
                        sharedMenu=false
                        if(notesTab) noteControlsExpanded=true else filters=true
                    }
                )
                if(notesTab) DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.Archive,null)},text={Text(neoLabel("الأرشيف","Archive"))},
                    onClick={sharedMenu=false;enterFolder(null);noteFolder="archive";noteTag=null})
                if(notesTab) DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.DeleteOutline,null)},text={Text(neoLabel("سلة المهملات","Trash"))},
                    onClick={sharedMenu=false;enterFolder(null);noteFolder="trash";noteTag=null})
                if(notesTab && noteFolder=="trash") DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.DeleteForever,null)},text={Text(neoLabel("إفراغ سلة المهملات","Empty Trash"))},
                    enabled=db.dayItems.any{it.type==DayItemTypeV11.NOTE && it.noteTrashed && !it.noteLocked} && !write.pending,
                    onClick={
                        sharedMenu=false
                        pendingPermanentDelete=db.dayItems.filter{it.type==DayItemTypeV11.NOTE && it.noteTrashed && !it.noteLocked}.map{it.id}.toSet()
                    })
                if(notesTab) DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.Checklist,null)},text={Text(if(noteSelectionMode) neoLabel("إلغاء تحديد الملاحظات","Exit selection")
                        else neoLabel("تحديد الملاحظات","Select notes"))},
                    onClick={
                        sharedMenu=false
                        noteSelectionMode=!noteSelectionMode
                        selectedNotes=emptySet()
                    }
                )
                if(!notesTab) {
                    DropdownMenuItem(
                        leadingIcon={Icon(Icons.Rounded.FilterList,null)},text={Text(if(taskControlsExpanded) neoLabel("إخفاء فلاتر المهام السريعة","Hide quick task filters")
                            else neoLabel("فلاتر المهام السريعة","Quick task filters"))},
                        onClick={sharedMenu=false;taskControlsExpanded=!taskControlsExpanded}
                    )
                    DropdownMenuItem(
                        leadingIcon={Icon(Icons.Rounded.ContentCopy,null)},text={Text(neoLabel("قوالب المهام","Task templates"))},
                        onClick={sharedMenu=false;nav.open("TASK_TEMPLATES")}
                    )
                    DropdownMenuItem(
                        leadingIcon={Icon(Icons.Rounded.AttachFile,null)},text={Text(neoLabel("مكتبة المرفقات","Attachments"))},
                        onClick={sharedMenu=false;nav.open("ATTACHMENTS")}
                    )
                    DropdownMenuItem(
                        leadingIcon={Icon(Icons.Rounded.Undo,null)},text={Text(neoLabel("تراجع عن آخر تعديل","Undo last change"))},
                        enabled=undo.enabled&&!write.pending,
                        onClick={sharedMenu=false;undo.perform()}
                    )
                }
                DropdownMenuItem(
                    leadingIcon={Icon(Icons.Rounded.Settings,null)},text={Text(neoLabel("إعدادات المهام والملاحظات","Tasks & notes preferences"))},
                    onClick={sharedMenu=false;preferencesOpen=true}
                )
            }
        }
    }
    // Only the unlocked, visible library owns the header. Keep callbacks current across edits.
    if (useNotesHeader && slot != null && !noteSelectionMode && !noteEditor) {
        val latestActions by rememberUpdatedState(pageActions)
        DisposableEffect(slot) {
            slot.actions = { latestActions() }
            onDispose { slot.actions = null }
        }
    }
    val showContext = !useNotesHeader || noteSelectionMode || noteFolder!="active" || activeFolderId!=null
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNeoTaskCompact provides options.compact,
            LocalNeoTaskMove provides if(options.sort==NeoTaskSort.MANUAL && optionsReady && !settingsBusy) { { id,delta ->
                saveOptions(options.copy(order=NeoTaskQueries.move(db.tasks,options.order,tasks,id,delta)))
            } } else null) {
            LazyColumn(Modifier.fillMaxSize(), state=listState, contentPadding = PaddingValues(start=12.dp,end=12.dp,top=8.dp,bottom=96.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (showContext || searchExpanded) item(key="task-header") {
                    if (showContext) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        if(notesTab && !noteSelectionMode && (noteFolder!="active" || activeFolderId!=null)) {
                            IconButton(onClick={
                                if(activeFolderId!=null) enterFolder(noteFolders.firstOrNull{it.id==activeFolderId}?.parentId)
                                else {noteFolder="active";noteTag=null;enterFolder(null)}
                            }) {
                                Icon(Icons.Rounded.ArrowBack,neoLabel("الرجوع للملاحظات","Back to notes"))
                            }
                        }
                        if (notesTab && !noteSelectionMode && activeFolderId!=null && noteFolder=="active") {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment=Alignment.CenterVertically) {
                                val byId = noteFolders.associateBy { it.id }
                                val seen = mutableSetOf<String>()
                                val path = generateSequence(byId[activeFolderId]) { byId[it.parentId] }
                                    .takeWhile { seen.add(it.id) }.toList().asReversed()
                                TextButton(onClick={enterFolder(null)}) { Text(neoLabel("الملاحظات","Notes")) }
                                path.forEach { folder ->
                                    Text("›")
                                    TextButton(onClick={enterFolder(folder.id)}) { Text(folder.name,maxLines=1) }
                                }
                                if(activeFolderId=="__all__") Text(neoLabel("كل الملاحظات","All notes"))
                                if(activeFolderId=="__unfiled__") Text(neoLabel("بدون مجلد","Unfiled"))
                            }
                        } else Text(
                            if(notesTab && noteSelectionMode)
                                neoLabel("محدد: ","Selected: ")+selectedNotes.size
                            else if(notesTab && noteFolder=="trash") neoLabel("🗑 سلة المهملات · استعادة أو حذف نهائي","🗑 Trash · Restore or permanently delete")
                            else if(notesTab && noteFolder=="hidden") neoLabel("المخفية","Hidden")
                            else if(notesTab && noteFolder=="favorites") neoLabel("المفضلة","Favorites")
                            else if(notesTab && noteFolder=="pinned") neoLabel("المثبتة","Pinned")
                            else if(notesTab && noteFolder=="archive") neoLabel("الأرشيف","Archive")
                            else if(fixedNotesTab!=null) {
                                if(notesTab) neoLabel("الملاحظات","Notes") else neoLabel("المهام","Tasks")
                            } else neoLabel("المهام والملاحظات","Tasks & notes"),
                            Modifier.weight(1f),style=MaterialTheme.typography.titleMedium
                        )
                        if(notesTab && noteSelectionMode) {
                            val selectable=visibleNotes.filterNot {it.noteLocked}.map {it.id}.toSet()
                            IconButton(
                                enabled=selectable.isNotEmpty(),
                                onClick={
                                    selectedNotes=if(selectedNotes.containsAll(selectable))
                                        emptySet() else selectable
                                }
                            ) {
                                Icon(Icons.Rounded.SelectAll,
                                    neoLabel("تحديد الكل أو إلغاء التحديد","Select or deselect all"))
                            }
                            Box {
                                IconButton(onClick={selectionActionsExpanded=true}) {
                                    Icon(Icons.Rounded.MoreVert,
                                        neoLabel("إجراءات التحديد","Selection actions"))
                                }
                                NeoLocalizedMenu(
                                    expanded=selectionActionsExpanded,
                                    onDismissRequest={selectionActionsExpanded=false}
                                ) {
                                    DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.PushPin,null)},text={Text(neoLabel("تثبيت المحدد","Pin selected"))},
                                        onClick={
                                            selectionActionsExpanded=false
                                            changed(db.copy(dayItems=db.dayItems.map {
                                                if(it.id in selectedNotes && !it.noteLocked)
                                                    it.copy(notePinned=true,updatedAt=System.currentTimeMillis())
                                                else it
                                            }),neoLiteral("تم تثبيت الملاحظات","Notes pinned"))
                                            selectedNotes=emptySet();noteSelectionMode=false
                                        }
                                    )
                                    DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.Archive,null)},text={Text(
                                            if(noteFolder=="archive"||noteFolder=="trash")
                                                neoLabel("استعادة المحدد","Restore selected")
                                            else neoLabel("أرشفة المحدد","Archive selected"))},
                                        onClick={
                                            selectionActionsExpanded=false
                                            val restore=noteFolder=="archive"||noteFolder=="trash"
                                            changed(db.copy(dayItems=db.dayItems.map {
                                                if(it.id in selectedNotes && !it.noteLocked)
                                                    it.copy(noteArchived=if(noteFolder=="trash") it.noteArchived else !restore,noteTrashed=false,noteTrashedAt=null,
                                                        updatedAt=System.currentTimeMillis())
                                                else it
                                            }),neoLiteral("تم تحديث الملاحظات","Notes updated"))
                                            selectedNotes=emptySet();noteSelectionMode=false
                                        }
                                    )
                                    DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!folderBusy&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.Star,null)},text={Text(neoLabel("المفضلة","Favorites"))},
                                        onClick={
                                            selectionActionsExpanded=false
                                            val ids=selectedNotes.toList()
                                            val next=ids.any {it !in favoriteNoteIds}
                                            updateFolder({store.setNoteFavorites(ids,next)},
                                                neoLiteral("تم تحديث المفضلة","Favorites updated"))
                                            selectedNotes=emptySet();noteSelectionMode=false
                                        }
                                    )
                                    DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!folderBusy&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.DriveFileMove,null)},text={Text(neoLabel("نقل إلى مجلد","Move to folder"))},
                                        onClick={
                                            selectionActionsExpanded=false;moveNotesDialog=true
                                        }
                                    )
                                    if(noteFolder=="trash") DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.DeleteForever,null)},text={Text(neoLabel("حذف المحدد نهائيًا","Delete selected permanently"))},
                                        onClick={selectionActionsExpanded=false;pendingPermanentDelete=selectedNotes}
                                    )
                                    if(noteFolder!="trash") DropdownMenuItem(
                                        enabled=selectedNotes.isNotEmpty()&&!write.pending,
                                        leadingIcon={Icon(Icons.Rounded.DeleteOutline,null)},text={Text(neoLabel("نقل إلى المهملات","Move to Trash"))},
                                        onClick={
                                            selectionActionsExpanded=false;confirmTrash=true
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        leadingIcon={Icon(Icons.Rounded.Close,null)},text={Text(neoLabel("إلغاء التحديد","Exit selection"))},
                                        onClick={
                                            selectionActionsExpanded=false
                                            selectedNotes=emptySet();noteSelectionMode=false
                                        }
                                    )
                                }
                            }
                        } else {
                            if (!useNotesHeader) pageActions()
                        }
                    }
                    if(fixedNotesTab==null) Row(
                        Modifier.fillMaxWidth().padding(vertical=5.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(neoLabel("المهام","Tasks"),neoLabel("الملاحظات","Notes"))
                            .forEachIndexed {index,label ->
                                FilterChip(
                                    selected=(notesTab==(index==1)),
                                    onClick={
                                        notesTab=index==1
                                        noteControlsExpanded=false
                                        selectedNotes=emptySet()
                                        noteSelectionMode=false
                                    },
                                    modifier=Modifier.weight(1f).height(48.dp),
                                    label={
                                        Text(
                                            label,
                                            modifier=Modifier.fillMaxWidth(),
                                            textAlign=androidx.compose.ui.text.style.TextAlign.Center,
                                            style=MaterialTheme.typography.titleMedium
                                        )
                                    },
                                    colors=FilterChipDefaults.filterChipColors(
                                        selectedContainerColor=MaterialTheme.colorScheme.primary,
                                        selectedLabelColor=MaterialTheme.colorScheme.onPrimary,
                                        containerColor=MaterialTheme.colorScheme.surface
                                    )
                                )
                            }
                    }
                    if(searchExpanded) OutlinedTextField(
                        if(notesTab) noteSearch else search,
                        {if(notesTab) noteSearch=it else search=it},
                        label={Text(neoLabel("بحث","Search"))},
                        singleLine=true,
                        modifier=Modifier.fillMaxWidth()
                    )

                }
                if (!notesTab) {
                    item(key="task-filters") {
                        if(taskControlsExpanded) {
                        NeoPremiumTabs(listOf(neoLabel("الكل","All"),neoLabel("نشطة","Active"),neoLabel("مكتملة","Done")),NeoTaskStatus.entries.indexOf(status),{status=NeoTaskStatus.entries[it]})
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick={filters=true},label={Text(periodLabel(period))})
                            FilterChip(selected=calendar==null,onClick={calendar=null},label={Text(neoLabel("كل التقاويم","All calendars"))})
                            db.calendars.filter {it.visible}.forEach { category ->
                                FilterChip(selected=calendar==category.id,onClick={calendar=category.id},label={Text(category.name)})
                            }
                        }
                        }
                        val due=visible.filter {it.date==date};val done=due.count {it.status==TaskStatusV11.COMPLETED}
                        if(due.isNotEmpty()) {
                            Text(neoLabel("$done من ${due.size} مكتملة اليوم","$done of ${due.size} completed today"),style=MaterialTheme.typography.labelSmall)
                            LinearProgressIndicator(progress={done.toFloat()/due.size},modifier=Modifier.fillMaxWidth().padding(vertical=6.dp))
                        }
                        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
                    }
                    if(tasks.isEmpty()) item {NeoEmptyState(if(search.isBlank() && priority==null && calendar==null && period==NeoTaskPeriod.TODAY && status==NeoTaskStatus.ALL) neoLabel("لا توجد مهام لليوم","No tasks for today") else neoLabel("لا توجد مهام مطابقة","No matching tasks"),neoLabel("غيّر التاريخ أو الفلاتر، أو أضف مهمة","Change the date or filters, or add a task"))}
                    (if(options.sort==NeoTaskSort.MANUAL) linkedMapOf("" to tasks) else tasks.groupBy {it.date}).forEach { (day,group) ->
                        item(key="heading-$day") {Text((if(day.isEmpty()) neoLabel("ترتيب يدوي","Manual order") else if(day==date) neoLabel("مهام اليوم","Today") else day)+" · "+group.size,Modifier.padding(top=8.dp),style=MaterialTheme.typography.titleMedium)}
                        items(group,key={it.id}) {task ->
                            TaskCardV11(task,privateSource=task.linkedNotePrivateV11(db)||(noteSecuritySettings.protectNotes&&task.linkedNoteId!=null),onToggleComplete={
                                val complete=task.status!=TaskStatusV11.COMPLETED;val now=System.currentTimeMillis()
                                changed(db.copy(tasks=db.tasks.map {if(it.id==task.id) it.withCompletionV11(complete,now) else it}),neoLiteral("تم تحديث المهمة","Task updated"))
                            },onEdit={open(task.id)},onDelete={deleteId=task.id})
                        }
                    }
                } else {
                    if(libraryEntries.isEmpty()) item {
                        NeoEmptyState(
                            neoLabel("هذا المجلد فارغ","No items here"),
                            neoLabel("أضف ملاحظة أو أنشئ فولدرًا جديدًا","Add a note or folder")
                        )
                    }
                    if(noteLayout=="grid" || noteLayout=="large") {
                        val columns=if(noteLayout=="grid") 3 else 2
                        libraryEntries.chunked(columns).forEachIndexed {rowIndex,rowNotes ->
                            item(key="note-grid-$rowIndex") {
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    rowNotes.forEach {entry ->
                                        Box(Modifier.weight(1f)) {
                                        if(entry is NeoNoteLibraryEntry.Folder) {
                                            NeoNoteFolderCard(entry.value,
                                                count=if(authorizedFolder(entry.value.id))
                                                    noteFolderAssignments.values.count{
                                                        it==entry.value.id
                                                    }+noteFolders.count{
                                                        it.parentId==entry.value.id
                                                    } else -1,
                                                onOpen={enterFolder(entry.value.id)},
                                                onEdit={
                                    if(authorizedFolder(entry.value.id))
                                        initFolderEditor(entry.value.id)
                                    else pendingUnlockFolder=entry.value.id
                                },
                                                onChild={
                                    if(authorizedFolder(entry.value.id)) {
                                        initFolderEditor(null)
                                        folderParentChoice=entry.value.id
                                    } else pendingUnlockFolder=entry.value.id
                                },
                                                onMove={
                                    if(authorizedFolder(entry.value.id))
                                        folderMoveId=entry.value.id
                                    else pendingUnlockFolder=entry.value.id
                                },
                                                onDelete={
                                    if(authorizedFolder(entry.value.id))
                                        deleteFolderId=entry.value.id
                                    else pendingUnlockFolder=entry.value.id
                                },
                                                modifier=Modifier.fillMaxWidth().height(
                                                    if(noteLayout=="grid") 142.dp else 184.dp
                                                )
                                            )
                                        } else {
                                        val note=(entry as NeoNoteLibraryEntry.Note).value
                            val customColor=if(note.notePrivate) null else (note.noteBackground ?: NeoLaunchPreferences(context).defaultNoteCardBackground.takeIf {it.isNotBlank()})?.let {runCatching {android.graphics.Color.parseColor(it)}.getOrNull()}
                            val contentColor=customColor?.let {neoInkOn(androidx.compose.ui.graphics.Color(it))} ?: MaterialTheme.colorScheme.onSurface
                            Card(modifier=Modifier
                                .fillMaxWidth()
                                .then(if(noteLayout=="grid"||noteLayout=="large")
                                    Modifier.height(if(noteLayout=="grid") 142.dp else 184.dp)
                                    else Modifier)
                                .combinedClickable(
                                    onClick={
                                        if(noteSelectionMode) {
                                            if(!note.noteLocked)
                                                selectedNotes=if(note.id in selectedNotes)
                                                    selectedNotes-note.id else selectedNotes+note.id
                                        } else {noteId=note.id;noteEditor=true}
                                    },
                                    onLongClick={
                                        if(!note.noteLocked) {
                                            noteSelectionMode=true
                                            selectedNotes=selectedNotes+note.id
                                        }
                                    }
                                ),
                            colors=CardDefaults.cardColors(
                                containerColor=customColor?.let {androidx.compose.ui.graphics.Color(it)}
                                    ?: MaterialTheme.colorScheme.surface,
                                contentColor=contentColor)) {
                                Column(Modifier.fillMaxSize().padding(if(noteLayout=="grid") 7.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                    if(noteSelectionMode&&!note.noteLocked) Checkbox(checked=note.id in selectedNotes,onCheckedChange={checked->selectedNotes=if(checked) selectedNotes+note.id else selectedNotes-note.id})
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top) {
                                        Text(
                                            (if(note.noteLocked) "🔒 " else if(note.notePinned) "📌 " else "") +
                                                note.title.ifBlank {
                                                    if(note.noteLocked || note.notePreviewHidden) neoLabel("ملاحظة","Note")
                                                    else noteDisplayText(note.details).lineSequence().firstOrNull { it.isNotBlank() }?.take(100)
                                                        ?: neoLabel("بدون عنوان","Untitled")
                                                },
                                            modifier=Modifier.weight(1f),
                                            style=MaterialTheme.typography.titleMedium,
                                            maxLines=if(noteLayout=="grid") 2 else 3,
                                            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        if(!noteSelectionMode) NeoNoteCardMenu(
                                            favorite=note.id in favoriteNoteIds,
                                            pinned=note.notePinned,
                                            archived=note.noteArchived,
                                            trashed=note.noteTrashed,
                                            locked=note.noteLocked,
                                            previewHidden=note.notePreviewHidden,
                                            busy=folderBusy||write.pending,
                                            onOpen={noteId=note.id;noteEditor=true},
                                            onFavorite={
                                                val next=note.id !in favoriteNoteIds
                                                updateFolder(
                                                    {store.setNoteFavorites(listOf(note.id),next)},
                                                    neoLiteral("تم تحديث المفضلة","Favorites updated"))
                                            },
                                            onPin={
                                                changed(db.copy(dayItems=db.dayItems.map {item ->
                                                    if(item.id==note.id) item.copy(
                                                        notePinned=!note.notePinned,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث التثبيت","Pin updated"))
                                            },
                                            onArchive={
                                                changed(db.copy(dayItems=db.dayItems.map {item ->
                                                    if(item.id==note.id) item.copy(
                                                        noteArchived=if(note.noteTrashed) note.noteArchived else !note.noteArchived,
                                                        noteTrashed=false,noteTrashedAt=null,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث الأرشيف","Archive updated"))
                                            },
                                            onMove={
                                                selectedNotes=setOf(note.id);moveNotesDialog=true
                                            },
                                            onVaultMove=if(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED&&!note.notePrivate&&!note.noteTrashed&&db.tasks.none{it.linkedNoteId==note.id}) ({vaultMoveNote=note}) else null,
                                            onSelect={
                                                selectedNotes=setOf(note.id);noteSelectionMode=true
                                            },
                                            onTrash={
                                                selectedNotes=setOf(note.id);confirmTrash=true
                                            },
                                            onPreview={
                                                changed(db.copy(dayItems=db.dayItems.map{item ->
                                                    if(item.id==note.id) item.copy(notePreviewHidden=!note.notePreviewHidden,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث المعاينة","Card preview updated"))
                                            },
                                            onLock={
                                                if(note.noteLocked) pendingCardUnlock=note.id
                                                else if(noteSecuritySettings.mode!=V11LockMode.NONE || noteSecuritySettings.biometricEnabled)
                                                    changed(db.copy(dayItems=db.dayItems.map{item ->
                                                        if(item.id==note.id) item.copy(noteLocked=true,updatedAt=System.currentTimeMillis()) else item
                                                    }),neoLiteral("تم قفل الملاحظة","Note locked"))
                                                else error=neoLiteral("فعّل PIN أو البصمة من الإعدادات أولًا","Set up PIN or biometrics in Settings first")
                                            },
                                            onDeleteForever={pendingPermanentDelete=setOf(note.id)},
                                            onCreateA4={
                                                if(!write.pending) scope.launch {
                                                    val copyId=java.util.UUID.randomUUID().toString()
                                                    val copied=runCatching{withContext(Dispatchers.IO){
                                                        NeoNoteDraftRecovery.copyMedia(context.applicationContext,note.id,copyId,note.details)
                                                    }}
                                                    if(copied.isSuccess) {
                                                        val now=System.currentTimeMillis()
                                                        val item=note.copy(id=copyId,
                                                            title=note.title.ifBlank{neoLiteral("مستند A4","A4 document")}+" (A4)",
                                                            details=copied.getOrThrow(),createdAt=now,updatedAt=now,
                                                            noteDocumentA4=true,noteTrashed=false,noteTrashedAt=null,
                                                            noteArchived=false,notePinned=false,noteLocked=false,noteHidden=false)
                                                        commit(db.copy(dayItems=db.dayItems+item)) {
                                                            notice=neoLiteral("تم إنشاء نسخة A4 منفصلة","Separate A4 copy created")
                                                            val parent=noteFolderAssignments[note.id]
                                                            if(parent!=null) scope.launch(Dispatchers.IO){
                                                                runCatching{store.moveNotesToFolder(listOf(copyId),parent)}
                                                                folderRefresh++
                                                            }
                                                        }
                                                    } else error=neoLiteral("فشل نسخ المرفقات؛ لم تتغير الملاحظة الأصلية",
                                                        "Could not copy media; source note unchanged")
                                                }
                                            }
                                        )
                                    }
                                        // Password locking and hiding an excerpt are independent settings.
                                        // Neither option removes the note from the list or blocks opening its card.
                                        if(!note.noteLocked && !note.notePreviewHidden && noteLayout!="list") {
                                            if(note.details.isNotBlank()) Text(
                                                noteInline(noteDisplayText(note.details)),
                                                maxLines=if(noteLayout=="grid") 3 else 4,
                                                overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                style=MaterialTheme.typography.bodyMedium
                                            )
                                            if(note.noteTags.isNotBlank() && noteLayout=="details")
                                                Text(note.noteTags,style=MaterialTheme.typography.labelSmall,maxLines=1)
                                        }
                                        Text(note.date,style=MaterialTheme.typography.labelSmall,
                                            color=contentColor.copy(alpha=0.75f),maxLines=1)
                                        if(noteFolder=="trash") {
                                            val left=NeoNoteTrashPolicy.daysRemaining(note,trashRetentionDays,System.currentTimeMillis())
                                            Text(if(left==null) neoLabel("بدون موعد حذف تلقائي","No automatic deletion date")
                                                else neoLabel("متبقي $left يوم","$left days remaining"),
                                                style=MaterialTheme.typography.labelSmall,
                                                color=contentColor.copy(alpha=0.75f),maxLines=1)
                                        }
                                }
                            }
                                        }
                                        }
                                    }
                                    repeat(columns-rowNotes.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    } else {
                        items(libraryEntries,key={entry->
                            when(entry){
                                is NeoNoteLibraryEntry.Folder->"folder:"+entry.value.id
                                is NeoNoteLibraryEntry.Note->"note:"+entry.value.id
                            }
                        }) {entry ->
                        if(entry is NeoNoteLibraryEntry.Folder) {
                            NeoNoteFolderCard(entry.value,
                                count=if(authorizedFolder(entry.value.id))
                                    noteFolderAssignments.values.count{it==entry.value.id}+
                                        noteFolders.count{it.parentId==entry.value.id}
                                    else -1,
                                onOpen={enterFolder(entry.value.id)},
                                onEdit={
                                    if(authorizedFolder(entry.value.id))
                                        initFolderEditor(entry.value.id)
                                    else pendingUnlockFolder=entry.value.id
                                },
                                onChild={
                                    if(authorizedFolder(entry.value.id)) {
                                        initFolderEditor(null)
                                        folderParentChoice=entry.value.id
                                    } else pendingUnlockFolder=entry.value.id
                                },
                                onMove={
                                    if(authorizedFolder(entry.value.id))
                                        folderMoveId=entry.value.id
                                    else pendingUnlockFolder=entry.value.id
                                },
                                onDelete={
                                    if(authorizedFolder(entry.value.id))
                                        deleteFolderId=entry.value.id
                                    else pendingUnlockFolder=entry.value.id
                                },
                                modifier=Modifier.fillMaxWidth(),
                                asRow=true
                            )
                        } else {
                        val note=(entry as NeoNoteLibraryEntry.Note).value
                        val customColor=if(note.notePrivate) null else (note.noteBackground ?: NeoLaunchPreferences(context).defaultNoteCardBackground.takeIf {it.isNotBlank()})?.let {runCatching {android.graphics.Color.parseColor(it)}.getOrNull()}
                        val contentColor=customColor?.let {neoInkOn(androidx.compose.ui.graphics.Color(it))} ?: MaterialTheme.colorScheme.onSurface
                        Card(modifier=Modifier
                                .fillMaxWidth()
                                .then(if(noteLayout=="grid"||noteLayout=="large")
                                    Modifier.height(if(noteLayout=="grid") 142.dp else 184.dp)
                                    else Modifier)
                                .combinedClickable(
                                    onClick={
                                        if(noteSelectionMode) {
                                            if(!note.noteLocked)
                                                selectedNotes=if(note.id in selectedNotes)
                                                    selectedNotes-note.id else selectedNotes+note.id
                                        } else {noteId=note.id;noteEditor=true}
                                    },
                                    onLongClick={
                                        if(!note.noteLocked) {
                                            noteSelectionMode=true
                                            selectedNotes=selectedNotes+note.id
                                        }
                                    }
                                ),
                            colors=CardDefaults.cardColors(
                                containerColor=customColor?.let {androidx.compose.ui.graphics.Color(it)}
                                    ?: MaterialTheme.colorScheme.surface,
                                contentColor=contentColor)) {
                            Column(Modifier.fillMaxSize().padding(if(noteLayout=="grid") 7.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                if(noteSelectionMode&&!note.noteLocked) Checkbox(checked=note.id in selectedNotes,onCheckedChange={checked->selectedNotes=if(checked) selectedNotes+note.id else selectedNotes-note.id})
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top) {
                                    Text(
                                            (if(note.noteLocked) "🔒 " else if(note.notePinned) "📌 " else "") +
                                                note.title.ifBlank {
                                                    if(note.noteLocked || note.notePreviewHidden) neoLabel("ملاحظة","Note")
                                                    else noteDisplayText(note.details).lineSequence().firstOrNull { it.isNotBlank() }?.take(100)
                                                        ?: neoLabel("بدون عنوان","Untitled")
                                                },
                                            modifier=Modifier.weight(1f),
                                            style=MaterialTheme.typography.titleMedium,
                                            maxLines=if(noteLayout=="grid") 2 else 3,
                                            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    if(!noteSelectionMode) NeoNoteCardMenu(
                                            favorite=note.id in favoriteNoteIds,
                                            pinned=note.notePinned,
                                            archived=note.noteArchived,
                                            trashed=note.noteTrashed,
                                            locked=note.noteLocked,
                                            previewHidden=note.notePreviewHidden,
                                            busy=folderBusy||write.pending,
                                            onOpen={noteId=note.id;noteEditor=true},
                                            onFavorite={
                                                val next=note.id !in favoriteNoteIds
                                                updateFolder(
                                                    {store.setNoteFavorites(listOf(note.id),next)},
                                                    neoLiteral("تم تحديث المفضلة","Favorites updated"))
                                            },
                                            onPin={
                                                changed(db.copy(dayItems=db.dayItems.map {item ->
                                                    if(item.id==note.id) item.copy(
                                                        notePinned=!note.notePinned,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث التثبيت","Pin updated"))
                                            },
                                            onArchive={
                                                changed(db.copy(dayItems=db.dayItems.map {item ->
                                                    if(item.id==note.id) item.copy(
                                                        noteArchived=if(note.noteTrashed) note.noteArchived else !note.noteArchived,
                                                        noteTrashed=false,noteTrashedAt=null,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث الأرشيف","Archive updated"))
                                            },
                                            onMove={
                                                selectedNotes=setOf(note.id);moveNotesDialog=true
                                            },
                                            onVaultMove=if(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED&&!note.notePrivate&&!note.noteTrashed&&db.tasks.none{it.linkedNoteId==note.id}) ({vaultMoveNote=note}) else null,
                                            onSelect={
                                                selectedNotes=setOf(note.id);noteSelectionMode=true
                                            },
                                            onTrash={
                                                selectedNotes=setOf(note.id);confirmTrash=true
                                            },
                                            onPreview={
                                                changed(db.copy(dayItems=db.dayItems.map{item ->
                                                    if(item.id==note.id) item.copy(notePreviewHidden=!note.notePreviewHidden,
                                                        updatedAt=System.currentTimeMillis()) else item
                                                }),neoLiteral("تم تحديث المعاينة","Card preview updated"))
                                            },
                                            onLock={
                                                if(note.noteLocked) pendingCardUnlock=note.id
                                                else if(noteSecuritySettings.mode!=V11LockMode.NONE || noteSecuritySettings.biometricEnabled)
                                                    changed(db.copy(dayItems=db.dayItems.map{item ->
                                                        if(item.id==note.id) item.copy(noteLocked=true,updatedAt=System.currentTimeMillis()) else item
                                                    }),neoLiteral("تم قفل الملاحظة","Note locked"))
                                                else error=neoLiteral("فعّل PIN أو البصمة من الإعدادات أولًا","Set up PIN or biometrics in Settings first")
                                            },
                                            onDeleteForever={pendingPermanentDelete=setOf(note.id)},
                                            onCreateA4={
                                                if(!write.pending) scope.launch {
                                                    val copyId=java.util.UUID.randomUUID().toString()
                                                    val copied=runCatching{withContext(Dispatchers.IO){
                                                        NeoNoteDraftRecovery.copyMedia(context.applicationContext,note.id,copyId,note.details)
                                                    }}
                                                    if(copied.isSuccess) {
                                                        val now=System.currentTimeMillis()
                                                        val item=note.copy(id=copyId,
                                                            title=note.title.ifBlank{neoLiteral("مستند A4","A4 document")}+" (A4)",
                                                            details=copied.getOrThrow(),createdAt=now,updatedAt=now,
                                                            noteDocumentA4=true,noteTrashed=false,noteTrashedAt=null,
                                                            noteArchived=false,notePinned=false,noteLocked=false,noteHidden=false)
                                                        commit(db.copy(dayItems=db.dayItems+item)) {
                                                            notice=neoLiteral("تم إنشاء نسخة A4 منفصلة","Separate A4 copy created")
                                                            val parent=noteFolderAssignments[note.id]
                                                            if(parent!=null) scope.launch(Dispatchers.IO){
                                                                runCatching{store.moveNotesToFolder(listOf(copyId),parent)}
                                                                folderRefresh++
                                                            }
                                                        }
                                                    } else error=neoLiteral("فشل نسخ المرفقات؛ لم تتغير الملاحظة الأصلية",
                                                        "Could not copy media; source note unchanged")
                                                }
                                            }
                                        )
                                }
                                        // Password locking and hiding an excerpt are independent settings.
                                        // Neither option removes the note from the list or blocks opening its card.
                                        if(!note.noteLocked && !note.notePreviewHidden && noteLayout!="list") {
                                            if(note.details.isNotBlank()) Text(
                                                noteInline(noteDisplayText(note.details)),
                                                maxLines=if(noteLayout=="grid") 3 else 4,
                                                overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                style=MaterialTheme.typography.bodyMedium
                                            )
                                            if(note.noteTags.isNotBlank() && noteLayout=="details")
                                                Text(note.noteTags,style=MaterialTheme.typography.labelSmall,maxLines=1)
                                        }
                                        Text(note.date,style=MaterialTheme.typography.labelSmall,
                                            color=contentColor.copy(alpha=0.75f),maxLines=1)
                                        if(noteFolder=="trash") {
                                            val left=NeoNoteTrashPolicy.daysRemaining(note,trashRetentionDays,System.currentTimeMillis())
                                            Text(if(left==null) neoLabel("بدون موعد حذف تلقائي","No automatic deletion date")
                                                else neoLabel("متبقي $left يوم","$left days remaining"),
                                                style=MaterialTheme.typography.labelSmall,
                                                color=contentColor.copy(alpha=0.75f),maxLines=1)
                                        }
                            }
                        }
                        }
                        }
                    }
                }
                if(notice!=null) item {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text(notice!!,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                        if(undoCandidate==db && undo.enabled) TextButton(enabled=!write.pending,onClick={undo.perform();notice=null}) {Text(neoLabel("تراجع","Undo"))}
                        IconButton(onClick={notice=null}) {Icon(Icons.Rounded.Close,neoLabel("إغلاق","Close"))}
                    }
                }
            }
        }
        if(!notesTab || !noteSelectionMode) FloatingActionButton(onClick={if(notesTab) {
            newNoteChoice=true
        } else open()},containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary,modifier=Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Rounded.Add,if(notesTab) neoLabel("إضافة ملاحظة أو مجلد","Add note or folder") else neoLabel("إضافة مهمة","Add task"))
        }
        if(notesTab && noteSelectionMode) Surface(
            modifier=Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=8.dp,vertical=8.dp),
            shape=MaterialTheme.shapes.large,
            color=MaterialTheme.colorScheme.primaryContainer,
            tonalElevation=4.dp,shadowElevation=5.dp
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=6.dp),
                horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={selectedNotes=emptySet();noteSelectionMode=false;selectionActionsExpanded=false}) {
                    Icon(Icons.Rounded.Close,neoLabel("إلغاء التحديد","Cancel selection"))}
                Text(selectedNotes.size.toString(),style=MaterialTheme.typography.titleMedium)
                IconButton(onClick={
                    val available=visibleNotes.filterNot{it.noteLocked}.map{it.id}.toSet()
                    selectedNotes=if(selectedNotes.containsAll(available)) emptySet() else available
                }) {Icon(Icons.Rounded.SelectAll,neoLabel("تحديد الكل","Select all"))}
                IconButton(enabled=selectedNotes.isNotEmpty()&&!write.pending,onClick={moveNotesDialog=true}) {
                    Icon(Icons.Rounded.DriveFileMove,neoLabel("نقل إلى مجلد","Move to folder"))}
                IconButton(enabled=selectedNotes.isNotEmpty()&&!write.pending,onClick={
                    val restoring=noteFolder=="archive"||noteFolder=="trash"
                    changed(db.copy(dayItems=db.dayItems.map{item ->
                        if(item.id in selectedNotes && !item.noteLocked)
                            item.copy(noteArchived=if(noteFolder=="trash") item.noteArchived else !restoring,
                                noteTrashed=false,noteTrashedAt=null,updatedAt=System.currentTimeMillis())
                        else item
                    }),neoLiteral("تم تحديث الأرشيف","Archive updated"))
                    selectedNotes=emptySet();noteSelectionMode=false
                }) {Icon(if(noteFolder=="archive"||noteFolder=="trash") Icons.Rounded.Restore else Icons.Rounded.Archive,
                    neoLabel("أرشفة أو استعادة","Archive or restore"))}
                IconButton(enabled=selectedNotes.isNotEmpty()&&!write.pending,onClick={
                    if(noteFolder=="trash") pendingPermanentDelete=selectedNotes else confirmTrash=true
                }) {Icon(Icons.Rounded.Delete,if(noteFolder=="trash")
                    neoLabel("حذف نهائي","Delete forever") else neoLabel("نقل للمهملات","Move to Trash"))}
            }
        }
    }
    if(newNoteChoice) AlertDialog(
        onDismissRequest={newNoteChoice=false},
        icon={Icon(Icons.Rounded.PostAdd,contentDescription=null)},
        title={Text(neoLabel("إنشاء جديد","Create new"))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick={newNoteChoice=false;initFolderEditor(null)},
                    modifier=Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CreateNewFolder,null)
                    Spacer(Modifier.width(8.dp))
                    Text(neoLabel("إنشاء مجلد","Create folder"))
                }
                listOf(
                    Triple(false,neoLabel("ملاحظة عادية","Standard note"),
                        neoLabel("ورقة مرنة للكتابة السريعة والقوائم","Flexible page for quick writing and lists")),
                    Triple(true,neoLabel("مستند A4","A4 document"),
                        neoLabel("صفحة بحجم الطباعة — وضع تجريبي","Print-sized page — experimental mode"))
                ).forEach { (a4,label,description) ->
                    Surface(
                        onClick={
                            newNoteChoice=false;newNoteDocumentA4=a4
                            initialNoteTitle="";initialNoteBody=""
                            newNoteFolderTarget=activeFolderId?.takeUnless{
                                it=="__all__"||it=="__unfiled__"
                            }
                            noteId=null;noteEditor=true
                        },
                        modifier=Modifier.fillMaxWidth(),
                        shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        color=MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation=2.dp
                    ) {
                        Row(Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Icon(if(a4) Icons.Rounded.Description else Icons.Rounded.StickyNote2,
                                contentDescription=null,modifier=Modifier.size(30.dp),
                                tint=MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(label,style=MaterialTheme.typography.titleMedium)
                                Text(description,style=MaterialTheme.typography.bodySmall,
                                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronLeft,contentDescription=null)
                        }
                    }
                }
            }
        },
        confirmButton={TextButton(onClick={newNoteChoice=false}) {
            Text(neoLabel("إلغاء","Cancel"))
        }}
    )
    if(hiddenUnlock) androidx.compose.ui.window.Dialog(onDismissRequest={hiddenUnlock=false},properties=androidx.compose.ui.window.DialogProperties(securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        val security=remember {V11SecurityStore(context.applicationContext)}
        val settings=security.load()
        if(settings.mode==V11LockMode.NONE&&!settings.biometricEnabled) Surface {Text(neoLabel("أعد إعداد المصادقة من الإعدادات لفتح الملاحظات المحمية","Configure authentication in Settings to open protected notes"),Modifier.padding(20.dp))}
        else V11AccountsUnlockScreen(settings,security) {hiddenAuthorized=true;hiddenUnlock=false;noteFolder="hidden"}
    }
    if (noteEditor) {
        val existing = db.dayItems.firstOrNull { it.id == noteId }
        val noteDestination=existing?.id?.let{noteFolderAssignments[it]}
        if(existing!=null && !authorizedFolder(noteDestination)) {
            AlertDialog(
                onDismissRequest={noteEditor=false;noteId=null},
                title={Text(neoLabel("ملاحظة داخل مجلد مقفول","Note in locked folder"))},
                text={Text(neoLabel(
                    "يجب فتح المجلد بكلمة المرور أو النمط قبل عرض الملاحظة.",
                    "Unlock the parent folder before viewing this note."))},
                confirmButton={TextButton(onClick={
                    noteEditor=false;noteId=null
                    pendingUnlockFolder=noteDestination
                }) {Text(neoLabel("فتح المجلد","Unlock folder"))}},
                dismissButton={TextButton(onClick={noteEditor=false;noteId=null}) {
                    Text(neoLabel("إلغاء","Cancel"))
                }}
            )
        } else {
        CompositionLocalProvider(LocalNeoOpenNoteTask provides {taskId -> noteEditor=false;noteId=null;open(taskId)}) {
        NeoDayNoteDialog(existing?.date?.let { java.time.LocalDate.parse(it) } ?: today, existing,
            expectedDatabase = db, calendarId = existing?.calendarId ?: db.calendars.firstOrNull { it.visible }?.id,
            onDismiss = {
                noteEditor=false;noteId=null;initialNoteTitle="";initialNoteBody=""
            },
            initialTitle=if(existing==null) initialNoteTitle else "",
            initialBody=if(existing==null) initialNoteBody else "",
            initialDocumentA4=existing?.noteDocumentA4 ?: newNoteDocumentA4
        ) { saved ->
                noteEditor = false; noteId = null
                if(existing==null) {
                    val destination=newNoteFolderTarget
                    if(destination!=null) updateFolder(
                        {store.moveNotesToFolder(listOf(saved.id),destination)},
                        neoLiteral("تم حفظ الملاحظة داخل المجلد","Note saved to folder")
                    )
                }
                newNoteFolderTarget=null
                initialNoteTitle="";initialNoteBody=""
            }
        }
        }
    }
    if(filters) AlertDialog(onDismissRequest={filters=false},title={Text(neoLiteral("فلاتر وعرض المهام","Task filters and view"))},text={
        Column(Modifier.heightIn(max=420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            NeoChoice(neoLiteral("حالة المهام","Task status"),NeoTaskStatus.entries,status,
                {when(NeoTaskStatus.entries.indexOf(it)) {
                    0 -> neoLiteral("الكل","All")
                    1 -> neoLiteral("نشطة","Active")
                    else -> neoLiteral("مكتملة","Completed")
                }},{status=it})
            NeoChoice(neoLiteral("الفترة","Date range"),NeoTaskPeriod.entries,period,{periodLabel(it)},{period=it})
            NeoChoice(neoLiteral("الأولوية","Priority"),listOf<TaskPriorityV11?>(null)+TaskPriorityV11.entries,priority,{it?.let { neoPriorityLabel(it) } ?: neoLiteral("أي أولوية","Any priority")},{priority=it})
            NeoChoice(neoLiteral("التقويم","Calendar"),listOf<String?>(null)+db.calendars.map {it.id},calendar,{id-> db.calendars.firstOrNull {it.id==id}?.name ?: neoLiteral("كل التقاويم","All calendars")},{calendar=it})
            NeoChoice(neoLiteral("الترتيب","Sort"),NeoTaskSort.entries,options.sort,{when(it){NeoTaskSort.DATE->neoLiteral("التاريخ","Date");NeoTaskSort.PRIORITY->neoLiteral("الأولوية","Priority");NeoTaskSort.MANUAL->neoLiteral("يدوي","Manual")}},{saveOptions(options.copy(sort=it))})
            NeoChoice(neoLabel("كثافة البطاقات","Card density"),listOf(true,false),options.compact,
                { if(it) neoLabel("مضغوط","Compact") else neoLabel("مريح","Comfortable") },
                {saveOptions(options.copy(compact=it))})
            NeoSwitch(neoLiteral("إخفاء المكتمل تلقائيًا","Hide completed automatically"),options.hideCompleted) {saveOptions(options.copy(hideCompleted=it))}
            TextButton(onClick={period=NeoTaskPeriod.TODAY;status=NeoTaskStatus.ALL;priority=null;calendar=null;search=""}) {Text(neoLiteral("إعادة ضبط الفلاتر","Reset filters"))}
        }
    },confirmButton={TextButton(onClick={filters=false}) {Text(neoLiteral("تم","Done"))}})
    deleteId?.let { id -> db.tasks.firstOrNull {it.id==id}?.let { task ->
        AlertDialog(onDismissRequest={deleteId=null},title={Text(neoLiteral("حذف المهمة؟","Delete task?"))},text={Text(task.title)},
            confirmButton={TextButton(enabled=!write.pending,onClick={commit(db.copy(tasks=db.tasks.filterNot {it.id==id})) {deleteId=null;undoCandidate=db.copy(tasks=db.tasks.filterNot {it.id==id});notice=neoLiteral("حُذفت المهمة","Task deleted")}}) {Text(neoLiteral("حذف","Delete"))}},
            dismissButton={TextButton(onClick={deleteId=null}) {Text(neoLiteral("إلغاء","Cancel"))}})
    } }
    if(editor) {
        val task=db.tasks.firstOrNull {it.id==editingId};val unchanged=rememberNeoDraftUnchanged(editingId ?: "new-task",task);val reject=LocalNeoRejectWrite.current
        TaskEditorDialogV11(task,db,workplaces,{editor=false;editingId=null}) { next ->
            if(!unchanged || (editingId==null && db.tasks.any {it.id==next.id})) reject("Task changed or already saved; draft retained")
            else commit(db.copy(tasks=db.tasks.filterNot {it.id==next.id}+next)) {
                if(next.reminderAt!=null && android.os.Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                editor=false;editingId=null
            }
        }
    }
}

@Composable
private fun periodLabel(period: NeoTaskPeriod): String = when(period) {
    NeoTaskPeriod.TODAY -> neoLiteral("اليوم","Today");NeoTaskPeriod.UPCOMING -> neoLiteral("القادمة","Upcoming")
    NeoTaskPeriod.OVERDUE -> neoLiteral("المتأخرة","Overdue");NeoTaskPeriod.ALL_DATES -> neoLiteral("كل التواريخ","All dates")
}


@Composable
private fun NeoNoteCardMenu(
    favorite:Boolean,
    pinned:Boolean,
    archived:Boolean,
    trashed:Boolean,
    locked:Boolean,
    previewHidden:Boolean,
    busy:Boolean,
    onOpen:()->Unit,
    onFavorite:()->Unit,
    onPin:()->Unit,
    onArchive:()->Unit,
    onMove:()->Unit,
    onVaultMove:(()->Unit)?=null,
    onSelect:()->Unit,
    onTrash:()->Unit,
    onPreview:()->Unit,
    onLock:()->Unit,
    onDeleteForever:()->Unit,
    onCreateA4:()->Unit
) {
    var expanded by remember {mutableStateOf(false)}
    Box {
        IconButton(modifier=Modifier.size(36.dp),onClick={expanded=true}) {
            Icon(Icons.Rounded.MoreVert,
                neoLabel("إجراءات الملاحظة","Note actions"),
                Modifier.size(20.dp))
        }
        NeoLocalizedMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            DropdownMenuItem(
                text={Text(neoLabel("فتح الملاحظة","Open note"))},
                leadingIcon={Icon(Icons.Rounded.FolderOpen,contentDescription=null)},
                onClick={expanded=false;onOpen()}
            )
            HorizontalDivider()
            DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(if(favorite) neoLabel("إزالة من المفضلة","Remove favorite")
                    else neoLabel("إضافة للمفضلة","Add favorite"))},
                leadingIcon={Icon(Icons.Rounded.StarOutline,contentDescription=null)},
                onClick={expanded=false;onFavorite()}
            )
            DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(if(pinned) neoLabel("إلغاء التثبيت","Unpin")
                    else neoLabel("تثبيت","Pin"))},
                leadingIcon={Icon(Icons.Rounded.PushPin,contentDescription=null)},
                onClick={expanded=false;onPin()}
            )
            DropdownMenuItem(
                enabled=!busy,
                text={Text(if(locked) neoLabel("فتح القفل بعد التحقق","Unlock after authentication")
                    else neoLabel("قفل الملاحظة","Lock note"))},
                leadingIcon={Icon(Icons.Rounded.Lock,contentDescription=null)},
                onClick={expanded=false;onLock()})
            DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(if(previewHidden) neoLabel("إظهار معاينة الملاحظة","Show note preview")
                    else neoLabel("إخفاء معاينة الملاحظة","Hide note preview"))},
                leadingIcon={Icon(Icons.Rounded.VisibilityOff,contentDescription=null)},
                onClick={expanded=false;onPreview()})
            DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(if(archived||trashed) neoLabel("استعادة","Restore")
                    else neoLabel("أرشفة","Archive"))},
                leadingIcon={Icon(Icons.Rounded.Archive,contentDescription=null)},
                onClick={expanded=false;onArchive()}
            )
            DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(neoLabel("نقل إلى مجلد","Move to folder"))},
                leadingIcon={Icon(Icons.Rounded.DriveFileMove,contentDescription=null)},
                onClick={expanded=false;onMove()}
            )
            DropdownMenuItem(
                enabled=!locked,
                text={Text(neoLabel("تحديد مع ملاحظات أخرى","Select multiple"))},
                leadingIcon={Icon(Icons.Rounded.Checklist,contentDescription=null)},
                onClick={expanded=false;onSelect()}
            )
            if(onVaultMove!=null&&!trashed)DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(neoLabel("نقل إلى ExMore Vault","Move to ExMore Vault"))},
                leadingIcon={Icon(Icons.Rounded.Lock,null)},onClick={expanded=false;onVaultMove()})
            if(!trashed) DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(neoLabel("إنشاء نسخة كمستند A4","Create A4 document copy"))},
                leadingIcon={Icon(Icons.Rounded.Description,contentDescription=null)},
                onClick={expanded=false;onCreateA4()})
            if(!trashed) DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(neoLabel("نقل إلى المهملات","Move to Trash"))},
                leadingIcon={Icon(Icons.Rounded.DeleteOutline,contentDescription=null)},
                onClick={expanded=false;onTrash()}
            )
            else DropdownMenuItem(
                enabled=!locked&&!busy,
                text={Text(neoLabel("حذف نهائي","Delete forever"))},
                leadingIcon={Icon(Icons.Rounded.DeleteForever,contentDescription=null)},
                onClick={expanded=false;onDeleteForever()}
            )
        }
    }
}

@Composable
internal fun NeoNoteFolderCard(
    folder:NeoSmartStore.NoteFolder,
    count:Int,
    onOpen:()->Unit,
    onEdit:()->Unit,
    onChild:()->Unit,
    onMove:()->Unit,
    onDelete:()->Unit,
    modifier:Modifier=Modifier,
    asRow:Boolean=false
) {
    var menu by remember {mutableStateOf(false)}
    val accent=remember(folder.color) {
        androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(folder.color))
    }
    // Keep the folder tab on the leading edge in both Arabic and English.
    // Avoid a tall, saturated block: a subtle paper-like body lets the title lead.
    val folderSurface=MaterialTheme.colorScheme.surfaceContainerLow
    val folderIcon=if(folder.locked) Icons.Rounded.Lock else Icons.Rounded.Folder
    val subtitle=if(count<0) neoLabel("مقفول","Locked") else neoLabel("$count عنصر","$count items")
    val options: @Composable (Modifier) -> Unit = { buttonModifier ->
        Box {
            IconButton(onClick={menu=true},modifier=buttonModifier) {
                Icon(Icons.Rounded.MoreVert,neoLabel("خيارات المجلد","Folder options"),
                    tint=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            NeoLocalizedMenu(expanded=menu,onDismissRequest={menu=false}) {
                DropdownMenuItem(text={Text(neoLabel("فتح","Open"))},
                    leadingIcon={Icon(Icons.Rounded.FolderOpen,contentDescription=null)},
                    onClick={menu=false;onOpen()})
                DropdownMenuItem(text={Text(neoLabel("تعديل الاسم واللون والقفل",
                    "Edit name, color and lock"))},
                    leadingIcon={Icon(Icons.Rounded.Edit,contentDescription=null)},
                    onClick={menu=false;onEdit()})
                DropdownMenuItem(text={Text(neoLabel("مجلد فرعي جديد","New subfolder"))},
                    leadingIcon={Icon(Icons.Rounded.CreateNewFolder,contentDescription=null)},
                    onClick={menu=false;onChild()})
                DropdownMenuItem(text={Text(neoLabel("نقل المجلد","Move folder"))},
                    leadingIcon={Icon(Icons.Rounded.DriveFileMove,contentDescription=null)},
                    onClick={menu=false;onMove()})
                HorizontalDivider()
                DropdownMenuItem(text={Text(neoLabel("حذف المجلد (مع حفظ المحتوى)",
                    "Delete folder (keep contents)"))},
                    leadingIcon={Icon(Icons.Rounded.DeleteOutline,contentDescription=null)},
                    onClick={menu=false;onDelete()})
            }
        }
    }
    if(asRow) {
        // LazyColumn rows are measured with unbounded height: size the row to
        // its content, rather than using the grid card's vertical weight.
        Surface(
            modifier=modifier.fillMaxWidth(),
            color=folderSurface,contentColor=MaterialTheme.colorScheme.onSurface,
            shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            border=androidx.compose.foundation.BorderStroke(1.dp,accent.copy(alpha=0.65f)),
            shadowElevation=1.dp,onClick=onOpen
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min=68.dp)
                .padding(start=12.dp,end=6.dp,top=8.dp,bottom=8.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Icon(folderIcon,contentDescription=null,modifier=Modifier.size(22.dp),tint=accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(folder.name,maxLines=2,overflow=TextOverflow.Ellipsis,
                        style=MaterialTheme.typography.titleSmall)
                    Text(subtitle,style=MaterialTheme.typography.labelSmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                options(Modifier.size(48.dp))
            }
        }
        return
    }
    Column(modifier,verticalArrangement=Arrangement.spacedBy(0.dp)) {
        Surface(
            modifier=Modifier.padding(start=12.dp).width(48.dp).height(8.dp),
            color=accent,shape=androidx.compose.foundation.shape.RoundedCornerShape(
                topStart=7.dp,topEnd=7.dp)
        ){}
        Surface(
            modifier=Modifier.fillMaxWidth().weight(1f),
            color=folderSurface,contentColor=MaterialTheme.colorScheme.onSurface,
            shape=androidx.compose.foundation.shape.RoundedCornerShape(
                topStart=3.dp,topEnd=12.dp,bottomStart=12.dp,bottomEnd=12.dp),
            border=androidx.compose.foundation.BorderStroke(1.dp,accent.copy(alpha=0.65f)),
            shadowElevation=1.dp,onClick=onOpen
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp),
                verticalArrangement=Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Icon(folderIcon,contentDescription=null,modifier=Modifier.size(20.dp),tint=accent)
                    Spacer(Modifier.weight(1f))
                    options(Modifier.size(36.dp))
                }
                Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(folder.name,maxLines=2,
                        style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onSurface)
                    Text(subtitle,
                        style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
