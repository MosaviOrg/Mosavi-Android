package io.mosavi.android.media_preview.video

import android.view.View
import com.flyjingfish.openimagelib.BaseImageFragment
import com.flyjingfish.openimagelib.listener.VideoFragmentCreate

class VideoFragmentCreateImpl(val isMomentsLocal: Boolean = false) : VideoFragmentCreate {
    override fun createVideoFragment(): BaseImageFragment<out View?> {
        return VideoPlayerFragment.newInstance(isMomentsLocal)
    }
}
