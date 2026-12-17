package io.mosavi.android.base.widget

import android.content.Context
import android.text.TextUtils
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import io.mosavi.android.base.databinding.PrivateKeyViewBinding

class PrivateKeyView(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private var isShown: Boolean = false
    private var privateKey: String? = null
    private val binding = PrivateKeyViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
        binding.ivEyePrivateKey.setOnClickListener {
            showOrHidePrivateKey()
        }
    }

    private fun getHidePrivateKey(): String {
        if (privateKey.isNullOrEmpty() || privateKey?.length!! <= 4) return ""
        var str = ""
        str += privateKey!!.substring(0, 4)
        val rs = privateKey!!.length - 4
        for (i in 1..rs) {
            str += "*"
        }
        return str
    }

    private fun showOrHidePrivateKey(isForceHidden: Boolean = false) {
        if (!privateKey.isNullOrEmpty()) {
            if (isShown || isForceHidden) {
                binding.ivEyePrivateKey.setImageResource(io.mosavi.android.resource.R.drawable.ic_eye_unselected)
                isShown = false
                binding.etPrivateKey.text = getHidePrivateKey()
                binding.etPrivateKey.ellipsize = TextUtils.TruncateAt.MARQUEE
            } else {
                binding.ivEyePrivateKey.setImageResource(io.mosavi.android.resource.R.drawable.ic_eye_selected)
                isShown = true
                binding.etPrivateKey.text = privateKey
                binding.etPrivateKey.ellipsize = TextUtils.TruncateAt.MIDDLE
            }
        }
    }

    fun setPrivateKey(privateKey: String) {
        binding.ivCopyPrivateKey.setContent(privateKey, isSensitive = true)
        this.privateKey = privateKey
        showOrHidePrivateKey(true)
    }

}