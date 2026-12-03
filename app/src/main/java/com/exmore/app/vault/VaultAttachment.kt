package com.exmore.app.vault

import android.content.ContentResolver
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.graphics.pdf.PdfRenderer
import android.graphics.Bitmap
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** All attachment metadata and bytes are stored only within the encrypted vault payload. */
internal object VaultAttachment {
    private const val MAX=2*1024*1024
    fun read(resolver:ContentResolver,uri:Uri):JSONObject{
        val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}?.take(200)?:"Attachment"
        val type=resolver.getType(uri)?.take(100)?:"application/octet-stream"
        val data=requireNotNull(resolver.openInputStream(uri)).use{input->
            val out=java.io.ByteArrayOutputStream()
            val b=ByteArray(65536)
            try{
                while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=MAX);out.write(b,0,n)}
                out.toByteArray()
            }finally{b.fill(0)}
        }
        return try {
            require(data.isNotEmpty())
            JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("name",name)
                .put("mime",type).put("size",data.size).put("data",Base64.encodeToString(data,Base64.NO_WRAP))
        }finally{data.fill(0)}
    }
    fun decode(record:JSONObject):ByteArray {
        val value=record.getString("data")
        require(value.length<=MAX*4/3+16)
        return Base64.decode(value,Base64.NO_WRAP).also{require(it.size in 1..MAX&&it.size==record.getInt("size"))}
    }
}
internal fun vaultAttachmentIsPdf(record:JSONObject):Boolean =
    record.optString("mime").substringBefore(';').trim().equals("application/pdf",true) ||
        record.optString("name").endsWith(".pdf",true)

private val vaultImageExtensions=setOf("jpg","jpeg","png","webp","gif","bmp","heic","heif","avif")

internal fun vaultAttachmentIsImage(record:JSONObject):Boolean =
    record.optString("mime").startsWith("image/",true) ||
        record.optString("name").substringAfterLast('.').lowercase(java.util.Locale.ROOT) in vaultImageExtensions

/** Shared bounded image decoder for in-vault views. No files or exported URI are used. */
internal fun decodeVaultAttachmentImage(record:JSONObject,maxSide:Int):Bitmap? {
    require(maxSide in 1..1600)
    val bytes=VaultAttachment.decode(record)
    return try {
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192)
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>maxSide)sample*=2
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
    }finally{bytes.fill(0)}
}

@Composable internal fun VaultAttachmentPreview(
    record:JSONObject,unavailable:String,previewHeight:Dp=Dp.Unspecified,
    bitmapViewport:(@Composable (Bitmap)->Unit)?=null,
) {
    if(vaultAttachmentIsPdf(record)){
        VaultPdfPreview(record,unavailable,previewHeight,bitmapViewport)
        return
    }
    var bitmap by remember(record){mutableStateOf<Bitmap?>(null)}
    var text by remember(record){mutableStateOf<String?>(null)}
    var loaded by remember(record){mutableStateOf(false)}
    LaunchedEffect(record){
        var produced:Bitmap?=null
        try{
            if(vaultAttachmentIsImage(record)){
                withContext(Dispatchers.IO){produced=decodeVaultAttachmentImage(record,1600)}
                bitmap=produced;produced=null
            } else if(record.optString("mime").startsWith("text/",true)){
                text=withContext(Dispatchers.IO){
                    val bytes=VaultAttachment.decode(record)
                    try{String(bytes,Charsets.UTF_8).take(50000)}finally{bytes.fill(0)}
                }
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){}finally{produced?.recycle();loaded=true}
    }
    val height=if(previewHeight==Dp.Unspecified)360.dp else previewHeight
    Column(Modifier.heightIn(max=height).then(
        if(bitmapViewport==null||!vaultAttachmentIsImage(record))Modifier.verticalScroll(rememberScrollState()) else Modifier
    )){
        bitmap?.let{if(bitmapViewport!=null)bitmapViewport(it)else Image(it.asImageBitmap(),null,Modifier.fillMaxWidth())}
        text?.let{Text(it)}
        if(loaded&&bitmap==null&&text==null)Text(unavailable)
        if(!loaded&&bitmapViewport!=null)CircularProgressIndicator()
    }
}

// Android's public seekable proxy descriptor serves bytes directly from memory.
private fun renderVaultPdf(context:Context,record:JSONObject,index:Int):Pair<Bitmap,Int>{
    val bytes=VaultAttachment.decode(record)
    val thread=HandlerThread("vault-pdf").apply{start()}
    var fd:ParcelFileDescriptor?=null
    try{
        val callback=object:ProxyFileDescriptorCallback(){
            override fun onGetSize()=bytes.size.toLong()
            override fun onRead(offset:Long,size:Int,data:ByteArray):Int{
                if(offset<0||offset>=bytes.size)return 0
                val count=minOf(size,bytes.size-offset.toInt(),data.size)
                bytes.copyInto(data,0,offset.toInt(),offset.toInt()+count)
                return count
            }
            override fun onRelease()=Unit
        }
        fd=requireNotNull(context.getSystemService(StorageManager::class.java))
            .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,callback,Handler(thread.looper))
        val renderer=PdfRenderer(requireNotNull(fd));fd=null
        renderer.use{pdf->
            require(pdf.pageCount in 1..10000&&index in 0 until pdf.pageCount)
            pdf.openPage(index).use{page->
                val scale=minOf(1.5f,1600f/maxOf(page.width,page.height).coerceAtLeast(1))
                val bitmap=Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),(page.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                try{bitmap.eraseColor(android.graphics.Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)}
                catch(e:Exception){bitmap.recycle();throw e}
                return bitmap to pdf.pageCount
            }
        }
    }finally{runCatching{fd?.close()};thread.quitSafely();bytes.fill(0)}
}
@Composable private fun VaultPdfPreview(
    record:JSONObject,unavailable:String,previewHeight:Dp,bitmapViewport:(@Composable (Bitmap)->Unit)?,
){
    val context=LocalContext.current.applicationContext
    var page by remember(record){mutableIntStateOf(0)}
    var count by remember(record){mutableIntStateOf(0)}
    var bitmap by remember(record){mutableStateOf<Bitmap?>(null)}
    var failed by remember(record){mutableStateOf(false)}
    var loading by remember(record){mutableStateOf(true)}
    LaunchedEffect(record,page){
        loading=true;failed=false;bitmap=null
        var produced:Bitmap?=null
        try{
            var pages=0
            withContext(kotlinx.coroutines.NonCancellable+Dispatchers.IO){
                val result=renderVaultPdf(context,record,page);produced=result.first;pages=result.second
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            bitmap=produced;produced=null;count=pages
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){failed=true}
        finally{produced?.recycle();loading=false}
    }
    val height=if(previewHeight==Dp.Unspecified)420.dp else previewHeight
    Column(Modifier.heightIn(max=height).then(if(bitmapViewport==null)Modifier.verticalScroll(rememberScrollState())else Modifier)){
        Row{
            TextButton(enabled=!loading&&page>0,onClick={page--}){Text("‹")}
            Text(if(count>0)"${page+1} / $count" else "PDF")
            TextButton(enabled=!loading&&page+1<count,onClick={page++}){Text("›")}
        }
        if(loading)CircularProgressIndicator()
        bitmap?.let{if(bitmapViewport!=null)bitmapViewport(it)else Image(it.asImageBitmap(),null,Modifier.fillMaxWidth())}
        if(failed)Text(unavailable)
    }
}
