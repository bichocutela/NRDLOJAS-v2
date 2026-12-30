package com.example.data.acp

import com.example.data.ProductStandards
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

internal data class MasterCampaignSnapshot(
    val campaigns: List<MasterCampaign>,
    val checkedAt: String?,
    val added: Int,
    val removed: Int,
    val updated: Int,
    val changes: List<MasterCampaignChange>,
    val stale: Boolean
) {
    companion object {
        fun parse(source: JSONObject): MasterCampaignSnapshot {
            val campaigns = source.optJSONArray("campaigns") ?: throw AcpFailure("O serviço não retornou a lista de campanhas.")
            val changes = source.optJSONObject("changes")
            return MasterCampaignSnapshot(
                campaigns.objects().map(::MasterCampaign),
                source.text("checkedAt"),
                changes?.optInt("added") ?: 0,
                changes?.optInt("removed") ?: 0,
                changes?.optInt("updated") ?: 0,
                changes?.optJSONArray("entries").objects().map(::MasterCampaignChange),
                source.optBoolean("stale")
            )
        }
    }
}

internal class MasterCampaign(source: JSONObject) {
    val id = source.text("id")
    val sourceCode = source.text("sourceCode") ?: id
    val name = source.text("name") ?: "Campanha sem título"
    val status = source.text("status")
    val dateWarning = source.optBoolean("dateWarning")
    val startDate = source.text("startDate")
    val endDate = source.text("endDate")
    val active = if (source.isNull("active")) null else source.optBoolean("active")
    val archived = source.optBoolean("archived")
    val items = source.optJSONArray("items").objects().map(::MasterCampaignItem)
    private val searchText = campaignSearchText(listOfNotNull(name, sourceCode).joinToString(" "))

    fun period(today: String) = campaignPeriod(startDate, endDate, today, archived, active, status)
    fun matches(terms: List<String>, includePublicName: Boolean = false): Boolean {
        val publicSearchText = if (includePublicName) campaignSearchText(listOfNotNull(systemDisplayText(name), sourceCode).joinToString(" ")) else ""
        return terms.all(searchText::contains) || (includePublicName && terms.all(publicSearchText::contains)) || items.any { it.matches(terms) }
    }
}

internal class MasterCampaignItem(private val source: JSONObject) {
    val code = source.text("code")
    val ean = source.text("ean")
    val name = source.text("name") ?: "Produto sem descrição"
    val characteristic = source.text("characteristic")
    val unit = source.text("unit")
    val packageType = source.text("packageType")
    val packageQuantity = positiveAmount("packageQuantity")
    val contentUnit = source.text("contentUnit")
    val contentQuantity = positiveAmount("contentQuantity")
    val displayName = campaignDisplayName(name, characteristic, contentQuantity, contentUnit)
    val packagingLabel = campaignPackagingLabel(packageType, packageQuantity)
    val condition = source.text("condition")
    val installments = source.text("installments")
    val reportedStock = source.text("stock")
    val startDate = source.text("startDate")
    val endDate = source.text("endDate")
    fun amount(key: String) = source.optDouble(key).takeIf { it.isFinite() && it >= 0.0 }
    fun positiveAmount(key: String) = amount(key)?.takeIf { it > 0 }
    val price = positiveAmount("price")
    val previousPrice = positiveAmount("previousPrice")
    private val searchText = campaignSearchText(listOfNotNull(name, displayName, code, ean, characteristic, packagingLabel, unit).joinToString(" "))
    fun matches(terms: List<String>) = terms.all(searchText::contains)
}

internal class MasterCampaignChange(source: JSONObject) {
    val campaignId = source.text("campaignId")
    val code = source.text("code")
    val name = ProductStandards.formatProductName(source.text("name") ?: code ?: "Produto sem descrição")
    val kind = when (source.text("kind")) {
        "added" -> "Adicionado"
        "removed" -> "Retirado"
        else -> "Alterado"
    }
}

private fun JSONObject.text(key: String) =
    if (isNull(key)) null else opt(key)?.takeIf { it is String || it is Number }?.toString()?.trim()?.takeIf { it.isNotEmpty() }

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { optJSONObject(it) ?: JSONObject() }

private val accentMark = Regex("\\p{Mn}+")
private val wordWhitespace = Regex("\\s+")

private fun campaignSearchText(text: String) =
    accentMark.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

internal fun campaignSearchTerms(query: String) =
    campaignSearchText(query).trim().split(wordWhitespace).filter(String::isNotEmpty)
