package io.mosavi.android.home.adapter

import android.app.Activity
import android.content.Intent
import android.graphics.PorterDuff
import android.text.Html
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.listener.OnHoverAttachListener
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ConversationSticky
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dealBadgeCount
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.HomeFragment
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.ConversationActivity
import io.mosavi.android.home.databinding.RecyclerItemHomeConversationRoomBinding
import io.mosavi.android.home.databinding.RecyclerItemHomeDividerBinding
import io.mosavi.android.home.databinding.RecyclerItemHomeHeadBinding
import io.mosavi.android.home.databinding.RecyclerItemHomeStickyBinding
import io.mosavi.android.home.model.ConversationRoomItemVO
import io.mosavi.android.home.model.RoomCallState
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.search.SearchActivity

class HomeAdapter(activity: Activity, private val recycler: RecyclerView) {

    private val stickies = mutableListOf<Any>()
    private val headStickies = mutableListOf<Any>()
    var isStickyCollapse = UserManager.getCurrentUserProfile()?.homeStickyCollapse ?: false
    var expandedStickyPosition = 0

    // TODO Implement diff to optimize rendering
    private val adapter by lazy {
        recycler.linear().setup {
            addType<HeaderItem>(R.layout.recycler_item_home_head)
            addType<ConversationRoomItemVO>(R.layout.recycler_item_home_conversation_room)
            addType<ConversationSticky>(R.layout.recycler_item_home_sticky)
            addType<Divider>(R.layout.recycler_item_home_divider)
            onCreate {
                when (itemViewType) {
                    R.layout.recycler_item_home_conversation_room -> {
                        val binding = getBinding<RecyclerItemHomeConversationRoomBinding>()
                        binding.root.isLongClickable = true
                        binding.root.setOnCreateContextMenuListener { menu, _, _ ->
                            val m = getModel<ConversationRoomItemVO>()
                            var read = R.string.chats_item_slides_read
                            if (m.dto.count == 0) {
                                read = R.string.chats_item_slides_unread
                            }
                            menu.add(1, HomeFragment.OPTION_MENU_READ, 1, read).intent =
                                Intent().putExtra(
                                    HomeFragment.OPTION_MENU_ROOM_ID,
                                    getModel<ConversationRoomItemVO>().dto.id
                                )
                            menu.add(
                                1, HomeFragment.OPTION_MENU_HIDE, 2, R.string.chats_item_slides_hide
                            ).intent = Intent().putExtra(
                                HomeFragment.OPTION_MENU_ROOM_ID,
                                getModel<ConversationRoomItemVO>().dto.id
                            )
                            menu.add(
                                1,
                                HomeFragment.OPTION_MENU_DELETE,
                                3,
                                R.string.chats_item_slides_delete
                            ).intent = Intent().putExtra(
                                HomeFragment.OPTION_MENU_ROOM_ID,
                                getModel<ConversationRoomItemVO>().dto.id
                            )
                        }
                    }
                }
            }
            onBind {
                when (val m = getModel<Any>()) {
                    is HeaderItem -> {
                        val binding = getBinding<RecyclerItemHomeHeadBinding>()
                        binding.contactSearch.setHint(m.name)
                    }

                    is ConversationRoomItemVO -> {
                        val binding = getBinding<RecyclerItemHomeConversationRoomBinding>()
                        if (m.dto.isSticky == true) {
                            binding.homeItemRoot.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_conversation_sticky)
                        } else {
                            binding.homeItemRoot.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container)
                        }
                        if (m.dto.chatType == ConversationRoomType.PRIVATE_GROUP.value) {
                            binding.homeItemAvatar.avatarGroup(m.dto.userAvatar)
                            binding.homeItemName.drawableEnd(0)
                        } else if (m.dto.chatType == ConversationRoomType.CHANNEL.value) {
                            binding.homeItemAvatar.avatarChannel(m.dto.userAvatar)
                            binding.homeItemName.drawableEnd(io.mosavi.android.resource.R.drawable.ic_channel_mark)
                        } else {
                            binding.homeItemName.drawableEnd(0)
                            binding.homeItemAvatar.avatar(m.dto.pubkey, m.dto.userAvatar)
                        }
                        val pair = ConversationUtils.toHomeContent(m.dto)
                        when (pair.second) {
                            MessageSendState.SUCCESS -> {
                                binding.homeItemState.gone()
                                binding.homeItemState.cancelAnimation()
                            }

                            MessageSendState.FAILED -> {
                                binding.homeItemState.visible()
                                binding.homeItemState.setImageResource(io.mosavi.android.resource.R.drawable.ic_home_msg_error)
                                binding.homeItemState.cancelAnimation()
                            }

                            MessageSendState.PENDING -> {
                                binding.homeItemState.visible()
                                binding.homeItemState.setAnimation(LottieAssetNames.SEND_MSG_LOADING)
                                binding.homeItemState.playAnimation()
                            }
                        }
                        binding.homeItemContent.text = pair.first
                        binding.homeItemTvBadge.visible(m.dto.count > 0)
                        if (binding.homeItemTvBadge.isVisible) {
                            if (m.dto.isMute) {
                                binding.homeItemTvBadge.updateLayoutParams {
                                    width = 10.dp2px()
                                    height = 10.dp2px()
                                }
                                binding.homeItemTvBadge.setPadding(0, 0, 0, 0)
                                binding.homeItemTvBadge.text = ""
                                binding.homeItemTvBadge.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_item_badge_mute)
                            } else {
                                binding.homeItemTvBadge.updateLayoutParams {
                                    width = LayoutParams.WRAP_CONTENT
                                    height = LayoutParams.WRAP_CONTENT
                                }
                                val padding = 4.dp2px()
                                binding.homeItemTvBadge.setPadding(padding, 0, padding, 0)
                                binding.homeItemTvBadge.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_item_badge)
                                binding.homeItemTvBadge.dealBadgeCount(m.dto.count)
                            }
                        }

                        binding.homeItemTime.text = TimeUtils.conversationRoomTime(m.dto.createdAt)
                        if (m.dto.chatType == ConversationRoomType.TEAM.value) {
                            binding.homeItemName.text =
                                if (m.dto.userName.isNullOrEmpty()) m.dto.id ?: ""
                                else Html.fromHtml(m.dto.userName, Html.FROM_HTML_MODE_LEGACY)
                        } else {
                            binding.homeItemName.text =
                                if (m.dto.userName.isNullOrEmpty()) EncodingUtils.pubkeyShortKey(m.dto.id) else m.dto.userName
                        }
                        binding.homeItemMute.visible(m.dto.isMute)
                        when (m.roomCallState) {
                            RoomCallState.NONE -> {
                                binding.homeItemGroupCallState.gone()
                            }

                            RoomCallState.ON_CALL -> {
                                binding.homeItemGroupCallState.visible()
                                binding.homeItemGroupCallState.setColorFilter(
                                    ContextCompat.getColor(
                                        activity,
                                        io.mosavi.android.resource.R.color.text_color_select
                                    ), PorterDuff.Mode.SRC_IN
                                )
                            }

                            RoomCallState.ON_CALL_IN -> {
                                binding.homeItemGroupCallState.setColorFilter(
                                    ContextCompat.getColor(
                                        activity,
                                        io.mosavi.android.resource.R.color.brand_7
                                    ), PorterDuff.Mode.SRC_IN
                                )
                                binding.homeItemGroupCallState.visible()
                            }
                        }
                    }

                    is ConversationSticky -> {
                        val binding = getBinding<RecyclerItemHomeStickyBinding>()

                        if (isStickyCollapse) {
                            binding.root.text =
                                "${m.count} ${getStr(R.string.chats_menu_pinned_chats)}"
                            binding.root.setCompoundDrawablesRelativeWithIntrinsicBounds(
                                io.mosavi.android.resource.R.drawable.ic_home_conversation_top_left,
                                0,
                                io.mosavi.android.resource.R.drawable.ic_arrow_bottom,
                                0
                            )
                        } else {
                            binding.root.setCompoundDrawablesRelativeWithIntrinsicBounds(
                                io.mosavi.android.resource.R.drawable.ic_home_conversation_top_left,
                                0,
                                io.mosavi.android.resource.R.drawable.ic_arrow_top,
                                0
                            )
                            binding.root.text = getStr(R.string.chats_menu_hide_pinned_chats)
                        }
                    }

                    is Divider -> {
                        val binding = getBinding<RecyclerItemHomeDividerBinding>()
                        if (m.start == Divider.DIVIDER) {
                            binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_divider)
                        } else {
                            binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_sticky_divider)
                        }
                    }
                }
            }
            onClick(R.id.contact_search) {
                activity.startActivity(SearchActivity.intent(activity))
            }
            onClick(R.id.home_item_root) {
                getModel<ConversationRoomItemVO>().let {
                    activity.startActivity(
                        ConversationActivity.intent(
                            activity,
                            it.dto.id,
                            it.dto.chatType
                        )
                    )
                }
            }
            onClick(R.id.recycler_item_home_sticky) {
                toggleStickyState()
            }
            onHoverAttachListener = object : OnHoverAttachListener {
                override fun attachHover(v: View) {
                    v.alpha = 0.8f
                }

                override fun detachHover(v: View) {
                    v.alpha = 1f
                }
            }
        }
    }

    fun addAll(data: List<Any>) {
        stickies.clear()
        headStickies.clear()
        val results = mutableListOf<Any>()
        data.forEachIndexed { i, any ->
            if (any is ConversationRoomItemVO) {
                if (any.dto.isSticky == true && any.dto.count > 0) {
                    headStickies.add(any)
                    headStickies.add(Divider(Divider.DIVIDER_HOME_STICKY))
                } else if (any.dto.isSticky == true) {
                    stickies.add(any)
                    stickies.add(Divider(Divider.DIVIDER_HOME_STICKY))
                } else {
                    results.add(any)
                    if (i != data.size - 1) {
                        results.add(Divider(Divider.DIVIDER))
                    }
                }
            } else {
                results.add(any)
            }
        }
        var headCount = 1
        if (headStickies.size > 0) {
            results.addAll(headCount, headStickies)
            headCount += headStickies.size
        }
        expandedStickyPosition = 0
        // With 6 or fewer pinned items the collapse bar is hidden and the persisted collapse state doesn't apply; otherwise pinned conversations without unread messages would be hidden and impossible to expand
        val showStickyBar = (stickies.size / 2 + headStickies.size / 2) > 6
        val collapsed = isStickyCollapse && showStickyBar
        if (!collapsed) {
            results.addAll(headCount, stickies)
        }
        if (showStickyBar) {
            if (collapsed) {
                results.add(headCount, ConversationSticky(stickies.size / 2))
                headCount += 1
            } else {
                results.add(
                    headCount + stickies.size,
                    ConversationSticky(stickies.size / 2)
                )
                expandedStickyPosition = headCount + stickies.size
            }
        }
        adapter.models = results
    }

    fun toggleStickyState() {
        isStickyCollapse = !isStickyCollapse
        UserManager.getCurrentUserProfile()?.let {
            it.homeStickyCollapse = isStickyCollapse
            stickiesChange(it.homeStickyCollapse)
            UserManager.saveCurrentUser(it)
        }
    }

    private fun stickiesChange(isCollapse: Boolean) {
        val headCount = 1
        val data = adapter.models?.toMutableList()
        val stickyHead = data?.filterIsInstance<ConversationSticky>()?.getOrNull(0)
        if (isCollapse) {
            data?.removeAll(stickies)
            adapter.models = data?.filterNotNull()
            adapter.notifyItemRangeRemoved(headCount + headStickies.size, stickies.size)
        } else {
            data?.remove(stickyHead)
            var position = 1 + headStickies.size
            data?.addAll(position, stickies)
            position += stickies.size
            data?.add(position, stickyHead)
            expandedStickyPosition = position
            adapter.models = data?.filterNotNull()
            adapter.notifyItemRangeInserted(headCount + headStickies.size, stickies.size)
        }
    }

    fun scrollTopItem(roomId: String?) {
        recycler.stopScroll()
        val position =
            adapter.models?.indexOfFirst { it is ConversationRoomItemVO && it.dto.id == roomId }
                ?: 0
        (recycler.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(
            if (position == -1) 0 else position, 0
        )
    }
}