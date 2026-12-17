package io.mosavi.android.contact

import android.os.Bundle
import androidx.core.graphics.Insets
import androidx.fragment.app.commit
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.contact.databinding.ActivityContactBlockBinding
import com.xiaojinzi.component.anno.RouterAnno

@RouterAnno(path = RouterMap.Contact.Block.PATH)
class ContactBlockActivity : BaseActivity<ActivityContactBlockBinding>() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager.commit(true) {
            replace(
                R.id.block_root,
                ContactListFragment.newInstance(RouterMap.Contact.Select.Type.BLOCK)
            )
        }
    }

    override fun obtainViewBinding(): ActivityContactBlockBinding {
        return ActivityContactBlockBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}