package io.mosavi.android.toolkit.text

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.toolkit.databinding.ActivityTextPreviewBinding
import io.mosavi.android.toolkit.text.model.ToolItem
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class TextPreviewActivity : BaseActivity<ActivityTextPreviewBinding>() {

    @AttrValueAutowiredAnno
    var title: Int? = 0

    @AttrValueAutowiredAnno
    var content: String? = null

    private lateinit var toolWindow: ToolWindow

    companion object {
        fun intent(context: Context, @StringRes title: Int, content: String): Intent {
            return Intents.Builder().setClass(context, TextPreviewActivity::class.java)
                .add("title", title).add("content", content).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.textPreviewToolbar.initToolbar(title ?: 0, true) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.textPreview.text = content
        toolWindow = ToolWindow(this)
        toolWindow.setItem(
            listOf(
                ToolItem.COPY
            )
        ) {
            Toaster.show(it.name)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        toolWindow.onWindowTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun obtainViewBinding(): ActivityTextPreviewBinding {
        return ActivityTextPreviewBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.textPreview.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = systemBars.bottom
        }
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}