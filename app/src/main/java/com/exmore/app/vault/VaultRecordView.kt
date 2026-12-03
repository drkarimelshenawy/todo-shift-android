package com.exmore.app.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** Read-only contents. Navigation, Edit and the overflow menu are owned by the parent header. */
@Composable internal fun VaultStructuredRecordView(
    record: JSONObject,l:(String,String)->String,onCopy:(String,Boolean)->Unit,modifier:Modifier=Modifier
) {
    val kind=record.vaultFinalType()
    val wallet=kind==VaultTemplate.WALLET
    val bankCard=kind==VaultTemplate.CARD
    val data=remember(record,kind,l){
        val rowData=vaultReadData(record,kind,l)
        if(!bankCard) rowData else buildList {
            addAll(rowData.takeWhile{it.id=="title"})
            val bank=VaultBankArtwork.resolve(record)
            val bankName=bank?.let{l(it.arabic,it.english)}?:legacyBankName(record)
            if(bankName.isNotBlank())add(VaultReadField("bank",l("البنك","Bank"),bankName,false,VaultReadIcon.BANK))
            val cardType=cardTypeLabel(record,l)
            if(cardType.isNotBlank())add(VaultReadField("card_type",l("نوع البطاقة","Card type"),cardType,false,VaultReadIcon.LAYERS))
            addAll(rowData.filterNot{it.id=="title"})
        }
    }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=14.dp,end=14.dp,top=9.dp,bottom=22.dp)
        .testTag(when { wallet->"vault_view_wallet";bankCard->"vault_view_card";else->"vault_view_account" }),
        verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(bankCard){
            val lastFour=remember(record,data){vaultReadCardLastFour(data.firstOrNull{it.id=="card_number"}?.value.orEmpty())}
            val expiry=remember(record,data){cardPreviewExpiry(data.firstOrNull{it.id=="card_expiry"}?.value.orEmpty())}
            VaultReadBankCard(record,lastFour,expiry,l)
        }else{
            VaultReadServiceBanner(record,wallet,l)
        }
        Spacer(Modifier.height(3.dp))
        data.forEach { field->key(field.id) { VaultReadRow(field,l,onCopy) } }
    }
}

@Composable private fun VaultReadServiceBanner(record:JSONObject,wallet:Boolean,l:(String,String)->String) {
    val artwork=record.vaultArtwork()
    val dark=premiumDark()
    val shape=RoundedCornerShape(21.dp)
    val typeIcon=if(wallet)Icons.Rounded.AccountBalanceWallet else Icons.Rounded.Person
    val waterMark=if(wallet)Icons.Rounded.Contactless else Icons.Rounded.AlternateEmail
    val base=if(dark)Color(0xFF0E2D45)else Color(0xFFEAF3FC)
    val vendorAccent=if(wallet)artwork?.let{Color(it.tint)}?:Color(0xFF476694)else VaultGold
    val polished=Brush.linearGradient(listOf(base,vendorAccent.copy(alpha=if(dark).17f else .11f),base))
    Box(Modifier.fillMaxWidth().clip(shape).background(if(dark)Color(0xFF091A2A)else Color(0xFFFCFDFF))
        .background(polished).border(1.dp,premiumAccent().copy(alpha=.81f),shape)
        .testTag(if(wallet)"vault_view_wallet_preview" else "vault_view_account_preview")) {
        Icon(waterMark,null,Modifier.align(Alignment.BottomStart).offset(x=(-8).dp,y=22.dp).size(132.dp),
            tint=premiumAccent().copy(alpha=.13f))
        Row(Modifier.fillMaxWidth().heightIn(min=128.dp).padding(horizontal=15.dp,vertical=18.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Box(Modifier.size(72.dp).clip(CircleShape).background(
                Brush.radialGradient(listOf(vendorAccent.copy(alpha=.53f),vendorAccent.copy(alpha=.17f),Color.Transparent)))
                .border(1.dp,vendorAccent.copy(alpha=.80f),CircleShape),contentAlignment=Alignment.Center) {
                VaultArtworkBadge(artwork,typeIcon,Modifier.scale(1.22f))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Text(record.optString("title").takeIf{it.isNotBlank()}?:if(wallet)l("محفظة","Wallet")else l("حساب","Account"),
                    style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=premiumInk(),maxLines=2,overflow=TextOverflow.Ellipsis)
                Row(Modifier.clip(RoundedCornerShape(50)).border(1.dp,premiumAccent().copy(alpha=.65f),RoundedCornerShape(50))
                    .padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    Icon(typeIcon,null,Modifier.size(15.dp),tint=premiumAccent())
                    Text(if(wallet)l("المحافظ الإلكترونية","Payment wallets")else l("الحسابات","Accounts"),
                        color=premiumAccent(),style=MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable private fun VaultReadBankCard(record:JSONObject,lastFour:String,expiry:String,l:(String,String)->String) {
    val bank=VaultBankArtwork.resolve(record)
    val type=cardTypeLabel(record,l)
    val name=record.optString("title").trim().ifBlank{l("بطاقة بنكية","Bank card")}
    val bankName=bank?.let{l(it.arabic,it.english)}?:legacyBankName(record)
    val outline=RoundedCornerShape(23.dp)
    val (start,end)=readCardPalette(record.optString("cardPalette"))
    val style=record.optString("cardStyle")
    val fill=when(style){
        "WAVE"->Brush.horizontalGradient(listOf(end,start,end))
        "MINIMAL"->Brush.verticalGradient(listOf(end,end))
        else->Brush.linearGradient(listOf(start,end))
    }
    PremiumPanel(Modifier.fillMaxWidth(),highlight=true,padding=9.dp) {
        Column(Modifier.fillMaxWidth().clip(outline).background(fill)
            .drawBehind {
                if(style!="MINIMAL"){
                    val path=Path().apply{
                        moveTo(-size.width*.10f,size.height*.96f)
                        cubicTo(size.width*.22f,size.height*1.1f,size.width*.55f,size.height*.30f,size.width*1.1f,size.height*.56f)
                    }
                    drawPath(path,VaultGold.copy(alpha=.13f),style=Stroke((if(style=="WAVE")29 else 18).dp.toPx()))
                    drawPath(path,Brush.horizontalGradient(listOf(VaultGold.copy(alpha=.03f),VaultGold.copy(alpha=.62f),VaultGold.copy(alpha=.21f))),
                        style=Stroke(1.6.dp.toPx()))
                }
            }.border(1.4.dp,VaultGold.copy(alpha=.88f),outline).padding(15.dp)
            .testTag("vault_view_card_preview"),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)){
                VaultBankIcon(bank)
                Column(Modifier.weight(1f)){
                    Text(name,color=VaultGold,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(bankName.isNotBlank())Text(bankName,color=Color.White,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.Contactless,null,tint=VaultGold)
            }
            ReadCardChip()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f)) {
                    if(type.isNotBlank())Text(type,color=Color(0xFFFFEBB5),style=MaterialTheme.typography.labelMedium)
                    // Never feed a raw PAN to the preview, also after the user reveals the details row.
                    Text("••••  ${lastFour}",color=Color.White,style=MaterialTheme.typography.titleLarge.copy(textDirection=TextDirection.Ltr),
                        fontWeight=FontWeight.Black,modifier=Modifier.testTag("vault_view_card_last_four"))
                }
                if(expiry.isNotBlank()) Column{
                    Text(l("تاريخ الانتهاء","Expires"),color=Color(0xFFFFEBB5),style=MaterialTheme.typography.labelSmall)
                    Text(expiry,color=Color.White,style=MaterialTheme.typography.titleMedium.copy(textDirection=TextDirection.Ltr),
                        fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}

@Composable private fun ReadCardChip() {
    Canvas(Modifier.size(35.dp,26.dp)){
        val w=size.width
        val h=size.height
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFFFEBB9),VaultGold,Color(0xFF9C713C))),
            cornerRadius=CornerRadius(4.dp.toPx()))
        drawLine(Color(0xFF8F6632),Offset(0f,h*.35f),Offset(w,h*.35f),1.dp.toPx())
        drawLine(Color(0xFF8F6632),Offset(0f,h*.65f),Offset(w,h*.65f),1.dp.toPx())
        drawRoundRect(Color(0xFF8F6632),Offset(w*.34f,h*.14f),Size(w*.32f,h*.72f),CornerRadius(3.dp.toPx()),style=Stroke(1.dp.toPx()))
    }
}

@Composable private fun VaultReadRow(field:VaultReadField,l:(String,String)->String,onCopy:(String,Boolean)->Unit) {
    var reveal by remember(field){mutableStateOf(false)}
    val rowShape=RoundedCornerShape(16.dp)
    val rowFill=Brush.verticalGradient(if(premiumDark())listOf(Color(0xFF143750),Color(0xFF092336))
        else listOf(Color(0xFFFFFFFF),Color(0xFFECF4FC)))
    Row(Modifier.fillMaxWidth().heightIn(min=61.dp).clip(rowShape).background(rowFill)
        .border(1.dp,if(premiumDark())Color(0xFF3B6886)else Color(0xFFD0DFEB),rowShape)
        .padding(start=9.dp,end=3.dp,top=3.dp,bottom=3.dp).testTag("vault_view_field_${field.id}"),
        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp))
            .background(if(premiumDark())Color(0xFF1D425B)else Color(0xFFDFEAF5)),contentAlignment=Alignment.Center){
            Icon(readIcon(field.icon),null,Modifier.size(19.dp),tint=premiumAccent())
        }
        Column(Modifier.weight(1f).padding(vertical=5.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text(field.title,color=premiumMuted(),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Medium)
            Text(field.display(reveal),color=premiumInk(),fontWeight=FontWeight.SemiBold,
                style=MaterialTheme.typography.bodyMedium.copy(textDirection=
                    if(field.icon in listOf(VaultReadIcon.PHONE,VaultReadIcon.LINK,VaultReadIcon.MAIL,VaultReadIcon.DATE)||field.id=="card_number")
                        TextDirection.ContentOrLtr else TextDirection.Content),softWrap=true)
        }
        if(field.sensitive) VaultReadButton(if(reveal)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            if(reveal)l("إخفاء ${field.title}","Hide ${field.title}")else l("إظهار ${field.title}","Show ${field.title}"),
            "vault_view_reveal_${field.id}"){reveal=!reveal}
        VaultReadButton(Icons.Rounded.ContentCopy,l("نسخ ${field.title}","Copy ${field.title}"),
            "vault_view_copy_${field.id}"){onCopy(field.value,field.sensitive)}
    }
}

@Composable private fun VaultReadButton(icon:ImageVector,label:String,tag:String,action:()->Unit){
    IconButton(onClick=action,modifier=Modifier.size(46.dp).testTag(tag)){
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
            .background(if(premiumDark())Color(0xFF14364E)else Color(0xFFF0F6FB))
            .border(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.78f),RoundedCornerShape(10.dp)),
            contentAlignment=Alignment.Center){
            Icon(icon,label,Modifier.size(19.dp),tint=premiumAccent())
        }
    }
}

private fun readIcon(icon:VaultReadIcon)=when(icon){
    VaultReadIcon.PERSON->Icons.Rounded.Person
    VaultReadIcon.LOCK->Icons.Rounded.Lock
    VaultReadIcon.NOTE->Icons.Rounded.Description
    VaultReadIcon.MAIL->Icons.Rounded.MailOutline
    VaultReadIcon.LINK->Icons.Rounded.Link
    VaultReadIcon.PHONE->Icons.Rounded.PhoneAndroid
    VaultReadIcon.LAYERS->Icons.Rounded.Layers
    VaultReadIcon.BANK->Icons.Rounded.AccountBalance
    VaultReadIcon.CARD->Icons.Rounded.CreditCard
    VaultReadIcon.DATE->Icons.Rounded.CalendarToday
    VaultReadIcon.SHIELD->Icons.Rounded.Shield
    VaultReadIcon.STORE->Icons.Rounded.Storefront
}

private fun cardTypeLabel(record:JSONObject,l:(String,String)->String):String {
    val key=if(record.has("cardKind"))record.optString("cardKind")else record.optString("artwork")
    return when(key){
        "CREDIT"->l("ائتمان","Credit")
        "DEBIT"->l("خصم مباشر","Debit")
        "PREPAID"->l("مدفوعة مقدمًا","Prepaid")
        else->""
    }
}
private fun legacyBankName(record:JSONObject):String {
    if(record.has("bankArtwork"))return ""
    val raw=record.optJSONArray("fields")
    return (0 until (raw?.length()?:0)).mapNotNull{raw?.optJSONObject(it)}
        .firstOrNull{it.optString("name").trim().equals("bank",true)||it.optString("name").trim()=="البنك"}
        ?.optString("value").orEmpty()
}
private fun cardPreviewExpiry(value:String):String=value.trim().takeIf {
    it.matches(Regex("(?:0?[1-9]|1[0-2])\\s*[/.-]\\s*[0-9]{2,4}"))
}.orEmpty()

private fun readCardPalette(value:String):Pair<Color,Color> = when(value) {
    "GOLD"->Color(0xFF76521A) to Color(0xFF2F2317)
    "PLUM"->Color(0xFF613C75) to Color(0xFF271635)
    "EMERALD"->Color(0xFF1C665B) to Color(0xFF122C35)
    "GRAPHITE"->Color(0xFF474E5F) to Color(0xFF191F29)
    "RUBY"->Color(0xFF802F44) to Color(0xFF381724)
    else->Color(0xFF2D577C) to Color(0xFF071728)
}
