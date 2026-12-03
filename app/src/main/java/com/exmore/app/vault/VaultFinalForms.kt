package com.exmore.app.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private enum class CardKind(val ar:String,val en:String) {
    CREDIT("ائتمان","Credit"), DEBIT("خصم مباشر","Debit"), PREPAID("مدفوعة مقدمًا","Prepaid")
}
private enum class CardStyle(val ar:String,val en:String) {
    CLASSIC("كلاسيكي","Classic"), WAVE("مموّج","Wave"), MINIMAL("بسيط","Minimal")
}
private enum class CardPalette(val ar:String,val en:String,val start:Long,val end:Long) {
    NAVY("كحلي","Navy",0xFF2D577C,0xFF071728),
    GOLD("ذهبي","Gold",0xFF76521A,0xFF2F2317),
    PLUM("بنفسجي","Plum",0xFF613C75,0xFF271635),
    EMERALD("زمردي","Emerald",0xFF1C665B,0xFF122C35),
    GRAPHITE("جرافيت","Graphite",0xFF474E5F,0xFF191F29),
    RUBY("أحمر","Ruby",0xFF802F44,0xFF381724)
}

@Composable internal fun VaultFinalRecordForm(
    record: JSONObject, kind:VaultTemplate, l:(String,String)->String, busy:Boolean,
    onCopy:(String)->Unit,onSave:(JSONObject)->Unit,onCancel:()->Unit,onPickAttachments:(JSONObject)->Unit,
) {
    val adapter=remember(record,kind){VaultFinalRecordFields(record,kind)}
    var title by remember(record){mutableStateOf(record.optString("title"))}
    var artwork by remember(record){mutableStateOf(record.vaultArtwork())}
    var bank by remember(record){mutableStateOf(VaultBankArtwork.resolve(record))}
    var artworkChanged by remember(record){mutableStateOf(false)}
    var cardKindChanged by remember(record){mutableStateOf(false)}
    var cardKind by remember(record){mutableStateOf(
        CardKind.entries.firstOrNull { it.name==record.optString("cardKind") }
            ?: if(record.has("cardKind"))null else when(record.optString("artwork")){"CREDIT"->CardKind.CREDIT;"DEBIT"->CardKind.DEBIT;else->null}
    )}
    var style by remember(record){mutableStateOf(CardStyle.entries.firstOrNull{it.name==record.optString("cardStyle")})}
    var palette by remember(record){mutableStateOf(CardPalette.entries.firstOrNull{it.name==record.optString("cardPalette")})}
    val values=remember(record,kind){mutableStateMapOf<VaultFinalRole,String>().apply{
        VaultFinalRole.entries.forEach{role->put(role,adapter.value(role))}
    }}
    val account=kind==VaultTemplate.ACCOUNT||kind==VaultTemplate.PASSWORD
    val card=kind==VaultTemplate.CARD
    val wallet=kind==VaultTemplate.WALLET
    val document=kind==VaultTemplate.IDENTITY
    val custom=remember(record,kind){mutableStateListOf<VaultFinalCustomField>().apply{addAll(adapter.accountFields())}}
    val attachments=remember(record){mutableStateListOf<JSONObject>().apply {
        val source=record.optJSONArray("attachments")
        for(i in 0 until (source?.length()?:0))source?.optJSONObject(i)?.let(::add)
    }}
    var attachmentPreview by remember(record){mutableStateOf<JSONObject?>(null)}
    var bankMenu by remember{mutableStateOf(false)}
    var artMenu by remember{mutableStateOf(false)}
    val heading=when{
        account -> l("الحساب","Account")
        card -> l("البطاقة البنكية","Bank card")
        wallet -> l("المحفظة الإلكترونية","Payment wallet")
        else -> l("الهوية أو المستند","Identity or document")
    }
    val nameLabel=when{
        account -> l("اسم الحساب","Account name")
        card -> l("اسم البطاقة","Card name")
        wallet -> l("اسم مزود الخدمة","Provider name")
        else -> l("اسم المستند","Document name")
    }

    fun snapshot():JSONObject=JSONObject(record.toString()).apply {
        put("title",title.trim())
        // Do not normalize legacy PASSWORD records solely for displaying them with the account UI.
        if(wallet) put("type",VaultTemplate.WALLET.name)
        if(account||wallet) {
            if(artworkChanged || artwork!=null || !record.has("artwork") ||
                (wallet&&VaultArtwork.select(record.optString("artwork"))!=null)) put("artwork",artwork?.name.orEmpty())
        }
        if(card){
            if(bank!=null || !record.has("bankArtwork") || VaultBankArtwork.resolve(record)!=null)
                put("bankArtwork",bank?.name.orEmpty())
            if(cardKindChanged || cardKind!=null) put("cardKind",cardKind?.name.orEmpty())
            style?.let{put("cardStyle",it.name)}
            palette?.let{put("cardPalette",it.name)}
        }
        put("fields",adapter.write(values,custom.takeIf{account}))
        if(adapter.consumesLegacyAccountValue) remove("value")
        if(document)put("attachments",JSONArray().apply{attachments.forEach{put(it)}})
        put("updated",System.currentTimeMillis())
    }

    var confirmDiscard by remember(record){mutableStateOf(false)}
    val dirty = title != record.optString("title") || artworkChanged || cardKindChanged ||
        (card && (bank != VaultBankArtwork.resolve(record) ||
            style?.name.orEmpty() != record.optString("cardStyle") ||
            palette?.name.orEmpty() != record.optString("cardPalette"))) ||
        values.any{(role,value)->value!=adapter.value(role)} ||
        custom.toList() != adapter.accountFields() ||
        (document && attachments.map{it.toString()} !=
            vaultReadAttachments(record).map{it.toString()})
    fun requestCancel(){
        if(busy)return
        // Exiting never writes. Allow an explicit choice when the draft changed.
        if(dirty)confirmDiscard=true else onCancel()
    }
    BackHandler { requestCancel() }
    if(confirmDiscard) AlertDialog(
        onDismissRequest={confirmDiscard=false},
        title={Text(l("تجاهل التعديلات؟","Discard changes?"))},
        text={Text(l("السجل المحفوظ لن يتغير.","The saved record will not change."))},
        confirmButton={TextButton(onClick={confirmDiscard=false;onCancel()},modifier=Modifier.testTag("vault_edit_discard_confirm")){
            Text(l("تجاهل","Discard"))
        }},
        dismissButton={TextButton(onClick={confirmDiscard=false}){Text(l("متابعة التعديل","Keep editing"))}})

    Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().testTag("vault_final_form_${kind.name}")){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(enabled=!busy,onClick={requestCancel()},modifier=Modifier.testTag("vault_form_back")){Icon(Icons.AutoMirrored.Rounded.ArrowBack,l("رجوع","Back"),tint=premiumAccent())}
            Column(Modifier.weight(1f)) {
                Text("ExMore Vault",color=premiumAccent(),style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold)
                Text(heading,style=MaterialTheme.typography.headlineSmall,color=premiumInk(),fontWeight=FontWeight.Bold)
            }
            Icon(kind.symbol(),null,tint=premiumAccent(),modifier=Modifier.padding(end=10.dp).size(29.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            if(card) VaultCardPreview(title,bank,cardKind,style?:CardStyle.CLASSIC,palette?:CardPalette.NAVY,
                values[VaultFinalRole.NUMBER].orEmpty(),l)
            PremiumPanel(Modifier.fillMaxWidth()){
                VaultFinalInput(title,{title=it},"$nameLabel *","title",false,!busy,l,onCopy,
                    badge=if(account||card||wallet){
                        {
                            Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled=!busy,onClick={
                                if(card)bankMenu=true else artMenu=true
                            }).testTag("vault_form_badge").semantics{contentDescription=l("اختيار الأيقونة","Choose icon")}){
                                if(card) VaultBankIcon(bank)
                                else VaultArtworkBadge(artwork,kind.symbol())
                            }
                        }
                    }else null)
                if(account||wallet) {
                    val choices=VaultArtwork.choices(kind).filter { wallet || !it.isWallet }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                        VaultArtworkChoice(null,kind,artwork==null,l("أيقونة عامة","Generic icon"),!busy){artwork=null;artworkChanged=true}
                        choices.forEach{art->
                            VaultArtworkChoice(art,kind,artwork==art,l(art.ar,art.label),!busy){artwork=art;artworkChanged=true}
                        }
                    }
                    if(artMenu) VaultArtworkPicker(choices,kind,l,{artwork=it;artworkChanged=true;artMenu=false},{artMenu=false})
                }
                if(card){
                    OutlinedButton(onClick={bankMenu=true},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("vault_form_bank")){
                        VaultBankIcon(bank)
                        Spacer(Modifier.width(8.dp))
                        Text(bank?.let{l(it.arabic,it.english)}?:l("بنك عام / اختيار البنك","Generic bank / choose bank"),
                            Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.ExpandMore,null)
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement=Arrangement.spacedBy(7.dp)){
                        listOf(null,VaultBankArtwork.NBE,VaultBankArtwork.MISR,VaultBankArtwork.CIB,VaultBankArtwork.QNB,VaultBankArtwork.UNITED)
                            .forEach{choice->
                                val tile=RoundedCornerShape(12.dp)
                                IconButton(onClick={bank=choice},enabled=!busy,
                                    modifier=Modifier.size(49.dp).clip(tile)
                                        .border(if(choice==bank)2.dp else 1.dp,if(choice==bank)premiumAccent() else MaterialTheme.colorScheme.outlineVariant,tile)
                                        .semantics{contentDescription=choice?.let{l(it.arabic,it.english)}?:l("بنك عام","Generic bank")}
                                        .testTag("vault_form_bank_quick_${choice?.name?:"GENERIC"}")){
                                    VaultBankIcon(choice)
                                }
                            }
                    }
                    if(bankMenu) VaultBankPicker(l,{bank=it;bankMenu=false},{bankMenu=false})
                    Text(l("نوع البطاقة","Card type"),color=premiumInk(),fontWeight=FontWeight.Bold)
                    VaultChoiceRow(CardKind.entries,cardKind,!busy,{k->l(k.ar,k.en)}){cardKind=if(it==cardKind)null else it;cardKindChanged=true}
                }
                if(account){
                    VaultRoleInput(values,VaultFinalRole.PASSWORD,l("كلمة المرور","Password"),!busy,l,onCopy)
                }
                if(card){
                    VaultRoleInput(values,VaultFinalRole.NUMBER,l("رقم البطاقة","Card number"),!busy,l,onCopy,KeyboardType.NumberPassword)
                    VaultRoleInput(values,VaultFinalRole.EXPIRY,l("تاريخ الانتهاء","Expiry date"),!busy,l,onCopy)
                    VaultRoleInput(values,VaultFinalRole.CVC,l("رمز CVC (اختياري)","CVC (optional)"),!busy,l,onCopy,KeyboardType.NumberPassword)
                    Text(l("يفضّل عدم حفظ رمز CVC.","Avoid storing the CVC if you don’t need it."),color=premiumMuted(),
                        style=MaterialTheme.typography.bodySmall)
                }
                if(wallet){
                    VaultRoleInput(values,VaultFinalRole.WALLET_ID,l("رقم المحفظة أو معرّف الدفع","Wallet number or payment ID"),!busy,l,onCopy)
                    VaultRoleInput(values,VaultFinalRole.WALLET_PIN,l("كلمة المرور أو الرقم السري (اختياري)","Password or PIN (optional)"),!busy,l,onCopy)
                    Text(l("يفضّل عدم حفظ الرقم السري للمحفظة.","Avoid storing the wallet PIN if you don’t need it."),color=premiumMuted(),
                        style=MaterialTheme.typography.bodySmall)
                }
                VaultRoleInput(values,VaultFinalRole.NOTES,l("ملاحظات","Notes"),!busy,l,onCopy,multi=true)
            }
            if(account){
                PremiumPanel(Modifier.fillMaxWidth(),highlight=true){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text(l("حقول مخصصة","Custom fields"),Modifier.weight(1f),color=premiumInk(),fontWeight=FontWeight.Bold)
                        TextButton(onClick={custom.add(VaultFinalCustomField.blank())},enabled=!busy&&custom.size<40,
                            modifier=Modifier.testTag("vault_form_add_field")){
                            Icon(Icons.Rounded.Add,null)
                            Text(l("إضافة حقل","Add field"))
                        }
                    }
                    custom.forEachIndexed{index,row->key(row.id,index){
                        VaultFinalInput(row.name,{custom[index]=row.copy(name=it)},l("اسم الحقل","Field name"),"custom_name",false,!busy,l,onCopy)
                        VaultFinalInput(row.value,{custom[index]=row.copy(value=it)},l("القيمة","Value"),"custom_value",row.secret,!busy,l,onCopy)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            FilterChip(selected=!row.secret,onClick={custom[index]=row.copy(secret=false)},enabled=!busy,
                                label={Text(l("عادي","Normal"))})
                            FilterChip(selected=row.secret,onClick={custom[index]=row.copy(secret=true)},enabled=!busy,
                                label={Text(l("سري","Secret"))})
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick={custom.removeAt(index)},enabled=!busy){Icon(Icons.Rounded.Close,l("حذف الحقل","Remove field"))}
                        }
                    }}
                }
            }
            if(card) PremiumPanel(Modifier.fillMaxWidth()){
                Text(l("شكل البطاقة ولونها","Card appearance"),color=premiumInk(),fontWeight=FontWeight.Bold)
                VaultChoiceRow(CardStyle.entries,style?:CardStyle.CLASSIC,!busy,{x->l(x.ar,x.en)}){style=it}
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    CardPalette.entries.forEach{ swatch->
                        val active=swatch==(palette?:CardPalette.NAVY)
                        IconButton(onClick={palette=swatch},enabled=!busy,
                            modifier=Modifier.size(45.dp).semantics{contentDescription=l(swatch.ar,swatch.en)}
                                .testTag("vault_form_palette_${swatch.name}")){
                            Box(Modifier.size(34.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(swatch.start),Color(swatch.end))))
                                .border(if(active)2.dp else 1.dp,if(active)premiumAccent() else MaterialTheme.colorScheme.outlineVariant,CircleShape),
                                contentAlignment=Alignment.Center){
                                if(active)Icon(Icons.Rounded.Check,null,tint=Color.White,modifier=Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            if(document || attachments.isNotEmpty()) PremiumPanel(Modifier.fillMaxWidth()){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(l("المرفقات","Attachments"),Modifier.weight(1f),color=premiumInk(),fontWeight=FontWeight.Bold)
                    if(document) TextButton(onClick={onPickAttachments(snapshot())},enabled=!busy&&attachments.size<4,
                        modifier=Modifier.testTag("vault_final_pick_files")){
                        Icon(Icons.Rounded.Add,null)
                        Text(l("إرفاق ملفات","Attach files"))
                    }
                }
                if(document&&attachments.isEmpty())Text(l("صور أو ملفات، حتى ٤ مرفقات و٢ ميجابايت لكل ملف.",
                    "Images or files. Up to 4 attachments, 2 MB each."),color=premiumMuted(),style=MaterialTheme.typography.bodySmall)
                attachments.forEachIndexed{index,attachment->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Rounded.Description,null,tint=premiumAccent())
                        Text(attachment.optString("name"),Modifier.weight(1f).padding(start=7.dp),maxLines=2,overflow=TextOverflow.Ellipsis)
                        IconButton(onClick={attachmentPreview=attachment},enabled=!busy){Icon(Icons.Rounded.Visibility,l("معاينة","Preview"))}
                        if(document) IconButton(onClick={attachments.removeAt(index)},enabled=!busy){Icon(Icons.Rounded.Delete,l("إزالة المرفق","Remove attachment"))}
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
            verticalAlignment=Alignment.CenterVertically){
            PremiumGoldButton(l("حفظ","Save"),{onSave(snapshot())},Modifier.weight(1.4f).testTag("vault_final_save"),
                enabled=!busy&&title.isNotBlank()&&(!account||custom.none{it.name.isBlank()&&it.value.isNotEmpty()}))
            OutlinedButton(onClick={requestCancel()},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=50.dp)){
                Text(l("إلغاء","Cancel"))
            }
        }
        attachmentPreview?.let{ file->
            AlertDialog(onDismissRequest={attachmentPreview=null},title={Text(file.optString("name"))},
                text={VaultAttachmentPreview(file,l("المعاينة غير متاحة لهذا النوع","Preview unavailable for this type"))},
                confirmButton={TextButton(onClick={attachmentPreview=null}){Text(l("إغلاق","Close"))}})
        }
    }
}

@Composable private fun VaultFinalInput(
    value:String,onChange:(String)->Unit,label:String,id:String,sensitive:Boolean,enabled:Boolean,
    l:(String,String)->String,onCopy:(String)->Unit,multi:Boolean=false,keyboard:KeyboardType=KeyboardType.Password,
    badge:(@Composable ()->Unit)?=null,
){
    var revealed by remember(sensitive){ mutableStateOf(false) }
    OutlinedTextField(value,{
        val limit=if(multi)20_000 else 2_000
        onChange(it.take(maxOf(limit,value.length)))
    },modifier=Modifier.fillMaxWidth().testTag(if(id=="title")"vault_final_title" else "vault_form_field_$id"),label={Text(label)},
        enabled=enabled,singleLine=!multi,minLines=if(multi)2 else 1,maxLines=if(multi)5 else 1,
        shape=RoundedCornerShape(14.dp),visualTransformation=if(sensitive&&!revealed)PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if(sensitive)keyboard else KeyboardType.Text,
            imeAction=if(multi)ImeAction.Default else ImeAction.Next),
        leadingIcon=badge,trailingIcon={
            Row(verticalAlignment=Alignment.CenterVertically){
                if(sensitive) IconButton(onClick={revealed=!revealed},enabled=enabled&&value.isNotEmpty(),
                    modifier=Modifier.testTag("vault_form_reveal_$id")){
                    Icon(if(revealed)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if(revealed)l("إخفاء $label","Hide $label") else l("إظهار $label","Show $label"))
                }
                IconButton(onClick={onCopy(value)},enabled=enabled&&value.isNotEmpty(),modifier=Modifier.testTag("vault_form_copy_$id")){
                    Icon(Icons.Rounded.ContentCopy,l("نسخ $label","Copy $label"))
                }
            }
        })
}

@Composable private fun VaultRoleInput(values:MutableMap<VaultFinalRole,String>,role:VaultFinalRole,label:String,enabled:Boolean,
    l:(String,String)->String,onCopy:(String)->Unit,keyboard:KeyboardType=KeyboardType.Password,multi:Boolean=false){
    VaultFinalInput(values[role].orEmpty(),{values[role]=it},label,role.id,role.secret,enabled,l,onCopy,multi,keyboard)
}

@Composable private fun <T> VaultChoiceRow(options:List<T>,selected:T?,enabled:Boolean,label:(T)->String,onSelect:(T)->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
        options.forEach{entry->FilterChip(selected==entry,{onSelect(entry)},{Text(label(entry))},enabled=enabled)}
    }
}

@Composable private fun VaultArtworkChoice(art:VaultArtwork?,kind:VaultTemplate,selected:Boolean,desc:String,enabled:Boolean,onSelect:()->Unit){
    val shape=RoundedCornerShape(13.dp)
    Box(Modifier.clip(shape).border(if(selected)2.dp else 1.dp,if(selected)premiumAccent() else MaterialTheme.colorScheme.outlineVariant,shape),contentAlignment=Alignment.Center){
        IconButton(enabled=enabled,onClick=onSelect,modifier=Modifier.size(52.dp).testTag("vault_form_art_${art?.name ?: "GENERIC"}").semantics{contentDescription=desc}){
            VaultArtworkBadge(art,kind.symbol())
        }
    }
}

@Composable private fun VaultArtworkPicker(choices:List<VaultArtwork>,kind:VaultTemplate,l:(String,String)->String,onSelect:(VaultArtwork?)->Unit,close:()->Unit){
    var query by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text(l("اختيار الأيقونة","Choose icon"))},text={
        Column(Modifier.heightIn(max=420.dp)){
            OutlinedTextField(query,{query=it},label={Text(l("بحث","Search"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f,fill=false)){
                item{ListItem(headlineContent={Text(l("أيقونة عامة","Generic icon"))},leadingContent={VaultArtworkBadge(null,kind.symbol())},
                    modifier=Modifier.clickable{onSelect(null)})}
                items(choices.filter{it.ar.contains(query,true)||it.label.contains(query,true)}){art->
                    ListItem(headlineContent={Text(l(art.ar,art.label))},leadingContent={VaultArtworkBadge(art,kind.symbol())},
                        modifier=Modifier.clickable{onSelect(art)})
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text(l("إغلاق","Close"))}})
}

@Composable private fun VaultBankPicker(l:(String,String)->String,onSelect:(VaultBankArtwork?)->Unit,close:()->Unit){
    var query by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text(l("البنوك المصرية","Egyptian banks"))},text={
        Column(Modifier.heightIn(max=420.dp)){
            OutlinedTextField(query,{query=it},label={Text(l("ابحث عن بنك","Search banks"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f,fill=false)){
                item{ListItem(headlineContent={Text(l("أيقونة عامة","Generic bank"))},leadingContent={VaultBankIcon(null)},
                    modifier=Modifier.clickable{onSelect(null)})}
                items(VaultBankArtwork.entries.filter{it.arabic.contains(query,true)||it.english.contains(query,true)||it.mark.contains(query,true)}){bank->
                    ListItem(headlineContent={Text(l(bank.arabic,bank.english))},leadingContent={VaultBankIcon(bank)},
                        modifier=Modifier.clickable{onSelect(bank)}.testTag("vault_form_bank_${bank.name}"))
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text(l("إغلاق","Close"))}})
}

@Composable private fun VaultCardPreview(title:String,bank:VaultBankArtwork?,kind:CardKind?,style:CardStyle,
    palette:CardPalette,number:String,l:(String,String)->String){
    val edge=RoundedCornerShape(22.dp)
    val fill=when(style){
        CardStyle.CLASSIC->Brush.linearGradient(listOf(Color(palette.start),Color(palette.end)))
        CardStyle.WAVE->Brush.horizontalGradient(listOf(Color(palette.end),Color(palette.start),Color(palette.end)))
        CardStyle.MINIMAL->Brush.verticalGradient(listOf(Color(palette.end),Color(palette.end)))
    }
    Column(Modifier.fillMaxWidth().heightIn(min=163.dp).clip(edge).background(fill)
        .drawBehind{
            if(style!=CardStyle.MINIMAL){
                val curve=Path().apply{
                    moveTo(-size.width*.06f,size.height*.82f)
                    cubicTo(size.width*.38f,size.height*.95f,size.width*.62f,size.height*.21f,size.width*1.03f,size.height*.59f)
                }
                val waveAlpha=if(style==CardStyle.WAVE).40f else .20f
                drawPath(curve,VaultGold.copy(alpha=waveAlpha*.28f),style=Stroke(12.dp.toPx()))
                drawPath(curve,VaultGold.copy(alpha=waveAlpha),style=Stroke(1.dp.toPx()))
            }
        }.border(1.dp,VaultGold.copy(alpha=.55f),edge).padding(17.dp).testTag("vault_form_card_preview"),
        verticalArrangement=Arrangement.spacedBy(11.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            VaultBankIcon(bank)
            Column(Modifier.weight(1f).padding(horizontal=8.dp)){
                Text(bank?.let{l(it.arabic,it.english)}?:l("بطاقة بنكية","Bank card"),color=Color.White,
                    fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                kind?.let{Text(l(it.ar,it.en),color=Color(0xFFE4D5AB),style=MaterialTheme.typography.labelSmall)}
            }
            Icon(Icons.Rounded.Contactless,null,tint=VaultGold)
        }
        Canvas(Modifier.size(36.dp,26.dp)){
            val w=size.width
            val h=size.height
            drawRoundRect(Brush.linearGradient(listOf(Color(0xFFFFE8AD),VaultGold,Color(0xFF977145))),
                cornerRadius=CornerRadius(4.dp.toPx()))
            drawLine(Color(0xFF947337),Offset(0f,h*.35f),Offset(w,h*.35f),1.dp.toPx())
            drawLine(Color(0xFF947337),Offset(0f,h*.65f),Offset(w,h*.65f),1.dp.toPx())
            drawRoundRect(Color(0xFF967440),Offset(w*.35f,h*.15f),Size(w*.30f,h*.70f),CornerRadius(3.dp.toPx()),
                style=Stroke(1.dp.toPx()))
        }
        Text(vaultMaskedCardNumber(number),color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
        Text(title.ifBlank{l("اسم البطاقة","Card name")},maxLines=1,overflow=TextOverflow.Ellipsis,color=Color(0xFFE4D5AB))
    }
}
