package com.example.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.example.data.NordestaoPortalLinks

/** Open the verified HTTPS consumer portal using the browser's own session.
 * NRD never receives the browser cookies, passwords, CPF or activation response.
 */
internal fun openNordestaoPortal(context: Context, offerId: String? = null) {
    val url = offerId?.let(NordestaoPortalLinks::offer) ?: NordestaoPortalLinks.showcase
    try {
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        // Use a browser supporting Custom Tabs, not the loyalty native app, where available.
        CustomTabsClient.getPackageName(context, null)?.let(tab.intent::setPackage)
        tab.launchUrl(context, Uri.parse(url))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Não foi possível abrir o portal. Verifique se há um navegador instalado.", Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "Não foi possível abrir o portal do Nordestão neste aparelho.", Toast.LENGTH_LONG).show()
    }
}
