package io.mosavi.android.sdk.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.res.AndroidAppConfig
import io.mosavi.android.sdk.model.res.AndroidCrashConfig
import io.mosavi.android.sdk.model.res.AndroidLogConfig
import io.mosavi.android.sdk.model.res.CallConfig
import io.mosavi.android.sdk.model.res.ChatConfig
import io.mosavi.android.sdk.model.res.MomentsConfig
import io.mosavi.android.sdk.model.res.RegexConfig
import io.mosavi.android.sdk.model.res.UploadFileConfig


object RemoteConfigUtils {

    const val CHAT_CONFIG = "chat_config"
    const val CALL_CONFIG = "call_config"
    const val MOMENTS_CONFIG = "moments_config"
    const val ANDROID_APP_CONFIG = "android_app_config"
    const val ANDROID_CRASH_CONFIG = "android_crash_config"
    const val ANDROID_LOG_CONFIG = "android_log_config"
    const val REGEX_CONFIG = "regex_config"
    const val UPLOAD_FILE_CONFIG = "upload_file_config"

    private var canUse = true

    fun setRefresh() {
        canUse = false
    }

    private var chatConfig: ChatConfig? = null
    fun getChatConfig(): ChatConfig {
        return getOrCacheConfig(
            configKey = CHAT_CONFIG,
            cache = chatConfig,
            canUse = canUse,
            default = { ChatConfig() },
            cacheSetter = { chatConfig = it })
    }

    private var callConfig: CallConfig? = null
    fun getCallConfig(): CallConfig {
        return getOrCacheConfig(
            configKey = CALL_CONFIG,
            cache = callConfig,
            canUse = canUse,
            default = { CallConfig() },
            cacheSetter = { callConfig = it })
    }

    private var momentsConfig: MomentsConfig? = null
    fun getMomentsConfig(): MomentsConfig {
        return getOrCacheConfig(
            configKey = MOMENTS_CONFIG,
            cache = momentsConfig,
            canUse = canUse,
            default = { MomentsConfig() },
            cacheSetter = { momentsConfig = it })
    }

    private var androidAppConfig: AndroidAppConfig? = null
    fun getAndroidAppConfig(): AndroidAppConfig {
        return getOrCacheConfig(
            configKey = ANDROID_APP_CONFIG,
            cache = androidAppConfig,
            canUse = canUse,
            default = { AndroidAppConfig() },
            cacheSetter = { androidAppConfig = it })
    }

    private var androidCrashConfig: AndroidCrashConfig? = null
    fun getAndroidCrashConfig(): AndroidCrashConfig {
        return getOrCacheConfig(
            configKey = ANDROID_CRASH_CONFIG,
            cache = androidCrashConfig,
            canUse = canUse,
            default = { AndroidCrashConfig() },
            cacheSetter = { androidCrashConfig = it })
    }


    private var androidLogConfig: AndroidLogConfig? = null
    fun getAndroidLogConfig(): AndroidLogConfig {
        return getOrCacheConfig(
            configKey = ANDROID_LOG_CONFIG,
            cache = androidLogConfig,
            canUse = canUse,
            default = { AndroidLogConfig() },
            cacheSetter = { androidLogConfig = it })
    }

    private var regexConfig: RegexConfig? = null
    fun getRegexConfig(): RegexConfig {
        return getOrCacheConfig(
            configKey = REGEX_CONFIG,
            cache = regexConfig,
            canUse = canUse,
            default = { RegexConfig() },
            cacheSetter = { regexConfig = it })
    }

    private var uploadFileConfig: UploadFileConfig? = null
    fun getUploadFileConfig(): UploadFileConfig {
        return getOrCacheConfig(
            configKey = UPLOAD_FILE_CONFIG,
            cache = uploadFileConfig,
            canUse = canUse,
            default = { UploadFileConfig() },
            cacheSetter = { uploadFileConfig = it })
    }

    inline fun <reified T : Any> getConfig(configKey: String): T? {
        try {
            val value = MossSDK.platformDelegate.getConfigPayload(configKey) ?: return null
            val result = MoshiUtil.fromJson<T>(value.toJson())
            return result
        } catch (e: Exception) {
            // Logging here could itself throw, so logging is not allowed here
            e.printStackTrace()
            return null
        }
    }

    inline fun <reified T : Any> getOrCacheConfig(
        configKey: String, cache: T?, canUse: Boolean, default: () -> T, cacheSetter: (T) -> Unit
    ): T {
        if (cache != null && canUse) return cache
        val fallback = default()
        val remote = getConfig<T>(configKey)
        return remote?.also { cacheSetter(it) } ?: fallback
    }

}