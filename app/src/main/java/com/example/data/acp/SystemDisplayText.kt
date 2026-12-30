package com.example.data.acp

// Presentation only: never use this conversion for provider IDs, product codes,
// credentials, requests, persisted data, or campaign matching against the server.
private val systemName = Regex(
    """(?<![\p{L}\p{N}_])(?:(a|da|na|à|pela)\s+)?(ACP[\s-]*tech|Sistema\s+Tech|ACP)(?![\p{L}\p{N}_])""",
    RegexOption.IGNORE_CASE
)

internal fun systemDisplayText(text: String, showTechnicalNames: Boolean = false): String {
    if (showTechnicalNames) return text
    return systemName.replace(text) { match ->
        val article = match.groupValues[1]
        val name = if (match.groupValues[2].equals("ACP", ignoreCase = true)) "Sistema" else "Sistema Novo"
        val replacement = when (article.lowercase()) {
            "a" -> "o"
            "da" -> "do"
            "na" -> "no"
            "à" -> "ao"
            "pela" -> "pelo"
            else -> ""
        }
        if (replacement.isEmpty()) name
        else (if (article.first().isUpperCase()) replacement.replaceFirstChar { it.uppercaseChar() } else replacement) + " " + name
    }
}
