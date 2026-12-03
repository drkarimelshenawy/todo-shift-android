package com.exmore.app.vault

import org.json.JSONObject
import java.util.Locale

private const val REDACTED_VALUE = "••••••••"

internal enum class VaultReadIcon { PERSON, LOCK, NOTE, MAIL, LINK, PHONE, LAYERS, BANK, CARD, DATE, SHIELD, STORE }

internal class VaultReadField(
    val id:String, val title:String, val value:String, val sensitive:Boolean, val icon:VaultReadIcon
) {
    fun display(revealed:Boolean)=if(sensitive&&!revealed)REDACTED_VALUE else value
    override fun toString()="VaultReadField(redacted)"
}

/** Read-only projection of existing editor fields. Values are never persisted from this model. */
internal fun vaultReadData(record:JSONObject,kind:VaultTemplate,l:(String,String)->String):List<VaultReadField> {
    val fields=VaultFinalRecordFields(record,kind)
    return buildList {
        fun addValue(id:String,label:String,value:String,sensitive:Boolean,icon:VaultReadIcon) {
            if(value.isNotBlank()) add(VaultReadField(id,label,value,sensitive,icon))
        }
        fun addRole(role:VaultFinalRole,label:String,icon:VaultReadIcon) =
            addValue(role.id,label,fields.value(role),role.secret,icon)
        when(kind) {
            VaultTemplate.ACCOUNT,VaultTemplate.PASSWORD -> {
                addValue("title",l("اسم الحساب","Account name"),record.optString("title"),false,VaultReadIcon.PERSON)
                addRole(VaultFinalRole.PASSWORD,l("كلمة المرور","Password"),VaultReadIcon.LOCK)
                fields.accountFields().forEachIndexed { index,row ->
                    addValue("custom_$index",row.name.ifBlank{l("حقل إضافي","Additional field")},row.value,row.secret,
                        when(row.originalKind){
                            "URL"->VaultReadIcon.LINK
                            "EMAIL"->VaultReadIcon.MAIL
                            "PHONE"->VaultReadIcon.PHONE
                            "SECRET"->VaultReadIcon.LOCK
                            else -> if(row.secret)VaultReadIcon.LOCK else VaultReadIcon.LAYERS
                        })
                }
            }
            VaultTemplate.CARD -> {
                addValue("title",l("اسم البطاقة","Card name"),record.optString("title"),false,VaultReadIcon.CARD)
                addRole(VaultFinalRole.NUMBER,l("رقم البطاقة","Card number"),VaultReadIcon.CARD)
                addRole(VaultFinalRole.EXPIRY,l("تاريخ الانتهاء","Expiry date"),VaultReadIcon.DATE)
                addRole(VaultFinalRole.CVC,"CVC",VaultReadIcon.SHIELD)
            }
            VaultTemplate.WALLET -> {
                val provider=VaultArtwork.select(record.optString("artwork"))
                    ?.takeIf{it.isWallet&&it!=VaultArtwork.WALLET}?.let{l(it.ar,it.label)}
                    ?: record.optString("title")
                addValue("provider",l("اسم مزود الخدمة","Provider name"),provider,false,VaultReadIcon.STORE)
                val ids=walletReadIds(record,fields.value(VaultFinalRole.WALLET_ID))
                ids.forEach { (id,value) ->
                    val (title,icon)=when(id) {
                        "wallet_number"->l("رقم المحفظة","Wallet number") to VaultReadIcon.PHONE
                        "payment_id"->l("معرّف الدفع","Payment ID") to VaultReadIcon.LINK
                        else ->l("رقم المحفظة أو معرّف الدفع","Wallet number or payment ID") to VaultReadIcon.LINK
                    }
                    addValue(id,title,value,true,icon)
                }
                addRole(VaultFinalRole.WALLET_PIN,l("كلمة المرور / الرقم السري","Password / PIN"),VaultReadIcon.LOCK)
            }
            else -> Unit
        }
        addRole(VaultFinalRole.NOTES,l("ملاحظات","Notes"),VaultReadIcon.NOTE)
    }
}

private fun walletReadIds(record:JSONObject,unified:String):List<Pair<String,String>> {
    val raw=record.optJSONArray("fields")
    // Prefer the single current editor value. Show separate identifiers only if legacy data
    // actually has distinct values; never split a number/identifier heuristically.
    val explicitUnified=(0 until (raw?.length()?:0)).mapNotNull{raw?.optJSONObject(it)}
        .any { it.optString("role")=="wallet_id" && it.optString("value").isNotBlank() }
    val legacy=linkedMapOf<String,String>()
    (0 until (raw?.length()?:0)).mapNotNull{raw?.optJSONObject(it)}.forEach{row->
        val value=row.optString("value")
        val role=row.optString("role").trim().lowercase(Locale.ROOT)
        val name=row.optString("name").trim().lowercase(Locale.ROOT)
        if(value.isBlank()||role=="custom") return@forEach
        val id=when{
            role in setOf("wallet_number","wallet_phone") || (role.isBlank()&&name in setOf("wallet number","wallet phone","رقم المحفظة")) -> "wallet_number"
            role=="payment_id" || (role.isBlank()&&name in setOf("payment id","payment identifier","معرف الدفع","معرّف الدفع")) -> "payment_id"
            else -> null
        }
        if(id!=null)legacy.putIfAbsent(id,value)
    }
    if(!explicitUnified && legacy.isEmpty()) return listOf("wallet_id" to unified)
    val combined=buildList<Pair<String,String>> {
        if(explicitUnified || (unified.isNotBlank()&&unified !in legacy.values)) add("wallet_id" to unified)
        legacy.entries.forEach { (id,v) ->
            if(none{(key,value):Pair<String,String>->key==id||value==v})add(id to v)
        }
    }
    return combined
}

/** The read view passes only this sanitized remainder to the hero. */
internal fun vaultReadCardLastFour(number:String):String {
    val masked=vaultMaskedCardNumber(number)
    return masked.takeLast(4)
}
