package io.mosavi.android.sdk.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import io.mosavi.android.sdk.MossSDK
import java.util.concurrent.ConcurrentLinkedDeque

object NetworkUtils {

    private val listeners = ConcurrentLinkedDeque<OnNetworkStatusChangedListener>()

    private val connectivityManager: ConnectivityManager by lazy {
        MossSDK.getContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {

        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            L.i("Network available")
            listeners.forEach {
                it.onConnected()
            }
        }

        override fun onLost(network: Network) {
            super.onLost(network)
            L.i("Network lost")
            listeners.forEach { it.onDisconnected() }
        }

        override fun onCapabilitiesChanged(
            network: Network, networkCapabilities: NetworkCapabilities
        ) {
            super.onCapabilitiesChanged(network, networkCapabilities)
            val hasInternet =
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val isCellular =
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            L.v("Internet: $hasInternet, Wifi: $isWifi, Cellular: $isCellular")
        }
    }

    init {
        try {
            val request =
                NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        } catch (e: Exception) {
            L.e(e)
        }
    }

    interface OnNetworkStatusChangedListener {
        fun onDisconnected()
        fun onConnected()
    }

    fun registerNetworkStatusChangedListener(listener: OnNetworkStatusChangedListener) {
        listeners.add(listener)
    }

    fun unregisterNetworkStatusChangedListener(listener: OnNetworkStatusChangedListener) {
        listeners.remove(listener)
    }

    /**
     * This method is unreliable; use it only as a hint
     *
     * On some devices (e.g. Sony Android 11) the system ConnectivityService throws SecurityException in
     * AppOpsManager.checkPackage()
     * ("Package android does not belong to <uid>"), a framework issue the app can't work around.
     * Falls back to true here so real network requests fail on their own, rather than being blocked from sending/fetching by a false offline check.
     */
    fun checkNetworkConnected(): Boolean = runCatching {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrElse {
        L.e(it)
        true
    }

}
