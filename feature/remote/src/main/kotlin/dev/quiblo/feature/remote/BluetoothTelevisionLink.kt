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

package dev.quiblo.feature.remote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Android's own Bluetooth keyboard, `BluetoothHidDevice`.
 *
 * Everything here runs on the main thread, the callbacks included, so there is one order of events and no lock but
 * the one that keeps two words from being typed into each other.
 *
 * The screen asks for the permission before it calls [open], and nobody else calls it. The permission can still be
 * taken back while the screen is up, which is what [attempt] is for.
 */
@SuppressLint("MissingPermission")
internal class BluetoothTelevisionLink(private val context: Context) : TelevisionLink {

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val typing = Mutex()
    private var keyboard: BluetoothHidDevice? = null
    private var set: BluetoothDevice? = null

    /** Android answers later, and by then the screen may be gone. */
    private var isWanted = false

    private val _state = MutableStateFlow<LinkState>(LinkState.Closed)
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    override fun open() {
        val bluetooth = adapter
        when {
            isWanted -> Unit
            bluetooth == null -> _state.value = LinkState.Unsupported
            !bluetooth.isEnabled -> _state.value = LinkState.BluetoothOff
            else -> {
                isWanted = attempt { bluetooth.getProfileProxy(context, profile, BluetoothProfile.HID_DEVICE) } == true
                if (!isWanted) _state.value = LinkState.Unsupported
            }
        }
    }

    override fun connect(television: Television) {
        val device = attempt { adapter?.bondedDevices }.orEmpty().firstOrNull { it.address == television.address }
        if (device != null && attempt { keyboard?.connect(device) } == true) {
            _state.value = LinkState.Connecting(television)
        }
    }

    override suspend fun press(key: RemoteKey) = send(listOf(key.press))

    override suspend fun type(text: String): Boolean {
        val presses = pressesFor(text) ?: return false
        send(presses)
        return true
    }

    override fun close() {
        isWanted = false
        attempt { set?.let { keyboard?.disconnect(it) } }
        attempt { keyboard?.unregisterApp() }
        keyboard?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        keyboard = null
        set = null
        _state.value = LinkState.Closed
    }

    /** A set that is sent a key down and up with nothing between them may see neither. */
    private suspend fun send(presses: List<HidPress>) = typing.withLock {
        presses.forEach { press ->
            attempt { keyboard?.sendReport(set, press.id, press.down) }
            delay(KEY_MILLIS)
            attempt { keyboard?.sendReport(set, press.id, press.up) }
            delay(KEY_MILLIS)
        }
    }

    private val profile = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(which: Int, proxy: BluetoothProfile) {
            val device = proxy as BluetoothHidDevice
            if (!isWanted) {
                adapter?.closeProfileProxy(which, device)
                return
            }
            keyboard = device
            val isRegistered = attempt {
                device.registerApp(DESCRIPTION, null, null, ContextCompat.getMainExecutor(context), events)
            }
            if (isRegistered != true) _state.value = LinkState.Unsupported
        }

        override fun onServiceDisconnected(which: Int) {
            isWanted = false
            keyboard = null
            set = null
            _state.value = LinkState.BluetoothOff
        }
    }

    private val events = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (registered) _state.value = LinkState.Waiting(known())
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            // Letting go of a set has its own last event, which is about a screen that is no longer there.
            if (keyboard == null) return
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    set = device
                    _state.value = LinkState.Connected(device.asTelevision())
                }
                BluetoothProfile.STATE_CONNECTING -> _state.value = LinkState.Connecting(device.asTelevision())
                BluetoothProfile.STATE_DISCONNECTED -> {
                    set = null
                    _state.value = LinkState.Waiting(known())
                }
            }
        }
    }

    private fun known(): List<Television> = attempt { adapter?.bondedDevices }.orEmpty()
        .filter { mayBeATelevision(it.bluetoothClass) }
        .map { it.asTelevision() }
        .sortedBy { it.name.lowercase() }

    private fun BluetoothDevice.asTelevision() = Television(address, attempt { name } ?: address)

    private inline fun <T> attempt(ask: () -> T): T? = try {
        ask()
    } catch (_: SecurityException) {
        // Taken back in the system's settings while the screen was open. The system also kills the app for it,
        // so there is nobody left to tell.
        null
    }

    private companion object {
        const val KEY_MILLIS = 12L

        val DESCRIPTION = BluetoothHidDeviceAppSdpSettings(
            "Quiblo",
            "Remote and keyboard",
            "Quiblo",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HID_DESCRIPTOR,
        )
    }
}

/**
 * Whether a paired device can be something with a screen.
 *
 * A box under a television calls itself a computer, a phone, or nothing at all, so this leaves out what certainly
 * is not one and lists the rest.
 */
internal fun mayBeATelevision(kind: BluetoothClass?): Boolean = when (kind?.majorDeviceClass) {
    BluetoothClass.Device.Major.PERIPHERAL,
    BluetoothClass.Device.Major.WEARABLE,
    BluetoothClass.Device.Major.HEALTH,
    BluetoothClass.Device.Major.TOY,
    -> false
    BluetoothClass.Device.Major.AUDIO_VIDEO -> kind.deviceClass !in LISTENING_ONLY
    else -> true
}

private val LISTENING_ONLY = setOf(
    BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
    BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
    BluetoothClass.Device.AUDIO_VIDEO_MICROPHONE,
    BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
    BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
    BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
    BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
    BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
)
