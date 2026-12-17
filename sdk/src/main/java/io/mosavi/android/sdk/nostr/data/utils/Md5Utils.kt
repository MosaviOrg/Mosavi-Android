package io.mosavi.android.sdk.nostr.data.utils

import java.security.MessageDigest

object Md5Utils {
    fun digest(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)
}