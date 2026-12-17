package io.mosavi.android.sdk.nostr.data.utils

import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils.npubToHex
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.util.isHex
import fr.acinq.secp256k1.Hex
import fr.acinq.secp256k1.Secp256k1
import java.security.SecureRandom


object KeyUtils {
    private val rnd = SecureRandom()
    private val secp256k1 = Secp256k1.get()

    fun generateKeys(): Keys {
        val privkey = generatePrivkey()
        val nsec = EncodingUtils.hexToNsec(privkey)
        val trimmed = nsec.trim()
        val hex = if (isValidPrivkeyHex(trimmed)) trimmed
        else EncodingUtils.nsecToHex(nsec.trim())
        if (hex == null) {
            throw Exception("Invalid private key")
        }
        val pubkey = derivePubkey(hex)
        return Keys(pubkey, privkey)
    }

    private fun generatePrivkey(): String {
        val bytes = ByteArray(32)
        rnd.nextBytes(bytes)
        return Hex.encode(bytes)
    }

    fun derivePubkey(privkey: String): String {
        val bytes = privkey.chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()
        return Hex.encode(
            secp256k1.pubKeyCompress(secp256k1.pubkeyCreate(bytes))
                .copyOfRange(1, 33)
        )
    }

    fun isValidPrivkeyHex(hex: String): Boolean {
        return isValidHexKey(hex) && hex.any { it != '0' } && hex.any { it != '1' }
    }

    fun isValidPubkey(pubkey: String): Boolean {
        return isValidHexKey(pubkey) || npubToHex(pubkey) != null
    }

    fun isValidHexKey(hexKey: String): Boolean {
        return hexKey.length == 64 && hexKey.isHex()
    }

}
