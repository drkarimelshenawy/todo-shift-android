package com.exmore.app.vault

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun VaultDocumentReadBody(
    record: JSONObject, l: (String, String) -> String, onCopy: (String, Boolean) -> Unit, modifier: Modifier = Modifier,
) {
    val notes = remember(record) { VaultFinalRecordFields(record,VaultTemplate.IDENTITY).value(VaultFinalRole.NOTES) }
    val attachments = remember(record) {
        val list = record.optJSONArray("attachments")
        List(list?.length() ?: 0) { index -> list?.optJSONObject(index) }.filterNotNull()
    }
    val title=record.optString("title")
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=14.dp,vertical=8.dp)
        .testTag("vault_document_read_body"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        PremiumPanel(Modifier.fillMaxWidth(),highlight=true,padding=12.dp) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Rounded.FolderOpen,null,Modifier.size(32.dp),tint=premiumAccent())
                Column(Modifier.weight(1f)) {
                    Text(l("الهوية أو المستند","Identity or document"),style=MaterialTheme.typography.labelMedium,color=premiumAccent())
                    Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=premiumInk())
                }
                if(title.isNotBlank()) IconButton(onClick={onCopy(title,false)},modifier=Modifier.testTag("vault_document_copy_title")){
                    Icon(Icons.Rounded.ContentCopy,l("نسخ اسم المستند","Copy document name"),tint=premiumAccent())
                }
            }
        }
        VaultReadAttachmentGallery(attachments,l)
        if (notes.isNotBlank()) PremiumPanel(Modifier.fillMaxWidth(),padding=12.dp) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(l("ملاحظات","Notes"),Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,
                    fontWeight=FontWeight.Bold,color=premiumAccent())
                IconButton(onClick={onCopy(notes,false)},modifier=Modifier.testTag("vault_document_copy_notes")) {
                    Icon(Icons.Rounded.ContentCopy,l("نسخ الملاحظات","Copy notes"),tint=premiumAccent())
                }
            }
            Text(notes,style=MaterialTheme.typography.bodyLarge,color=premiumInk())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultReadAttachmentGallery(
    attachments: List<JSONObject>, l: (String,String)->String, modifier: Modifier=Modifier,
) {
    var activeIndex by remember(attachments) { mutableIntStateOf(-1) }
    PremiumPanel(modifier.fillMaxWidth().testTag("vault_read_attachment_gallery"),padding=12.dp) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.AttachFile,null,Modifier.size(21.dp),tint=premiumAccent())
            Text(l("المرفقات","Attachments"),Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,
                fontWeight=FontWeight.Bold,color=premiumInk())
            Text(attachments.size.toString(),style=MaterialTheme.typography.labelMedium,color=premiumMuted())
        }
        if(attachments.isEmpty()){
            Text(l("لا توجد مرفقات","No attachments"),style=MaterialTheme.typography.bodyMedium,color=premiumMuted())
        }else{
            FlowRow(
                modifier=Modifier.fillMaxWidth(),
                horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEachIndexed { index, file ->
                    key(index, file.optString("id")) {
                        VaultReadAttachmentTile(file,index,l){activeIndex=index}
                    }
                }
            }
        }
    }
    if(activeIndex in attachments.indices)
        VaultReadAttachmentDialog(attachments,activeIndex,l){activeIndex=-1}
}

@Composable
private fun VaultReadAttachmentTile(file:JSONObject,index:Int,l:(String,String)->String,onOpen:()->Unit) {
    val name=file.optString("name").ifBlank{l("مرفق","Attachment")}
    val imageLike=vaultAttachmentIsImage(file) && !vaultAttachmentIsPdf(file)
    var bitmap by remember(file){mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(file,imageLike){
        if(imageLike){
            var produced:Bitmap?=null
            try{
                withContext(Dispatchers.IO){produced=decodeVaultAttachmentImage(file,256)}
                bitmap=produced;produced=null
            }catch(e:CancellationException){throw e}
            catch(_:Exception){}finally{produced?.recycle()}
        }
    }
    val shape=RoundedCornerShape(12.dp)
    val onTile=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=if(premiumDark()) .55f else .32f)
    Column(Modifier.width(126.dp).clip(shape).background(onTile)
        .border(1.dp,MaterialTheme.colorScheme.outlineVariant,shape)
        .clickable(onClickLabel=l("عرض داخل الخزنة","Open inside the vault"),role=Role.Button,onClick=onOpen)
        .testTag("vault_read_attachment_$index").padding(6.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(8.dp)),contentAlignment=Alignment.Center){
            val preview=bitmap
            if(preview!=null){
                Image(preview.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            }else{
                Icon(when{
                    vaultAttachmentIsPdf(file)->Icons.Rounded.PictureAsPdf
                    imageLike->Icons.Rounded.Image
                    else->Icons.Rounded.InsertDriveFile
                },null,Modifier.size(30.dp),tint=premiumAccent())
            }
        }
        Text(name,Modifier.fillMaxWidth(),style=MaterialTheme.typography.labelMedium,color=premiumInk(),
            maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}


@Composable
internal fun VaultReadAttachmentDialog(
    attachments:List<JSONObject>, initialIndex:Int, l:(String,String)->String, onDismiss:()->Unit,
) {
    if(initialIndex !in attachments.indices)return
    var current by remember(attachments,initialIndex){mutableIntStateOf(initialIndex)}
    val file=attachments.getOrNull(current)?:return
    val isPdf=vaultAttachmentIsPdf(file)
    val canZoom=isPdf||vaultAttachmentIsImage(file)
    val name=file.optString("name").ifBlank{l("مرفق","Attachment")}
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(
        securePolicy=SecureFlagPolicy.SecureOn,usePlatformDefaultWidth=false,decorFitsSystemWindows=false,
    )) {
        Surface(Modifier.fillMaxSize().testTag("vault_read_attachment_dialog"),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().padding(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    IconButton(onClick=onDismiss){
                        Icon(Icons.Rounded.Close,l("إغلاق المعاينة","Close preview"),tint=premiumAccent())
                    }
                    Column(Modifier.weight(1f)){
                        Text(name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,maxLines=1,
                            overflow=TextOverflow.Ellipsis,color=premiumInk())
                        Text(l("معاينة داخل الخزنة","In-vault preview"),style=MaterialTheme.typography.labelMedium,color=premiumMuted())
                    }
                    Text("${current+1} / ${attachments.size}",style=MaterialTheme.typography.labelMedium,color=premiumMuted())
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(vertical=6.dp),contentAlignment=Alignment.Center){
                    val height=maxHeight
                    // The PDF page controls are not magnified. Image/page pixels alone are zoomable and pannable.
                    val viewportHeight=(height-(if(isPdf)50.dp else 0.dp)).coerceAtLeast(0.dp)
                    val viewport:(@Composable (Bitmap)->Unit)?=if(canZoom) ({ pixels ->
                        VaultZoomedPixels(pixels,l,Modifier.fillMaxWidth().height(viewportHeight))
                    })else null
                    key(current,file){
                        VaultAttachmentPreview(file,
                            l("المعاينة غير متاحة لهذا الملف. الملف يظل محفوظًا في الخزنة.",
                                "This file cannot be previewed. It remains stored in the vault."),
                            previewHeight=height,bitmapViewport=viewport)
                    }
                }
                if(attachments.size>1){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                        TextButton(enabled=current>0,onClick={current--},modifier=Modifier.testTag("vault_read_attachment_prev")){
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft,null)
                            Text(l("السابق","Previous"))
                        }
                        TextButton(enabled=current<attachments.lastIndex,onClick={current++},modifier=Modifier.testTag("vault_read_attachment_next")){
                            Text(l("التالي","Next"))
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null)
                        }
                    }
                }
            }
        }
    }
}

private fun vaultClampPan(offset:Offset,scale:Float,bounds:IntSize):Offset {
    val limitX=(scale-1f)*bounds.width/2f
    val limitY=(scale-1f)*bounds.height/2f
    return Offset(offset.x.coerceIn(-limitX,limitX),offset.y.coerceIn(-limitY,limitY))
}

@Composable private fun VaultZoomedPixels(
    bitmap:Bitmap,l:(String,String)->String,modifier:Modifier=Modifier,
) {
    var scale by remember(bitmap){mutableFloatStateOf(1f)}
    var offset by remember(bitmap){mutableStateOf(Offset.Zero)}
    Column(modifier) {
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(bitmap){
            detectTransformGestures { _,pan,zoom,_ ->
                scale=(scale*zoom).coerceIn(1f,4f)
                offset=vaultClampPan(offset+pan,scale,size)
            }
        },contentAlignment=Alignment.Center){
            Image(bitmap.asImageBitmap(),null,Modifier.fillMaxSize().graphicsLayer {
                scaleX=scale;scaleY=scale;translationX=offset.x;translationY=offset.y
            },contentScale=ContentScale.Fit)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
            IconButton(enabled=scale>1f,onClick={scale=(scale-.5f).coerceAtLeast(1f);offset=Offset.Zero},
                modifier=Modifier.testTag("vault_attachment_zoom_out")){
                Icon(Icons.Rounded.ZoomOut,l("تصغير","Zoom out"),tint=premiumAccent())
            }
            Text("${(scale*100).toInt()}%",style=MaterialTheme.typography.labelMedium,color=premiumMuted())
            IconButton(enabled=scale<4f,onClick={scale=(scale+.5f).coerceAtMost(4f);offset=Offset.Zero},
                modifier=Modifier.testTag("vault_attachment_zoom_in")){
                Icon(Icons.Rounded.ZoomIn,l("تكبير","Zoom in"),tint=premiumAccent())
            }
        }
    }
}
