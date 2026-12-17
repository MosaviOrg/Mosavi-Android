package io.mosavi.android

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.view.ViewConfiguration
import androidx.annotation.OptIn
import androidx.core.graphics.Insets
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewStartUpConfig
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.manager.RepairManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UncheckApplyCountChangeListener
import io.mosavi.android.base.manager.UncheckApplyCountManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ChannelOwnerTransferUnreadEvent
import io.mosavi.android.base.model.GroupOwnerTransferUnreadEvent
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.contact.select.LimitAlertFragment
import io.mosavi.android.databinding.ActivityMainBinding
import io.mosavi.android.login.AppIntroductionActivity
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ScheduledThreadPoolExecutor


@RouterAnno(path = RouterMap.App.PATH)
class MainActivity : BaseActivity<ActivityMainBinding>() {
    private var services = mutableListOf<MainPageService>()
    private var systemBars = Insets.of(0, 0, 0, 0)
    private val ownShareProviderAuthorities by lazy {
        // Based on what's actually declared, including Providers not prefixed with the package name and temporarily disabled Providers.
        packageManager.getPackageInfo(
            packageName, PackageManager.GET_PROVIDERS or PackageManager.MATCH_DISABLED_COMPONENTS
        ).providers.orEmpty().flatMap { it.authority.orEmpty().split(';') }.toSet()
    }

    companion object {
        /**
         * WebView warm-up runs only once per process.
         * MainActivity doesn't declare android:configChanges, so switching theme (ThemeExt.setDefaultNightMode)
         * or language (AppCompatDelegate.setApplicationLocales) recreates the Activity;
         * without this flag startUpWebView would be called repeatedly, creating thread pools that are never shut down.
         * Only read/written on the main thread (triggered by the post in doOnPreDraw), so no atomic type is needed.
         */
        private var webViewWarmedUp = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        binding.root.doOnPreDraw { view ->
            L.i("init draw cost ${System.currentTimeMillis() - App.t}")
            // doOnPreDraw still runs before the first frame is drawn; post once so warm-up happens after the first frame
            view.post { initWebProcess() }
        }
        initUserInfo()
        L.i("init cost ${System.currentTimeMillis() - App.t}")
    }

    /**
     * WebView warm-up, triggered after the first frame is drawn (benefit not yet measured; see the init draw cost log).
     * Uses applicationContext rather than the Activity, so WebView startup doesn't hold an Activity reference.
     */
    @OptIn(WebViewCompat.ExperimentalAsyncStartUp::class)
    private fun initWebProcess() {
        if (webViewWarmedUp) return
        webViewWarmedUp = true
        try {
            val cpuCount = Runtime.getRuntime().availableProcessors()
            WebViewCompat.startUpWebView(
                applicationContext,
                WebViewStartUpConfig.Builder(ScheduledThreadPoolExecutor(cpuCount)).build()
            ) {
                L.d { "web process totalTimeInUiThreadMillis ${it.totalTimeInUiThreadMillis}" }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun initUserInfo() {
        // Fetch the latest remote config keys
        try {
            RemoteConfigUtils.setRefresh()
        } catch (e: Exception) {
            L.e(e)
        }
        val users = UserManager.loadUsers() // Get the list of users saved on this device
        if (users.isNotEmpty()) { // There are saved users on this device
            val currentUser = users.find { it.isCurrent }
            if (currentUser != null) { // Logged-in user
                if (!currentUser.isLoginSuccess) {
                    // Special case: a current user with isLoginSuccess false has incomplete data and must log in again to re-fetch
                    UserManager.saveUser(currentUser) // Becomes a non-current user
                    Router.with(this).host(RouterMap.Login.HOST)
                        .putBoolean(RouterMap.Login.SwitchAccount.Params.IS_LOGOUT, true)
                        .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        .path(RouterMap.Login.SwitchAccount.PATH).forward {
                            finish()
                        }
                } else {
                    val navView: BottomNavigationView = binding.navView
                    services = listOf(
                        RouterMap.Tab.TAB_HOME,
                        RouterMap.Tab.TAB_CONTACT,
                        RouterMap.Tab.TAB_DISCOVER,
                        RouterMap.Tab.TAB_MY
                    ).mapNotNull { s ->
                        MainPageService::class.service(s)
                    }.toMutableList()
                    val navPager: ViewPager2 = binding.navPager.apply {
                        isUserInputEnabled = false
                        offscreenPageLimit = services.size - 1
                    }
                    val menus = initFragment(services, navView)
                    navPager.adapter = object : FragmentStateAdapter(this) {
                        override fun getItemCount(): Int {
                            return services.size
                        }

                        override fun createFragment(position: Int): Fragment {
                            return services[position].getFragment(systemBars)
                        }
                    }
                    navPager.registerOnPageChangeCallback(object :
                        ViewPager2.OnPageChangeCallback() {
                        override fun onPageSelected(position: Int) {
                            val menu = menus[position]
                            navView.selectedItemId = menu.itemId
                        }
                    })
                    navView.itemIconTintList = null
                    var lastClickTime = 0L
                    var lastClickId = 0
                    val doubleClickInterval = ViewConfiguration.getDoubleTapTimeout()
                    navView.setOnItemSelectedListener { item ->
                        val now = System.currentTimeMillis()
                        for (s: MainPageService in services) {
                            if (s.hashCode() == item.itemId) {
                                if ((now - lastClickTime) < doubleClickInterval && lastClickId == item.itemId) {
                                    s.onScroll()
                                } else {
                                    val position = services.indexOf(s)
                                    navPager.setCurrentItem(position, false)
                                }
                            }
                        }
                        lastClickId = item.itemId
                        lastClickTime = now
                        true
                    }
                    openRouter(intent)
                    renderTabBadge()
                    RepairManager.retryConversationPendingMessages()
                    RepairManager.fixIncompatibleConversation(currentUser)
                }
            } else { // There are saved users but none is current
                Router.with(this).host(RouterMap.Login.HOST)
                    .putBoolean(RouterMap.Login.SwitchAccount.Params.IS_LOGOUT, true)
                    .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .path(RouterMap.Login.SwitchAccount.PATH).forward {
                        finish()
                    }
            }
        } else { // No saved users on this device
            startActivity(Intent(this, AppIntroductionActivity::class.java))
            finish()
        }
    }

    private val redDotCount = "count"
    private val redDotMoments = "moments_redDot"
    private val redDotGroupOwnerTransfer = "redDotGroupOwnerTransfer"
    private val redDotChannelOwnerTransfer = "redDotChannelOwnerTransfer"

    private fun renderTabBadge() {
        var newFriendCount = UncheckApplyCountManager.getCount()
        val map = hashMapOf<String, Int>()
        map[redDotCount] = newFriendCount
        val s =
            services.find { it.getTitle() == getString(io.mosavi.android.contact.R.string.contacts_tab_name) }
        s?.setBadge(map)
        UncheckApplyCountManager.addObservable(this, object : UncheckApplyCountChangeListener {
            override fun onCountChange(count: Int) {
                if (newFriendCount != count) {
                    s?.fragmentRefresh()
                }
                newFriendCount = count
                map[redDotCount] = newFriendCount
                s?.setBadge(map)
            }
        })
        val discoverSvc =
            services.find { it.getIcon() == io.mosavi.android.resource.R.drawable.ic_tab_moments }
        if (discoverSvc == null) return
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(MomentsUnread::class).collect { event ->
                val map = discoverSvc.getBadge()
                map[redDotCount] = event.unread
                if (event.newPostPubkey != null) {
                    map[redDotMoments] = 1
                } else {
                    map.remove(redDotMoments)
                }
                addBadge(map, binding.navView, discoverSvc)
            }
        }
        val contactSvc =
            services.find { it.getIcon() == io.mosavi.android.resource.R.drawable.ic_tab_contact }
        if (contactSvc == null) return
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(GroupOwnerTransferUnreadEvent::class)
                .collect { event ->
                    val map = contactSvc.getBadge()
                    if (event.unreadCount > 0) {
                        map[redDotGroupOwnerTransfer] = 0
                    } else {
                        map.remove(redDotGroupOwnerTransfer)
                    }
                    contactSvc.setBadge(map)
                }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(ChannelOwnerTransferUnreadEvent::class)
                .collect { event ->
                    val map = contactSvc.getBadge()
                    if (event.unreadCount > 0) {
                        map[redDotChannelOwnerTransfer] = 0
                    } else {
                        map.remove(redDotChannelOwnerTransfer)
                    }
                    contactSvc.setBadge(map)
                }
        }
    }

    override fun obtainViewBinding(): ActivityMainBinding {
        return ActivityMainBinding.inflate(layoutInflater)
    }

    private fun initFragment(
        services: List<MainPageService>,
        navView: BottomNavigationView,
    ): ArrayList<MenuItem> {
        val menus = ArrayList<MenuItem>()
        services.forEach { s ->
            val menu = addMenu(navView, s)
            menus.add(menu)
            addBadge(s.getBadge(), navView, s)
            s.addOnMainBadgeListener(object : OnMainBadgeListener {

                override fun onBadgeChange(map: Map<String, Int>) {
                    lifecycleScope.launch {
                        controlBadge(map, navView, s)
                    }
                }
            })
        }
        return menus
    }

    private fun addBadge(
        map: Map<String, Int>, navView: BottomNavigationView, service: MainPageService
    ) {
        try {
            var count = 0
            map.filter { it.key == redDotCount }.forEach { (k, v) ->
                count += v
            }
            val menuId = service.hashCode()
            val badge = navView.getOrCreateBadge(menuId)
            val hasMomentsRedDot = map.filter { it.key == redDotMoments }.isNotEmpty()
            badge.verticalOffset = 1.dp2px()
            badge.backgroundColor =
                getColor(io.mosavi.android.resource.R.color.error_color)
            badge.maxCharacterCount = 4
            badge.text = if (count > 999) "999+" else if (count > 0) count.toString() else ""
            badge.badgeTextColor = getColor(io.mosavi.android.resource.R.color.white_1)
            badge.isVisible =
                count > 0 || hasMomentsRedDot
            if (!badge.isVisible && shouldShowGroupOwnerTransferDot(service, map)) {
                badge.isVisible = map.keys.any {
                    it == redDotGroupOwnerTransfer || it == redDotChannelOwnerTransfer
                }
            }
            if (count == 0) badge.clearText()
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun controlBadge(
        map: Map<String, Int>,
        navView: BottomNavigationView,
        service: MainPageService
    ) {
        try {
            var count = 0
            map.forEach { (k, v) ->
                count += v
            }
            val menuId = service.hashCode()
            val badge = navView.getBadge(menuId)
            if (count > 0) {
                badge?.text = count.toString()
                badge?.isVisible = true
            } else {
                badge?.clearText()
                badge?.isVisible = false
            }
            if (badge?.isVisible == false && shouldShowGroupOwnerTransferDot(service, map)) {
                badge.isVisible = map.keys.any {
                    it == redDotGroupOwnerTransfer || it == redDotChannelOwnerTransfer
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun shouldShowGroupOwnerTransferDot(
        service: MainPageService,
        map: Map<String, Int>
    ): Boolean {
        return service.getName() == "contact" &&
                (map.containsKey(redDotGroupOwnerTransfer) || map.containsKey(
                    redDotChannelOwnerTransfer
                ))
    }

    private fun addMenu(
        navView: BottomNavigationView, s: MainPageService,
    ): MenuItem {
        val menu = navView.menu.add(0, s.hashCode(), 0, s.getTitle())
        menu.setIcon(s.getIcon())
        return menu
    }

    override fun getEdge(systemBars: Insets): Insets {
        this.systemBars = systemBars
        return Insets.of(systemBars.left, 0, systemBars.right, 0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        L.i(
            "MainActivity onNewIntent() intent.action: " +
                    "${intent.action}, intent.data: ${intent.data}"
        )
        openRouter(intent)
    }

    private fun openRouter(intent: Intent) {
        val hash = intent.hashCode()
        if (App.intentHashCodes.contains(hash)) {
            return
        }
        App.intentHashCodes.add(hash)
        val appScheme = getString(R.string.APP_SCHEME)
        val nostrScheme = getString(R.string.NOSTR_SCHEME)
        L.i(intent.data.toString())
        val currentUserProfile = UserManager.getCurrentUserProfile()
        if (currentUserProfile != null && currentUserProfile.isLoginSuccess) {
            if (intent.action == NotificationManager.ACTION_CONVERSATION_DETAIL ||
                intent.action == NotificationManager.ACTION_USER_PROFILE_DETAIL
            ) {
                // MainActivity is exported and notification actions can be forged by third parties, so only allow landing pages that notifications generate
                val uri = intent.data
                if (uri != null && ExternalRouteWhitelist.allowNotification(uri.host, uri.encodedPath)) {
                    Router.with(this).url(uri.toString()).forward()
                } else {
                    L.w("openRouter blocked notification route: $uri")
                }
            } else if (intent.action == Intent.ACTION_SEND) {
                val txt = intent.getStringExtra(Intent.EXTRA_TEXT)
                val fileUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (fileUri == null && !txt.isNullOrEmpty()) {
                    if (containsUrl(txt)) {
                        openShare(txt, null)
                        return
                    } else {
                        LimitAlertFragment.newInstance(
                            isShowTitle = false,
                            isShowCancel = false,
                            hintContent = getString(R.string.se_plain_text_not_supported),
                            confirmText = getString(io.mosavi.android.contact.R.string.universal_ok_button),
                            contentColorId = io.mosavi.android.resource.R.color.text_color_primary
                        ).show(supportFragmentManager, LimitAlertFragment.TAG)
                        return
                    }
                }
                if (fileUri != null) {
                    openShare(null, arrayListOf(fileUri))
                }
            } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                val fileUris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                openShare(null, fileUris)
            } else if (intent.data?.scheme?.lowercase() == appScheme) {
                val uri = intent.data
                if (uri != null && uri.isHierarchical && ExternalRouteWhitelist.allowScheme(
                        uri.host,
                        uri.encodedPath,
                        uri.getQueryParameters(RouterMap.Contact.Group.Info.Params.ACTION),
                    )
                ) {
                    Router.with(this).url(uri.toString()).forward()
                } else {
                    L.w("openRouter blocked scheme route: $uri")
                }
            } else if (intent.data?.scheme?.lowercase() == nostrScheme) {
                intent.data?.toString()?.split(":")?.get(1)?.let {
                    Router.with(this).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, it).forward()
                }
            }
        }
    }

    private fun openShare(shareText: String?, shareUris: ArrayList<Uri>?) {
        val filesMaxSize = RemoteConfigUtils.getChatConfig().maxNumberOfSharedFiles
        if (shareUris?.isNotEmpty() == true && shareUris.size > filesMaxSize) {
            LimitAlertFragment.newInstance(
                isShowTitle = false,
                isShowCancel = false,
                hintContent = getString(
                    R.string.se_max_file_share_limit_android, filesMaxSize.toString()
                ),
                confirmText = getString(io.mosavi.android.contact.R.string.universal_ok_button),
                contentColorId = io.mosavi.android.resource.R.color.text_color_primary
            ).show(supportFragmentManager, LimitAlertFragment.TAG)
            return
        }
        if (shareUris.isNullOrEmpty()) {
            // Plain-text shares take the fast path
            forwardToShareSelect(shareText, shareUris)
            return
        }
        showLoadingDialog(isCanCancel = true)
        lifecycleScope.launch {
            val sizes = withContext(Dispatchers.IO) {
                shareUris.map { uri ->
                    if (isForeignShareUri(uri.scheme, uri.authority, ownShareProviderAuthorities)) {
                        FileUtils.openReadableSize(this@MainActivity, uri)
                    } else {
                        L.w("openShare blocked uri: $uri")
                        null
                    }
                }
            }
            dismissLoadingDialog()
            // size == null (unreadable / error) or 0 (empty) is always treated as a file format error
            if (sizes.any { it == null || it == 0L }) {
                LimitAlertFragment.newInstance(
                    isShowTitle = false,
                    isShowCancel = false,
                    hintContent = getString(R.string.se_file_format_error),
                    confirmText = getString(io.mosavi.android.contact.R.string.universal_ok_button),
                    contentColorId = io.mosavi.android.resource.R.color.text_color_primary
                ).show(supportFragmentManager, LimitAlertFragment.TAG)
                return@launch
            }
            val maxSize = FileRepository.getFileMaxSize()
            if (sizes.any { (it ?: 0) > maxSize }) {
                Toaster.show(
                    getStr(
                        io.mosavi.android.media_preview.R.string.file_size_tips_android,
                        "${FileRepository.getFileMaxSizeByMB()}MB"
                    )
                )
                onBackPressedDispatcher.onBackPressed()
                return@launch
            }
            forwardToShareSelect(shareText, shareUris)
        }
    }

    private fun forwardToShareSelect(shareText: String?, shareUris: ArrayList<Uri>?) {
        Router.with(this).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Select.PATH)
            .putString(RouterMap.Contact.Select.Params.SHARE_TEXT, shareText)
            .putParcelableArrayList(RouterMap.Contact.Select.Params.SHARE_URIS, shareUris)
            .putInt(
                RouterMap.Contact.Select.Params.TYPE, RouterMap.Contact.Select.Type.SELECT_MULTI
            )
            .putString(
                RouterMap.Contact.Select.Params.ACTION,
                RouterMap.Contact.Select.SelectAction.SHARE_ROOM
            ).forward()
    }

    /**
     * Checks whether the string contains a URL
     */
    private fun containsUrl(text: String): Boolean {
        val urlRegex = Regex(
            "https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+", RegexOption.IGNORE_CASE
        )
        return urlRegex.containsMatchIn(text)
    }

    override fun onDestroy() {
        super.onDestroy()
        services.forEach {
            it.onDestroy()
        }
        services.clear()
    }
}
