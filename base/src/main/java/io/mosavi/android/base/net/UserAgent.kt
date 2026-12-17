package io.mosavi.android.base.net

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.kv.MossKVKeys.APP_IS_FRONT
import io.mosavi.android.sdk.util.Language

/** Builds the User-Agent sent with every signed API request. */
object UserAgent {
    private val buildConfig by lazy {
        if (MossSDK.buildType == "debug") "Debug" else "Release"
    }

    fun getUA(): String {
        val isForeground = if (MossKV.getNormalKV().getBoolean(APP_IS_FRONT, false)) 1 else 0
        return "Version/${MossSDK.appVersionName} Build/${MossSDK.appVersionCode} OS/android OSVersion/${android.os.Build.VERSION.SDK_INT} Device/${android.os.Build.MODEL} Resolution/${MossSDK.getContext().resources.displayMetrics.widthPixels}*${MossSDK.getContext().resources.displayMetrics.heightPixels} Env/${MossSDK.envConfig?.version} Language/${Language.getExportLanguage()} AppName/${MossSDK.appName} BuildConfig/$buildConfig Environment/prod isForeground/$isForeground"
    }
}
