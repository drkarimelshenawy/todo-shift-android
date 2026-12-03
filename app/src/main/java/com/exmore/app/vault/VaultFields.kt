package com.exmore.app.vault

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import org.json.JSONObject
import java.security.SecureRandom

internal fun JSONObject.removeLegacyValue():JSONObject=apply{remove("value")}
internal data class VaultField(val id:String,val name:String,val kind:VaultFieldType,val value:String) {
    override fun toString()="VaultField(redacted)"
    fun json()=JSONObject().put("id",id).put("name",name).put("kind",kind.name).put("value",value)
    companion object {
        fun new(kind:VaultFieldType,name:String=kind.name)=VaultField(java.util.UUID.randomUUID().toString(),name,kind,"")
        fun initial(record:JSONObject):List<VaultField>{
            record.optJSONArray("fields")?.let{a->return List(a.length()){i->val j=a.getJSONObject(i);VaultField(j.getString("id"),j.getString("name"),VaultFieldType.valueOf(j.getString("kind")),j.getString("value"))}}
            if(record.has("value"))return listOf(new(VaultFieldType.SECRET,"Content").copy(value=record.optString("value")))
            return when(runCatching{VaultTemplate.valueOf(record.optString("type"))}.getOrDefault(VaultTemplate.NOTE)){
                VaultTemplate.PASSWORD->listOf(new(VaultFieldType.URL,"Website"),new(VaultFieldType.TEXT,"Username"),new(VaultFieldType.EMAIL,"Email"),new(VaultFieldType.SECRET,"Password"))
                VaultTemplate.CARD->listOf(new(VaultFieldType.TEXT,"Bank"),new(VaultFieldType.TEXT,"Cardholder"),new(VaultFieldType.SECRET,"Card number"),new(VaultFieldType.DATE,"Expiry"))
                VaultTemplate.ACCOUNT->listOf(new(VaultFieldType.TEXT,"Service"),new(VaultFieldType.EMAIL,"Email"),new(VaultFieldType.PHONE,"Phone"),new(VaultFieldType.SECRET,"Login"))
                VaultTemplate.IDENTITY->listOf(new(VaultFieldType.TEXT,"Document"),new(VaultFieldType.SECRET,"Document number"),new(VaultFieldType.DATE,"Expiry"))
                VaultTemplate.CODE->listOf(new(VaultFieldType.SECRET,"Recovery code"))
                VaultTemplate.NOTE->listOf(new(VaultFieldType.SECRET,"Note"))
                VaultTemplate.CUSTOM,VaultTemplate.WALLET->emptyList()
            }
        }
    }
}
@Composable internal fun VaultFieldEditor(field:VaultField,busy:Boolean,onChange:(VaultField)->Unit,onRemove:()->Unit,
    onCopy:(String)->Unit,copyLabel:()->String,revealLabel:()->String,generateLabel:()->String){
    var reveal by remember{mutableStateOf(false)}
    val sensitive=field.kind==VaultFieldType.SECRET
    OutlinedTextField(field.name,{onChange(field.copy(name=it.take(100)))},label={Text(field.kind.name)},enabled=!busy,modifier=Modifier.fillMaxWidth())
    OutlinedTextField(field.value,{onChange(field.copy(value=it.take(maxOf(20000,field.value.length))))},label={Text(field.name)},enabled=!busy,modifier=Modifier.fillMaxWidth(),
        visualTransformation=if(sensitive&&!reveal)PasswordVisualTransformation()else VisualTransformation.None)
    Row {
        if(sensitive)TextButton(onClick={reveal=!reveal}){Text(revealLabel())}
        TextButton(enabled=field.value.isNotEmpty(),onClick={onCopy(field.value)}){Text(copyLabel())}
        TextButton(enabled=!busy,onClick=onRemove){Text("×")}
    }
    if(sensitive)TextButton(enabled=!busy,onClick={
        val chars="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#%&*_-"
        val random=SecureRandom();onChange(field.copy(value=buildString{repeat(24){append(chars[random.nextInt(chars.length)])}}))
    }){Text(generateLabel())}
}
