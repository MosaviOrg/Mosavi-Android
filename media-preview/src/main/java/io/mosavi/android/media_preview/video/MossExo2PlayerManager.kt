package io.mosavi.android.media_preview.video

import android.content.Context
import android.os.Message
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import com.shuyu.gsyvideoplayer.cache.ICacheManager
import com.shuyu.gsyvideoplayer.model.VideoOptionModel
import tv.danmaku.ijk.media.exo2.Exo2PlayerManager
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer

/**
 * Customized version of GSY's `Exo2PlayerManager` that tunes ExoPlayer's `LoadControl` for chat video preview.
 *
 * The default [DefaultLoadControl] `bufferForPlaybackMs` is 2500ms -- once the player can render the first frame
 * it still waits until 2.5 seconds of media are buffered before actually starting. This is the main source of first-frame latency (when moov is already at the front).
 * This implementation lowers the threshold to 800ms / 2s after rebuffer, aiming to bring encrypted video first frame down to about 1 second.
 *
 * Injection: `PlayerFactory.setPlayManager(MossExo2PlayerManager.class)`, see
 * the initialization logic in `OpenImageFullInitProvider`.
 *
 * LoadControl timing constraint: GSY's `Exo2PlayerManager.initVideoPlayer` only constructs
 * [IjkExo2MediaPlayer] and configures parameters, **without triggering prepareAsync** (which happens later in the outer `start()`).
 * `IjkExo2MediaPlayer.prepareAsyncInternal` reads the `mLoadControl` field when constructing `ExoPlayer`,
 * so calling `setLoadControl` right after super returns is enough for the ExoPlayer construction to pick it up.
 */
@UnstableApi
class MossExo2PlayerManager : Exo2PlayerManager() {

    override fun initVideoPlayer(
        context: Context,
        msg: Message,
        optionModelList: MutableList<VideoOptionModel>?,
        cacheManager: ICacheManager?,
    ) {
        // First-frame performance anchor: timing starts at 0 here, and every later MossVideoPerf event's elapsedMs is relative to it
        VideoPerfTrace.resetAnchor()
        VideoPerfTrace.mark("init_video_player_start")

        super.initVideoPlayer(context, msg, optionModelList, cacheManager)
        // mediaPlayer is a private field of the parent class, so get the IMediaPlayer interface via getMediaPlayer() and cast
        val player = getMediaPlayer() as? IjkExo2MediaPlayer
        if (player == null) {
            VideoPerfTrace.mark("init_video_player_end_no_player")
            return
        }
        player.setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ MIN_BUFFER_MS,
                    /* maxBufferMs = */ MAX_BUFFER_MS,
                    /* bufferForPlaybackMs = */ BUFFER_FOR_PLAYBACK_MS,
                    /* bufferForPlaybackAfterRebufferMs = */ BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
                )
                .build()
        )
        VideoPerfTrace.markWith(
            "init_video_player_end",
            "bufferForPlaybackMs=$BUFFER_FOR_PLAYBACK_MS bufferAfterRebufferMs=$BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS",
        )
    }

    companion object {
        /** Steady-state buffer target: 15 seconds (the default 50 seconds is excessive for short videos) */
        private const val MIN_BUFFER_MS = 15_000

        /** Buffer ceiling: 50 seconds (same as default; buffer more when memory allows to absorb jitter) */
        private const val MAX_BUFFER_MS = 50_000

        /** First-frame playback threshold: 800ms (the default 2500ms is the main source of first-frame latency) */
        private const val BUFFER_FOR_PLAYBACK_MS = 800

        /** Playback threshold after rebuffer: 2 seconds (the default 5 seconds is too conservative) */
        private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 2_000
    }
}
