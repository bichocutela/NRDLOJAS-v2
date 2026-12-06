package com.example.data

/** Configuração pública do ícone sazonal publicada pelo Mestre em config/appSettings. */
data class RemoteLauncherIconSettings(
    val theme: String = "multicolor",
    val startDate: String? = null,
    val endDate: String? = null,
    val revision: Long = 0L,
    val calendarEnabled: Boolean? = null,
    val calendarPeriods: List<LauncherIconPeriod>? = null,
    val fits: Map<String, LauncherIconFit> = emptyMap()
)
