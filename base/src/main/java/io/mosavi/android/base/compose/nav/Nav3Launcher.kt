package io.mosavi.android.base.compose.nav

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.serialization.NavKeySerializer
import io.mosavi.android.base.activity.MossComposeNavActivity
import io.mosavi.android.base.compose.nav.Nav3Launcher.EXTRA_START_KEY
import io.mosavi.android.base.compose.nav.Nav3Launcher.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Launcher for the Nav3 container Activity. Serializes the starting [NavKey] into the Intent; [MossComposeNavActivity] deserializes it as the start.
 *
 * - Cross-Activity entry points (non-composable context): call [launch]
 * - Cross-screen navigation inside composables: get [Navigator] via [LocalNavigator] and call `go(key)`
 *
 * NavKeys must be annotated with `@Serializable` (kotlinx-serialization).
 */
object Nav3Launcher {

    internal const val EXTRA_START_KEY = "moss.nav3.start_key"

    private val json: Json = Json { ignoreUnknownKeys = true }

    private val navKeySerializer: KSerializer<NavKey> = NavKeySerializer()

    /**
     * @param context if it's not an Activity context, the [Intent.FLAG_ACTIVITY_NEW_TASK] flag is added automatically.
     * @param startKey the initial NavKey, used to determine the starting entry.
     * Launches the Nav3 container with [startKey] as the initial entry.
     */
    fun launch(context: Context, startKey: NavKey) {
        val payload = json.encodeToString(navKeySerializer, startKey)
        val intent = Intent(context, MossComposeNavActivity::class.java)
            .putExtra(EXTRA_START_KEY, payload)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /**
     * Only for use by [MossComposeNavActivity].
     *
     * @throws IllegalStateException when the intent is missing [EXTRA_START_KEY].
     */
    internal fun readStartKey(intent: Intent): NavKey {
        val payload = intent.getStringExtra(EXTRA_START_KEY)
            ?: error("Missing nav3 start key extra. Use Nav3Launcher.launch() to start MossComposeNavActivity.")
        return json.decodeFromString(navKeySerializer, payload)
    }
}
