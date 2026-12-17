package io.mosavi.android.media_preview.image

import android.view.View
import com.flyjingfish.openimagelib.BaseImageFragment
import com.flyjingfish.openimagelib.listener.ImageFragmentCreate

class ImageFragmentImpl(val isMomentsLocal: Boolean = false) : ImageFragmentCreate {

    override fun createImageFragment(): BaseImageFragment<out View> {
        return PreviewImageFragment.newInstance(isMomentsLocal)
    }
}