package com.example.data.avaria

import java.text.Normalizer
import java.util.Locale

internal data class AvariaLabelText(
    val weightGrams: Long? = null,
    val expiry: String? = null,
    val manufactured: String? = null,
    val lot: String? = null
)

private val weightField = Regex(
    """(?m)^[ \t]*PESO(?:[ \t]+(?:LIQUIDO|LIQ\.?))?[ \t]*:?[ \t]*(\d{1,6}(?:[.,]\d{1,3})?)[ \t]*(KG|G)\b"""
)
private val datePattern = """(\d{2})[/-](\d{2})[/-](20\d{2}|\d{2})(?!\d)"""
private val expiryField = Regex("""\b(?:VALIDADE|VALIDO ATE)[ \t]*:?[ \t]*$datePattern""")
private val manufacturingField = Regex("""\b(?:FABRICADO EM|FABRICACAO|FAB\.?)[: \t]*$datePattern""")
private val lotField = Regex("""(?m)^[ \t]*LOTE[ \t]*:[ \t]*([0-9A-Z][0-9A-Z./_-]{0,39})(?![0-9A-Z./_-])""")
private val diacritics = Regex("\\p{M}+")

internal fun parseAvariaLabelText(text: String): AvariaLabelText {
    val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(diacritics, "").uppercase(Locale.ROOT)
    fun strictlyOneNumber(field: Regex): MatchResult? = field.findAll(normalized).singleOrNull()
    fun date(field: Regex): String? = strictlyOneNumber(field)?.let {
        val (_, day, month, year) = it.groupValues
        val yyyy = if (year.length == 2) "20$year" else year
        "$day/$month/$yyyy".takeIf(::validAvariaDate)
    }
    val weight = strictlyOneNumber(weightField)?.let {
        val (_, value, unit) = it.groupValues
        if (unit == "KG") parseAvariaAmount(value, "kg")
        else value.toLongOrNull()?.takeIf { grams -> grams > 0 }
    }
    return AvariaLabelText(weight, date(expiryField), date(manufacturingField),
        strictlyOneNumber(lotField)?.groupValues?.get(1))
}
