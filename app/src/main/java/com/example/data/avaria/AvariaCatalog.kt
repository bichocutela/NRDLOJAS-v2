package com.example.data.avaria

import com.example.data.Product
import com.example.data.acp.AcpGatewayClient
import com.example.data.acp.AcpProductParser
import kotlinx.coroutines.withTimeoutOrNull

internal data class AvariaProduct(val code: String, val name: String, val unit: String)

private fun avariaUnitFromCatalog(unit: String?): String =
    if (unit?.trim()?.lowercase() in setOf("kg", "quilo", "quilograma")) "kg" else "un"

internal class AvariaCatalog(private val findLocal: suspend (String) -> Product?) {
    private val gateway by lazy { AcpGatewayClient() }

    suspend fun exact(query: String, scanAsBarcode: Boolean): AvariaProduct? {
        // An identifier typed manually can be an internal code or a retail barcode.
        val isRetailBarcode = query.length in setOf(8, 12, 13, 14)
        if (!scanAsBarcode) {
            findLocal(query)?.takeIf { it.code == query && it.name.isNotBlank() }?.let {
                return AvariaProduct(it.code, it.name, avariaUnitFromCatalog(it.unit))
            }
        }
        if (!query.matches(Regex("[0-9]{1,14}"))) return null
        return withTimeoutOrNull(8_000L) {
            val fields = when {
                scanAsBarcode && isRetailBarcode -> listOf("barCode")
                scanAsBarcode -> emptyList()
                isRetailBarcode -> listOf("code", "barCode")
                else -> listOf("code")
            }
            for (field in fields) {
                val raw = gateway.read("Product/all", listOf(
                    "pageSize" to "20", "pageIndex" to "0", field to query
                ))
                val matches = AcpProductParser.page(raw, 0).items.filter {
                    val exact = if (field == "barCode") it.barcode == query else it.code == query
                    exact && it.description.isNotBlank() && it.code.isNotBlank()
                }.distinctBy { it.code }
                if (matches.size > 1) return@withTimeoutOrNull null
                matches.singleOrNull()?.let {
                    return@withTimeoutOrNull AvariaProduct(it.code, it.description, avariaUnitFromCatalog(it.unit))
                }
            }
            null
        }
    }
}
