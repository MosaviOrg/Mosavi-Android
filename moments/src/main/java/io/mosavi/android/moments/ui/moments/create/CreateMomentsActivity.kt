package io.mosavi.android.moments.ui.moments.create

import android.annotation.SuppressLint
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.lifecycleScope
import com.drake.brv.DefaultDecoration
import com.drake.brv.annotaion.DividerOrientation
import com.drake.brv.utils.grid
import com.drake.brv.utils.linear
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.ktx.addBackPressedCallback
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.CreateMomentsMedia
import io.mosavi.android.base.model.eventbus.DeleteMomentsMedia
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.moments.R
import io.mosavi.android.moments.adapter.CreateMomentsMediaAdapter
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.databinding.ActivityCreateMomentsBinding
import io.mosavi.android.moments.ui.preview.MomentsLocalPreviewActivity
import io.mosavi.android.moments.util.MomentsDraftManager
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MomentsMedia
import io.mosavi.android.sdk.nostr.model.MomentsMediaContent
import io.mosavi.android.sdk.nostr.model.MomentsMediaType
import io.mosavi.android.sdk.nostr.model.MomentsPost
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.toolkit.keyboard.getSoftInputHeight
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

@RouterAnno(
    path = RouterMap.Moments.Create.PATH,
)
class CreateMomentsActivity : BaseVMActivity<CreateMomentsVM, ActivityCreateMomentsBinding>() {

    @AttrValueAutowiredAnno
    var mediaList = arrayListOf<CreateMomentsMedia>()

    private var content = ""
    private var lastSoftHeight = 0
    private var needClearDraft = false
    private val divider: DefaultDecoration by lazy {
        val d = DefaultDecoration(this)
        d.orientation = DividerOrientation.GRID
        d.setDivider(6.dp2px())
        return@lazy d
    }
    private val adapter: CreateMomentsMediaAdapter by lazy {
        CreateMomentsMediaAdapter(
            binding.createMomentsRecycler, object : CreateMomentsMediaAdapter.OnItemClickListener {
                override fun onItemClick(
                    position: Int, item: CreateMomentsMedia
                ) {
                    when (item.type) {
                        MomentsMediaType.ADD.type -> {
                            val images = adapter.getMediaModels()?.size ?: 0
                            val fragment = CreateMomentsModeFragment.newInstance(
                                CreateMomentsModeFragment.FROM_CREATE, images
                            )
                            supportFragmentManager.setFragmentResultListener(
                                CreateMomentsModeFragment.REQUEST_KEY, this@CreateMomentsActivity
                            ) { requestKey, bundle ->
                                if (requestKey == CreateMomentsModeFragment.REQUEST_KEY) {
                                    bundle.getParcelableArrayList<CreateMomentsMedia>(RouterMap.Moments.Create.Params.MEDIA_LIST)
                                        ?.let { res ->
                                            binding.createMomentsRecycler.removeItemDecoration(
                                                divider
                                            )
                                            setRecyclerLayoutManager()
                                            adapter.addMediaData(res)
                                            // addMediaData filters out unreadable files, so treat the adapter as the source of truth
                                            mediaList = ArrayList(adapter.getMediaModels().orEmpty())
                                            checkSendStatus()
                                        }
                                }
                            }
                            fragment.show(
                                supportFragmentManager, CreateMomentsModeFragment.TAG
                            )
                        }

                        MomentsMediaType.IMAGE.type -> {
                            getPreviewBean(position)
                        }

                        MomentsMediaType.VIDEO.type -> {
                            getPreviewBean(position)
                        }
                    }

                }

            })
    }

    override fun obtainViewBinding(): ActivityCreateMomentsBinding {
        return ActivityCreateMomentsBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): CreateMomentsVM {
        return createViewModel<CreateMomentsVM>().value
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun loadData() {
        // On back, show a confirmation if there is a draft, otherwise close directly (target 36 predictive back goes through this callback)
        addBackPressedCallback(finishActivity = false) {
            if (canPost()) {
                val dialog = AlertDialogFragment.newInstance(
                    R.string.moments_compose_keep_edit_popup_content,
                    null,
                    R.string.moments_compose_keep_edit_discard_btn,
                    R.string.moments_compose_keep_edit_save_btn,
                    io.mosavi.android.resource.R.color.friend_color3,
                    false
                )
                dialog.show(supportFragmentManager, AlertDialogFragment.TAG)
                dialog.setFragmentResultListener(AlertDialogFragment.REQUEST_KEY) { _, bundle ->
                    needClearDraft = !bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)
                    saveDraft()
                    finish()
                }
            } else {
                needClearDraft = true
                saveDraft()
                finish()
            }
        }
        binding.createMomentsToolbar.initToolbar("", false, {
            onBackPressedDispatcher.onBackPressed()
        }) {
            val notSuccess = TasksRepo.instance.queryAll(TaskType.MOMENTS_POST)
            if ((notSuccess?.size ?: 0) >= Constant.HOST_PENDING_MAX_COUNT) {
                Toaster.show(R.string.moments_post_limit_unsent_toast)
                return@initToolbar
            }
            if (!NetworkUtils.checkNetworkConnected()) {
                Toaster.show(R.string.toast_network_error)
                return@initToolbar
            }
            val u = UserManager.getCurrentUserProfile()
            if (u != null) {
                createMomentsReq(u)?.let { req ->
                    needClearDraft = true
                    viewModel.publishMomentsPost(req)
                    finish()
                }
            }
        }
        binding.createMomentsToolbar.setRightMenu(R.string.moments_compose_post_create_btn)
        adapter.initData()
        binding.createMomentsInput.postDelayed(
            {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                binding.createMomentsInput.requestFocus()
                imm.showSoftInput(binding.createMomentsInput, InputMethodManager.SHOW_IMPLICIT)
            }, 50
        )
        binding.createMomentsInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {

            }

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                content = s.toString()
                checkSendStatus()
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })
        readDraft()
        reLayout()
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(DeleteMomentsMedia::class).collect { event ->
                removePosition(event.position)
            }
        }
    }

    private fun checkSendStatus() {
        binding.createMomentsToolbar.setConfirmEnable(
            canPost()
        )
    }

    private fun canPost() =
        content.trimEnd().isNotEmpty() || mediaList.isNotEmpty()

    private fun readDraft() {
        val draft = MomentsDraftManager.getCurrentDraft()
        draft?.event?.content?.fromJson<MomentsPost>()?.let { post ->
            binding.createMomentsInput.setText(post.content)
            binding.createMomentsInput.setSelection(post.content.length)
            content = post.content
            val temp = arrayListOf<CreateMomentsMedia>()
            temp.addAll(post.mediaList.map {
                val content = it.content
                CreateMomentsMedia(
                    content.url,
                    it.type,
                    content.width,
                    content.height,
                    content.duration,
                    content.thumbnail,
                    content.cover
                )
            })
            mediaList = temp
            adapter.addMediaData(mediaList)
        } ?: kotlin.run {
            if (mediaList.isNotEmpty()) {
                adapter.addMediaData(mediaList)
            }
        }
        setRecyclerLayoutManager()
        checkSendStatus()
    }

    private fun setRecyclerLayoutManager() {
        if (mediaList.find { it.type == MomentsMediaType.VIDEO.type } != null) {
            binding.createMomentsRecycler.linear()
        } else {
            binding.createMomentsRecycler.addItemDecoration(divider)
            binding.createMomentsRecycler.grid(3)
        }
    }

    private fun reLayout() {
        var firstLoad = true
        binding.createMomentsScroll.viewTreeObserver.addOnGlobalLayoutListener {
            val sh = getSoftInputHeight()
            if (sh != lastSoftHeight) {
                binding.createMomentsInput.maxHeight = if (sh > 0) 300.dp2px() else Int.MAX_VALUE
            }
            if (sh > 0) {
                binding.createMomentsScroll.smoothScrollTo(0, 0)
            }
            lastSoftHeight = sh
            if (firstLoad) {
                val inH = min(binding.createMomentsInput.height, 250.dp2px())
                val h = binding.createMomentsScroll.height
                binding.createMomentsRecycler.updateLayoutParams {
                    height = (h - inH - 40.dp2px())
                    firstLoad = false
                }
            }
        }
    }

    private var startX = 0f
    private var startY = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
            }

            MotionEvent.ACTION_UP -> {
                val endX = ev.x
                val endY = ev.y

                val dx = endX - startX
                val dy = endY - startY

                val distance = hypot(dx.toDouble(), dy.toDouble())
                if (distance > 10) {
                    hideSoftInput()
                }
            }
        }
        if (ev.y > binding.createMomentsMediaDeleteLayout.top && adapter.isDragging) {
            if (ev.action == MotionEvent.ACTION_UP) {
                val position = adapter.canDeletePosition
                removePosition(position)
            } else if (ev.action == MotionEvent.ACTION_MOVE) {
                binding.createMomentsMediaDelete.setText(R.string.universal_drag_here_to_delete_instruction)
                binding.createMomentsMediaDeleteIcon.setImageResource(io.mosavi.android.resource.R.drawable.ic_moments_media_deleting)
            }
        } else {
            binding.createMomentsMediaDelete.setText(R.string.universal_delete)
            binding.createMomentsMediaDeleteIcon.setImageResource(io.mosavi.android.resource.R.drawable.ic_moments_media_delete)
        }
        if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
            adapter.isDragging = false
        }
        if (adapter.isDragging) {
            binding.createMomentsMediaDeleteLayout.visible()
        } else {
            binding.createMomentsMediaDeleteLayout.invisible()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun removePosition(position: Int) {
        adapter.remove(position)
        // Drag-to-reorder only changes the adapter order, so deleting from mediaList by index would remove the wrong item; always sync from the adapter
        mediaList = ArrayList(adapter.getMediaModels().orEmpty())
        checkSendStatus()
        if (mediaList.isEmpty()) {
            binding.createMomentsRecycler.removeItemDecoration(divider)
            binding.createMomentsRecycler.addItemDecoration(divider)
            binding.createMomentsRecycler.grid(3)
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        return super.getEdge(Insets.of(systemBars.left, systemBars.top, systemBars.right, 0))
    }

    fun getPreviewBean(position: Int) {
        val previews = mutableListOf<PreviewBean>()
        adapter.getMediaModels()?.forEach { i ->
            val p = PreviewBean()
            if (i.type == MomentsMediaType.IMAGE.type) {
                p.type = PreviewBean.IMAGE
                p.imgRef = MossMediaRef(i.url, null, false)
                p.coverRef = MossMediaRef(i.url, null, false)
                previews.add(p)
            } else if (i.type == MomentsMediaType.VIDEO.type) {
                p.type = PreviewBean.VIDEO
                p.videoRef = MossMediaRef(i.url, null, false)
                previews.add(p)
            }
        }
        ImagePreviewManager.preview(
            this, position, false, previews, MomentsLocalPreviewActivity::class.java
        )
    }

    private fun saveDraft() {
        val u = UserManager.getCurrentUserProfile()
        if (u == null) {
            finish()
            return
        }
        if (needClearDraft) {
            MomentsDraftManager.clear()
        } else {
            createMomentsReq(u, true)?.let { req ->
                MomentsDraftManager.save(req)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        saveDraft()
    }

    private fun createMomentsReq(u: User, isDraft: Boolean = false): CreateMomentsReq? {
        val keys = Keys(u.pubkey, u.secretKey)
        val media = adapter.getMediaModels()?.map {
            MomentsMedia(
                MomentsMediaContent(
                    it.url, it.width, it.height, it.duration, it.thumbnail,it.cover
                ), it.type
            )
        } ?: emptyList()
        if (!isDraft) {
            val len = content.trimEnd().encodeToByteArray().size
            if (len > Constant.HOST_CONTENT_LIMIT) {
                Toaster.show(R.string.moments_compose_text_too_long_toast)
                return null
            }
        }
        val req = CreateMomentsReq(
            Event.createMomentsEvent(
                MomentsPost(if (isDraft) content else content.trimEnd(), media), keys
            )
        )
        return req
    }

    override fun getIgnoreHideInputView(): ArrayList<View> {
        return arrayListOf(
            binding.createMomentsToolbar.getLeftMenu(), binding.createMomentsToolbar.getRightMenu()
        )
    }

}