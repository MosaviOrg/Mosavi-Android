package io.mosavi.android.home.conversation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.widget.VerticalSpaceItemDecoration
import io.mosavi.android.home.adapter.TeamMixedAdapter
import io.mosavi.android.home.databinding.ActivityConversationTeamPreviewBinding
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class ConversationTeamPreviewActivity : BaseActivity<ActivityConversationTeamPreviewBinding>() {

    @AttrValueAutowiredAnno
    var teamMixed: ArrayList<Parcelable>? = null

    companion object {
        fun intent(context: Context, teamMixedList: ArrayList<Parcelable>): Intent {
            return Intents.Builder().setClass(context, ConversationTeamPreviewActivity::class.java)
                .addParcelableArrayList("teamMixed", teamMixedList).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityConversationTeamPreviewBinding {
        return ActivityConversationTeamPreviewBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        teamMixed?.let { list ->
            try {
                if (list.isNotEmpty()) {
                    binding.rvTeamPreview.addItemDecoration(
                        VerticalSpaceItemDecoration(10)
                    )
                    val teamMixedAdapter =
                        TeamMixedAdapter(binding.rvTeamPreview, this,true)
                    teamMixedAdapter.addData(list)
                    binding.previewRoot.setOnClickListener {
                        finish()
                    }
                } else {
                    finish()
                }
            } catch (e: Exception) {
                finish()
            }
        } ?: run {
            finish()
        }
    }
}