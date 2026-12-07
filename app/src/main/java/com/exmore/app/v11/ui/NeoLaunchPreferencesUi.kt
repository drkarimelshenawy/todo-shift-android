package com.exmore.app.v11.ui

import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.v11.NeoLaunchPreferences

@Composable
fun NeoLaunchPreferencesUi() {
    val context = LocalContext.current
    val store = remember { NeoLaunchPreferences(context) }
    var noteBackground by remember {mutableStateOf(store.defaultNoteBackground)}
    var cardBackground by remember {mutableStateOf(store.defaultNoteCardBackground)}
    var ruled by remember {mutableStateOf(store.defaultNoteRuled)}
    var arabicFont by remember {mutableStateOf(store.defaultArabicNoteFont)}
    var englishFont by remember {mutableStateOf(store.defaultEnglishNoteFont)}
    var failure by remember { mutableStateOf(false) }
    var trashDays by remember {mutableIntStateOf(store.noteTrashRetentionDays)}
    NeoChoice(neoLabel("لون صفحة الملاحظة الافتراضي","Default note page color"),listOf("","#FFF4B8","#D9EFDA","#D6E9FF","#F9DCE9","#E8DDF5","#FFE1C3","#E3E6EB"),noteBackground,
        {when(it){""->neoLabel("حسب المظهر","Follow theme");"#FFF4B8"->neoLabel("أصفر","Yellow");"#D9EFDA"->neoLabel("أخضر","Green");"#D6E9FF"->neoLabel("أزرق","Blue");"#F9DCE9"->neoLabel("وردي","Pink");"#E8DDF5"->neoLabel("بنفسجي","Purple");"#FFE1C3"->neoLabel("برتقالي","Orange");else->neoLabel("رمادي","Gray")}},
        {value->runCatching {store.defaultNoteBackground=value}.onSuccess {noteBackground=value;failure=false}.onFailure {failure=true}})
    NeoChoice(neoLabel("لون بطاقة الملاحظة الافتراضي","Default note card color"),
        listOf("","#FFF4B8","#D9EFDA","#D6E9FF","#F9DCE9","#E8DDF5","#FFE1C3","#E3E6EB"),cardBackground,
        {when(it){""->neoLabel("حسب المظهر","Follow theme");"#FFF4B8"->neoLabel("أصفر","Yellow");"#D9EFDA"->neoLabel("أخضر","Green");"#D6E9FF"->neoLabel("أزرق","Blue");"#F9DCE9"->neoLabel("وردي","Pink");"#E8DDF5"->neoLabel("بنفسجي","Purple");"#FFE1C3"->neoLabel("برتقالي","Orange");else->neoLabel("رمادي","Gray")}},
        {value->runCatching{store.defaultNoteCardBackground=value}.onSuccess{cardBackground=value;failure=false}.onFailure{failure=true}})
    NeoSwitch(
        neoLabel("ورق مسطّر افتراضيًا للملاحظات الجديدة",
            "Ruled paper by default for notes"),ruled
    ) {value ->
        runCatching {store.defaultNoteRuled=value}
            .onSuccess {ruled=value;failure=false}.onFailure {failure=true}
    }
    val arabicOptions=NeoNoteTypefaces.arabicChoices+
        listOf(arabicFont).filter{it !in NeoNoteTypefaces.arabicChoices}
    val englishOptions=NeoNoteTypefaces.englishChoices+
        listOf(englishFont).filter{it !in NeoNoteTypefaces.englishChoices}
    NeoChoice(neoLabel("الخط العربي الافتراضي","Default Arabic font"),
        arabicOptions,arabicFont,{key ->
            when(key) {
                "amiri" -> "Amiri — "+neoLabel("نسخي كلاسيكي","Classical")
                "tajawal" -> "Tajawal — "+neoLabel("حديث وواضح","Modern")
                "reem" -> "Reem Kufi — "+neoLabel("كوفي مميز","Kufi")
                "sans" -> neoLabel("Sans القديم","Legacy Sans")
                "serif" -> neoLabel("Serif القديم","Legacy Serif")
                "mono" -> neoLabel("Mono القديم","Legacy Mono")
                else -> neoLabel("الخط الأساسي","Default")
            }
        },
        {value ->
            runCatching {store.defaultArabicNoteFont=value}
                .onSuccess {arabicFont=value;failure=false}.onFailure {failure=true}
        })
    NeoChoice(neoLabel("الخط الإنجليزي الافتراضي","Default English font"),
        englishOptions,englishFont,{key ->
            when(key) {
                "montserrat" -> "Montserrat — "+neoLabel("حديث","Modern")
                "lora" -> "Lora — "+neoLabel("كلاسيكي","Literary")
                "oswald" -> "Oswald — "+neoLabel("للعناوين","Display")
                "sans" -> neoLabel("Sans القديم","Legacy Sans")
                "serif" -> neoLabel("Serif القديم","Legacy Serif")
                "mono" -> neoLabel("Mono القديم","Legacy Mono")
                else -> neoLabel("الخط الأساسي","Default")
            }
        },
        {value ->
            runCatching {store.defaultEnglishNoteFont=value}
                .onSuccess {englishFont=value;failure=false}.onFailure {failure=true}
        })
    NeoChoice(neoLabel("الحذف التلقائي من سلة مهملات الملاحظات", "Auto-delete notes in Trash"),
        listOf(7,15,30,60,90,0),trashDays,
        { days -> if(days==0) neoLabel("بدون حذف تلقائي", "Never delete automatically") else neoLabel("$days يوم", "$days days") },
        {days->runCatching {store.noteTrashRetentionDays=days}.onSuccess {trashDays=days;failure=false}.onFailure {failure=true}})
    Text(neoLabel("الحذف النهائي لا يمكن التراجع عنه. تُحسب المدة من تاريخ النقل للمهملات.",
        "Permanent deletion cannot be undone. Retention begins when the note is moved to Trash."),
        style=androidx.compose.material3.MaterialTheme.typography.bodySmall)
    Text(neoLabel(
        "الخطوط الستة الجديدة مرفقة داخل التطبيق، وتعمل دون إنترنت.",
        "Six distinctive typefaces are bundled in the app and work offline."),
        style=androidx.compose.material3.MaterialTheme.typography.bodySmall)
    if (failure) Text(neoLabel("تعذر حفظ التفضيل؛ أعد المحاولة", "Preference could not be saved; retry"))
}

/** Start destination belongs to general app Settings, not Notes settings. */
@Composable
fun NeoLandingPreferencesUi() {
    val context=LocalContext.current
    val store=remember {NeoLaunchPreferences(context)}
    var landing by remember {mutableIntStateOf(store.landingTab)}
    var failure by remember {mutableStateOf(false)}
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        listOf(
            0 to neoLabel("التقويم", "Calendar"),
            4 to neoLabel("المهام", "Tasks"),
            2 to neoLabel("الملاحظات", "Notes"),
            1 to neoLabel("الإدارة المالية", "Cash Book"),
            3 to neoLabel("الإعدادات", "Settings"),
        ).forEach { (destination, label) ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .selectable(selected = landing == destination, role = Role.RadioButton, onClick = {
                        runCatching { store.landingTab = destination }
                            .onSuccess { landing = destination; failure = false }
                            .onFailure { failure = true }
                    }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = landing == destination, onClick = null)
                Text(label)
            }
        }
    }
    if(failure) Text(neoLabel("تعذر حفظ التفضيل؛ أعد المحاولة","Preference could not be saved; retry"))
}
