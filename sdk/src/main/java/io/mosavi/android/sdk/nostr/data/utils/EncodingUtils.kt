package io.mosavi.android.sdk.nostr.data.utils

import io.mosavi.android.sdk.util.decodeHex
import fr.acinq.secp256k1.Hex


object EncodingUtils {
    const val NPUB = "npub"
    const val NSEC = "nsec"
    const val NOTE = "note"
    const val EVENT = "event"
    const val NOSTR_SCHEME = "nostr"

    fun hexToNpub(pubkey: String?): String {
        return if (pubkey.isNullOrEmpty()) "" else Bech32.encode(NPUB, pubkey.decodeHex())
    }

    fun hexToNsec(privkey: String): String {
        return Bech32.encode(NSEC, privkey.decodeHex())
    }

    fun npubToHex(npub: String): String? {
        if (!npub.startsWith(NPUB + 1)) return null
        return runCatching { Hex.encode(Bech32.decodeBytes(npub).second) }.getOrNull()
    }

    fun nsecToHex(nsec: String): String? {
        if (!nsec.startsWith(NSEC + 1)) return null
        return runCatching { Hex.encode(Bech32.decodeBytes(nsec).second) }.getOrNull()
    }

    fun npubToNostrUri(pubkeyHex: String?): String {
        return "$NOSTR_SCHEME:${hexToNpub(pubkeyHex ?: "")}"
    }

    fun npubNostrUriToNpubHex(uri: String?): String? {
        if (uri?.startsWith(NOSTR_SCHEME, true) == false) return null
        return runCatching {
            return npubToHex(
                uri?.substring("$NOSTR_SCHEME:".length) ?: ""
            )
        }.getOrNull()
    }

    fun npubShortKey(npub: String): String {
        val n = npub.replace("npub1", "")
        return n.substring(0, 4) + ":" + n.substring(n.length - 4, n.length)
    }

    fun pubkeyShortKey(pubkey: String?): String {
        pubkey?.let {
            try {
                val n = hexToNpub(pubkey)
                return npubShortKey(n)
            } catch (e: Exception) {
                return ""
            }
        } ?: run { return "" }
    }
}
