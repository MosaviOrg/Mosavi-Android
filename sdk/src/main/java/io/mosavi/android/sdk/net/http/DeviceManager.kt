package io.mosavi.android.sdk.net.http

import android.content.Context
import androidx.core.content.edit
import io.mosavi.android.sdk.MossSDK
import java.util.UUID

/**
 * Device identifier (Device-ID), sent by :base's HeaderInterceptor with signed API requests.
 *
 * Storage stays on SharedPreferences rather than MMKV: device_id is an identity bound to the device/install,
 * and switching storage would regenerate the Device-ID of existing devices (equivalent to a reinstall); per the migration rules it also doesn't migrate with the account.
 */
object DeviceManager {

    private const val PREF_NAME = "device_prefs"
    private const val KEY_DEVICE_ID = "device_id_v7"

    @Volatile
    private var cachedDeviceId: UUID? = null

    fun getDeviceId(): UUID {
        synchronized(this) {
            cachedDeviceId?.let { return it }

            val context = MossSDK.getContext()
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val storedId = prefs.getString(KEY_DEVICE_ID, null)

            val deviceId = if (!storedId.isNullOrBlank()) {
                runCatching { UUID.fromString(storedId) }.getOrNull() ?: generateUUIDv7().also {
                    prefs.edit { putString(KEY_DEVICE_ID, it.toString()) }
                }
            } else {
                generateUUIDv7().also {
                    prefs.edit { putString(KEY_DEVICE_ID, it.toString()) }
                }
            }
            cachedDeviceId = deviceId
            return deviceId
        }
    }

    /**
     * Generates a UUID v7 (timestamp-based ordered UUID)
     * Compatible with all Android versions
     */
    private fun generateUUIDv7(): UUID {
        val timestamp = System.currentTimeMillis()
        val random = java.security.SecureRandom()

        val msb = (timestamp shl 16) or (7L shl 12) or (random.nextInt(0x0FFF).toLong())
        val lsb = (2L shl 62) or (random.nextLong() and 0x3FFFFFFFFFFFFFFFL)

        return UUID(msb, lsb)
    }
}
