package com.exmore.app.vault

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** Explicit semantic roles; older rows retain their original IDs and unrelated JSON metadata. */
internal enum class VaultFinalRole(val id:String,val secret:Boolean,vararg val aliases:String) {
    PASSWORD("password",true,"password","login","كلمة المرور","كلمة مرور"),
    NOTES("notes",false,"notes","note","ملاحظات"),
    NUMBER("card_number",true,"card number","pan","رقم البطاقة"),
    EXPIRY("card_expiry",true,"expiry","expiration","تاريخ الانتهاء"),
    CVC("card_cvc",true,"cvc","cvv","رمز الأمان","رمز الامان"),
    WALLET_ID("wallet_id",true,"wallet number","payment id","wallet id","card number","رقم المحفظة","معرف الدفع"),
    WALLET_PIN("wallet_pin",true,"pin","password","login","wallet pin","wallet password","كلمة المرور","الرقم السري");

    fun legacyMatch(name:String):Boolean=name.trim().lowercase(Locale.ROOT) in aliases
}

internal data class VaultFinalCustomField(val id:String,val name:String,val value:String,val secret:Boolean,
    val sourceIndex:Int?=null,val originalKind:String?=null) {
    override fun toString() = "VaultFinalCustomField(redacted)"
    companion object {
        fun blank()=VaultFinalCustomField(UUID.randomUUID().toString(),"","",false)
    }
}

internal class VaultFinalRecordFields(private val record:JSONObject, private val kind:VaultTemplate) {
    val consumesLegacyAccountValue=(kind==VaultTemplate.ACCOUNT||kind==VaultTemplate.PASSWORD)
        &&record.optJSONArray("fields")==null&&record.has("value")
    private val raw=record.optJSONArray("fields")?:JSONArray().apply {
        if(consumesLegacyAccountValue)put(JSONObject().put("id","vault_final_legacy_content").put("role","custom")
            .put("name","Content").put("kind","SECRET").put("value",record.optString("value")))
    }
    private val roles = when(kind) {
        VaultTemplate.ACCOUNT,VaultTemplate.PASSWORD -> listOf(VaultFinalRole.PASSWORD,VaultFinalRole.NOTES)
        VaultTemplate.CARD -> listOf(VaultFinalRole.NUMBER,VaultFinalRole.EXPIRY,VaultFinalRole.CVC,VaultFinalRole.NOTES)
        VaultTemplate.WALLET -> listOf(VaultFinalRole.WALLET_ID,VaultFinalRole.WALLET_PIN,VaultFinalRole.NOTES)
        VaultTemplate.IDENTITY -> listOf(VaultFinalRole.NOTES)
        else -> emptyList()
    }
    private val selected=LinkedHashMap<VaultFinalRole,Int>().apply {
        // Prefer explicit roles from a previously saved form. Only use old labels for original rows,
        // never reinterpret a custom field named “password” or “notes”.
        for (role in roles) {
            (0 until raw.length()).firstOrNull { i ->
                val item=raw.optJSONObject(i)
                item!=null&&item.optString("role")==role.id
            }?.let { put(role,it) }
        }
        for (role in roles) if (role !in this) {
            (0 until raw.length()).firstOrNull { i ->
                val item=raw.optJSONObject(i)
                i !in values&&item!=null&&!item.has("role")&&role.legacyMatch(item.optString("name"))
            }?.let { put(role,it) }
        }
    }
    fun value(role:VaultFinalRole):String=selected[role]?.let { raw.optJSONObject(it)?.optString("value") }.orEmpty()

    fun accountFields():List<VaultFinalCustomField> {
        if (kind!=VaultTemplate.ACCOUNT&&kind!=VaultTemplate.PASSWORD) return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            if (i in selected.values) null else raw.optJSONObject(i)?.let { field ->
                if (!field.has("name")||!field.has("value")) return@let null
                val fieldKind=field.optString("kind")
                val inherentlyPrivate=isPrivateKind(fieldKind)
                VaultFinalCustomField(field.optString("id").ifBlank{"legacy-index-$i"},field.optString("name"),
                    field.optString("value"),inherentlyPrivate,i,fieldKind)
            }
        }
    }
    fun write(values:Map<VaultFinalRole,String>, custom:List<VaultFinalCustomField>?=null):JSONArray=JSONArray().apply {
        val accounted=accountFields().mapNotNull{it.sourceIndex}.toSet()
        val customByIndex=custom?.mapNotNull{row->row.sourceIndex?.let{it to row}}?.toMap().orEmpty()
        val roleByIndex=selected.entries.associate{it.value to it.key}
        for (i in 0 until raw.length()){
            val old=raw.get(i)
            val role=roleByIndex[i]
            val local=customByIndex[i]
            when {
                role!=null && old is JSONObject -> put(JSONObject(old.toString()).put("role",role.id)
                    .put("kind",if(role.secret)"SECRET" else "TEXT").put("value",values[role].orEmpty()))
                local!=null && old is JSONObject -> put(JSONObject(old.toString()).put("role","custom")
                    .put("name",local.name).put("value",local.value)
                    .put("kind",local.originalKind?.takeIf{it.isNotBlank()&&isPrivateKind(it)==local.secret} ?: if(local.secret)"SECRET" else "TEXT"))
                custom!=null && i in accounted -> Unit // Explicitly removed by user.
                else -> put(old)
            }
        }
        roles.filter{it !in selected}.forEach { role ->
            values[role]?.takeIf{it.isNotEmpty()}?.let { value ->
                put(JSONObject().put("id","vault_final_${role.id}").put("role",role.id).put("name",role.id)
                    .put("kind",if(role.secret)"SECRET" else "TEXT").put("value",value))
            }
        }
        custom.orEmpty().filter { it.sourceIndex==null }.filter { it.name.isNotBlank() }.forEach { row ->
            put(JSONObject().put("id",row.id).put("role","custom").put("name",row.name)
                .put("kind",if(row.secret)"SECRET" else "TEXT").put("value",row.value))
        }
    }
    private fun isPrivateKind(kind:String):Boolean=kind !in setOf("TEXT","URL","DATE","CHECKBOX")
}

/** Display-only masking: never show or infer the complete PAN in a preview. */
internal fun vaultMaskedCardNumber(value:String):String {
    val digits=value.filter(Char::isDigit)
    return "••••  ••••  ••••  " + if(digits.length>4)digits.takeLast(4) else "••••"
}
