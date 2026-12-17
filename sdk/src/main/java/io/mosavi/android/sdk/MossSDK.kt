package io.mosavi.android.sdk

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.Config
import io.mosavi.android.sdk.model.res.EnvConfig
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.repo.search.SearchWriteQueueManager
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils.TimestampHolder
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.lang.ref.WeakReference
import javax.crypto.SecretKey


@SuppressLint("StaticFieldLeak")
object MossSDK {

    private lateinit var context: Context

    /**
     * Process-wide coroutine scope; lives as long as the process and isn't cancelled with any Activity/VM.
     * Only for fire-and-forget tasks independent of the UI lifecycle (e.g. analytics, server registration).
     * Use WorkManager for long-running/retryable tasks.
     */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    /** Time sync anchor: (server seconds, elapsedRealtime millis when recorded); elapsedRealtime is monotonic and unaffected by user changes to system time */
    @Volatile
    private var timeAnchor: Pair<Long, Long>? = null
    lateinit var DEFAULT_RELAYS: List<String>

    var keys: Keys? = null

    lateinit var BASE_URL: String

    /** Set at runtime by setBotKey (provided by the server); empty at startup, reads fall back to KV/default via getBotKey */
    private var botKey: String = ""

    /** Bot public key used before the server has provided one, from Config.botPubkey; empty when not configured */
    var defaultBotPubkey = ""
        private set

    var apiToken = ""
    var appVersionName = ""
    var appVersionCode = 0
    /** Product name for the UA `AppName/` segment, from Config.appName */
    var appName = ""
    var isDebug = false
    var groupPrivateKey = ""
    var groupPubKey = ""
    var loginCallback: ((pubkey: String) -> Unit)? = null
    var envConfig: EnvConfig? = null
    var callPubkey = ""
    var buildType: String = ""

    @Volatile
    var wsSessionKey = EncryptUtils.genAESKey()
    private var isTLS = true

    /**
     * Whether this device is in a call: true if in a call, dialing, or ringing for an incoming call. **Injected by the call module from its session table**:
     * the sdk has no call state machine; this is just a switch for the host's "not allowed during a call" checks.
     */
    @Volatile
    var inCall: Boolean = false

    fun hasCallingRoom(): Boolean = inCall

    fun getTimestamp(): Long {
        val anchor = timeAnchor ?: return System.currentTimeMillis() / 1000
        return anchor.first + (SystemClock.elapsedRealtime() - anchor.second) / 1000
    }

    /** interval is the offset the caller computed from the current system time; once converted to an anchor it no longer depends on system time */
    fun setTimestampInterval(timestampInterval: Long) {
        timeAnchor = (System.currentTimeMillis() / 1000 + timestampInterval) to SystemClock.elapsedRealtime()
    }

    fun generateWsSessionKey(): SecretKey {
        wsSessionKey = EncryptUtils.genAESKey()
        return wsSessionKey
    }

    private var currentActivity: WeakReference<Activity>? = null

    fun initContext(application: Application) {
        this.context = application
        application.registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                currentActivity = WeakReference(activity)
            }

            override fun onActivityStarted(activity: Activity) {
            }

            override fun onActivityResumed(activity: Activity) {
                currentActivity = WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {
            }

            override fun onActivityStopped(activity: Activity) {
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
            }

            override fun onActivityDestroyed(activity: Activity) {
            }
        })
    }

    fun init(
        config: Config,
        platformDelegate: MossPlatformDelegate = DefaultMossPlatformDelegate
    ) {
        // Assigned first so the delegate is available to everything initialized below
        this.platformDelegate = platformDelegate
        L.i("\n------- app start -------\n")
        isTLS = config.isTLS
        isDebug = config.isDebug
        buildType = config.buildType
        appName = config.appName
        callPubkey = config.callPubkey
        defaultBotPubkey = config.botPubkey
        if (!config.secret.isNullOrEmpty() && !config.pubKey.isNullOrEmpty()) {
            setKeys(config.pubKey, config.secret)
        } else {
            L.e("pubKey or secret is empty")
        }
        config.envConfig?.let {
            loadEnv(it)
        }
    }

    /**
     * Initializes the SDK; called once by the app at startup.
     *
     * @param application Host Application, used to register Activity lifecycle callbacks and initialize the normal KV.
     * @param currentUserKeys Keys of the logged-in user; null means logged out, and setKeys can be called later.
     * @throws javax.crypto.AEADBadTagException Rethrown when the persisted normal KV cryptKey still fails to decrypt after retry
     *         and consecutive failures haven't reached the limit (corrupted ciphertext or Keystore master key mismatch); this init fails and a later one can self-heal.
     * @throws java.security.ProviderException Rethrown when a Keystore runtime fault persists after retry and consecutive failures haven't reached the limit;
     *         or when a Keystore runtime fault occurs while first persisting a new cryptKey (there is no legacy key fallback, so it's rethrown).
     * @throws java.security.InvalidKeyException When the master key is still invalid after being rebuilt while first persisting a new cryptKey
     *         (there is no legacy key fallback, so it's rethrown).
     */
    fun init(
        application: Application,
        isDebug: Boolean,
        domain: String,
        isTLS: Boolean,
        currentUserKeys: Keys? = null,
        platformDelegate: MossPlatformDelegate = DefaultMossPlatformDelegate
    ) {
        initContext(application)
        MossKV.initNormal(application)
        L.setDebugMode(isDebug)
        // No server time verification
        TimestampHolder.interval = 0L
        this.isDebug = isDebug
        this.isTLS = isTLS
        this.platformDelegate = platformDelegate
        L.i("\n------- app start -------\n")
        if (MossSDK.isTLS) {
            BASE_URL = "https://$domain"
            DEFAULT_RELAYS = listOf("wss://$domain/ws")
        } else {
            BASE_URL = "http://$domain"
            DEFAULT_RELAYS = listOf("ws://$domain/ws")
        }
        if (currentUserKeys != null) {
            setKeys(currentUserKeys.pubkey, currentUserKeys.privkey)
        }
    }

    fun setKeys(pubKey: String, secret: String) {
        try {
            L.i("setKeys start pubKey:$pubKey")
            keys = Keys(pubKey, secret)
            keys?.let {
                NostrClient.setKeys(it)
            }
            MossKV.initSecret(pubKey, secret)
            DBWriteQueueManager.init()
            SearchWriteQueueManager.init()
            DB.init(isDebug, context, pubKey, secret)
            L.i("setKeys finish pubKey:$pubKey")
        } catch (e: Exception) {
            L.e("MossSDK init error: %s", "${e.message}")
        }
    }

    fun setRelays(relays: List<String>) {
        DEFAULT_RELAYS = relays
    }

    fun parseAppInfo(context: Context) {
        val packageManager = context.packageManager
        val packageName = context.packageName
        val packageInfo = packageName?.let { packageManager?.getPackageInfo(it, 0) }
        appVersionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            packageInfo?.longVersionCode?.toInt() ?: 0
        } else {
            packageInfo?.versionCode ?: 0
        }
        appVersionName = packageInfo?.versionName ?: ""
    }

    fun getContext(): Context {
        return context
    }

    fun getCurrentActivity(): Activity? {
        return currentActivity?.get()
    }

    /** Injection point for app-provided behavior (request signing and encryption), injected via attachPlatformDelegate / init; read-only externally. */
    @Volatile
    var platformDelegate: MossPlatformDelegate = DefaultMossPlatformDelegate
        private set

    /**
     * Injects the delegate before init so logging and capability flags are available early in startup.
     * init assigns the same instance again.
     */
    fun attachPlatformDelegate(delegate: MossPlatformDelegate) {
        this.platformDelegate = delegate
    }

    /**
     * Applies env: signing token and group keys + computes BASE_URL / relay addresses from them.
     * Derives the group public key before assigning anything: if derivation fails, all fields keep their old values, never leaving a new private key paired with an old public key.
     *
     * @throws NumberFormatException when envConfig.clientKey contains non-hex characters.
     * @throws fr.acinq.secp256k1.Secp256k1Exception when envConfig.clientKey is not a valid 32-byte secp256k1 private key.
     */
    internal fun loadEnv(envConfig: EnvConfig) {
        val pubKey = KeyUtils.derivePubkey(envConfig.clientKey)
        this.envConfig = envConfig
        apiToken = envConfig.apiKey
        groupPrivateKey = envConfig.clientKey
        groupPubKey = pubKey
        val domain = envConfig.baseDomain.orEmpty()
        if (isTLS) {
            BASE_URL = "https://$domain"
            DEFAULT_RELAYS = listOf("wss://$domain/ws")
        } else {
            BASE_URL = "http://$domain"
            DEFAULT_RELAYS = listOf("ws://$domain/ws")
        }
    }

    /** App build type: debug or release. */
    fun isDebugMode(): Boolean {
        return buildType == "debug"
    }

    private const val SECRET_BOT_KEY = "bot_key"

    fun setBotKey(key: String) {
        if (key.isNotBlank()) {
            botKey = key
            MossKV.getSecretKV().putString(SECRET_BOT_KEY, key)
        }
    }

    /**
     * Gets the bot key: prefers the runtime value from setBotKey, then the value persisted in Secret KV,
     * finally falling back to [defaultBotPubkey] (from the build configuration).
     */
    fun getBotKey(): String {
        if (botKey.isNotEmpty()) {
            return botKey
        }
        return try {
            if (MossKV.isInitSecret()) {
                MossKV.getSecretKV().getString(SECRET_BOT_KEY, defaultBotPubkey)
            } else {
                defaultBotPubkey
            }
        } catch (e: Exception) {
            // Fall back to the configured default if reading the encrypted KV fails: callers sit in OkHttp chains such as the encryption interceptor, where a thrown exception would break the request or even crash
            L.e("getBotKey error: %s", "${e.message}")
            defaultBotPubkey
        }
    }

}