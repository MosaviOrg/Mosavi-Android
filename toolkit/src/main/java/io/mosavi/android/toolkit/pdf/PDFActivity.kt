package io.mosavi.android.toolkit.pdf

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import androidx.core.graphics.Insets
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.gone
import io.mosavi.android.toolkit.databinding.ActivityPdfBinding
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class PDFActivity : BaseActivity<ActivityPdfBinding>() {

    @AttrValueAutowiredAnno
    var uri: Uri? = null

    @AttrValueAutowiredAnno
    var name: String? = null

    companion object {
        fun intent(context: Context, name: String?, uri: Uri?): Intent {
            return Intents.Builder().setClass(context, PDFActivity::class.java)
                .add("uri", uri)
                .add("name", name)
                .toIntent()
        }

        fun canOpen(): Boolean {
            return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SdkExtensions.getExtensionVersion(
                Build.VERSION_CODES.S
            ) >= 13)
        }
    }

    override fun obtainViewBinding(): ActivityPdfBinding {
        return ActivityPdfBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (canOpen()) {
            name?.let {
                binding.pdfToolbar.initToolbar(it) {
                    onBackPressedDispatcher.onBackPressed()
                }
            } ?: kotlin.run {
                binding.pdfToolbar.gone()
            }
//            val pdfFragment = PdfViewerFragment()
//            pdfFragment.documentUri = uri
//            pdfFragment.isTextSearchActive = false
//            pdfFragment.isToolboxVisible = false
//            supportFragmentManager.commit(true) {
//                replace(
//                    R.id.pdf_container, pdfFragment
//                )
//            }
        } else {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}