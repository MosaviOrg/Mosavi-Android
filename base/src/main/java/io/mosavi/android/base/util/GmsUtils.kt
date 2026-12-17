package io.mosavi.android.base.util

import android.content.Context
import io.mosavi.android.sdk.MossSDK
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

object GmsUtils {
    fun isGooglePlayServicesAvailable(context: Context): Boolean {
        val googleApiAvailability = GoogleApiAvailability.getInstance()
        val resultCode = googleApiAvailability.isGooglePlayServicesAvailable(context)
        return resultCode == ConnectionResult.SUCCESS
    }

    /**
     * Whether Google Play services are available: upgrades go to Google Play and FCM pushes no longer fall back to local notifications.
     * Devices without GMS use local notifications and the browser download page instead.
     */
    fun isPlayDistributionAvailable(): Boolean {
        return isGooglePlayServicesAvailable(MossSDK.getContext())
    }
}
