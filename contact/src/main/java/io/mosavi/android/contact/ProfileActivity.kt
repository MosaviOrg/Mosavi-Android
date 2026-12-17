package io.mosavi.android.contact

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.BindingAdapter
import com.drake.brv.utils.dividerSpace
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.ktx.toColorIntOrNull
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UncheckApplyCountManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.momentsAnimLoad
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.databinding.ActivityProfileBinding
import io.mosavi.android.contact.databinding.RecyclerItemProfileMomentsBinding
import io.mosavi.android.contact.settings.CallPopFragment
import io.mosavi.android.contact.settings.ProfileSettingsActivity
import io.mosavi.android.contact.vm.ProfileVM
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.UserMomentsPreviewMedia
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Gender
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.toolkit.text.TextPreviewActivity
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Profile.PATH)
class ProfileActivity : BaseVMActivity<ProfileVM, ActivityProfileBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var type: Int = RouterMap.Contact.Profile.Type.NORMAL

    private val adapter: BindingAdapter by lazy {
        binding.profileMoments.linear(RecyclerView.HORIZONTAL).dividerSpace(4.dp2px()).setup {
            addType<UserMomentsPreviewMedia>(R.layout.recycler_item_profile_moments)
            onBind {
                val m = getModel<UserMomentsPreviewMedia>()
                val bind = getBinding<RecyclerItemProfileMomentsBinding>()
                if (m.type == 1) {
                    val url = FileProxyUtils.resolveMomentsImageThumbUrl(
                        m.content.url, m.content.thumbnail
                    )
                    bind.profileMomentsItemImg.momentsAnimLoad(url)
                    bind.profileMomentsItemPlayer.gone()
                } else if (m.type == 2) {
                    val thumbUrl = FileProxyUtils.resolveMomentsVideoThumbUrl(
                        m.content.url, m.content.thumbnail, m.content.cover
                    )
                    bind.profileMomentsItemImg.momentsAnimLoad(thumbUrl)
                    bind.profileMomentsItemPlayer.visible()
                }
            }
        }
    }

    companion object {
        fun intent(
            context: Context,
            pubkey: String,
        ): Intent {
            return Intents.Builder().setClass(context, ProfileActivity::class.java)
                .add("pubkey", pubkey).toIntent()
        }

        fun teamIntent(context: Context): Intent {
            return Intents.Builder().setClass(context, ProfileActivity::class.java)
                .add("type", RouterMap.Contact.Profile.Type.TEAM).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityProfileBinding {
        return ActivityProfileBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): ProfileVM {
        return createViewModel<ProfileVM>().value
    }

    private fun refreshUI(
        isMyRequestFriendShip: Boolean,
        status: RelationShipState,
        displayName: String,
        applyMsg: String,
        activeBlocked: Boolean,
        passiveBlocked: Boolean,
    ) {
        if (isSelf()) {
            binding.llOtherRequestAccepted.visible()
            binding.llWhatsUp.visible()
            binding.btnVoiceOrVideoCall.gone()
        } else {
            when (status) {
                RelationShipState.EXPIRED,
                RelationShipState.NONE,
                RelationShipState.APPLY,
                    -> {
                    binding.llApplying.visible()
                    binding.llApplying.setRequestStatus(
                        status,
                        isMyRequestFriendShip,
                        displayName,
                        applyMsg,
                        activeBlocked,
                        passiveBlocked
                    )
                    binding.llOtherRequestAccepted.gone()
                    binding.llWhatsUp.gone()
                }

                RelationShipState.ACCEPT -> {
                    binding.llApplying.gone()
                    binding.llOtherRequestAccepted.visible()
                    binding.llWhatsUp.visible()
                }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            pubkey?.let { pk ->
                viewModel.fetchMoments(pk)
            }
        }
    }

    private fun loadTeamData() {
        binding.profileToolbar.initToolbar("", false) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.llPublicKey.visibility = View.GONE
        binding.llAbout.visibility = View.VISIBLE
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.teamSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            binding.llWhatsUp.gone()
                            binding.btnVoiceOrVideoCall.gone()
                            binding.llOtherRequestAccepted.visible()
                            it.data.nameColor.toColorIntOrNull()?.let(binding.tvDisplayName::setTextColor)
                            binding.tvDisplayName.text = it.data.name
                            binding.tvAbout.text = it.data.description
                            binding.ivAvatar.avatar(null, it.data.avatarUrl)
                            binding.btnMessages.setOnClickListener {
                                Router.with(this@ProfileActivity).host(RouterMap.Conversation.HOST)
                                    .path(RouterMap.Conversation.Detail.PATH)
                                    .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    .putString(RouterMap.Conversation.Detail.Params.PUBKEY, pubkey)
                                    .putInt(
                                        RouterMap.Conversation.Detail.Params.TYPE,
                                        RouterMap.Conversation.Detail.Type.TEAM
                                    ).forward()
                            }
                            binding.ivAvatar.setOnClickListener { _ ->
                                it.data.avatarUrl.let { url ->
                                    startActivity(
                                        AvatarPreviewActivity.intent(
                                            this@ProfileActivity, url, false
                                        )
                                    )
                                }
                            }
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }

        viewModel.loadTeamProfile()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun loadData() {
        if (type == RouterMap.Contact.Profile.Type.TEAM) {
            loadTeamData()
        } else {
            binding.llMoments.visible()
            pubkey?.let {
                EncodingUtils.npubToHex(it)?.let { hex ->
                    binding.tvDisplayName.text = EncodingUtils.npubShortKey(it)
                    binding.ivAvatar.avatar(null, "")
                    binding.etPublicKey.text = it
                    pubkey = hex
                }
                UncheckApplyCountManager.remove(it)
            }
            var status = RelationShipState.NONE
            binding.llApplying.setPubKey(pubkey)
            binding.profileToolbar.initToolbar("", false) {
                onBackPressedDispatcher.onBackPressed()
            }
            if (isSelf()) {
                binding.btnVoiceOrVideoCall.gone()
            } else {
                binding.profileToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_menu_more) {
                    pubkey?.let {
                        startActivity(
                            ProfileSettingsActivity.intent(
                                this, it, status == RelationShipState.ACCEPT, ""
                            )
                        )
                    }
                }
            }
            binding.btnVoiceOrVideoCall.setOnClickListener {
                CallPopFragment.newInstance(pubkey).show(
                    supportFragmentManager, CallPopFragment.TAG
                )
            }
            binding.btnMessages.setOnClickListener {
                Router.with(this).host(RouterMap.Conversation.HOST)
                    .path(RouterMap.Conversation.Detail.PATH)
                    .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putString(
                        RouterMap.Conversation.Detail.Params.PUBKEY, pubkey
                    ).forward()
            }
            binding.tvWhatsUp.setOnClickListener {
                if (binding.tvWhatsUp.text.toString().isNotEmpty()) {
                    startActivity(
                        TextPreviewActivity.intent(
                            this, R.string.description_title, binding.tvWhatsUp.text.toString()
                        )
                    )
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.uiSharedState.collect {
                        when (it) {
                            is UiState.Loading -> {
                            }

                            is UiState.Success -> {
                                val npub = it.data.getNpub()
                                binding.etPublicKey.text = npub
                                binding.ivCopyPublicKey.setContent(npub)
                                binding.ivAvatar.avatar(null, it.data.picture)
                                binding.tvDisplayName.text = if (it.data.alias.isNullOrEmpty()) {
                                    binding.tvName.gone()
                                    it.data.getRealName()
                                } else {
                                    binding.tvName.visible()
                                    val pervName = getString(R.string.user_name_title)
                                    binding.tvName.text = "$pervName: ${it.data.getRealName()}"
                                    it.data.alias
                                }
                                when (it.data.gender) {
                                    Gender.female.name -> {
                                        binding.tvDisplayName.drawableEnd(io.mosavi.android.resource.R.drawable.ic_sex_woman)
                                    }

                                    Gender.male.name -> {
                                        binding.tvDisplayName.drawableEnd(io.mosavi.android.resource.R.drawable.ic_sex_man)
                                    }

                                    else -> {
                                        binding.tvDisplayName.drawableEnd(0)
                                    }
                                }
                                val pervRegion = getString(R.string.region_title)

                                binding.tvRegion.text = buildString {
                                    if (it.data.location?.isNotEmpty() == true) {
                                        binding.tvRegion.visible()
                                        append("$pervRegion: ")
                                        append(it.data.location)
                                    } else {
                                        binding.tvRegion.gone()
                                    }
                                }
                                binding.tvWhatsUp.text = it.data.about
                                binding.ivAvatar.setOnClickListener { _ ->
                                    it.data.picture.let { url ->
                                        startActivity(
                                            AvatarPreviewActivity.intent(
                                                this@ProfileActivity, url, false
                                            )
                                        )
                                    }
                                }
                            }

                            is UiState.Error -> {

                            }

                            else -> {}
                        }
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.friendShipSharedState.collectLatest {
                        when (it) {
                            is UiState.Loading -> {
                            }

                            is UiState.Success -> {
                                val ship = it.data
                                status = if (ship.isExpired()) {
                                    RelationShipState.NONE
                                } else {
                                    RelationShipState.valueOf(ship.state)
                                }
                                val isMyRequestFriendShip = viewModel.getRequestDirection(pubkey)
                                val activeBlocked = viewModel.getBlockState(
                                    UserManager.getCurrentUserProfile()?.pubkey, pubkey
                                )
                                val passiveBlocked = viewModel.getBlockState(
                                    pubkey, UserManager.getCurrentUserProfile()?.pubkey
                                )
                                refreshUI(
                                    isMyRequestFriendShip,
                                    status,
                                    binding.tvDisplayName.text.toString(),
                                    ship.text ?: "",
                                    activeBlocked,
                                    passiveBlocked
                                )
                                binding.profileBlockedHint.visible(activeBlocked)
                                if (!isSelf()) {
                                    binding.btnVoiceOrVideoCall.visible(!activeBlocked)
                                }
                            }

                            is UiState.Error -> {
                                if (it.e is DBError.NotFoundError) {
                                    status = RelationShipState.NONE
                                    refreshUI(
                                        true,
                                        status,
                                        "",
                                        "",
                                        activeBlocked = false,
                                        passiveBlocked = false
                                    )
                                }
                            }

                            else -> {}
                        }
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.momentsSharedState.collect {
                        when (it) {
                            is UiState.Loading -> {

                            }

                            is UiState.Success -> {
                                adapter.models = it.data.mediaList
                            }

                            else -> {

                            }
                        }
                    }
                }
            }
            val gesture = GestureDetector(
                this, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapUp(e: MotionEvent): Boolean {
                        openMoments()
                        return true
                    }
                })
            binding.profileMoments.setOnTouchListener { _, event ->
                gesture.onTouchEvent(event)
            }
            binding.llMoments.setOnSingleClickListener {
                openMoments()
            }
            pubkey?.let {
                viewModel.loadContactDetail(this, it)
            }
        }
    }

    private fun openMoments() {
        Router.with(this@ProfileActivity).host(RouterMap.Moments.HOST)
            .path(RouterMap.Moments.Square.PATH)
            .putString(RouterMap.Moments.Square.Params.SOURCE, pubkey).forward()
    }

    private fun isSelf() = pubkey == UserManager.getCurrentUserProfile()?.pubkey

    override fun getEdge(systemBars: Insets): Insets {
        binding.profileToolbar.updateLayoutParams {
            height += systemBars.top
            binding.profileToolbar.setPadding(0, systemBars.top, 0, 0)
        }
        val insets = Insets.of(systemBars.left, 0, systemBars.right, 0)
        return insets
    }
}