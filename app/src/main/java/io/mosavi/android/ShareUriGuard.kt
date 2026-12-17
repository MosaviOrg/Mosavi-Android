package io.mosavi.android

/**
 * URIs shared from outside only accept content:// provided by other apps. file:// and this app's own Provider content://
 * are readable inside this process; allowing them would let third parties use "share to this app" to send private files such as the conversation DB or key KV as attachments.
 */
internal fun isForeignShareUri(scheme: String?, authority: String?, ownAuthorities: Set<String>): Boolean {
    // uri.authority is already decoded; ContentResolver strips the Android userId at the last @ before resolving the Provider.
    val providerAuthority = authority?.substringAfterLast('@')
    return scheme == "content" && !providerAuthority.isNullOrEmpty() &&
        providerAuthority !in ownAuthorities
}
