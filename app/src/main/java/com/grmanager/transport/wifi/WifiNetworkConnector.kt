package com.grmanager.transport.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import com.grmanager.diagnostics.SessionLogBuffer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class WifiNetworkConnector(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var activeCallback: ConnectivityManager.NetworkCallback? = null

    suspend fun connectToCameraWifi(ssid: String, passphrase: String): Pair<Network, OkHttpClient> {
        disconnect()
        SessionLogBuffer.info("WIFI", "Requesting Wi-Fi network: $ssid")

        val specifierBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
        if (passphrase.isNotBlank()) {
            specifierBuilder.setWpa2Passphrase(passphrase)
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifierBuilder.build())
            .build()

        val network = withTimeout(25_000L) {
            suspendCancellableCoroutine<Network> { cont ->
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        SessionLogBuffer.info("WIFI", "Connected to $ssid (network=$network)")
                        if (cont.isActive) cont.resume(network)
                    }

                    override fun onUnavailable() {
                        SessionLogBuffer.warn("WIFI", "Network $ssid unavailable")
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Rete Wi-Fi '$ssid' non disponibile o rifiutata"))
                        }
                    }

                    override fun onLost(network: Network) {
                        SessionLogBuffer.warn("WIFI", "Lost Wi-Fi network $ssid")
                    }
                }
                activeCallback = callback
                connectivityManager.requestNetwork(request, callback)
                cont.invokeOnCancellation {
                    runCatching { connectivityManager.unregisterNetworkCallback(callback) }
                    if (activeCallback === callback) activeCallback = null
                }
            }
        }

        val client = OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        return network to client
    }

    fun disconnect() {
        activeCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
            activeCallback = null
            SessionLogBuffer.info("WIFI", "Unregistered Wi-Fi network callback")
        }
    }
}
