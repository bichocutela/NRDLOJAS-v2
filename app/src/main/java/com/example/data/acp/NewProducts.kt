package com.example.data.acp

import com.example.data.ProductStandards
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ProductEventKind(val wire: String, val label: String, val notice: String) {
    NEW("new", "Novos", "Novos cadastros"),
    UPDATED("updated", "Alterados", "Cadastros atualizados"),
    REMOVED("removed", "Excluídos", "Cadastros excluídos");
    companion object {
        fun fromWire(value: String?) = entries.firstOrNull { it.wire == value }
    }
}
internal data class NewCatalogProduct(
    val id: String, val code: String?, val name: String, val barcodes: List<String>,
    val createdAt: Long?, val updatedAt: Long?, val deletedAt: Long?, val eventAt: Long,
    val imageUrl: String?, val packagingLabel: String?
) {
    companion object {
        fun parse(json: JSONObject): NewCatalogProduct {
            val id=json.textValue("id") ?: throw AcpFailure("O serviço retornou um produto sem identificação.")
            val eans=json.optJSONArray("barcodes") ?: throw AcpFailure("Código de barras não retornado.")
            return NewCatalogProduct(id,json.textValue("code"),
                campaignDisplayName(json.textValue("name") ?: "Produto sem descrição",json.textValue("characteristic"),
                    json.optDouble("contentQuantity").takeIf { it.isFinite() && it>0 },json.textValue("contentUnit")),
                List(eans.length()) { eans.optString(it).trim() }.filter(String::isNotBlank).distinct(),
                json.positiveTime("createdAt"),json.positiveTime("updatedAt"),json.positiveTime("deletedAt"),
                json.positiveTime("eventAt") ?: throw AcpFailure("Data do cadastro não informada."),
                json.textValue("imageUrl"),campaignPackagingLabel(null,json.optDouble("packageQuantity").takeIf { it.isFinite() && it>0 }))
        }
    }
}
internal data class NewProductsPage(val kind: ProductEventKind,val items: List<NewCatalogProduct>,val total: Int,val page: Int,val pageSize: Int,val checkedAt: Long,val aliasesComplete: Boolean) {
    companion object {
        fun parse(json: JSONObject): NewProductsPage {
            val kind=ProductEventKind.fromWire(json.textValue("kind")) ?: throw AcpFailure("Tipo de cadastro indisponível.")
            val raw=json.optJSONArray("items") ?: throw AcpFailure("O serviço não retornou produtos.")
            val total=json.optInt("totalCount",-1); val page=json.optInt("page",-1); val pageSize=json.optInt("pageSize",-1)
            val items=List(raw.length()) { NewCatalogProduct.parse(raw.getJSONObject(it)) }
            if(total<0||page<0||pageSize!=40||items.size>pageSize||items.map { it.id }.distinct().size!=items.size)
                throw AcpFailure("Resultado incompleto. Recarregue a lista.")
            return NewProductsPage(kind,items,total,page,pageSize,json.positiveTime("checkedAt") ?: throw AcpFailure("Consulta sem data."),json.optBoolean("aliasesComplete"))
        }
    }
}
internal fun JSONObject.textValue(key:String):String? = if(isNull(key)) null else opt(key)?.takeIf { it is String || it is Number }?.toString()?.trim()?.takeIf(String::isNotBlank)
internal fun JSONObject.positiveTime(key:String):Long? = optLong(key,0).takeIf { it>0 }
internal fun newProductDate(value:Long?):String = value?.let { SimpleDateFormat("dd/MM/yyyy 'às' HH:mm",Locale.forLanguageTag("pt-BR")).apply { timeZone=natalCampaignZone }.format(Date(it)) } ?: "Não informada"
internal fun summaryProductLine(json: JSONObject): String {
    val name=ProductStandards.formatProductName(json.textValue("name") ?: "Produto sem descrição").replace(Regex("\\s+")," ").take(95)
    val code=json.textValue("code")?.let { " • Cód. $it" }.orEmpty()
    return name+code
}
internal class NewProductsBaselineExpired: java.io.IOException("Histórico de notificação expirado.")
