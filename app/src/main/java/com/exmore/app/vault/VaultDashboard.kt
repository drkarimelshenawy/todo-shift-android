package com.exmore.app.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private val dashboardTypes = listOf(VaultTemplate.ACCOUNT,VaultTemplate.PASSWORD,VaultTemplate.CARD,
    VaultTemplate.NOTE,VaultTemplate.IDENTITY,VaultTemplate.CODE)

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
    val live = remember(records) { records.filter { it.optLong("deleted",0) == 0L } }
    val counts = remember(live) { live.groupingBy { it.vaultType() }.eachCount() }
    val visible = remember(records,query,filter,trash,newest) {
        records.asSequence().filter { (it.optLong("deleted",0)>0)==trash }
            .filter { filter==null || it.vaultType()==filter }
            .filter { query.isBlank() || it.optString("title").contains(query,true) || it.optString("category").contains(query,true) }
            .let { if(newest) it.sortedByDescending { r -> r.optLong("updated",0) } else it.sortedBy { r -> r.optString("title").lowercase() } }
            .toList()
    }
    BackHandler(enabled=trash && !screenshot){trash=false;filter=null}
    val ready = !loading && !failed && !busy && !screenshot
    Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().testTag(
        if(screenshot) "vault_screenshot_preview" else "vault_dashboard"
    )) {
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={ if(trash) trash=false else back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,label("رجوع","Back")) }
            Column(Modifier.weight(1f)) {
                Text(if(trash)label("المهملات","Trash")else "ExMore Vault",style=MaterialTheme.typography.titleLarge,color=premiumInk(),fontWeight=FontWeight.Bold)
                Text(label("ملفاتك وملاحظاتك الآمنة","Your private records and notes"),style=MaterialTheme.typography.labelSmall,color=premiumMuted())
            }
            if(!screenshot) {
                IconButton(onClick={search=!search;if(!search)query=""}) { Icon(Icons.Rounded.Search,label("بحث","Search")) }
                Box {
                    IconButton(onClick={more=true}) { Icon(Icons.Rounded.MoreVert,label("المزيد","More")) }
                    DropdownMenu(more,{more=false}) {
                        DropdownMenuItem(text={Text(label("مركز أمان الخزنة","Vault security center"))},onClick={more=false;settings()})
                        DropdownMenuItem(text={Text(if(trash)label("السجلات","Records")else label("المهملات","Trash"))},onClick={more=false;trash=!trash;filter=null})
                        DropdownMenuItem(text={Text(if(newest)label("رتّب حسب الاسم","Sort by name")else label("رتّب حسب الأحدث","Sort by newest"))},onClick={more=false;newest=!newest})
                        DropdownMenuItem(text={Text(label("قفل الآن","Lock now"))},onClick={more=false;lock()})
                    }
                }
            }
        }
        if(screenshot) {
            PremiumPanel(Modifier.fillMaxWidth().padding(horizontal=14.dp),highlight=true) {
                Text(label("معاينة للتصوير • بيانات تجريبية فقط","Screenshot preview • sample data only"),fontWeight=FontWeight.Bold,color=premiumInk())
                TextButton(onClick=back) { Text(label("إنهاء المعاينة","End preview")) }
            }
        }
        if(search) OutlinedTextField(query,{query=it},label={Text(label("بحث في العناوين والتصنيفات","Search titles and categories"))},singleLine=true,
            modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=14.dp,end=14.dp,top=8.dp,bottom=if(screenshot)16.dp else 88.dp),
                verticalArrangement=Arrangement.spacedBy(9.dp)) {
                if(!trash) {
                    item("hero") {
                        PremiumPanel(Modifier.fillMaxWidth(),highlight=true) {
                            PremiumHero(if(loading) label("جارٍ فتح الخزنة","Opening vault") else if(failed)
                                label("تعذرت قراءة الخزنة","Vault unavailable") else label("الخزنة محمية","Vault protected"),
                                if(failed)label("لم يتم تأكيد قراءة البيانات","Data could not be verified")else
                                    label("السجلات المحفوظة: ${live.size}","Saved records: ${live.size}"),compact=true)
                            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    items(dashboardTypes.chunked(2)) { pair ->
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            pair.forEach { kind ->
                                DashboardTile(template(kind),(counts[kind]?:0).toString(),kind.symbol(),
                                    Modifier.weight(1f),filter==kind){filter=if(filter==kind)null else kind}
                            }
                        }
                    }
                    item("quick") {
                        PremiumPanel(Modifier.fillMaxWidth()) {
                            Text(label("إجراءات سريعة","Quick actions"),fontWeight=FontWeight.Bold,color=premiumInk())
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                VaultQuickAction(Icons.Rounded.Shield,label("الأمان","Security"),Modifier.weight(1f),!screenshot,settings)
                                VaultQuickAction(Icons.Rounded.CloudUpload,label("النسخ الاحتياطي","Backup"),Modifier.weight(1f),!screenshot,backup)
                                VaultQuickAction(Icons.Rounded.Key,label("الاستعادة","Recovery"),Modifier.weight(1f),!screenshot,recovery)
                            }
                        }
                    }
                }
                item("section") {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Icon(if(trash)Icons.Rounded.Delete else Icons.Rounded.Schedule,null,tint=premiumAccent())
                        Spacer(Modifier.width(8.dp))
                        Text(if(trash)label("السجلات المحذوفة","Deleted records") else if(filter!=null)template(requireNotNull(filter)) else if(newest)
                            label("أحدث السجلات","Recent records") else label("السجلات","Records"),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=premiumInk())
                        if(filter!=null) TextButton(onClick={filter=null}) { Text(label("عرض الكل","Show all")) }
                    }
                }
                if(visible.isEmpty() && !loading && !failed) item("empty") {
                    PremiumPanel(Modifier.fillMaxWidth()) {
                        Text(if(query.isNotBlank())label("مفيش نتائج للبحث","No matching records")else if(trash)label("المهملات فارغة","Trash is empty")else
                            label("لا توجد سجلات هنا بعد","No records here yet"),color=premiumMuted())
                    }
                }
                items(visible,key={it.optString("id")}) {record ->
                    VaultDashboardRecord(record,label,template(record.vaultType()),!trash && ready,ready,
                        {open(record)},{attach(record)},{toggleDeleted(record)},trash,screenshot)
                }
                if(notice.isNotBlank() && !screenshot) item("notice"){Text(notice,color=MaterialTheme.colorScheme.error)}
            }
            if(!trash && !screenshot) {
                FloatingActionButton(onClick={if(ready)creating=true},modifier=Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("vault_dashboard_add"),
                    shape=CircleShape,containerColor=if(ready)VaultGold else MaterialTheme.colorScheme.surfaceVariant,contentColor=VaultDeep) {
                    Icon(Icons.Rounded.Add,label("إضافة سجل","Add record"))
                }
                if(creating) AlertDialog(onDismissRequest={creating=false},title={Text(label("إضافة سجل","Add record"))},
                    text={LazyColumn(Modifier.heightIn(max=340.dp)) {
                        items(VaultTemplate.entries){kind->TextButton(onClick={creating=false;add(kind)},modifier=Modifier.fillMaxWidth()) {
                            Icon(kind.symbol(),null);Spacer(Modifier.width(10.dp));Text(template(kind),Modifier.weight(1f))
                        }}
                    }},confirmButton={TextButton(onClick={creating=false}){Text(label("إلغاء","Cancel"))}})
            }
        }
        if(!screenshot) NavigationBar(containerColor=if(premiumDark())Color(0xFF10273A) else MaterialTheme.colorScheme.surface,
            windowInsets=WindowInsets(0,0,0,0)){
            val entryColors=NavigationBarItemDefaults.colors(
                indicatorColor=if(premiumDark())Color(0xFF3B382F)else Color(0xFFF7E6C3),
                selectedIconColor=premiumAccent(),selectedTextColor=premiumInk())
            NavigationBarItem(selected=!trash,onClick={trash=false;filter=null},
                icon={Icon(Icons.Rounded.Home,null)},label={Text(label("الرئيسية","Home"))},colors=entryColors)
            NavigationBarItem(selected=false,onClick=settings,
                icon={Icon(Icons.Rounded.Shield,null)},label={Text(label("الأمان","Security"))},colors=entryColors)
            NavigationBarItem(selected=trash,onClick={trash=true;filter=null},
                icon={Icon(Icons.Rounded.Delete,null)},label={Text(label("المهملات","Trash"))},colors=entryColors)
        }
    }
}

@Composable private fun DashboardTile(title:String, count:String, icon:ImageVector, modifier:Modifier, selected:Boolean, onClick:()->Unit) {
    PremiumPanel(modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick=onClick),highlight=selected,padding=9.dp) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            VaultArtworkBadge(null,icon)
            Column(Modifier.weight(1f)) {
                Text(title,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,color=premiumInk())
                Text(count,color=premiumMuted(),style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable private fun VaultQuickAction(icon:ImageVector,title:String,modifier:Modifier,enabled:Boolean,action:()->Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled=enabled,onClick=action).heightIn(min=52.dp).padding(4.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)) {
        Icon(icon,null,tint=premiumAccent())
        Text(title,color=premiumInk(),style=MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun VaultDashboardRecord(record:JSONObject,label:(String,String)->String,type:String, openEnabled:Boolean,
    ready:Boolean,open:()->Unit,attach:()->Unit,delete:()->Unit,trash:Boolean,screenshot:Boolean) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val art=remember(record){record.vaultArtwork()}
    val color=remember(record){ runCatching{Color(android.graphics.Color.parseColor(record.optString("color","#D4AF65")))}.getOrDefault(VaultGold) }
    PremiumPanel(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(enabled=openEnabled,onClick=open),padding=8.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min=46.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            VaultArtworkBadge(art,record.vaultType().symbol(),legacy=record.optString("icon"))
            Column(Modifier.weight(1f)) {
                Text(record.optString("title"),color=premiumInk(),fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                val category=record.optString("category").ifBlank { type }
                Text(category,color=premiumMuted(),style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Box(Modifier.size(7.dp).background(color,CircleShape))
            if(screenshot) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=premiumMuted())
            else Box {
                IconButton(enabled=ready,onClick={menu=true}){Icon(Icons.Rounded.MoreVert,label("خيارات السجل","Record actions"))}
                DropdownMenu(menu,{menu=false}) {
                    if(!trash) {
                        DropdownMenuItem(text={Text(label("فتح","Open"))},onClick={menu=false;open()})
                        DropdownMenuItem(text={Text(label("إضافة مرفق","Add attachment"))},onClick={menu=false;attach()})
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
    VaultTemplate.IDENTITY->l("الهويات","Identities")
    VaultTemplate.NOTE->l("ملاحظات سرية","Secure notes")
    VaultTemplate.CODE->l("أكواد","Codes")
    VaultTemplate.CUSTOM->l("مخصص","Custom")
}
