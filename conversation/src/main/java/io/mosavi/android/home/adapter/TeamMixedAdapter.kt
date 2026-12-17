package io.mosavi.android.home.adapter

import android.graphics.Color
import android.os.Parcelable
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import coil.size.Size
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.util.conversationAnimLoad
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.ConversationTeamPreviewActivity
import io.mosavi.android.home.databinding.RecyclerItemTeamMixedImageBinding
import io.mosavi.android.home.databinding.RecyclerItemTeamMixedTextBinding
import io.mosavi.android.home.model.TeamMixedImageData
import io.mosavi.android.home.model.TeamMixedTextData
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.home.util.TeamTextClickableMovementMethod
import io.mosavi.android.media_preview.ImagePreviewManager
import java.lang.ref.WeakReference

class TeamMixedAdapter(
    recycler: RecyclerView,
    val activity: AppCompatActivity,
    scrollEnabled: Boolean
) {
    private val gesture = GestureDetector(
        activity,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                activity.startActivity(
                    ConversationTeamPreviewActivity.intent(
                        activity, teamMixed
                    )
                )
                return true
            }
        })
    private val textClickableMethod = TeamTextClickableMovementMethod()

    private val adapter = recycler.linear(scrollEnabled = scrollEnabled).setup {
        addType<TeamMixedTextData>(R.layout.recycler_item_team_mixed_text)
        addType<TeamMixedImageData>(R.layout.recycler_item_team_mixed_image)
        onBind {
            when (val m = getModel<Any>()) {
                is TeamMixedTextData -> {
                    val binding = getBinding<RecyclerItemTeamMixedTextBinding>()
                    binding.tvTeamMixedText.text = m.getRichMessage(WeakReference(activity))
                    binding.tvTeamMixedText.movementMethod = textClickableMethod
                    if (!scrollEnabled)
                        binding.tvTeamMixedText.setOnTouchListener { _, event ->
                            gesture.onTouchEvent(event)
                        }
                }

                is TeamMixedImageData -> {
                    val binding = getBinding<RecyclerItemTeamMixedImageBinding>()
                    if (scrollEnabled) {
                        binding.rootTeamMixedImage.post {
                            val width = binding.rootTeamMixedImage.width
                            val height = (width * m.height / m.width)
                            binding.cvTeamMixedImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                                this.width = width
                                this.height = height
                                val ratio = if (width > height) "h," else "w,"
                                dimensionRatio = (ratio)
                            }
                            binding.ivTeamMixedImage.conversationAnimLoad(
                                m.imageUrl, Size(width, height), {
                                    binding.cvTeamMixedImage.setCardBackgroundColor(Color.TRANSPARENT)
                                    m.isLoadSuccess = true
                                }, {
                                    m.isLoadSuccess = false
                                })
                        }
                    } else {
                        val maxWidth = 160.dp2px()
                        val width: Int
                        val height: Int
                        if (m.width > maxWidth) {
                            width = maxWidth
                            height = (width * m.height / m.width)
                        } else {
                            width = m.width
                            height = m.height
                        }
                        binding.cvTeamMixedImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                            this.width = width
                            this.height = height
                            val ratio = if (width > height) "h," else "w,"
                            dimensionRatio = (ratio)
                        }
                        binding.ivTeamMixedImage.conversationAnimLoad(
                            m.imageUrl, Size(width, height), {
                                binding.cvTeamMixedImage.setCardBackgroundColor(Color.TRANSPARENT)
                                m.isLoadSuccess = true
                            }, {
                                m.isLoadSuccess = false
                            })
                    }
                }
            }
        }

        onClick(R.id.iv_team_mixed_image) {
            val m = getModel<TeamMixedImageData>()
            if (m.isLoadSuccess)
                openTeamMediaPreview(m)
        }
    }

    private fun openTeamMediaPreview(model: TeamMixedImageData, isMute: Boolean = false) {
        val models =
            adapter.models?.filterIsInstance<TeamMixedImageData>()?.filter { it.isLoadSuccess }
        if (!models.isNullOrEmpty()) {
            ImagePreviewManager.preview(
                activity,
                models.indexOf(model),
                isMute,
                ConversationUtils.toTeamImagePreview(models)
            )
        }

    }

    var teamMixed = ArrayList<Parcelable>()
    fun addData(data: ArrayList<Parcelable>) {
        teamMixed = data
        adapter.models = data
    }
}