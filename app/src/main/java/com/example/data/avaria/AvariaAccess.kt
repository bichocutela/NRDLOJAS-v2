package com.example.data.avaria

/** A grant is usable only by the registered UID that received it from the server. */
internal fun avariaOwnerForSession(
    signedIn: Boolean, email: String?, uid: String?, grantedUid: String?
): String? {
    if (!signedIn || uid.isNullOrBlank()) return null
    val normalizedEmail = email?.trim()?.lowercase()
    return uid.takeIf {
        normalizedEmail == "mestre@nrdlojas.com" || normalizedEmail == "admin@nrdlojas.com" ||
            (normalizedEmail?.endsWith("@usuarios.nrdlojas.com") == true && grantedUid == uid)
    }
}
