package com.example.data.acp

/** Only authenticated management or registered accounts receive this feature. */
internal fun campaignsOwnerForSession(signedIn: Boolean, email: String?, uid: String?, grantedUid: String?): String? {
    if (!signedIn || uid.isNullOrBlank()) return null
    val account = email?.trim()?.lowercase()
    return uid.takeIf {
        account == "mestre@nrdlojas.com" ||
            ((account == "admin@nrdlojas.com" || account?.endsWith("@usuarios.nrdlojas.com") == true) && grantedUid == uid)
    }
}
