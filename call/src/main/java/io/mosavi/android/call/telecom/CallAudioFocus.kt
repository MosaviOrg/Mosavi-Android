package io.mosavi.android.call.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.getSystemService
import io.mosavi.android.call.moduleLog

/**
 * Audio focus. Stream only requests focus via audioswitch after joining; nobody handles ringing and the time before joining,
 * so the client must request it itself, otherwise other apps keep playing music mixed with the ringtone/call audio.
 *
 * With Telecom the system helps handle interruptions because "a call is in progress", but **in no-Telecom mode nobody covers it**,
 * which is the norm on Chinese OEM ROMs after fallback; the ringtone path must request focus itself with or without Telecom.
 *
 * Call and ringtone each hold their own request independently: on answer the ringtone request is released while the call request stays held.
 */
internal class CallAudioFocus(private val context: Context, private val kind: Kind) {

    enum class Kind {
        /** Exclusive for the duration of the call, following the media FGS lifecycle. */
        CALL,

        /** Briefly exclusive while the incoming call rings; other apps resume playback on their own once ringing stops. */
        RINGTONE,
    }

    private var request: AudioFocusRequest? = null

    @Synchronized
    fun request() {
        if (request != null) return
        val audio = context.getSystemService<AudioManager>() ?: return
        val focusRequest = AudioFocusRequest.Builder(
            if (kind == Kind.CALL) {
                AudioManager.AUDIOFOCUS_GAIN
            } else {
                // No MAY_DUCK: an incoming call should stop the music; lowering the volume is not noticeable enough
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            },
        )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (kind == Kind.CALL) {
                            AudioAttributes.USAGE_VOICE_COMMUNICATION
                        } else {
                            AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                        },
                    )
                    .setContentType(
                        if (kind == Kind.CALL) {
                            AudioAttributes.CONTENT_TYPE_SPEECH
                        } else {
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        },
                    )
                    .build(),
            )
            // The call is not muted on focus loss: when higher-priority audio really occurs (e.g. a carrier call),
            // the business side decides how to wrap up; the audio layer does not act on its own
            .setOnAudioFocusChangeListener { change ->
                moduleLog.i("[telecom] audio focus changed kind=$kind change=$change")
            }
            .build()
        val result = runCatching { audio.requestAudioFocus(focusRequest) }.getOrNull()
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            request = focusRequest
        } else {
            // Failing to get focus does not affect the call itself; other apps just will not yield
            moduleLog.e("[telecom] audio focus not granted kind=$kind result=$result")
        }
    }

    @Synchronized
    fun abandon() {
        val focusRequest = request ?: return
        request = null
        runCatching { context.getSystemService<AudioManager>()?.abandonAudioFocusRequest(focusRequest) }
            .onFailure { moduleLog.e("[telecom] abandon audio focus failed kind=$kind: ${it.message}") }
    }
}
