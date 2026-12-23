package com.example.data

import java.text.Normalizer
import java.util.Locale

object ProductStandards {
    val officialCategories = listOf(
        "Açougue",
        "Cafeteria",
        "Frios",
        "Hortifruti",
        "Mercearia",
        "Padaria"
    )

    private val unitReplacements = mapOf(
        "QUILOGRAMA" to "KG",
        "KILOGRAMA" to "KG",
        "QUILO" to "KG",
        "KILO" to "KG",
        "GRAMA" to "G",
        "LITRO" to "L",
        "MILILITRO" to "ML",
        "UNIDADE" to "UN"
    )

    private val explicitUnitPattern = Regex(
        "(?<![\\p{L}\\p{N}_])(${unitReplacements.keys.joinToString("|")})(?![\\p{L}\\p{N}_])",
        RegexOption.IGNORE_CASE
    )

    fun isOfficialCategory(category: String): Boolean = category in officialCategories

    fun categoryId(value: String): String = Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .ifBlank { "categoria" }

    fun categoryFromSuggestion(value: String): String? {
        val normalizedSuggestion = categoryKey(value)
        return officialCategories.firstOrNull { categoryKey(it) == normalizedSuggestion }
    }

    private val nameLocale = Locale.forLanguageTag("pt-BR")
    private val nameToken = Regex("[\\p{L}\\p{M}\\p{N}]+")
    private val connectors = setOf(
        "a", "as", "à", "às", "ao", "aos", "o", "os", "de", "da", "das", "do", "dos",
        "e", "ou", "em", "no", "na", "nos", "nas", "com", "sem", "por", "para", "pelo",
        "pela", "pelos", "pelas", "entre"
    )
    // Siglas técnicas e medidas que não devem virar palavras nem perder sua identidade.
    private val technicalAcronyms = setOf(
        "UHT", "EAN", "GTIN", "SKU", "USB", "LED", "TV", "HDMI", "LCD", "OLED", "RGB",
        "NFC", "UV", "FPS", "DVD", "CD", "CPF", "CNPJ", "PVC", "XL", "XXL"
    )
    private val compactMeasure = Regex("([0-9]+)(KG|MG|G|ML|L|UN|CM|MM)", RegexOption.IGNORE_CASE)

    /** Presentation only: preserve spelling, digits, spacing, punctuation and accents. */
    fun formatProductName(name: String): String {
        var firstWord = true
        return nameToken.replace(name) { match ->
            val token = match.value
            val lower = token.lowercase(nameLocale)
            val upper = token.uppercase(nameLocale)
            val measure = compactMeasure.matchEntire(token)
            val isFirst = firstWord
            if (token.any(Char::isLetter)) firstWord = false
            when {
                measure != null -> measure.groupValues[1] + titleWord(measure.groupValues[2].lowercase(nameLocale))
                token.any(Char::isDigit) -> token
                upper in technicalAcronyms -> upper
                !isFirst && lower in connectors -> lower
                !isFirst && lower in setOf("c", "s") && name.getOrNull(match.range.last + 1) == '/' -> lower
                else -> titleWord(lower)
            }
        }
    }

    private fun titleWord(lower: String): String = lower.replaceFirstChar { it.titlecase(nameLocale) }

    /** Existing unit normalization plus the shared title style at the write boundary. */
    fun normalizeProductName(name: String): String = formatProductName(explicitUnitPattern.replace(name) { match ->
        unitReplacements.getValue(match.value.uppercase(Locale.ROOT))
    }).trim()

    fun searchNameFrom(name: String): String = Normalizer.normalize(name.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")

    private fun categoryKey(value: String): String = Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace(Regex("\\s+"), "")
}
