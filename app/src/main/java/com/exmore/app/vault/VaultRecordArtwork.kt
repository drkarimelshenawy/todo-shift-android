package com.exmore.app.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.exmore.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal enum class VaultArtwork(val label: String, val ar: String, val tint: Long, val mark: String = "") {
    GMAIL("Gmail","Gmail",0xFFDA3E35),
    OUTLOOK("Outlook","Outlook",0xFF087CCD,"O"),
    YAHOO("Yahoo Mail","Yahoo Mail",0xFF681BC9,"Y!"),
    ICLOUD("iCloud Mail","iCloud Mail",0xFF2186C3),
    PROTON("Proton Mail","Proton Mail",0xFF6254D9,"P"),
    EMAIL("Other email","بريد إلكتروني آخر",0xFF476D98),
    FACEBOOK("Facebook","Facebook",0xFF1862D6,"f"),
    X("X / Twitter","X / Twitter",0xFF121820,"𝕏"),
    TIKTOK("TikTok","TikTok",0xFF18232D),
    INSTAGRAM("Instagram","Instagram",0xFFAC2780),
    WHATSAPP("WhatsApp","WhatsApp",0xFF08795E),
    TELEGRAM("Telegram","Telegram",0xFF187DA8),
    LINKEDIN("LinkedIn","LinkedIn",0xFF0969A2,"in"),
    CREDIT("Credit card","بطاقة ائتمان",0xFF98713C),
    DEBIT("Debit card","بطاقة خصم مباشر",0xFF227F87),
    INSTAPAY("InstaPay","إنستا باي",0xFF552194,"IP"),
    VODAFONE("Vodafone Cash","فودافون كاش",0xFFD01E2C,"V"),
    ETISALAT("e& Cash","اتصالات كاش",0xFFCF273C,"e&"),
    ORANGE("Orange Cash","أورنج كاش",0xFFAD4800),
    WE("WE Pay","WE Pay",0xFF67158F,"WE"),
    WALLET("Other wallet","محفظة أخرى",0xFF375692);

    val isWallet get() = ordinal >= INSTAPAY.ordinal

    companion object {
        fun select(id:String) = entries.firstOrNull { it.name == id }
        fun choices(type: VaultTemplate) = when(type) {
            VaultTemplate.ACCOUNT, VaultTemplate.PASSWORD -> entries.filter { it != CREDIT && it != DEBIT }
            VaultTemplate.CARD -> listOf(CREDIT, DEBIT)
            VaultTemplate.WALLET -> entries.filter { it.isWallet }
            else -> emptyList()
        }
    }
}

internal fun JSONObject.vaultType() = runCatching { VaultTemplate.valueOf(optString("type")) }.getOrDefault(VaultTemplate.CUSTOM)

internal fun JSONObject.vaultFinalType():VaultTemplate = vaultType().let { stored ->
    if (stored == VaultTemplate.CARD && VaultArtwork.select(optString("artwork"))?.isWallet == true) VaultTemplate.WALLET else stored
}

internal fun JSONObject.vaultArtwork():VaultArtwork? {
    val type = vaultFinalType()
    val choices = VaultArtwork.choices(type)
    if (has("artwork")) return VaultArtwork.select(optString("artwork"))?.takeIf { it in choices }
    if (type != VaultTemplate.ACCOUNT && type != VaultTemplate.PASSWORD) return null
    // Match display metadata only. Never inspect a stored email, password or card number.
    val title = optString("title").trim().lowercase(java.util.Locale.ROOT)
    return choices.firstOrNull { art ->
        val names = when(art) {
            VaultArtwork.GMAIL -> listOf("gmail","google","جيميل","جوجل")
            VaultArtwork.X -> listOf("twitter","تويتر","x")
            VaultArtwork.FACEBOOK -> listOf("facebook","فيسبوك")
            VaultArtwork.TIKTOK -> listOf("tiktok","تيك توك","تيكتوك")
            else -> listOf(art.label.lowercase(java.util.Locale.ROOT),art.ar.lowercase(java.util.Locale.ROOT))
        }
        names.any { name -> title == name || (name.length > 1 && title.startsWith("$name ")) ||
            title.startsWith("حساب $name") || title == "$name account" }
    }
}

internal fun VaultTemplate.symbol():ImageVector = when(this) {
    VaultTemplate.PASSWORD -> Icons.Rounded.Key
    VaultTemplate.ACCOUNT -> Icons.Rounded.AccountCircle
    VaultTemplate.CARD -> Icons.Rounded.CreditCard
    VaultTemplate.WALLET -> Icons.Rounded.AccountBalanceWallet
    VaultTemplate.NOTE -> Icons.Rounded.EditNote
    VaultTemplate.IDENTITY -> Icons.Rounded.Badge
    VaultTemplate.CODE -> Icons.Rounded.QrCode
    VaultTemplate.CUSTOM -> Icons.Rounded.Folder
}

@Composable internal fun VaultArtworkBadge(art:VaultArtwork?, fallback:ImageVector, modifier:Modifier=Modifier, legacy:String="") {
    val bg = Color(art?.tint ?: if(premiumDark()) 0xFF243F55 else 0xFFF5E6C5)
    Box(modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(bg),contentAlignment=Alignment.Center) {
        when(art) {
            VaultArtwork.GMAIL -> Canvas(Modifier.size(42.dp).background(Color(0xFFFFF7F4)).padding(8.dp)) {
                val w=size.width; val h=size.height; val t=3.5.dp.toPx()
                listOf(
                    Triple(Color(0xFF4285F4), Offset(.12f*w,.88f*h), Offset(.12f*w,.25f*h)),
                    Triple(Color(0xFF34A853), Offset(.88f*w,.88f*h), Offset(.88f*w,.25f*h)),
                    Triple(Color(0xFFEA4335), Offset(.12f*w,.25f*h), Offset(.5f*w,.55f*h)),
                    Triple(Color(0xFFFBBC04), Offset(.5f*w,.55f*h), Offset(.88f*w,.25f*h))
                ).forEach { (c,a,b) -> drawLine(c,a,b,t,StrokeCap.Round) }
            }
            VaultArtwork.TIKTOK -> Box(contentAlignment=Alignment.Center) {
                Image(painterResource(R.drawable.vault_brand_tiktok),null,Modifier.size(23.dp))
            }
            VaultArtwork.CREDIT, VaultArtwork.DEBIT -> Canvas(Modifier.size(34.dp,24.dp)) {
                val w=size.width; val h=size.height
                val colors=if(art==VaultArtwork.CREDIT) listOf(Color(0xFFFFE4A5),Color(0xFFCF9E47)) else listOf(Color(0xFFAFF1F0),Color(0xFF50AFC0))
                drawRoundRect(Brush.horizontalGradient(colors),cornerRadius=CornerRadius(3.dp.toPx()))
                drawRoundRect(bg.copy(alpha=.75f),Offset(w*.14f,h*.26f), Size(w*.22f,h*.22f),CornerRadius(1.dp.toPx()))
                drawLine(bg,Offset(w*.14f,h*.72f),Offset(w*.55f,h*.72f),2.dp.toPx(),StrokeCap.Round)
                drawCircle(bg,h*.10f,Offset(w*.80f,h*.70f))
            }
            VaultArtwork.INSTAGRAM -> Image(painterResource(R.drawable.vault_brand_instagram),null,Modifier.size(23.dp))
            VaultArtwork.WHATSAPP -> Image(painterResource(R.drawable.vault_brand_whatsapp),null,Modifier.size(23.dp))
            VaultArtwork.TELEGRAM -> Image(painterResource(R.drawable.vault_brand_telegram),null,Modifier.size(23.dp))
            VaultArtwork.ICLOUD -> Image(painterResource(R.drawable.vault_brand_icloud),null,Modifier.size(23.dp))
            VaultArtwork.FACEBOOK -> Image(painterResource(R.drawable.vault_brand_facebook),null,Modifier.size(23.dp))
            VaultArtwork.X -> Image(painterResource(R.drawable.vault_brand_x),null,Modifier.size(23.dp))
            VaultArtwork.PROTON -> Image(painterResource(R.drawable.vault_brand_protonmail),null,Modifier.size(23.dp))
            VaultArtwork.VODAFONE -> Image(painterResource(R.drawable.vault_brand_vodafone),null,Modifier.size(23.dp))
            VaultArtwork.ORANGE -> Image(painterResource(R.drawable.vault_brand_orange),null,Modifier.size(23.dp))
            VaultArtwork.EMAIL -> Icon(Icons.Rounded.Email,null,Modifier.size(23.dp),tint=Color.White)
            VaultArtwork.WALLET -> Icon(Icons.Rounded.AccountBalanceWallet,null,Modifier.size(23.dp),tint=Color.White)
            null -> if(legacy in listOf("🔒","🔑","💳","📄","📝")) Text(legacy) else Icon(fallback,null,Modifier.size(23.dp),tint=premiumAccent())
            else -> Text(art.mark,color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Black)
        }
    }
}

@Composable internal fun VaultCredentialGlyph(kind:VaultCredential,tint:Color,modifier:Modifier=Modifier) {
    if(kind==VaultCredential.PASSWORD) {
        Icon(Icons.Rounded.Password,null,modifier,tint=tint)
        return
    }
    Canvas(modifier) {
        val gap = size.minDimension * .29f
        val grid = List(9) { i -> center + Offset((i%3-1)*gap,(i/3-1)*gap) }
        if(kind==VaultCredential.PATTERN) {
            listOf(6,4,2,5).zipWithNext().forEach { (a,b) ->
                drawLine(tint,grid[a],grid[b],strokeWidth=1.5.dp.toPx(),cap=StrokeCap.Round)
            }
        }
        grid.forEach { drawCircle(tint,size.minDimension*.075f,it) }
    }
}

@Composable internal fun VaultMethodTiles(kind:VaultCredential,enabled:Boolean,l:(String,String)->String,change:(VaultCredential)->Unit){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            listOf(VaultCredential.PIN,VaultCredential.PATTERN,VaultCredential.PASSWORD).forEach{k->
                val selected=kind==k
                val shape=RoundedCornerShape(14.dp)
                Column(Modifier.weight(1f).heightIn(min=97.dp).clip(shape).background(Brush.verticalGradient(if(selected)listOf(Color(0xFF8F7041),Color(0xFF213040))else if(premiumDark())listOf(Color(0xFF234963),Color(0xFF10283C))else listOf(Color.White,Color(0xFFE8EEF6)))).border(if(selected)2.dp else 1.dp,if(selected)VaultGold else MaterialTheme.colorScheme.outlineVariant,shape).clickable(enabled=enabled){change(k)}.testTag("vault_kind_${k.name}").padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically)){
                    VaultCredentialGlyph(k,if(selected)VaultGold else premiumAccent(),Modifier.size(24.dp))
                    Text(when(k){VaultCredential.PIN->"PIN";VaultCredential.PATTERN->l("النمط","Pattern");VaultCredential.PASSWORD->l("كلمة مرور","Password")},style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,color=if(selected)Color.White else premiumInk())
                    Text(when(k){VaultCredential.PIN->l("رقم سري","Numeric");VaultCredential.PATTERN->l("4 نقاط فأكثر","4+ dots");VaultCredential.PASSWORD->l("12 حرفًا فأكثر","12+ chars")},style=MaterialTheme.typography.labelSmall,textAlign=TextAlign.Center,color=if(selected)Color(0xFFF8E5BA)else premiumMuted())
                    RadioButton(selected,onClick=null,colors=RadioButtonDefaults.colors(selectedColor=VaultGold,unselectedColor=premiumMuted()))
                }
            }
        }
    }
