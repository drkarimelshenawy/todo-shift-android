package com.exmore.app.vault

import android.content.ContentResolver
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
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
@Composable internal fun VaultAttachmentPreview(record:JSONObject,unavailable:String) {
    var bitmap by remember(record){mutableStateOf<android.graphics.Bitmap?>(null)}
    var text by remember(record){mutableStateOf<String?>(null)}
    var loaded by remember(record){mutableStateOf(false)}
    LaunchedEffect(record){
        try{
            withContext(Dispatchers.IO){
                val mime=record.optString("mime")
                val bytes=VaultAttachment.decode(record)
                try{
                    if(mime.startsWith("image/")){
                        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                        require(bounds.outWidth in 1..8192&&bounds.outHeight in 1..8192)
                        var sample=1
                        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1600)sample*=2
                        bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
                    }else if(mime.startsWith("text/"))text=String(bytes,Charsets.UTF_8).take(50000)
                }finally{bytes.fill(0)}
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}finally{loaded=true}
    }
    Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){
        bitmap?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxWidth())}
        text?.let{Text(it)}
        if(loaded&&bitmap==null&&text==null)Text(unavailable)
    }
}
