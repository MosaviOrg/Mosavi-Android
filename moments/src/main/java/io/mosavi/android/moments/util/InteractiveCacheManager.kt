package io.mosavi.android.moments.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV

object InteractiveCacheManager {

    private const val INTERACTIVE_READ_TIME = "moments_interactive_read_time"

    fun getReadTime(): Long {
        return MossKV.getSecretKV().getLong(INTERACTIVE_READ_TIME, 0)
    }

    fun updateReadTime() {
        MossKV.getSecretKV().putLong(INTERACTIVE_READ_TIME, MossSDK.getTimestamp() * 1000)
    }
}