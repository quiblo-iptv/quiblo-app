/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.remote.link

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import java.net.Socket

/** The network at home, as far as [HomeQuibloRadio] needs one. */
internal interface HomeNetwork {
    /** Null while there is none. */
    val current: Place?

    /** [onChange] is told on the main thread when there is one, none, or another. */
    fun watch(onChange: () -> Unit)

    fun stop()

    interface Place {
        /** Where a question reaches everybody. */
        val everybody: List<InetAddress>

        fun hold(socket: DatagramSocket)

        fun hold(socket: Socket)
    }
}

/**
 * The Wi-Fi this phone is on, or its cable.
 *
 * Each socket is held to it. A phone that finds no internet behind the Wi-Fi sends everything else over the mobile
 * network, where there is no television.
 */
internal class AndroidHomeNetwork(context: Context) : HomeNetwork {

    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var watching: ConnectivityManager.NetworkCallback? = null

    override var current: AndroidPlace? = null
        private set

    override fun watch(onChange: () -> Unit) {
        stop()
        // The callback tells of it a moment from now, and until then the page would say that there is none.
        current = connectivity.activeNetwork?.let(::placeOf)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, links: LinkProperties) {
                val place = AndroidPlace(network, links)
                if (place == current) return
                current = place
                onChange()
            }

            override fun onLost(network: Network) {
                if (current?.network != network) return
                current = null
                onChange()
            }
        }
        watching = callback
        connectivity.registerNetworkCallback(AT_HOME, callback, main)
    }

    private fun placeOf(network: Network): AndroidPlace? {
        val isAtHome = connectivity.getNetworkCapabilities(network)?.let(AT_HOME::canBeSatisfiedBy) == true
        return connectivity.getLinkProperties(network)?.takeIf { isAtHome }?.let { AndroidPlace(network, it) }
    }

    override fun stop() {
        watching?.let(connectivity::unregisterNetworkCallback)
        watching = null
        current = null
    }

    internal data class AndroidPlace(val network: Network, private val name: String?) : HomeNetwork.Place {

        constructor(network: Network, links: LinkProperties) : this(network, links.interfaceName)

        /** The one address for everybody there is, and the one for this network alone. Some routers carry only one. */
        override val everybody: List<InetAddress>
            get() = listOf(InetAddress.getByName("255.255.255.255")) + addresses().mapNotNull { it.broadcast }

        override fun hold(socket: DatagramSocket) = network.bindSocket(socket)

        override fun hold(socket: Socket) = network.bindSocket(socket)

        private fun addresses(): List<InterfaceAddress> =
            name?.let(NetworkInterface::getByName)?.interfaceAddresses.orEmpty().filter { it.address is Inet4Address }
    }

    private companion object {
        /** Whether there is internet behind it does not matter here. */
        val AT_HOME: NetworkRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
    }
}

/** What Android 17 asks about before an app may speak to anything at home. */
internal fun Context.mayUseHomeNetwork(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || has(Manifest.permission.ACCESS_LOCAL_NETWORK)

internal fun Context.has(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
