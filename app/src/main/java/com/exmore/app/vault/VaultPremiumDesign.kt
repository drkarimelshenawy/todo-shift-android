package com.exmore.app.vault

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.exmore.app.R
import com.exmore.app.v11.NeoInterfaceTheme
import com.exmore.app.v11.ui.LocalNeoAppearance

internal val VaultGold=Color(0xFFF2C66C)
internal val VaultNavy=Color(0xFF071F45)
internal val VaultDeep=Color(0xFF051422)
@Composable internal fun premiumDark()=MaterialTheme.colorScheme.background.luminance()<.25f
@Composable internal fun customIdentity()=LocalNeoAppearance.current.interfaceTheme!=NeoInterfaceTheme.LEGACY
@Composable internal fun premiumAccent()=if(customIdentity())MaterialTheme.colorScheme.primary else if(premiumDark())VaultGold else Color(0xFF946516)
@Composable internal fun premiumInk()=if(customIdentity())MaterialTheme.colorScheme.onSurface else if(premiumDark())Color(0xFFF4F6FA) else VaultNavy
@Composable internal fun premiumMuted()=if(customIdentity())MaterialTheme.colorScheme.onSurfaceVariant else if(premiumDark())Color(0xFFBCC9D6) else Color(0xFF596575)
@Composable internal fun premiumBackdrop()=Brush.verticalGradient(if(customIdentity())listOf(MaterialTheme.colorScheme.surface,MaterialTheme.colorScheme.background) else if(premiumDark())listOf(Color(0xFF10283F),VaultDeep,Color(0xFF081D30))else listOf(Color(0xFFF8FAFD),Color(0xFFE6EDF7),Color(0xFFF6F8FC)))
@Composable internal fun Modifier.premiumSurface():Modifier {
    val dark=premiumDark()
    val backdrop=premiumBackdrop()
    if(customIdentity()) return background(backdrop)
    return background(backdrop).drawBehind {
        val w=size.width
        val h=size.height
        repeat(3){ index->
            val y=h*(.22f+index*.07f)
            val curve=Path().apply {
                moveTo(-w*.18f,y)
                cubicTo(w*.17f,y-h*.21f,w*.61f,y+h*.13f,w*1.18f,y-h*.22f)
            }
            drawPath(curve,Brush.horizontalGradient(listOf(Color.Transparent,VaultGold.copy(alpha=if(index==0) .46f else .10f),Color.Transparent)),
                style=Stroke((if(index==0) 1.3.dp else if(dark) 9.dp else 14.dp).toPx()))
        }
    }
}
@Composable internal fun PremiumPanel(modifier:Modifier=Modifier,highlight:Boolean=false,padding:Dp=12.dp,content:@Composable ColumnScope.()->Unit){
    val dark=premiumDark()
    val shape=RoundedCornerShape(18.dp)
    val c=MaterialTheme.colorScheme
    val custom=customIdentity()
    val colors=if(custom)listOf(if(highlight)c.primaryContainer else c.surfaceContainerHigh,c.surface) else if(dark){
        if(highlight)listOf(Color(0xFF3C3829),Color(0xFF102639))else listOf(Color(0xFF19354C),Color(0xFF0B1E30))
    }else if(highlight)listOf(Color(0xFFFFF8E9),Color(0xFFF2E6CC))else listOf(Color.White,Color(0xFFF5F7FC))
    val edge=if(highlight)premiumAccent()else if(custom)c.outlineVariant else if(dark)Color(0xFF385871)else Color.White
    Column(modifier.shadow(if(dark)2.dp else 5.dp,shape).clip(shape).background(Brush.verticalGradient(colors)).border(1.dp,edge,shape).padding(padding),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
}
@Composable internal fun PremiumHero(title:String,subtitle:String,vault:Boolean=true,compact:Boolean=false,modifier:Modifier=Modifier,artHeight:Dp=118.dp){
    if(compact){
        Row(modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Column(Modifier.weight(1f)){
                Text(title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=premiumInk())
                Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=premiumMuted())
            }
            Image(painterResource(if(vault)R.drawable.exmore_vault_hero else R.drawable.exmore_security_shield),null,Modifier.size(if(vault)88.dp else 82.dp))
        }
    }else Column(modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
        Image(painterResource(if(vault)R.drawable.exmore_vault_hero else R.drawable.exmore_security_shield),null,Modifier.size(artHeight))
        Text(title,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=premiumInk(),textAlign=TextAlign.Center)
        Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=premiumMuted(),textAlign=TextAlign.Center)
    }
}
@Composable internal fun PremiumStepper(labels:List<String>,step:Int){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        labels.forEachIndexed{index,label->
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
                    Box(Modifier.fillMaxWidth().height(1.dp).background(if(index<=step)premiumAccent()else MaterialTheme.colorScheme.outlineVariant))
                    Box(Modifier.size(30.dp).clip(CircleShape).background(if(index<=step)Brush.linearGradient(listOf(Color(0xFFFFE3A0),Color(0xFFD6A443)))else Brush.linearGradient(listOf(Color(0xFF26445B),Color(0xFF102539)))).border(1.dp,if(index<=step)VaultGold else Color(0xFF70889B),CircleShape),contentAlignment=Alignment.Center){
                        Text((index+1).toString(),color=if(index<=step)VaultDeep else Color.White,fontWeight=FontWeight.Bold)
                    }
                }
                Text(label,style=MaterialTheme.typography.labelSmall,textAlign=TextAlign.Center,color=if(index==step)premiumAccent()else premiumMuted())
            }
        }
    }
}
@Composable internal fun PremiumActionRow(title:String,subtitle:String,icon:ImageVector,modifier:Modifier=Modifier,highlight:Boolean=false,enabled:Boolean=true,onClick:(()->Unit)?=null,checked:Boolean?=null,onCheckedChange:((Boolean)->Unit)?=null){
    PremiumPanel(modifier.fillMaxWidth(),highlight,padding=8.dp){
        val action=if(onClick!=null)Modifier.clickable(enabled=enabled,onClick=onClick)else Modifier
        Row(Modifier.fillMaxWidth().then(action).heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(if(customIdentity())MaterialTheme.colorScheme.secondaryContainer else if(premiumDark())Color(0xFF23394D)else Color(0xFFF5EBD8)),contentAlignment=Alignment.Center){
                Icon(icon,null,Modifier.size(21.dp),tint=premiumAccent())
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(title,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleSmall,color=premiumInk())
                if(subtitle.isNotEmpty())Text(subtitle,style=MaterialTheme.typography.bodySmall,color=premiumMuted())
            }
            if(checked!=null&&onCheckedChange!=null)Switch(checked,onCheckedChange,enabled=enabled,colors=SwitchDefaults.colors(checkedTrackColor=premiumAccent(),checkedThumbColor=Color.White))
            else if(onClick!=null)Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=premiumMuted())
        }
    }
}
@Composable internal fun PremiumGoldButton(text:String,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true){
    val shape=RoundedCornerShape(15.dp)
    if(customIdentity()) {
        Button(onClick=onClick, modifier=modifier.heightIn(min=50.dp),enabled=enabled,shape=shape) { Text(text,fontWeight=FontWeight.Bold) }
        return
    }
    Box(modifier.heightIn(min=50.dp).clip(shape).background(Brush.verticalGradient(if(enabled)listOf(Color(0xFFFFE4A3),Color(0xFFD9A43D))else listOf(Color(0xFF66717B),Color(0xFF465360)))).border(1.dp,if(enabled)Color(0xFFFFDB83)else Color(0xFF677481),shape).clickable(enabled=enabled,role=Role.Button,onClick=onClick).padding(12.dp),contentAlignment=Alignment.Center){
        Text(text,fontWeight=FontWeight.Bold,color=if(enabled)VaultDeep else Color.White,textAlign=TextAlign.Center)
    }
}
