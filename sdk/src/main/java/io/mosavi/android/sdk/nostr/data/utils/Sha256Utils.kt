package io.mosavi.android.sdk.nostr.data.utils

import java.security.MessageDigest


object Sha256Utils {

    fun digest(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    @OptIn(ExperimentalStdlibApi::class)
    fun digestPubkeys(pubkeyA: String, pubkeyB: String): String {
        val content = if (pubkeyA > pubkeyB) {
            "$pubkeyB$pubkeyA"
        } else {
            "$pubkeyA$pubkeyB"
        }
        return digest(content.toByteArray()).toHexString()
    }
}
