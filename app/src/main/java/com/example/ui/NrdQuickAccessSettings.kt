package com.example.ui

import android.app.StatusBarManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.entrypoints.NrdQuickAccess
import com.example.entrypoints.NrdProductSearchWidget
import com.example.entrypoints.NrdPriceWidget
import com.example.entrypoints.NrdDaysOffWidget
import com.example.entrypoints.NrdQuickAction

@Composable
internal fun NrdQuickAccessSettings() {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    PersonalSettingsSection(
        title = "Atalhos e widgets",
        summary = "Tela inicial e painel rápido do Android",
        expanded = expanded,
        onToggle = { expanded = !expanded }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Widgets", style = MaterialTheme.typography.titleSmall)
                Text("Abra a busca, o leitor ou os encartes direto da tela inicial.",
                    modifier = Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    if (!NrdQuickAccess.pinWidget(context)) Toast.makeText(
                        context, "Na tela inicial, segure um espaço vazio e procure NRD Rápido em Widgets.", Toast.LENGTH_LONG
                    ).show()
                }) { Text("Adicionar widget NRD Rápido") }
                TextButton(onClick = {
                    if (!NrdQuickAccess.pinWidget(context, NrdProductSearchWidget::class.java)) Toast.makeText(
                        context, "Na tela inicial, procure Consultar Código em Widgets.", Toast.LENGTH_LONG
                    ).show()
                }) { Text("Adicionar widget Consultar Código") }
                TextButton(onClick = {
                    if (!NrdQuickAccess.pinWidget(context, NrdPriceWidget::class.java)) Toast.makeText(
                        context, "Na tela inicial, procure Consultar Preços em Widgets.", Toast.LENGTH_LONG
                    ).show()
                }) { Text("Adicionar widget Consultar Preços") }
                TextButton(onClick = {
                    if (!NrdQuickAccess.pinWidget(context, NrdDaysOffWidget::class.java)) Toast.makeText(
                        context, "Na tela inicial, procure Minhas Folgas em Widgets.", Toast.LENGTH_LONG
                    ).show()
                }) { Text("Adicionar widget Minhas Folgas") }
                TextButton(onClick = {
                    if (!com.example.entrypoints.NrdLeafletWidgets.pin(context)) Toast.makeText(
                        context, "Na tela inicial, segure um espaço vazio e procure Encarte Natal/RN em Widgets.", Toast.LENGTH_LONG
                    ).show()
                }) { Text("Adicionar widget Encarte Natal/RN") }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    HorizontalDivider()
                    Text("Atalhos da tela inicial", style = MaterialTheme.typography.titleSmall)
                    NrdQuickAction.entries.forEach { action ->
                        TextButton(onClick = {
                            if (!NrdQuickAccess.pinShortcut(context, action)) Toast.makeText(
                                context, "Se o launcher permitir, segure o ícone do NRD e arraste o atalho.", Toast.LENGTH_LONG
                            ).show()
                        }) { Text("Fixar: ${stringResource(action.label)}") }
                    }
                }
                HorizontalDivider()
                Text("Painel rápido do Android", style = MaterialTheme.typography.titleSmall)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    TextButton(onClick = {
                        NrdQuickAccess.requestTile(context) { result ->
                            val status = when (result) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Botão adicionado ao painel."
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "O botão já está no painel."
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> null
                                else -> "Abra Configurações rápidas, toque em Editar e procure Escanear com NRD."
                            }
                            status?.let { Toast.makeText(context.applicationContext, it, Toast.LENGTH_LONG).show() }
                        }
                    }) { Text("Adicionar ao painel: ${stringResource(R.string.nrd_quick_tile)}") }
                }
                Text("Você também pode editar as Configurações rápidas do Android e adicionar Escanear com NRD.",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}
