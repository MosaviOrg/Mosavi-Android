package io.mosavi.android.login

import android.Manifest
import android.animation.ObjectAnimator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup.MarginLayoutParams
import android.view.animation.LinearInterpolator
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.media3.common.util.UnstableApi
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.requestPermission
import io.mosavi.android.base.util.visible
import io.mosavi.android.login.databinding.ActivityAppIntroductionBinding
import io.mosavi.android.login.databinding.RecyclerIntroBannerItemBinding
import io.mosavi.android.login.util.ActivityUtils
import io.mosavi.android.sdk.util.L
import com.google.android.material.tabs.TabLayoutMediator
import com.xiaojinzi.component.anno.RouterAnno

@RouterAnno(path = RouterMap.Login.Introduction.PATH)
class AppIntroductionActivity : BaseActivity<ActivityAppIntroductionBinding>() {
    private val handler = Handler(Looper.getMainLooper())
    private var bannerAdapter: BindingAdapter? = null
    private var rotationAnimator: ObjectAnimator? = null

    // Guard so initData runs only once: onNotificationPermissionResolved may fire multiple times (deny -> open settings -> onResume returns)
    private var dataInitialized = false

    // Use by lazy to defer initialization until first access after onCreate: the context is not attached during Activity construction,
    // so calling getString then throws an NPE (getResources() on null context)
    private val banners by lazy {
        listOf(
            BannerItem(
                getString(R.string.landing_page_new_slogan_1_privacy_protection),
                io.mosavi.android.resource.R.drawable.splash_banner1
            ),
            BannerItem(
                getString(R.string.landing_page_new_slogan_2_direct_messaging),
                io.mosavi.android.resource.R.drawable.splash_banner2
            ),
            BannerItem(
                getString(R.string.landing_page_new_slogan_3_voice_and_video_calls),
                io.mosavi.android.resource.R.drawable.splash_banner3
            ),
            BannerItem(
                getString(R.string.landing_page_new_slogan_4_voice_messages),
                io.mosavi.android.resource.R.drawable.splash_banner4
            ),
            BannerItem(
                getString(R.string.landing_page_new_slogan_5_private_group_chats),
                io.mosavi.android.resource.R.drawable.splash_banner5
            ),
            BannerItem(
                getString(R.string.landing_page_new_slogan_6_share_your_moments),
                io.mosavi.android.resource.R.drawable.splash_banner6
            )
        )
    }

    private val introRunnable = object : Runnable {
        override fun run() {
            val cur = binding.appIntroPager.currentItem
            val next = if (cur < banners.size - 1) cur + 1 else 0
            binding.appIntroPager.setCurrentItem(next, next != 0)
            handler.postDelayed(this, 5000)
        }
    }

    /** Stops auto paging: removes the queued introRunnable (called on onPause / touch down / before restarting). */
    private fun stopAutoScroll() {
        handler.removeCallbacks(introRunnable)
    }

    /** Restarts auto paging: stops any queued runnable before posting, so multiple callers (onResume/touch up) don't stack up and flip several pages per cycle. */
    private fun restartAutoScroll() {
        stopAutoScroll()
        handler.postDelayed(introRunnable, 5000)
    }

    @UnstableApi
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityUtils.add(this)
        askNotificationPermission()

        bannerAdapter = BindingAdapter().apply {
            addType<BannerItem>(R.layout.recycler_intro_banner_item)
            onBind {
                val item = getModel<BannerItem>()
                val binding = getBinding<RecyclerIntroBannerItemBinding>()
                binding.introBannerText.text = item.text
                binding.introBannerImage.setImageResource(item.image)
            }
            models = banners
        }
        binding.appIntroPager.adapter = bannerAdapter
        TabLayoutMediator(binding.appIntroIndicator, binding.appIntroPager) { _, _ -> }.attach()
        // Show loading on entry (mutually exclusive with the login/register buttons)
        showIntroLoading()
    }

    private fun initData() {
        // Starting/resuming auto paging is handled by onResume (which also fires on cold start), so don't post again here
        binding.appIntroLogin.setOnClickListener {
            startActivity(LoginActivity.intent(this))
        }
        binding.appIntroRegister.setOnClickListener {
            startActivity(RegisterActivity.intent(this))
        }
        hideIntroLoading()
    }

    /** Shows the bottom spinner and hides the login/register buttons (see PayOutActivity.showCheckingAddress). */
    private fun showIntroLoading() {
        if (rotationAnimator == null) {
            rotationAnimator = ObjectAnimator.ofFloat(
                binding.appIntroLoading, "rotation", 0f, 360f
            ).apply {
                duration = 1000
                repeatCount = ObjectAnimator.INFINITE
                interpolator = LinearInterpolator()
            }
        }
        rotationAnimator?.start()
        binding.appIntroLoading.visible()
        binding.appIntroLoadingText.visible()
        binding.appIntroLogin.gone()
        binding.appIntroRegister.gone()
    }

    /** Hides loading and shows the login/register buttons. */
    private fun hideIntroLoading() {
        rotationAnimator?.cancel()
        binding.appIntroLoading.gone()
        binding.appIntroLoadingText.gone()
        binding.appIntroLogin.visible()
        binding.appIntroRegister.visible()
    }

    /** Initializes page data once the notification permission has a result (granted/denied/returned from settings all count); runs only once. */
    private fun onNotificationPermissionResolved() {
        if (dataInitialized) return
        dataInitialized = true
        initData()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            stopAutoScroll()
        } else if (ev.action == MotionEvent.ACTION_UP) {
            restartAutoScroll()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermission(Manifest.permission.POST_NOTIFICATIONS) {
                if (it) {
                    L.d { "has post notification permission" }
                    onNotificationPermissionResolved()
                } else {
                    showNotificationSettingDialog()
                }

            }
        } else {
            onNotificationPermissionResolved()
        }
    }

    private var isOpenSystemSetting = false
    private fun showNotificationSettingDialog() {
        supportFragmentManager.setFragmentResultListener(
            NotificationSettingDialogFragment.TAG, this
        ) { _, bundle ->
            if (bundle.getBoolean(NotificationSettingDialogFragment.RESULT_KEY)) {
                isOpenSystemSetting = true
            } else {
                onNotificationPermissionResolved()
            }
        }
        NotificationSettingDialogFragment.newInstance()
            .show(supportFragmentManager, NotificationSettingDialogFragment.TAG)
    }

    override fun onResume() {
        super.onResume()
        if (isOpenSystemSetting) {
            isOpenSystemSetting = false
            onNotificationPermissionResolved()
        }
        restartAutoScroll()
    }

    override fun onPause() {
        super.onPause()
        stopAutoScroll()
    }

    override fun onDestroy() {
        super.onDestroy()
        rotationAnimator?.cancel()
        ActivityUtils.remove(this)
    }

    override fun obtainViewBinding(): ActivityAppIntroductionBinding {
        return ActivityAppIntroductionBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.appIntroLogin.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = systemBars.bottom + 20.dp2px()
        }
        binding.appIntroRegister.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = systemBars.bottom + 20.dp2px()
        }
        // The loading text is the bottom anchor element (the spinner is constrained above it and follows it)
        binding.appIntroLoadingText.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = systemBars.bottom
        }
        return Insets.NONE
    }
}

data class BannerItem(val text: String, val image: Int)