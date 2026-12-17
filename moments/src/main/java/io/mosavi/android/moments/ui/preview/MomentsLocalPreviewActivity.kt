package io.mosavi.android.moments.ui.preview

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewpager2.widget.ViewPager2
import com.flyjingfish.openimagelib.OpenImageActivity
import com.flyjingfish.openimagelib.beans.OpenImageUrl
import com.flyjingfish.openimagelib.widget.TouchCloseLayout
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.DeleteMomentsMedia
import io.mosavi.android.base.util.StatusBarUtil
import io.mosavi.android.media_preview.MediaDeleteBottomSheetFragment
import io.mosavi.android.moments.databinding.ActivityMomentsLocalPreviewBinding
import io.mosavi.android.resource.R

class MomentsLocalPreviewActivity : OpenImageActivity() {

    private lateinit var rootBinding: ActivityMomentsLocalPreviewBinding
    private var currentBean: OpenImageUrl? = null

    override fun getContentView(): View {
        rootBinding = ActivityMomentsLocalPreviewBinding.inflate(layoutInflater)
        return rootBinding.getRoot()
    }

    override fun getBgView(): View {
        return rootBinding.vBg
    }

    override fun getViewPager2Container(): FrameLayout {
        return rootBinding.flTouchView
    }

    override fun getViewPager2(): ViewPager2 {
        return rootBinding.viewPager
    }

    override fun getTouchCloseLayout(): TouchCloseLayout {
        return rootBinding.previewRoot
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }
        StatusBarUtil.setAntiStatusColor(this)
        var size = rootBinding.viewPager.adapter?.itemCount ?: 0
        rootBinding.momentsLocalPreviewToolbar.initToolbar("$size", false) {
            this@MomentsLocalPreviewActivity.finish()
        }
        var position = 0
        rootBinding.momentsLocalPreviewToolbar.setRightMenu(R.drawable.ic_moments_local_media_delete) {
            val f = MediaDeleteBottomSheetFragment.newInstance()
            f.show(supportFragmentManager, MediaDeleteBottomSheetFragment.TAG)
            supportFragmentManager.setFragmentResultListener(
                MediaDeleteBottomSheetFragment.TAG, this
            ) { requestKey, result ->
                if (requestKey == MediaDeleteBottomSheetFragment.TAG) {
                    val r = result.getBoolean(MediaDeleteBottomSheetFragment.RESULT_DELETE_KEY)
                    if (r) {
                        if (size > 1) {
                            size = size - 1
                            CoroutineEventBus.tryPost(DeleteMomentsMedia(position))
                            openImageAdapter.removeData(position)
                        } else {
                            CoroutineEventBus.tryPost(DeleteMomentsMedia(position))
                            openImageAdapter.removeData(position)
                            finish()
                        }
                    }
                }
            }
        }
        addOnSelectMediaListener { bean, i ->
            currentBean = bean
            position = i
            rootBinding.momentsLocalPreviewToolbar.setTitle("${i + 1}/$size")
        }
    }

}