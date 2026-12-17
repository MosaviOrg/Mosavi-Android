package io.mosavi.android.sdk.nostr.data.utils

import io.mosavi.android.sdk.util.L
import fr.acinq.secp256k1.Secp256k1


object SchnorrUtils {
    val secp256k1 = Secp256k1.get()

    fun sign(data: ByteArray, privKey: ByteArray): ByteArray {
        return secp256k1.signSchnorr(data, privKey, null)
    }

    fun verifySignature(
        signature: ByteArray,
        data: ByteArray,
        pubKey: ByteArray,
    ): Boolean {
        try {
            return secp256k1.verifySchnorr(signature, data, pubKey)
        } catch (e: Exception) {
            e.printStackTrace()
            L.e(e)
            return false
        }
    }
}
