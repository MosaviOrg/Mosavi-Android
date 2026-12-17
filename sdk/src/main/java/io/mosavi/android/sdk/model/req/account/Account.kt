package io.mosavi.android.sdk.model.req.account

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import com.squareup.moshi.JsonClass
import java.io.Serializable

@JsonClass(generateAdapter = true)
class User(
    val pubkey: String,
    /**
     * User key; not stored in MMKV but in the Keystore
     */
    var secretKey: String,
    var isCurrent: Boolean = false,
    var uiMode: String = "Auto",
    var language: String = "",
    var textSize: Float = 16f,
//    var usedRelay: MutableList<String>,
    var notUsedRelay: MutableList<String> = mutableListOf(),
    /**
     * Whether to show notification content
     */
    var notificationPreview: Boolean = true,
    /**
     * Whether pinned chats on the home screen are collapsed
     */
    var homeStickyCollapse: Boolean = false,
    /**
     * Whether login succeeded; true means the next login skips fetching history, which is instead fetched by the app startup logic
     */
    var isLoginSuccess: Boolean = false,
    /**
     * Before 1.6.2: whether voice messages play through the speaker; default false plays through the earpiece
     */
    @Deprecated("Before 1.6.2: whether voice messages play through the speaker; default false plays through the earpiece")
    var speakerPlayable: Boolean = false,
    /**
     * 1.6.2 and later: whether voice messages play through the speaker; default false plays through the earpiece
     */
    var audioPlayable: Boolean = false,
    var envReportVersion: Long = 0,
    var loginTime: Long = 0,
    var isSendButtonVisible: Boolean? = null,
    var createdAt: Long = 0,
) : AccountMetadata(), Serializable {

    companion object {
        const val serialVersionUID = 0L
    }

    fun getNpub(): String {
        return EncodingUtils.hexToNpub(pubkey)
    }

    fun setBotKey(botPubKey: String) {
        if (botPubKey.isNotBlank()) {
            try {
                MossSDK.setBotKey(botPubKey)
            } catch (e: Exception) {
            }
        }
    }

    fun getBotKey(): String {
        return try {
            MossSDK.getBotKey()
        } catch (e: Exception) {
            MossSDK.defaultBotPubkey
        }
    }

    fun getNsec(): String {
        return EncodingUtils.hexToNsec(secretKey)
    }

    fun getAccountMetadata(): AccountMetadata {
        val account = AccountMetadata(
            name = this.name,
            displayName = this.displayName,
            about = this.about,
            picture = this.picture,
            location = this.location,
            gender = this.gender,
        )
        return account
    }

    fun getShowName(): String {
        return if (displayName.isNullOrEmpty()) {
            name?.let { n ->
                if (n.isEmpty()) {
                    EncodingUtils.pubkeyShortKey(pubkey)
                } else {
                    n
                }
            } ?: kotlin.run {
                EncodingUtils.pubkeyShortKey(pubkey)
            }
        } else {
            displayName ?: EncodingUtils.pubkeyShortKey(pubkey)
        }
    }
}