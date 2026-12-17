package io.mosavi.android.base.ktx

import android.content.Intent
import android.os.Build
import android.os.Parcelable

/**
 * Gets a Parcelable ArrayList from Intent, compatible with all Android versions.
 *
 * @param key The key name
 * @return Parcelable ArrayList or null
 */
inline fun <reified T : Parcelable> Intent.getParcelableArrayListExtraCompat(
    key: String
): ArrayList<T>? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        // Android 13+ uses new API
        getParcelableArrayListExtra(key, T::class.java)
    } else {
        // Android 12 and below uses deprecated API
        @Suppress("DEPRECATION")
        getParcelableArrayListExtra(key)
    }
}

/**
 * Gets a single Parcelable from Intent, compatible with all Android versions.
 *
 * @param key The key name
 * @return Parcelable or null
 */
inline fun <reified T : Parcelable> Intent.getParcelableExtraCompat(key: String): T? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(key, T::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(key)
    }
}

/**
 * Gets a Serializable from Intent, compatible with all Android versions.
 *
 * @param key The key name
 * @return Serializable or null
 */
inline fun <reified T : java.io.Serializable> Intent.getSerializableExtraCompat(key: String): T? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getSerializableExtra(key, T::class.java)
    } else {
        @Suppress("DEPRECATION")
        getSerializableExtra(key) as? T
    }
}

/**
 * Gets a Parcelable ArrayList from Intent, returns empty list if not found.
 *
 * @param key The key name
 * @return Parcelable ArrayList, never null
 */
inline fun <reified T : Parcelable> Intent.getParcelableArrayListExtraOrEmpty(
    key: String
): ArrayList<T> {
    return getParcelableArrayListExtraCompat(key) ?: arrayListOf()
}

/**
 * Gets a Parcelable ArrayList from Intent, throws exception if not found.
 *
 * @param key The key name
 * @return Parcelable ArrayList
 * @throws IllegalArgumentException if the key is not found
 */
inline fun <reified T : Parcelable> Intent.requireParcelableArrayListExtra(
    key: String
): ArrayList<T> {
    return getParcelableArrayListExtraCompat(key)
        ?: throw IllegalArgumentException("Required parcelable array list '$key' not found")
}