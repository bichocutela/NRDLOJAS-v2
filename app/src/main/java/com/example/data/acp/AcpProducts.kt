package com.example.data.acp

import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.text.Normalizer
import com.example.data.OFFER_BANNER_CASHBACK
import com.example.data.OFFER_BANNER_CLUB
import com.example.data.OFFER_BANNER_DE_POR
import com.example.data.OFFER_BANNER_SECOND_UNIT
import com.example.data.OFFER_BANNER_STANDARD
import com.example.data.OFFER_BANNER_TAKE_PAY
import com.example.data.OFFER_BANNER_WHOLESALE

internal enum class AcpSearchField(val parameter: String, val label: String) { BARCODE("barCode", "Cód. barras"), CODE("code", "Código"), DESCRIPTION("description", "Descrição") }
internal data class AcpCategory(val id: String, val description: String)
internal data class AcpProductPage(val items: List<AcpProduct>, val pageIndex: Int, val totalPages: Int, val totalCount: Int, val queriedAtMillis: Long = System.currentTimeMillis(), val codeHints: List<AcpCodeHint> = emptyList(), val partial: Boolean = false)
internal data class AcpOffer(val title: String, val detail: String, val price: BigDecimal? = null, val referencePrice: BigDecimal? = null, val headline: String? = null,
    val validFrom: String? = null, val validTo: String? = null, val enabled: Boolean = true)
internal data class AcpFeaturedOffer(val product: AcpProduct, val offer: AcpOffer)
internal data class AcpFeaturedPage(val items: List<AcpFeaturedOffer>, val hasMore: Boolean)

internal enum class AcpOfferFamily {
    DE_POR, CLUB, WHOLESALE, TAKE_PAY, SECOND_UNIT, CASHBACK, CASHBACK_VALUE, PRICE
}

internal val AcpOffer.family: AcpOfferFamily
    get() = when (title) {
        "De/Por" -> AcpOfferFamily.DE_POR
        "Clube de Vantagens" -> AcpOfferFamily.CLUB
        "Atacado" -> AcpOfferFamily.WHOLESALE
        "Leve/Pague" -> AcpOfferFamily.TAKE_PAY
        "Segunda unidade" -> AcpOfferFamily.SECOND_UNIT
        "Cashback" -> AcpOfferFamily.CASHBACK
        "Cashback em valor" -> AcpOfferFamily.CASHBACK_VALUE
        else -> AcpOfferFamily.PRICE
    }

internal val AcpOffer.bannerKey: String
    get() = when (family) {
        AcpOfferFamily.CLUB -> OFFER_BANNER_CLUB
        AcpOfferFamily.DE_POR -> OFFER_BANNER_DE_POR
        AcpOfferFamily.TAKE_PAY -> OFFER_BANNER_TAKE_PAY
        AcpOfferFamily.SECOND_UNIT -> OFFER_BANNER_SECOND_UNIT
        AcpOfferFamily.CASHBACK, AcpOfferFamily.CASHBACK_VALUE -> OFFER_BANNER_CASHBACK
        AcpOfferFamily.WHOLESALE -> OFFER_BANNER_WHOLESALE
        AcpOfferFamily.PRICE -> OFFER_BANNER_STANDARD
    }

/** Keeps every detected condition, while selecting one deterministic family for the automatic poster. */
internal fun List<AcpOffer>.forAutomaticDisplay(): List<AcpOffer> {
    val priority = mapOf(
        AcpOfferFamily.SECOND_UNIT to 0,
        AcpOfferFamily.TAKE_PAY to 1,
        AcpOfferFamily.CLUB to 2,
        AcpOfferFamily.DE_POR to 3,
        AcpOfferFamily.WHOLESALE to 4,
        AcpOfferFamily.CASHBACK to 5,
        AcpOfferFamily.CASHBACK_VALUE to 6,
        AcpOfferFamily.PRICE to 7
    )
    return distinctBy { Triple(it.title, it.price, it.detail) }
        .sortedWith(compareBy<AcpOffer> { priority[it.family] ?: Int.MAX_VALUE }.thenBy { it.title })
}

internal data class AcpProduct(
    val id: String, val code: String, val barcode: String, val description: String,
    val value: BigDecimal?, val previousValue: BigDecimal?, val clubValue: BigDecimal?,
    val wholesaleValue: BigDecimal?, val wholesaleQuantity: BigDecimal?, val quantityTake: BigDecimal?, val quantityPay: BigDecimal?,
    val cashback: BigDecimal?, val cashbackValue: BigDecimal?, val secondUnitDiscount: BigDecimal?,
    val unitLimitPerCPF: BigDecimal?, val unit: String?, val categories: List<String>,
    val stockQuantity: BigDecimal? = null, val dueDate: String? = null, val packageQuantity: BigDecimal? = null,
    val packageType: String? = null, val characteristic: String? = null, val contentQuantity: BigDecimal? = null,
    val contentUnit: String? = null, val productFamily: String? = null, val auxDescriptions: List<String> = emptyList(),
    val validFrom: String? = null, val validTo: String? = null, val imageUrl: String? = null, val detailsJson: String? = null,
    val provider: String? = null, val brand: String? = null
) {
    private fun hasCategory(expected: String): Boolean {
        val normalizedExpected = expected.lowercase().replace(Regex("[^a-z0-9]"), "")
        return categories.any { category -> category.lowercase().replace(Regex("[^a-z0-9]"), "") == normalizedExpected }
    }

    fun offers(): List<AcpOffer> = buildList {
        if (hasCategory("De-Por") && previousValue != null && value != null && previousValue > value && value > BigDecimal.ZERO) {
            add(AcpOffer("De/Por", "De ${previousValue.brl()} por ${value.brl()}.", value, previousValue))
        }
        clubValue?.takeIf { it > BigDecimal.ZERO }?.let { clubPrice ->
            val reference = when {
                value != null && value > clubPrice -> value
                previousValue != null && previousValue > clubPrice -> previousValue
                else -> null
            }
            add(AcpOffer("Clube de Vantagens", "Preço Clube: ${clubPrice.brl()}. Condicionado ao Clube.", clubPrice, reference))
        }
        wholesaleValue?.takeIf { it > BigDecimal.ZERO }?.let { price ->
            val minimum = wholesaleQuantity?.takeIf { it > BigDecimal.ZERO }
            val condition = minimum?.let { "A partir de ${it.quantity()} unidades." } ?: "Quantidade mínima não informada."
            val headline = minimum?.let { "A PARTIR DE ${it.quantity()} UN." }
            add(AcpOffer("Atacado", "${price.brl()} por unidade. $condition", price, value?.takeIf { it > BigDecimal.ZERO }, headline))
        }
        if (quantityTake != null && quantityPay != null && quantityTake > quantityPay && quantityPay > BigDecimal.ZERO && quantityTake.stripTrailingZeros().scale() <= 0 && quantityPay.stripTrailingZeros().scale() <= 0) {
            val equivalent = value?.takeIf { it > BigDecimal.ZERO }?.multiply(quantityPay)?.divide(quantityTake, 2, RoundingMode.HALF_UP)
            val headline = "LEVE ${quantityTake.quantity()} • PAGUE ${quantityPay.quantity()}"
            val detail = "Leve ${quantityTake.quantity()}, pague ${quantityPay.quantity()}." +
                (equivalent?.let { " Média equivalente de ${it.brl()} por unidade ao completar a quantidade, calculada sobre o preço principal." } ?: "")
            add(AcpOffer("Leve/Pague", detail, equivalent, value?.takeIf { it > BigDecimal.ZERO }, headline))
        }
        secondUnitDiscount?.takeIf { it > BigDecimal.ZERO && it <= BigDecimal(100) }?.let { add(AcpOffer("Segunda unidade", "${it.quantity()}% de desconto na segunda unidade. Base de preço e combinação com Clube ainda não verificadas.", referencePrice = value?.takeIf { p -> p > BigDecimal.ZERO }, headline = "${it.quantity()}% DE DESCONTO")) }
        cashback?.takeIf { it > BigDecimal.ZERO && it <= BigDecimal(100) }?.let {
            add(AcpOffer("Cashback", "${it.quantity()}% de retorno. Não é desconto imediato; confira as condições de crédito.", referencePrice = value?.takeIf { p -> p > BigDecimal.ZERO }, headline = "${it.quantity()}% DE VOLTA"))
        }
        cashbackValue?.takeIf { it > BigDecimal.ZERO }?.let {
            add(AcpOffer("Cashback em valor", "${it.brl()} de retorno. Não é desconto imediato; confira as condições de crédito.", referencePrice = value?.takeIf { p -> p > BigDecimal.ZERO }, headline = "${it.brl()} DE VOLTA"))
        }
    }.map { offer ->
        val start = validFrom?.let(::acpDateLabel)
        val end = validTo?.let(::acpDateLabel)
        offer.copy(validFrom = validFrom, validTo = validTo, detail = if (start == null && end == null) offer.detail
            else "${offer.detail} Vigência: ${start ?: "?"} até ${end ?: "?"}.")
    }
}

internal fun BigDecimal.brl(): String = "R$ " + setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
internal fun BigDecimal.quantity(): String = stripTrailingZeros().toPlainString().replace('.', ',')

internal fun acpDateLabel(raw: String?, includeTime: Boolean = false): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:T(\\d{2}):(\\d{2})(?::\\d{2}(?:\\.\\d+)?)?(?:Z|[+-]\\d{2}:?\\d{2})?)?$").matchEntire(value) ?: return value
    val date = "${match.groupValues[3]}/${match.groupValues[2]}/${match.groupValues[1]}"
    return if (includeTime && match.groupValues[4].isNotEmpty()) "$date ${match.groupValues[4]}:${match.groupValues[5]}" else date
}

internal fun AcpProductPage.prioritizeExact(field: AcpSearchField, query: String): AcpProductPage {
    if (field == AcpSearchField.DESCRIPTION || items.size < 2) return this
    val exact: (AcpProduct) -> Boolean = when (field) {
        AcpSearchField.BARCODE -> { product -> product.barcode == query }
        AcpSearchField.CODE -> { product -> product.code == query }
        AcpSearchField.DESCRIPTION -> { _ -> false }
    }
    if (items.none(exact) || exact(items.first())) return this
    return copy(items = items.sortedByDescending(exact))
}

private fun parseAcpDate(value: String?): Calendar? {
    val clean = value?.trim().orEmpty()
    if (clean.isBlank()) return null
    val match = Regex("""(\d{1,4})[-/](\d{1,2})[-/](\d{1,4})""").find(clean) ?: return null
    val first = match.groupValues[1].toIntOrNull() ?: return null
    val middle = match.groupValues[2].toIntOrNull() ?: return null
    val third = match.groupValues[3].toIntOrNull() ?: return null
    val (year, month, day) = if (match.groupValues[1].length == 4) Triple(first, middle, third) else Triple(third, middle, first)
    return runCatching {
        Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(year, month - 1, day, 0, 0, 0)
            timeInMillis
        }
    }.getOrNull()
}

private fun dateKey(calendar: Calendar): Int =
    calendar.get(Calendar.YEAR) * 10_000 + (calendar.get(Calendar.MONTH) + 1) * 100 + calendar.get(Calendar.DAY_OF_MONTH)

internal fun normalizeAcpDate(value: String?): String? {
    val date = parseAcpDate(value) ?: return null
    return "%02d/%02d/%04d".format(
        java.util.Locale.ROOT,
        date.get(Calendar.DAY_OF_MONTH),
        date.get(Calendar.MONTH) + 1,
        date.get(Calendar.YEAR)
    )
}

/** API dates override manually entered dates; manual values fill fields absent from the feed. */
internal fun AcpProduct.offerValidityOr(fallback: AcpOfferValidity?): AcpOfferValidity? {
    val start = normalizeAcpDate(validFrom)
    val end = normalizeAcpDate(validTo)
    if (start == null && end == null) return fallback
    return AcpOfferValidity(start ?: fallback?.startDate.orEmpty(), end ?: fallback?.endDate.orEmpty())
}

/** Drops dated offers outside their effective window while retaining offers with no dates. */
internal fun AcpProduct.isWithinOfferValidity(fallback: AcpOfferValidity? = null, nowMillis: Long = System.currentTimeMillis()): Boolean {
    val start = offerBoundary(validFrom, false) ?: offerBoundary(fallback?.startDate, false)
    val end = offerBoundary(validTo, true) ?: offerBoundary(fallback?.endDate, true)
    return (start == null || start <= nowMillis) && (end == null || end >= nowMillis)
}

private fun offerBoundary(raw: String?, end: Boolean): Long? {
    if (raw?.contains('T') == true) {
        val value = raw.replace(Regex("\\.([0-9]{3})[0-9]+"), ".$1")
        for (pattern in listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mmXXX", "yyyy-MM-dd'T'HH:mm:ss")) {
            val position = java.text.ParsePosition(0)
            val date = java.text.SimpleDateFormat(pattern, java.util.Locale.ROOT).apply { isLenient = false }.parse(value, position)
            if (date != null && position.index == value.length) return date.time
        }
    }
    return parseAcpDate(raw)?.apply {
        if (end) { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999) }
    }?.timeInMillis
}

internal fun AcpProduct.visibleOffers(additional: List<AcpOffer> = emptyList(),
    savedValidity: (AcpOfferFamily) -> AcpOfferValidity? = { null }, nowMillis: Long = System.currentTimeMillis()): List<AcpOffer> {
    fun valid(offer: AcpOffer): Boolean = offer.enabled &&
        (offerBoundary(offer.validFrom, false)?.let { it <= nowMillis } ?: true) &&
        (offerBoundary(offer.validTo, true)?.let { it >= nowMillis } ?: true)
    val direct = offers().filter { valid(it) && isWithinOfferValidity(savedValidity(it.family), nowMillis) }
    val campaigns = additional.filter { valid(it) &&
        (if (it.validFrom != null || it.validTo != null) true else isWithinOfferValidity(savedValidity(it.family), nowMillis)) }
    return (direct + campaigns).sortedByDescending { offerBoundary(it.validFrom, false) ?: Long.MIN_VALUE }
        .distinctBy { it.family }.forAutomaticDisplay()
}

internal fun AcpProduct.normalPrice(nowMillis: Long = System.currentTimeMillis(), fallback: AcpOfferValidity? = null): BigDecimal? =
    if (offers().any { it.family == AcpOfferFamily.DE_POR } && !isWithinOfferValidity(fallback, nowMillis)) previousValue ?: value else value

internal fun AcpOffer.validityFor(product: AcpProduct, fallback: AcpOfferValidity?): AcpOfferValidity? =
    if (validFrom != null || validTo != null) AcpOfferValidity(normalizeAcpDate(validFrom).orEmpty(), normalizeAcpDate(validTo).orEmpty())
    else product.offerValidityOr(fallback)

internal object AcpProductParser {
    fun page(root: JSONObject, requestedPage: Int): AcpProductPage {
        val array = root.optJSONArray("items") ?: throw AcpFailure("A ACP retornou produtos em um formato não reconhecido.")
        val provider = root.optString("nrdProvider").takeIf { it.isNotBlank() }
        val items = (0 until array.length()).map { product(array.optJSONObject(it) ?: throw AcpFailure("A ACP retornou um produto inválido.")).copy(provider = provider) }
        val page = root.optInt("pageIndex", requestedPage).coerceAtLeast(0)
        val totalPages = root.optInt("totalPages", if (items.isEmpty()) 0 else page + 1).coerceAtLeast(0)
        val totalCount = root.optInt("totalCount", items.size).coerceAtLeast(0)
        return AcpProductPage(items, page, totalPages, totalCount)
    }

    private fun product(item: JSONObject): AcpProduct {
        val code = item.text("code").orEmpty(); val barcode = item.text("barCode").orEmpty()
        val description = item.text("description") ?: throw AcpFailure("A ACP retornou um produto sem descrição.")
        val categories = item.optJSONArray("productCategories"); val aux = item.optJSONArray("auxDescriptions")
        return AcpProduct(
            id = item.text("id") ?: "$code|$barcode|$description", code = code, barcode = barcode, description = description,
            value = item.decimal("value"), previousValue = item.decimal("previousValue"), clubValue = item.decimal("clubValue"),
            wholesaleValue = item.decimal("wholesaleValue"), wholesaleQuantity = item.decimal("wholesaleQuantity"), quantityTake = item.decimal("quantityTake"), quantityPay = item.decimal("quantityPay"),
            cashback = item.decimal("cashback"), cashbackValue = item.decimal("cashbackValue"), secondUnitDiscount = item.decimal("secondUnitDiscount"), unitLimitPerCPF = item.decimal("unitLimitPerCPF"),
            unit = item.optJSONObject("unit")?.text("description"), categories = if (categories == null) emptyList() else (0 until categories.length()).mapNotNull { categories.optJSONObject(it)?.text("description") },
            stockQuantity = item.decimal("stockQuantity"), dueDate = item.text("dueDate"), packageQuantity = item.decimal("packageQuantity"), packageType = item.optJSONObject("packageType")?.text("description"),
            characteristic = item.text("characteristic"), contentQuantity = item.decimal("contentQuantity"), contentUnit = item.text("contentUnit"), productFamily = item.optJSONObject("productFamily")?.text("description"),
            auxDescriptions = if (aux == null) emptyList() else (0 until aux.length()).mapNotNull { aux.optString(it).trim().takeIf { text -> text.isNotEmpty() && text != "null" } },
            validFrom = firstText(item, "startDate", "initialDate", "validFrom", "startAt", "offerStartDate"),
            validTo = firstText(item, "endDate", "finalDate", "validTo", "endAt", "offerEndDate"),
            imageUrl = firstText(item, "imageUrl", "imagePath")?.takeIf { it.startsWith("https://") },
            detailsJson = item.toString(),
            brand = item.optJSONObject("brand")?.let { firstText(it, "description", "name") }
                ?: firstText(item, "brandName", "marca")
                ?: if (item.opt("brand") is String) item.text("brand") else null
        )
    }
    private fun firstText(item: JSONObject, vararg keys: String): String? = keys.asSequence().mapNotNull { item.text(it) }.firstOrNull()
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
    private fun JSONObject.decimal(key: String): BigDecimal? { val raw = text(key) ?: return null; if (!Regex("[0-9]+([.,][0-9]+)?").matches(raw)) return null; return raw.replace(',', '.').toBigDecimalOrNull() }
}

internal data class AcpSearchRequest(
    val field: AcpSearchField,
    val query: String,
    val textTerms: List<String>,
    val sizeValue: BigDecimal? = null,
    val sizeUnit: String? = null,
    val qualifiers: List<String> = emptyList(),
    val hashGroups: List<String> = emptyList()
)

private val acpMeasurePattern = Regex("(?<![\\p{L}])(\\d+(?:[.,]\\d+)?)\\s*(mililitros?|ml|litros?|l|quilogramas?|kg|gramas?|g)\\b", RegexOption.IGNORE_CASE)

internal fun normalizeAcpSearchText(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")
    .lowercase(java.util.Locale.ROOT)
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()

private fun canonicalAcpMeasure(value: String, unit: String): Pair<BigDecimal, String>? {
    val amount = value.replace(',', '.').toBigDecimalOrNull() ?: return null
    val normalizedUnit = normalizeAcpSearchText(unit)
    return when {
        normalizedUnit in setOf("ml", "mililitro", "mililitros") -> amount to "ml"
        normalizedUnit in setOf("l", "litro", "litros") -> amount.multiply(BigDecimal(1000)) to "ml"
        normalizedUnit in setOf("g", "grama", "gramas") -> amount to "g"
        normalizedUnit in setOf("kg", "quilograma", "quilogramas") -> amount.multiply(BigDecimal(1000)) to "g"
        else -> null
    }
}

internal fun acpSearchRequest(rawQuery: String): AcpSearchRequest {
    val clean = rawQuery.trim()
    val numeric = clean.all(Char::isDigit)
    val field = when {
        !numeric -> AcpSearchField.DESCRIPTION
        clean.length in setOf(8, 12, 13, 14) -> AcpSearchField.BARCODE
        else -> AcpSearchField.CODE
    }
    if (field != AcpSearchField.DESCRIPTION) return AcpSearchRequest(field, clean, emptyList())

    // Hash groups are interchangeable: product#brand and brand#product.
    // Normalize before sorting so accents and order cannot change the search.
    val measure = acpMeasurePattern.find(clean)
    val canonicalMeasure = measure?.let { canonicalAcpMeasure(it.groupValues[1], it.groupValues[2]) }
    val queryWithoutMeasure = if (measure != null) clean.replaceRange(measure.range, " ") else clean
    val parsedGroups = queryWithoutMeasure.split('#').map(::normalizeAcpSearchText).filter { it.isNotBlank() }
    val hashGroups = if ('#' in clean && parsedGroups.size >= 2) parsedGroups.distinct().sorted() else emptyList()
    val groups = if (hashGroups.size >= 2) hashGroups else parsedGroups
    val terms = groups.firstOrNull().orEmpty().split(' ').filter { it.length >= 2 }
    val seed = terms.firstOrNull() ?: normalizeAcpSearchText(clean).substringBefore(' ').ifBlank { clean }
    return AcpSearchRequest(
        field = field,
        query = seed,
        textTerms = terms,
        sizeValue = canonicalMeasure?.first,
        sizeUnit = canonicalMeasure?.second,
        qualifiers = groups.drop(1),
        hashGroups = hashGroups.takeIf { it.size >= 2 }.orEmpty()
    )
}

private fun String.hasAcpQualifier(qualifier: String): Boolean {
    val words = normalizeAcpSearchText(this).split(' ')
    val target = qualifier.replace(" ", "")
    for (start in words.indices) {
        val candidate = StringBuilder()
        for (index in start until words.size) {
            candidate.append(words[index])
            if (candidate.length >= target.length) {
                if (candidate.toString() == target) return true
                break
            }
        }
    }
    return false
}

internal fun AcpProduct.matchesAcpSearch(rawQuery: String): Boolean =
    matchesAcpSearch(acpSearchRequest(rawQuery))

internal fun AcpProduct.matchesAcpSearch(request: AcpSearchRequest): Boolean {
    if (request.field != AcpSearchField.DESCRIPTION) return false
    val productFields = listOfNotNull(description, characteristic, productFamily, contentUnit, unit) + auxDescriptions
    val searchable = normalizeAcpSearchText(productFields.joinToString(" ")).split(' ')
    if (request.hashGroups.isNotEmpty()) {
        // Require every group, without treating the first as a mandatory product.
        // Whole compounds prevent brand prefixes and separated pieces from matching.
        fun brandMatches(group: String) = brand?.hasAcpQualifier(group) == true
        val explicitBrand = request.hashGroups.any(::brandMatches)
        fun productMatches(group: String) = productFields.any { it.hasAcpQualifier(group) } ||
            (explicitBrand && group.split(' ').all { term -> searchable.any { it.contains(term) } })
        if (request.hashGroups.none(::productMatches) ||
            request.hashGroups.any { !productMatches(it) && !brandMatches(it) }) return false
    } else {
        if (request.textTerms.any { term -> searchable.none { it.contains(term) } }) return false
        val brandFields = productFields + listOfNotNull(brand)
        if (request.qualifiers.any { qualifier -> brandFields.none { it.hasAcpQualifier(qualifier) } }) return false
    }

    val wantedValue = request.sizeValue ?: return true
    val wantedUnit = request.sizeUnit ?: return true
    val productMeasures = buildList {
        acpMeasurePattern.findAll(description).forEach { match ->
            canonicalAcpMeasure(match.groupValues[1], match.groupValues[2])?.let(::add)
        }
        if (contentQuantity != null && contentUnit != null) {
            canonicalAcpMeasure(contentQuantity.toPlainString(), contentUnit)?.let(::add)
        }
        if (packageQuantity != null && packageType != null) {
            acpMeasurePattern.findAll(packageQuantity.toPlainString() + " " + packageType).forEach { match ->
                canonicalAcpMeasure(match.groupValues[1], match.groupValues[2])?.let(::add)
            }
        }
    }
    return productMeasures.any { (value, unit) -> unit == wantedUnit && value.compareTo(wantedValue) == 0 }
}

private suspend fun AcpApi.searchProductsOnce(field: AcpSearchField, query: String, category: AcpCategory?, page: Int): AcpProductPage {
    val parameters = mutableListOf("pageSize" to "20", "pageIndex" to page.toString(), field.parameter to query)
    category?.let { parameters.add("productCategoryIds" to it.id) }
    return AcpProductParser.page(getFresh("Product/all", parameters), page).prioritizeExact(field, query)
}

private fun AcpProductPage.hasExact(field: AcpSearchField, query: String): Boolean = when (field) {
    AcpSearchField.BARCODE -> items.any { it.barcode == query }
    AcpSearchField.CODE -> items.any { it.code == query }
    AcpSearchField.DESCRIPTION -> items.any { it.description.equals(query, ignoreCase = true) }
}

/**
 * The Consultar Produtos screen asks all three fields at once. AcpApi serializes authenticated
 * reads, so allowing all three to hit Product/all turned one tap into several sequential HTTP
 * round-trips. Only the field that can realistically answer the typed value performs I/O here.
 * Numeric identifiers try the most likely kind first and only fall back to the other identifier
 * when there is no exact match. Text goes straight to description.
 */
internal suspend fun AcpApi.searchProducts(field: AcpSearchField, query: String, category: AcpCategory?, page: Int, forceFresh: Boolean = false): AcpProductPage {
    require(query.isNotBlank() && query.length <= 200 && page >= 0)
    val clean = query.trim()
    val numeric = clean.all(Char::isDigit)
    val looksLikeBarcode = numeric && clean.length in setOf(8, 12, 13, 14)
    val preferredField = when {
        !numeric -> AcpSearchField.DESCRIPTION
        looksLikeBarcode -> AcpSearchField.BARCODE
        else -> AcpSearchField.CODE
    }

    // The unified UI invokes this method for BARCODE, CODE and DESCRIPTION. Returning an empty
    // page for the two non-preferred invocations prevents duplicate network work while preserving
    // the single search box contract.
    if (field != preferredField) return AcpProductPage(emptyList(), page, 0, 0)

    if (preferredField == AcpSearchField.DESCRIPTION) {
        return descriptionSearch(clean, category, page, forceFresh)
    }

    val first = searchProductsOnce(preferredField, clean, category, page)
    if (page != 0 || first.hasExact(preferredField, clean)) {
        return first
    }

    val alternate = if (preferredField == AcpSearchField.BARCODE) AcpSearchField.CODE else AcpSearchField.BARCODE
    val second = searchProductsOnce(alternate, clean, category, 0)
    return when {
        second.hasExact(alternate, clean) -> second
        first.items.isNotEmpty() -> first
        else -> second
    }
}

/**
 * Numeric consultation checks both fields, without scanning the upstream catalogue.
 * Other screens keep their exact-first lookup contract.
 */
internal suspend fun AcpApi.searchConsultationCodes(query: String, page: Int): AcpProductPage {
    require(query.isNotEmpty() && query.all { it in '0'..'9' } && page >= 0)
    val preferred = if (query.length in setOf(8, 12, 13, 14)) AcpSearchField.BARCODE else AcpSearchField.CODE
    val alternate = if (preferred == AcpSearchField.BARCODE) AcpSearchField.CODE else AcpSearchField.BARCODE

    var failure: IOException? = null
    val pages = listOf(preferred, alternate).mapNotNull { field ->
        try {
            searchProductsOnce(field, query, null, page)
        } catch (unauthorized: AcpUnauthorized) {
            throw unauthorized
        } catch (unavailable: IOException) {
            failure = unavailable
            null
        }
    }
    if (pages.isEmpty()) throw checkNotNull(failure)
    val items = pages.flatMap { it.items }
        .filter { it.code.contains(query) || it.barcode.contains(query) }
        .distinctBy { it.code to it.barcode }
    return AcpProductPage(items, page, pages.maxOf { it.totalPages }, items.size)
        .withMatchingCodeHints(this, query)
}

/**
 * Bounded lookup for live suggestions shown while the user types.
 * Full description search uses a larger page budget; autocomplete never waits for the whole catalog.
 * Numeric suggestions use the same bounded, dual-field lookup as explicit numeric consultation.
 */
internal suspend fun AcpApi.searchProductsSuggestion(query: String, page: Int = 0): AcpProductPage {
    val clean = query.trim()
    require(clean.isNotBlank() && clean.length <= 200 && page >= 0)
    if (clean.all { it in '0'..'9' }) return searchConsultationCodes(clean, page)
    val request = acpSearchRequest(clean)
    return collectAccentDescription(clean, request, null, preview = true).page(page)
}

/** Re-query the selected identity, never pick the first partial barcode match. */
internal suspend fun AcpApi.refreshProduct(selected: AcpProduct): AcpProduct {
    val filters = buildList {
        if (selected.code.isNotBlank()) add("code" to selected.code)
        if (selected.barcode.isNotBlank()) add("barCode" to selected.barcode)
    }
    if (filters.isEmpty()) throw AcpFailure("Produto sem código para atualizar. Faça uma nova busca.")
    val matches = mutableListOf<AcpProduct>()
    for (index in 0 until 10) {
        val page = AcpProductParser.page(get("Product/all", filters + listOf("pageIndex" to index.toString(), "pageSize" to "50")), index)
        matches.addAll(page.items.filter { candidate ->
            (selected.code.isBlank() || candidate.code == selected.code) &&
                (selected.barcode.isBlank() || candidate.barcode == selected.barcode)
        })
        if (matches.size > 1) throw AcpFailure("A ACP retornou mais de um cadastro com esses códigos. Confira o produto na ACP.")
        if (page.items.isEmpty() || index + 1 >= page.totalPages) {
            return matches.singleOrNull() ?: throw AcpFailure("Produto não encontrado na atualização. Faça uma nova busca.")
        }
    }
    throw AcpFailure("Não foi possível confirmar o produto entre os resultados da ACP. Refine a busca.")
}

internal suspend fun AcpApi.categories(): List<AcpCategory> {
    val result = mutableListOf<AcpCategory>()
    for (page in 0 until 20) {
        val root = get("ProductCategory/all", listOf("pageSize" to "100", "pageIndex" to page.toString()))
        val items = root.optJSONArray("items") ?: throw AcpFailure("Não foi possível carregar as categorias ACP.")
        for (index in 0 until items.length()) { val item = items.optJSONObject(index) ?: continue; if (!item.isNull("id") && !item.isNull("description")) result.add(AcpCategory(item.get("id").toString(), item.getString("description"))) }
        if (page + 1 >= root.optInt("totalPages", 1) || items.length() == 0) return result.distinctBy { it.id }
    }
    throw AcpFailure("A lista de categorias ACP excedeu o limite da consulta.")
}

/**
 * Loads one server page of categories that can carry an explicit offer. The carousel
 * asks for successive pages in the background and performs the final ordering locally,
 * so the 30-item UI pages are slices of one global price-sorted catalog.
 */
internal suspend fun AcpApi.featuredOffersPage(page: Int = 0, forceFresh: Boolean = false): AcpFeaturedPage {
    require(page >= 0)
    val promotionCategories = liveProductCategories().filter { category ->
        val normalized = category.description.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
        normalized in setOf(
            "depor", "clubedevantagens", "clubvantagens", "levepague", "leveepague",
            "cashback", "cashbackpercentual", "cashbackvalor", "segundaunidade",
            "descontosegundaunidade", "oferta"
        )
    }
    if (promotionCategories.isEmpty()) return AcpFeaturedPage(emptyList(), false)

    val deduplicated = linkedMapOf<String, AcpProduct>()
    var hasMore = false
    promotionCategories.forEach { category ->
        val parameters = listOf(
            // Keep the UI at 30 items, but fetch a larger ACP page so the global
            // price ordering is not reset at every screen page.
            "pageSize" to "100",
            "pageIndex" to page.toString(),
            "productCategoryIds" to category.id
        )
        val response = if (forceFresh) getFresh("Product/all", parameters) else get("Product/all", parameters)
        val result = AcpProductParser.page(response, page)
        hasMore = hasMore || page + 1 < result.totalPages
        result.items.forEach { product ->
            val key = product.id.ifBlank { "${product.code}|${product.barcode}" }
            deduplicated.putIfAbsent(key, product)
        }
    }

    val items = deduplicated.values.asSequence()
        .filter { product -> product.isWithinOfferValidity() }
        .flatMap { product ->
            product.offers().asSequence()
                // Cashback is shown in the product detail, but is not an immediate price
                // reduction and therefore must not be ranked as a "cheap" offer here.
                .filter { offer ->
                    offer.family != AcpOfferFamily.PRICE &&
                        offer.family != AcpOfferFamily.CASHBACK &&
                        offer.family != AcpOfferFamily.CASHBACK_VALUE &&
                        offer.price != null && offer.referencePrice != null &&
                        offer.price < offer.referencePrice
                }
                .map { offer -> AcpFeaturedOffer(product, offer) }
        }
        .sortedWith(
            compareBy<AcpFeaturedOffer> { it.offer.price }
                .thenByDescending { item ->
                    val reference = item.offer.referencePrice
                    val price = item.offer.price
                    if (reference != null && price != null) reference.subtract(price) else BigDecimal.ZERO
                }
                .thenBy { it.product.description }
        )
        .distinctBy { "${it.product.id}|${it.offer.family}" }
        .toList()
    return AcpFeaturedPage(items, hasMore)
}

internal suspend fun AcpApi.featuredOffers(page: Int = 0): List<AcpFeaturedOffer> =
    featuredOffersPage(page).items
