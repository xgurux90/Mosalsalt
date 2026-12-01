package app.mosalsalat.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the device is online, and whether the connection is metered (mobile data),
 * kept up to date by Android's network callbacks.
 */
class Connectivity(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _metered = MutableStateFlow(false)
    /** On mobile data (or another connection Android counts as paid per use). */
    val metered: StateFlow<Boolean> = _metered.asStateFlow()

    init {
        refresh()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) cm.registerDefaultNetworkCallback(callback)
            else cm.registerNetworkCallback(
                NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback,
            )
        }
    }

    private fun refresh() {
        runCatching {
            _online.value = isOnline()
            _metered.value = cm.isActiveNetworkMetered
        }
    }

    private fun isOnline(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } else {
            legacyConnected()
        }

    @Suppress("DEPRECATION")   // Android 5: the only way to ask
    private fun legacyConnected(): Boolean = cm.activeNetworkInfo?.isConnected == true
}
