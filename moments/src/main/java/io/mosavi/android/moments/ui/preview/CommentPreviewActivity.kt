package io.mosavi.android.moments.ui.preview

import android.content.Context
import android.content.Intent
import androidx.core.graphics.Insets
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.vm.EmptyBaseVM
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.ActivityCommentPreviewBinding
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class CommentPreviewActivity : BaseVMActivity<EmptyBaseVM, ActivityCommentPreviewBinding>() {

    @AttrValueAutowiredAnno
    var authorName: String? = null

    @AttrValueAutowiredAnno
    var comment: String? = null

    companion object {
        fun intent(context: Context, authorName: String, comment: String): Intent {
            return Intents.Builder().setClass(context, CommentPreviewActivity::class.java)
                .add("authorName", authorName)
                .add("comment", comment)
                .toIntent()
        }
    }

    override fun obtainViewBinding() = ActivityCommentPreviewBinding.inflate(layoutInflater)

    override fun obtainViewModel(): EmptyBaseVM {
        return createViewModel<EmptyBaseVM>().value
    }

    override fun loadData() {
        if (comment.isNullOrEmpty()) {
            finish()
        }
        initToolbar()
        binding.tvCommentPreview.text = comment
    }

    private fun initToolbar() {
        binding.commentPreviewToolbar.setTitleColor(io.mosavi.android.resource.R.color.text_color_secondary)
        binding.commentPreviewToolbar.initToolbar(
            io.mosavi.android.sdk.model.getStr(
                R.string.moments_feed_post_comment_page_title,
                authorName ?: ""
            )
        ) {
            finish()
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}
