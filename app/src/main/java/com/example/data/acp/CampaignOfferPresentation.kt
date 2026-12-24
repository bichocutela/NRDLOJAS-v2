package com.example.data.acp

import com.example.data.ProductStandards
import java.text.NumberFormat
import java.util.Locale

private val ptBR = Locale.forLanguageTag("pt-BR")
private fun number(value: Double): String = NumberFormat.getNumberInstance(ptBR).apply {
    maximumFractionDigits = 6
    isGroupingUsed = false
}.format(value)
private fun words(value: String): List<String> = ProductStandards.searchNameFrom(value)
    .replace(Regex("(?<=\\d)\\s+(?=\\p{L})"), "")
    .split(Regex("[^\\p{L}\\p{N}.,]+")).filter { it.isNotBlank() }
private fun includesText(name: String, addition: String): Boolean {
    val part = words(addition)
    return part.isNotEmpty() && words(name).windowed(part.size).any { it == part }
}

/** Only join fields that came from the very same campaign item; no catalog/name guessing. */
internal fun campaignDisplayName(name: String, characteristic: String?, contentQuantity: Double?, contentUnit: String?): String {
    var title = name.trim()
    characteristic?.trim()?.takeIf { it.isNotBlank() && !includesText(title, it) }?.let { title += " • $it" }
    if (contentQuantity != null && contentQuantity.isFinite() && contentQuantity > 0 && !contentUnit.isNullOrBlank()) {
        val content = "${number(contentQuantity)} ${contentUnit.trim()}"
        if (!includesText(title, content)) title += " • $content"
    }
    return ProductStandards.formatProductName(title)
}

internal fun campaignPackagingLabel(type: String?, quantity: Double?): String? {
    val name = type?.trim()?.takeIf(String::isNotBlank)?.let(ProductStandards::formatProductName)
    val amount = quantity?.takeIf { it.isFinite() && it > 0 }?.let(::number)
    return when {
        name != null && amount != null -> "Embalagem: $name ($amount)"
        name != null -> "Embalagem: $name"
        amount != null && quantity > 1 -> "Quantidade na embalagem: $amount"
        else -> null
    }
}

internal data class CampaignPricePresentation(
    val label: String,
    val price: Double?,
    val previousPrice: Double?,
    val unitSuffix: String,
    val benefits: List<String>,
    val condition: String?
)

/** Keep each price attached to its own eligibility; never compute a made-up discount or club price. */
internal fun campaignPricePresentation(offer: MasterCampaignItem): CampaignPricePresentation {
    val money = NumberFormat.getCurrencyInstance(ptBR)
    val basePrice = offer.price
    val clubPrice = offer.positiveAmount("clubPrice")
    val cardPrice = offer.positiveAmount("nordcardPrice")
    val bulkPrice = offer.positiveAmount("wholesalePrice")
    val price = basePrice ?: clubPrice ?: cardPrice ?: bulkPrice
    val original = offer.previousPrice?.takeIf { basePrice != null && it > basePrice }
    val type = offer.condition?.let { ProductStandards.searchNameFrom(it).replace(Regex("[^a-z0-9]"), "") }.orEmpty()
    val explicitLabel = when (type) {
        "clube", "club", "clubedevantagens", "clubevantagens" -> "Clube"
        "levepague", "leveepague", "takepay" -> "Leve/Pague"
        "depor" -> "De/Por"
        "atacado" -> "Atacado"
        "cashback" -> "Cashback"
        "nordcard" -> "NordCard"
        "segundaunidade" -> "Segunda unidade"
        else -> null
    }
    val unitSuffix = when (offer.unit?.trim()?.lowercase(ptBR)) {
        "kg", "quilo", "quilograma" -> " / kg"
        "cada", "un", "unidade" -> " / un."
        else -> ""
    }
    val take = offer.positiveAmount("quantityTake")
    val pay = offer.positiveAmount("quantityPay")
    val benefits = buildList {
        clubPrice?.takeIf { basePrice != null }?.let { add("Clube: ${money.format(it)}$unitSuffix") }
        cardPrice?.takeIf { basePrice != null || clubPrice != null }?.let { add("NordCard: ${money.format(it)}$unitSuffix") }
        bulkPrice?.let { amount ->
            val minimum = offer.positiveAmount("wholesaleQuantity")?.let { " a partir de ${number(it)} un." }.orEmpty()
            if (basePrice != null || clubPrice != null || cardPrice != null) {
                add("Atacado: ${money.format(amount)}$unitSuffix$minimum")
            } else if (minimum.isNotBlank()) add("Atacado:$minimum")
        }
        if (take != null && pay != null && take > pay) add("Leve ${number(take)}, pague ${number(pay)}")
        else if (explicitLabel == "Leve/Pague") add("Quantidades não informadas")
        offer.positiveAmount("secondUnitDiscount")?.takeIf { it <= 100 }?.let { add("${number(it)}% de desconto na 2ª unidade") }
        offer.positiveAmount("unitLimitPerCPF")?.let { add("Limite por CPF: ${number(it)} un.") }
        offer.positiveAmount("cashbackPercent")?.takeIf { it <= 100 }?.let { add("Cashback: ${number(it)}% de retorno") }
        offer.positiveAmount("cashbackValue")?.let { add("Cashback: ${money.format(it)} de retorno") }
    }
    // An explicit conditional offer must not paint its base price as unconditional De/Por.
    val label = when {
        basePrice == null && clubPrice != null -> "Clube"
        basePrice == null && cardPrice != null -> "NordCard"
        basePrice == null && bulkPrice != null -> "Atacado"
        explicitLabel != null -> explicitLabel
        original != null -> "De/Por"
        else -> "Preço na campanha"
    }
    return CampaignPricePresentation(label, price, original, unitSuffix, benefits,
        offer.condition?.takeIf { explicitLabel == null })
}
