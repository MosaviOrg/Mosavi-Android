package io.mosavi.android.base.firebase.model

import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.util.toJson
import com.squareup.moshi.JsonClass

open class PushMessage(
    val msgType: Int,
    val chatType: Int,
    val chatId: String?,
    var username: String,
    var content: String,
    val eventId: String,
    var extra: String? = PushMessageExtra(PushVersion.V2.value).toJson(),
    var groupName: String? = null,
    var mentions: List<String>? = null,
    var pubkey: String? = null,
    var genPubkey: String? = null,
    /**
     * Not used by notifications; currently used by the call feature
     */
    var members: List<String>? = null,
    var shouldRing: Boolean = false,
    val voipData: String? = null,
    var kind: Int? = null,
    var channelName: String? = null,
) {

    /**
     *  pair<final notification content, whether truncated>
     */

    fun encryptContent(content: String, priKey: String, pubkey: String): String {
        return Nip44v2.encrypt(content, priKey, pubkey)

    }
}

class IOSVoipData(val type: String = "CALL_INITIATED", val uuid: String, val handle: String)

// Don't add @JsonClass(generateAdapter = true): this class extends :sdk's MessageExtra across modules, and when KSP processes compiled output
// it can't see the @Json aliases on the parent constructor parameters, so the generated adapter would use camelCase keys like fileName / fileKey / mentionAll,
// which don't match the file_name / file_key / mention_all written by MessageExtraJsonAdapter.
// Compare: VoiceExtra in the same module extends the same parent and its aliases work -- the only difference is the module boundary.
// Currently the reflective adapter is used, with the same result as the generated one (fileName isn't in this class's primary constructor, so the annotation isn't found either),
// so the read-modify-write round trip of voice push extras loses file_key / file_name / file_size;
// duration has no alias, so it's kept. The proper fix is to use a Map instead of a strong type for that round trip; see the VOICE branch in DBOperatorManager.
open class PushMessageExtra(var version: Int?) : MessageExtra()

enum class PushVersion(val value: Int) {
    // Not encrypted
    V1(1),

    // Encrypted
    V2(2);
}

class PushToken(val fcmToken: String, val apnsToken: String = "")

@JsonClass(generateAdapter = true)
class NotificationData(
    val msgType: Int,
    val chatType: Int,
    val chatId: String,
    var username: String,
    var content: String,
    val eventId: String,
    val extra: String?,
    var groupName: String?,
    val mentions: String?,
    var pubkey: String?,
    var genPubkey: String?,
    val userPubkey: String? = null,
    var channelName: String? = null,
    /** Call push: carried by incoming-call wake-ups, not by missed call notifications. */
    val voipData: String? = null,
)

class PushMute(val chatId: String, val chatType: Int, val isMute: Boolean)

data class PushCallExtra(val duration: Long?, val roomID: String?, val callType: String?)
