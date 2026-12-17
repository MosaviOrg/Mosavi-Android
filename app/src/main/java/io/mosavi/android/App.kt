package io.mosavi.android

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.webkit.WebView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.util.SntpClient
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.crowdin.platform.Crowdin
import com.crowdin.platform.CrowdinConfig
import io.mosavi.android.base.crash.CrashManager
import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.RepairManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.AppVersions.APP_HISTORY_VERSION
import io.mosavi.android.base.observer.MossNostrObservable
import io.mosavi.android.base.service.IUserManagerImpl
import io.mosavi.android.base.ui.UIMode
import io.mosavi.android.base.util.AudioPlayer
import io.mosavi.android.base.util.DefaultActivityLifecycleCallbacks
import io.mosavi.android.base.util.FallbackToastStrategy
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.coil.Coil3Utils
import io.mosavi.android.base.util.coil.CoilUtils
import io.mosavi.android.base.util.setAppTheme
import io.mosavi.android.sdk.MossPlatformDelegate
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.HttpCacheManager
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.Config
import io.mosavi.android.sdk.model.res.EnvConfig
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.MoshiUtil
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.TimeUtils.TimestampHolder
import com.google.mlkit.common.MlKit
import com.hjq.toast.Toaster
import com.scwang.smart.refresh.footer.ClassicsFooter
import com.scwang.smart.refresh.header.MaterialHeader
import com.scwang.smart.refresh.layout.SmartRefreshLayout
import com.shuyu.gsyvideoplayer.cache.CacheFactory
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager
import com.xiaojinzi.component.Component
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException


class App : Application(), SingletonImageLoader.Factory {

    companion object {
        val t = System.currentTimeMillis()
        val intentHashCodes = mutableListOf<Int>()

        private const val ENV_ASSET = "env.json"
    }

    /** Called by coil3 on first get; lazily creates the singleton ImageLoader with the custom pipeline. See [Coil3Utils]. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        Coil3Utils.newImageLoader(this)

    override fun onCreate() {
        super.onCreate()
        initWebDataDic()
        if (!isMainProcess(this)) {
            Log.e("current process", "is not main process")
            CrashManager.init(this)
            return
        }
        MossSDK.initContext(this)
        // Only logging follows the build type; everything else behaves as in production for both build types
        L.setDebugMode(BuildConfig.DEBUG)
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            CrashManager.onCrash(this)
            handleUncaughtException(thread, throwable)
        }
        MlKit.initialize(this)
        MossKV.initNormal(this)
        // The delegate is injected before init: logging below is written through it
        val platformDelegate = MosaviPlatformDelegate()
        MossSDK.attachPlatformDelegate(platformDelegate)
        L.i("Build Info:\n${getString(R.string.BUILD_INFO)}")
        val appScheme = getString(R.string.APP_SCHEME)
        checkVersions()
        val u = UserManager.getCurrentUserProfile()
        val config = Config(
            isDebug = false,
            appScheme = appScheme,
            pubKey = u?.pubkey,
            secret = u?.secretKey,
            envConfig = loadEnvConfig(),
            callPubkey = BuildConfig.CALL_PUB_KEY,
            botPubkey = BuildConfig.BOT_PUB_KEY,
            buildType = BuildConfig.BUILD_TYPE,
            appName = BuildConfig.APP_NAME,
            )
        MossSDK.init(config, platformDelegate)
        u?.let {
            BurnCountdownManager.init()
        }

        syncTimeStamp()

        MossNostrObservable.init()

        RelaySubscribeManager.appGlobalNostrListener()
        setAppTheme(u?.uiMode ?: UIMode.Auto.name)
        initCrowdin()
        CoilUtils.initCoil(this, BuildConfig.DEBUG)
        Toaster.init(this, FallbackToastStrategy(this))
        Component.init(
            application = this,
            isDebug = false,
            config = com.xiaojinzi.component.Config.Builder().defaultScheme(appScheme)
                .optimizeInit(isOptimizeInit = true).autoRegisterModule(isAutoRegisterModule = true)
                .build()
        )
        SmartRefreshLayout.setDefaultRefreshHeaderCreator { context, layout ->
            val header = MaterialHeader(context)
            header.setColorSchemeColors(
                ContextCompat.getColor(
                    this, io.mosavi.android.resource.R.color.brand_7
                )
            )
        }
        SmartRefreshLayout.setDefaultRefreshFooterCreator { context, layout ->
            ClassicsFooter(context)
        }
        // Set up video playback cache
        CacheFactory.setCacheManager(ProxyCacheManager::class.java)

        registerLifeCycle()
        registerActivityLifeCycle(this)

        HttpCacheManager.cleanupCacheDir()

        RepairManager.fixInvalidUserMetadata()

        L.i("Application init cost ${System.currentTimeMillis() - t}")
    }

    @OptIn(UnstableApi::class)
    private fun syncNtpTime() {
        try {
            SntpClient.setTimeoutMs(2000)
            L.i("NTP sync Starting ${SntpClient.getNtpHost()}")
            SntpClient.initialize(null, object : SntpClient.InitializationCallback {
                override fun onInitialized() {
                    val offset = SntpClient.getElapsedRealtimeOffsetMs()
                    if (offset == C.TIME_UNSET) {
                        L.i("NTP onInitialized failed, offset is TIME_UNSET")
                        return
                    } else {
                        val time = (SystemClock.elapsedRealtime() + offset) / 1000
                        val deviceTime = System.currentTimeMillis() / 1000
                        val interval = time - deviceTime
                        TimestampHolder.interval = interval
                        MossSDK.setTimestampInterval(interval)
                        L.i("NTP onInitialized $interval $time")
                    }
                }

                override fun onInitializationFailed(error: IOException) {
                    L.e("NTP onInitializationFailed ${error.message}")
                }
            })
        } catch (e: Exception) {
            L.e("NTP onInitialized failed ${e.message}")
        }
    }

    /** Reads the env configuration from the `env.json` asset of the env flavor; null when the asset is absent. */
    private fun loadEnvConfig(): EnvConfig? {
        if (assets.list("")?.contains(ENV_ASSET) != true) {
            L.e("$ENV_ASSET asset is missing, the app cannot reach a server")
            return null
        }
        return assets.open(ENV_ASSET).use { MoshiUtil.fromJson<EnvConfig>(it) }
    }

    private fun checkVersions() {
        MossSDK.parseAppInfo(this)
        val historyAppVersion = MossKV.getNormalKV().getInt(APP_HISTORY_VERSION, 0)
        if (historyAppVersion > 0) { // Has a previous version
            // versionCodes marked as force-update in the version history, injected via BuildConfig, comma-separated
            val forceUpdateVersions = BuildConfig.FORCE_UPDATE_VERSION_CODES.split(',')
                .mapNotNull { it.trim().toIntOrNull() }
            val hasForceUpdate = forceUpdateVersions.any {
                it in (historyAppVersion + 1)..MossSDK.appVersionCode
            }
            if (hasForceUpdate) { // A force-update version exists between the previous and current version, so upgrade
                try {
                    val users = UserManager.loadUsers()
                    for (user in users) { // After a force update, all relay data must be re-fetched
                        user.isLoginSuccess = false
                        user.isCurrent = false
                    }
                    UserManager.saveUsers(users)
                    // Delete user-related files
                    FileUtils.deleteAllAppFiles()
                    MossKV.getNormalKV().putInt(APP_HISTORY_VERSION, MossSDK.appVersionCode)
                    L.e("history app force update")
                } catch (e: Exception) {
                    L.e(e)
                }
            } else { // No force-update version, just record the current version
                MossKV.getNormalKV().putInt(APP_HISTORY_VERSION, MossSDK.appVersionCode)
            }
        } else { // No previous version means a fresh install, so record the current version
            MossKV.getNormalKV().putInt(APP_HISTORY_VERSION, MossSDK.appVersionCode)
        }
    }


    private fun registerLifeCycle() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {

            override fun onPause(owner: LifecycleOwner) {
                super.onPause(owner)
                L.i("App in background")
                AudioPlayer.stopAudio()
            }

            override fun onResume(owner: LifecycleOwner) {
                super.onResume(owner)
                L.i("App in foreground")
                NotificationManager.cancelAllNotification()
                if (NostrClient.isAlive()) {
                    L.i("App in foreground and nostr client is alive")
                } else {
                    L.w("App in foreground but nostr client is not alive, subscribe...")
                    RelaySubscribeManager.resetAndRetrySubscribe()
                }
            }
        })
        registerNetWorkChange()
    }

    private fun registerNetWorkChange() {
        NetworkUtils.registerNetworkStatusChangedListener(object :
            NetworkUtils.OnNetworkStatusChangedListener {
            override fun onDisconnected() {

            }

            override fun onConnected() {
                L.i("Network reconnected, try subscribe...")
                RelaySubscribeManager.resetAndRetrySubscribe()
            }
        })
    }

    private fun initCrowdin() {
        // Crowdin OTA string updates are optional: skip them when no distribution hash is configured
        if (BuildConfig.CROWDIN_DIST_HASH.isBlank()) {
            L.w("Crowdin OTA skipped: distribution hash not configured")
            return
        }
        try {
            Crowdin.init(
                this@App,
                CrowdinConfig.Builder().withDistributionHash(BuildConfig.CROWDIN_DIST_HASH).build()
            )
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun registerActivityLifeCycle(app: Application) {
        // Register Activity lifecycle callbacks
        app.registerActivityLifecycleCallbacks(object : DefaultActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                // Add the Activity to ActivityManager when it's created
                io.mosavi.android.base.manager.ActivityManager.pushActivity(activity)
            }

            override fun onActivityDestroyed(activity: Activity) {
                // Remove the Activity from ActivityManager when it's destroyed
                io.mosavi.android.base.manager.ActivityManager.removeActivity(activity)
            }
        })
    }

    fun syncTimeStamp() {
        syncNtpTime()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                L.i("App timestamp")
                val client = OkHttpClient.Builder().build()
                val request =
                    Request.Builder().url("${MossSDK.BASE_URL}/v1/timestamp").get().build()
                client.newCall(request).execute().use { response ->
                    TimeUtils.saveServerTime(response)
                }
            } catch (e: Throwable) {
                L.e(e)
            }
        }
    }

    private fun isMainProcess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = getProcessName()
            Log.e("current process name", processName + "")
            return context.packageName == processName
        } else {
            val pid = Process.myPid()
            var processName: String? = null
            val manager = context.getSystemService(ACTIVITY_SERVICE) as ActivityManager
            for (process in manager.runningAppProcesses) {
                if (process.pid == pid) {
                    processName = process.processName
                    break
                }
            }
            Log.e("current process name", processName + "")
            return context.packageName.equals(processName)
        }
    }

    private val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

    private fun handleUncaughtException(thread: Thread, throwable: Throwable) {
        try {
            L.e("---------: crash log start :---------")
            L.e(throwable)
            L.e("---------: crash log end :---------")
        } catch (e: Exception) {
            L.e(e)
        } finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun initWebDataDic() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val processName = getProcessName() ?: return
                val packageName = applicationContext.packageName
                if (processName == packageName) return
                val suffix = processName.removePrefix("$packageName:")
                if (suffix.isNotEmpty()) {
                    WebView.setDataDirectorySuffix(suffix)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

}