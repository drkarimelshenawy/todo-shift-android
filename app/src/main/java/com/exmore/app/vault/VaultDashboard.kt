package com.exmore.app.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.exmore.app.R
import org.json.JSONObject
import java.util.Locale

private val dashboardTypes = listOf(
    VaultTemplate.ACCOUNT, VaultTemplate.CARD, VaultTemplate.WALLET, VaultTemplate.NOTE, VaultTemplate.IDENTITY,
)

private fun VaultTemplate.dashboardCategory() = if (this == VaultTemplate.PASSWORD) VaultTemplate.ACCOUNT else this

@Suppress("UNUSED_PARAMETER") // Legacy navigation callbacks remain available to the host; its Security screen owns these routes.
@Composable internal fun VaultDashboard(
    records:List<JSONObject>, label:(String,String)->String, template:(VaultTemplate)->String,
    loading:Boolean, failed:Boolean, busy:Boolean, screenshot:Boolean, notice:String,
    back:()->Unit, lock:()->Unit, settings:()->Unit, backup:()->Unit, recovery:()->Unit,
    add:(VaultTemplate)->Unit, open:(JSONObject)->Unit, attach:(JSONObject)->Unit, toggleDeleted:(JSONObject)->Unit,
) {
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<VaultTemplate?>(null) }
    var trash by remember { mutableStateOf(false) }
    var newest by remember { mutableStateOf(true) }
    val live = remember(records) { records.filter { it.optLong("deleted",0) <= 0L } }
    val visible = remember(records,query,filter,trash,newest) {
        val term = query.trim()
        records.asSequence().filter { (it.optLong("deleted",0)>0) == trash }
            .filter { filter == null || it.vaultFinalType().dashboardCategory() == filter }
            // Search display metadata only, never decrypted field values or payment credentials.
            .filter { term.isEmpty() || it.optString("title").contains(term,true) || it.optString("category").contains(term,true) }
            .let { if(newest) it.sortedByDescending { r -> r.optLong("updated",0) }
                else it.sortedBy { r -> r.optString("title").lowercase(Locale.ROOT) } }
            .toList()
    }
    val ready = !loading && !failed && !busy && !screenshot
    val listState = rememberLazyListState()
    LaunchedEffect(trash, filter, newest) { listState.scrollToItem(0) }
    LaunchedEffect(ready, trash) { if (!ready || trash) creating = false }
    fun goBack() = when {
        creating -> creating = false
        search -> { search = false; query = "" }
        trash -> { trash = false; filter = null }
        else -> back()
    }
    BackHandler(enabled=!screenshot && (creating || trash || search)) { goBack() }

    Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().testTag(
        if(screenshot) "vault_screenshot_preview" else "vault_dashboard"
    )) {
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={goBack()}) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,label("رجوع","Back")) }
            Column(Modifier.weight(1f)) {
                if (trash) {
                    Text(label("سلة المهملات","Trash"),style=MaterialTheme.typography.titleLarge,color=premiumInk(),fontWeight=FontWeight.Bold)
                } else {
                    val gold=premiumAccent()
                    Text(
                        buildAnnotatedString {
                            append("ExMore ")
                            withStyle(SpanStyle(color=gold)){append("Vault")}
                        },
                        style=MaterialTheme.typography.titleLarge,color=premiumInk(),fontWeight=FontWeight.Bold,
                        maxLines=1,overflow=TextOverflow.Ellipsis,
                    )
                }
                Text(label("خزنتك الآمنة للبيانات الحساسة","A private space for sensitive data"),
                    style=MaterialTheme.typography.labelSmall,color=premiumMuted(),maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(!screenshot) {
                IconButton(onClick={creating=false;search=!search;if(!search)query=""}) {
                    Icon(if(search) Icons.Rounded.Close else Icons.Rounded.Search,
                        if(search) label("إغلاق البحث","Close search") else label("بحث","Search"))
                }
                Box {
                    IconButton(onClick={creating=false;more=true}) {
                        Icon(Icons.Rounded.MoreVert,label("المزيد","More"))
                    }
                    DropdownMenu(more,{more=false}) {
                        DropdownMenuItem(
                            text={Text(if(newest)label("ترتيب حسب الاسم","Sort by name")else label("ترتيب حسب الأحدث","Sort by newest"))},
                            leadingIcon={Icon(Icons.Rounded.Sort,null)},onClick={more=false;newest=!newest})
                        DropdownMenuItem(text={Text(label("مركز أمان الخزنة","Vault security center"))},
                            leadingIcon={Icon(Icons.Rounded.Shield,null)},onClick={more=false;settings()})
                        DropdownMenuItem(text={Text(if(trash)label("العودة إلى الخزنة","Back to vault")else label("سلة المهملات","Trash"))},
                            leadingIcon={Icon(if(trash)Icons.Rounded.Folder else Icons.Rounded.DeleteOutline,null)},
                            onClick={more=false;trash=!trash;filter=null;search=false;query=""})
                        DropdownMenuItem(text={Text(label("قفل الآن","Lock now"))},
                            leadingIcon={Icon(Icons.Rounded.Lock,null)},onClick={more=false;lock()})
                    }
                }
            }
        }
        if(screenshot) {
            Row(
                Modifier.fillMaxWidth().padding(start=14.dp,end=6.dp),
                verticalAlignment=Alignment.CenterVertically,
            ) {
                Text(label("معاينة للتصوير • بيانات تجريبية فقط","Screenshot preview • sample data only"),
                    modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=premiumAccent())
                TextButton(onClick=back) { Text(label("إنهاء المعاينة","End preview")) }
            }
        }
        if(search) OutlinedTextField(
            query, { query=it }, label={Text(label("بحث في العناوين والتصنيفات","Search titles and categories"))},
            singleLine=true, shape=RoundedCornerShape(16.dp),
            leadingIcon={Icon(Icons.Rounded.Search,null)},
            modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth().then(if(ready)Modifier.testTag("vault_dashboard_ready")else Modifier)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state=listState,
                contentPadding=PaddingValues(top=4.dp,bottom=if(trash || screenshot) 16.dp else 88.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp),
            ) {
                if(!trash && !search) {
                    item("vaultHero") { VaultDashboardHero(label,live.size,loading,failed) }
                }
                if(!trash) {
                    item("vaultFilters") {
                        LazyRow(
                            modifier=Modifier.fillMaxWidth().testTag("vault_dashboard_filters"),
                            contentPadding=PaddingValues(horizontal=14.dp,vertical=4.dp),
                            horizontalArrangement=Arrangement.spacedBy(8.dp),
                        ) {
                            item("all") {
                                VaultFilterTile(label("الكل","All"), Icons.Rounded.GridView, filter==null,
                                    Modifier.testTag("vault_filter_all")) { filter=null }
                            }
                            items(dashboardTypes,key={it.name}) { kind ->
                                val caption=when(kind) {
                                    VaultTemplate.WALLET -> label("المحافظ","Wallets")
                                    VaultTemplate.NOTE -> label("الملاحظات","Notes")
                                    VaultTemplate.IDENTITY -> label("المستندات","Documents")
                                    else -> template(kind)
                                }
                                VaultFilterTile(caption,kind.symbol(),filter==kind,
                                    Modifier.testTag("vault_filter_${kind.name}")) { filter=kind }
                            }
                        }
                    }
                }
                item("section") {
                    val category=filter
                    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=12.dp,top=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(if(trash)Icons.Rounded.DeleteOutline else Icons.Rounded.Schedule,null,tint=premiumAccent(),modifier=Modifier.size(21.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if(trash)label("السجلات المحذوفة","Deleted records") else if(category!=null) template(category)
                            else if(newest) label("أحدث السجلات","Recent records") else label("السجلات","Records"),
                            Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=premiumInk())
                        if(filter!=null) TextButton(onClick={filter=null}) { Text(label("عرض الكل","Show all")) }
                    }
                }
                if(visible.isEmpty() && !loading && !failed) item("empty") {
                    PremiumPanel(Modifier.fillMaxWidth().padding(horizontal=14.dp)) {
                        Text(
                            if(query.isNotBlank())label("مفيش نتائج للبحث","No matching records")
                            else if(trash)label("المهملات فارغة","Trash is empty")
                            else label("لا توجد سجلات هنا بعد","No records here yet"),color=premiumMuted(),
                        )
                    }
                }
                items(visible,key={it.optString("id")}) { record ->
                    val kind=record.vaultFinalType().dashboardCategory()
                    VaultDashboardRecord(record,kind,label,template(kind),!trash && ready,ready,
                        {open(record)},{attach(record)},{toggleDeleted(record)},trash,screenshot)
                }
                if(notice.isNotBlank() && !screenshot) item("notice") {
                    Text(notice,Modifier.padding(horizontal=14.dp),color=MaterialTheme.colorScheme.error)
                }
            }

            if(!trash && !screenshot) {
                if(creating && ready) {
                    Box(
                        Modifier.matchParentSize().background(Color.Black.copy(alpha=.50f))
                            .clickable(onClickLabel=label("إغلاق خيارات الإضافة","Close add choices")){creating=false},
                    )
                }
                Column(Modifier.align(AbsoluteAlignment.BottomRight).padding(16.dp),horizontalAlignment=AbsoluteAlignment.Right,
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(creating && ready) Column(
                        Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                        horizontalAlignment=AbsoluteAlignment.Right,verticalArrangement=Arrangement.spacedBy(7.dp),
                    ) {
                        dashboardTypes.forEach { kind ->
                            val caption=when(kind) {
                                VaultTemplate.ACCOUNT -> label("الحسابات","Accounts")
                                VaultTemplate.CARD -> label("البطاقات البنكية","Bank cards")
                                VaultTemplate.WALLET -> label("المحافظ الإلكترونية","Digital wallets")
                                VaultTemplate.NOTE -> label("الملاحظات السرية","Secure notes")
                                VaultTemplate.IDENTITY -> label("الهويات والمستندات","Identities & documents")
                                else -> template(kind)
                            }
                            VaultFloatingChoice(caption,kind.symbol(),Modifier.testTag("vault_add_${kind.name}")) {
                                creating=false;add(kind)
                            }
                        }
                    }
                    FloatingActionButton(
                        onClick={if(ready) creating=!creating},modifier=Modifier.testTag("vault_dashboard_add"),
                        shape=CircleShape,containerColor=if(ready)VaultGold else MaterialTheme.colorScheme.surfaceVariant,contentColor=VaultDeep,
                    ) {
                        Icon(if(creating) Icons.Rounded.Close else Icons.Rounded.Add,
                            if(creating)label("إغلاق خيارات الإضافة","Close add choices") else label("إضافة سجل","Add record"))
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultDashboardHero(label:(String,String)->String,count:Int,loading:Boolean,failed:Boolean) {
    Column(Modifier.fillMaxWidth().padding(start=18.dp,end=14.dp,bottom=3.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min=125.dp),
            horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Text(label("الخزنة الخاصة","Private vault"),style=MaterialTheme.typography.headlineSmall,
                    fontWeight=FontWeight.Bold,color=premiumInk())
                if(!loading && !failed) {
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Layers,null,Modifier.size(18.dp),tint=premiumAccent())
                        Text(label("$count سجل محفوظ","$count saved records"),style=MaterialTheme.typography.bodyMedium,color=premiumMuted())
                    }
                }
                if(loading || failed) {
                    Text(if(loading)label("جارٍ فتح الخزنة","Opening vault") else label("تعذرت قراءة الخزنة","Vault unavailable"),
                        style=MaterialTheme.typography.labelMedium,color=if(failed)MaterialTheme.colorScheme.error else premiumMuted())
                } else {
                    val good=if(premiumDark()) Color(0xFF6BE4AA) else Color(0xFF176941)
                    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(good.copy(alpha=.13f))
                        .border(1.dp,good.copy(alpha=.32f),RoundedCornerShape(24.dp)).padding(horizontal=9.dp,vertical=5.dp),
                        horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VerifiedUser,null,modifier=Modifier.size(15.dp),tint=good)
                        Text(label("الخزنة محمية","Vault protected"),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=good)
                    }
                }
            }
            Image(
                painterResource(R.drawable.exmore_vault_hero),contentDescription=null,
                modifier=Modifier.weight(.95f).height(134.dp),
            )
        }
        if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun VaultFilterTile(title:String,icon:ImageVector,active:Boolean,modifier:Modifier=Modifier,onClick:()->Unit) {
    val shape=RoundedCornerShape(17.dp)
    val colors=when {
        active && premiumDark() -> listOf(Color(0xFF4E3B20),Color(0xFF1E2431))
        active -> listOf(Color(0xFFFFF0C8),Color(0xFFF9E8C0))
        premiumDark() -> listOf(Color(0xFF162D43),Color(0xFF0A1A2A))
        else -> listOf(MaterialTheme.colorScheme.surface,MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.5f))
    }
    val border=if(active) premiumAccent() else MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f)
    Column(modifier.widthIn(min=76.dp).heightIn(min=65.dp).clip(shape)
        .background(Brush.verticalGradient(colors)).border(if(active)1.5.dp else 1.dp,border,shape)
        .semantics { selected=active }.clickable(role=Role.Tab,onClick=onClick).padding(horizontal=9.dp,vertical=7.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)) {
        Icon(icon,null,Modifier.size(22.dp),tint=if(active)premiumAccent()else premiumMuted())
        Text(title,style=MaterialTheme.typography.labelMedium,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium,
            maxLines=1,color=premiumInk())
    }
}

@Composable
private fun VaultFloatingChoice(title:String,icon:ImageVector,modifier:Modifier=Modifier,onClick:()->Unit) {
    val shape=RoundedCornerShape(28.dp)
    val colors=if(premiumDark()) listOf(Color(0xFF5A4226),Color(0xFF152538)) else listOf(Color(0xFFFFE9AF),Color(0xFFFFFAEB))
    Surface(
        onClick=onClick,modifier=modifier,shape=shape,color=Color.Transparent,
        border=androidx.compose.foundation.BorderStroke(1.5.dp,premiumAccent()),shadowElevation=6.dp,
    ) {
        Row(Modifier.background(Brush.verticalGradient(colors)).heightIn(min=46.dp).padding(horizontal=12.dp,vertical=6.dp),
            horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(icon,null,modifier=Modifier.size(22.dp),tint=premiumAccent())
            Text(title,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold,color=premiumInk())
        }
    }
}

@Composable private fun VaultDashboardRecord(record:JSONObject,kind:VaultTemplate,label:(String,String)->String,type:String,openEnabled:Boolean,
    ready:Boolean,open:()->Unit,attach:()->Unit,delete:()->Unit,trash:Boolean,screenshot:Boolean) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val art=remember(record){record.vaultArtwork()}
    PremiumPanel(Modifier.fillMaxWidth().padding(horizontal=14.dp).clip(RoundedCornerShape(18.dp))
        .clickable(enabled=openEnabled,onClick=open),padding=8.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min=46.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            if(kind==VaultTemplate.CARD) VaultBankArtworkBadge(record,Modifier.size(42.dp))
            else VaultArtworkBadge(art,kind.symbol(),legacy=record.optString("icon"))
            Column(Modifier.weight(1f)) {
                Text(record.optString("title"),color=premiumInk(),fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(record.optString("category").ifBlank { type },color=premiumMuted(),style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(screenshot) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=premiumMuted())
            else Box {
                IconButton(enabled=ready,onClick={menu=true}){Icon(Icons.Rounded.MoreVert,label("خيارات السجل","Record actions"))}
                DropdownMenu(menu,{menu=false}) {
                    if(!trash) {
                        DropdownMenuItem(text={Text(label("فتح","Open"))},onClick={menu=false;open()})
                        if(kind in listOf(VaultTemplate.IDENTITY,VaultTemplate.NOTE,VaultTemplate.CODE,VaultTemplate.CUSTOM)) {
                            DropdownMenuItem(text={Text(label("إضافة مرفق","Add attachment"))},onClick={menu=false;attach()})
                        }
                    }
                    DropdownMenuItem(text={Text(if(trash)label("استعادة","Restore")else label("نقل إلى المهملات","Move to trash"))},
                        onClick={menu=false;if(trash) delete() else confirmDelete=true})
                }
            }
        }
    }
    if(confirmDelete && ready) AlertDialog(onDismissRequest={confirmDelete=false},title={Text(label("نقل إلى المهملات؟","Move to trash?"))},
        confirmButton={TextButton(onClick={confirmDelete=false;delete()}){Text(label("نقل","Move"))}},
        dismissButton={TextButton(onClick={confirmDelete=false}){Text(label("إلغاء","Cancel"))}})
}

internal fun vaultTemplateLabel(t:VaultTemplate,l:(String,String)->String)=when(t){
    VaultTemplate.PASSWORD->l("كلمات المرور","Passwords")
    VaultTemplate.CARD->l("البطاقات","Cards")
    VaultTemplate.ACCOUNT->l("الحسابات","Accounts")
    VaultTemplate.WALLET->l("المحافظ الإلكترونية","Digital wallets")
    VaultTemplate.IDENTITY->l("الهويات والمستندات","Identities & documents")
    VaultTemplate.NOTE->l("الملاحظات السرية","Secure notes")
    VaultTemplate.CODE->l("أكواد","Codes")
    VaultTemplate.CUSTOM->l("مخصص","Custom")
}
