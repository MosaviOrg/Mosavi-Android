package io.mosavi.android.home.util

import android.os.Parcel
import io.mosavi.android.home.model.RecallMessageCache
import io.mosavi.android.home.model.UserNameMentionable
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.linkedin.android.spyglass.mentions.MentionsEditable

object RecallMessageCacheManager {

    fun save(
        messageId: String,
        content: CharSequence,
        quoteId: String?,
        mentions: List<UserNameMentionable>
    ) {
        MossKV.getSecretKV().putBytesWithExpireTime(
            messageId,
            recallMessageToByteArray(
                RecallMessageCache(
                    messageId,
                    MossSDK.getTimestamp(),
                    if (content is MentionsEditable) content else MentionsEditable(
                        content
                    ),
                    quoteId,
                    mentions
                )
            ),
            RemoteConfigUtils.getChatConfig().delayReeditDuration + 10 * 60
        )
    }

    fun get(messageId: String?): RecallMessageCache? {
        if (messageId.isNullOrEmpty()) {
            return null
        }
        return MossKV.getSecretKV().getBytes(messageId, null)?.let {
            byteArrayToRecallMessage(it)
        } ?: run {
            null
        }
    }

    fun recallMessageToByteArray(data: RecallMessageCache): ByteArray? {
        try {
            val parcel = Parcel.obtain()
            parcel.writeParcelable(data, 0)
            val byteArray = parcel.marshall()
            parcel.recycle()
            return byteArray
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun byteArrayToRecallMessage(bytes: ByteArray): RecallMessageCache? {
        return try {
            val parcel = Parcel.obtain()
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            val draft =
                parcel.readParcelable<RecallMessageCache>(RecallMessageCache::class.java.classLoader)
            parcel.recycle()
            draft
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}