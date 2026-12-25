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

package dev.quiblo.tv.remote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import dev.quiblo.core.remote.Outgoing
import dev.quiblo.core.remote.RemoteProtocol
import java.util.UUID

/**
 * A Bluetooth Low Energy service of our own (`FREEZE.md` Amendment 19).
 *
 * Nothing is paired in the television's settings, and Android sees no remote: it carries messages between a phone and
 * Quiblo, and what they say is [dev.quiblo.core.remote].
 *
 * The permission can be taken back at any time, which is what [attempt] is for.
 */
@SuppressLint("MissingPermission")
internal class BluetoothRemoteRadio(private val context: Context) : RemoteRadio {

    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var listener: RemoteRadio.Listener? = null
    private var server: BluetoothGattServer? = null
    private val phones = mutableMapOf<String, BluetoothDevice>()

    /** Android loses a notification that is sent before the last one is out. */
    private val waiting = ArrayDeque<Outgoing>()
    private var isSending = false

    private val toPhone = BluetoothGattCharacteristic(
        RemoteProtocol.TO_PHONE,
        BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        0,
    ).apply {
        addDescriptor(BluetoothGattDescriptor(SUBSCRIPTION, BluetoothGattDescriptor.PERMISSION_WRITE))
    }

    override fun start(listener: RemoteRadio.Listener): RadioState {
        this.listener = listener
        val adapter = manager?.adapter
        if (adapter == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            return RadioState.NONE
        }
        ContextCompat.registerReceiver(
            context,
            power,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
        return when {
            !context.mayBeFoundByPhones() -> RadioState.NOT_ALLOWED
            !adapter.isEnabled -> RadioState.OFF
            attempt { offer() } == true -> RadioState.ON
            else -> RadioState.NONE
        }
    }

    private fun offer(): Boolean {
        val opened = manager?.openGattServer(context, calls) ?: return false
        server = opened
        val service = BluetoothGattService(RemoteProtocol.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(toPhone)
        service.addCharacteristic(
            BluetoothGattCharacteristic(
                RemoteProtocol.TO_QUIBLO,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            ),
        )
        return opened.addService(service)
    }

    /** Without a name, for which there is no room: a phone that connects is told the whole of it. */
    private fun advertise() {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(RemoteProtocol.SERVICE)).build()
        val advertiser = manager?.adapter?.bluetoothLeAdvertiser
        if (advertiser == null) refuse() else attempt { advertiser.startAdvertising(settings, data, advertising) }
    }

    private fun refuse() {
        main.post { listener?.onChange(isRefused = true) }
    }

    override fun send(outgoing: Outgoing) {
        waiting += outgoing
        if (!isSending) sendNext()
    }

    private fun sendNext() {
        isSending = false
        while (!isSending) {
            val next = waiting.removeFirstOrNull() ?: return
            isSending = phones[next.link]?.let { attempt { notify(it, next.message) } } == true
        }
    }

    private fun notify(phone: BluetoothDevice, message: ByteArray): Boolean {
        val server = server ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return server.notifyCharacteristicChanged(phone, toPhone, false, message) == BluetoothStatusCodes.SUCCESS
        }
        @Suppress("DEPRECATION")
        toPhone.value = message
        @Suppress("DEPRECATION")
        return server.notifyCharacteristicChanged(phone, toPhone, false)
    }

    override fun stop() {
        if (listener == null) return
        listener = null
        if (manager?.adapter != null) runCatching { context.unregisterReceiver(power) }
        attempt { manager?.adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertising) }
        attempt { phones.values.forEach { server?.cancelConnection(it) } }
        attempt { server?.close() }
        server = null
        phones.clear()
        waiting.clear()
        isSending = false
    }

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            if (state == BluetoothAdapter.STATE_ON || state == BluetoothAdapter.STATE_OFF) {
                listener?.onChange(isRefused = false)
            }
        }
    }

    private val advertising = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) {
            if (errorCode != ADVERTISE_FAILED_ALREADY_STARTED) refuse()
        }
    }

    /** Android calls these on threads of its own. */
    private val calls = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            main.post {
                when {
                    server == null -> Unit
                    status == BluetoothGatt.GATT_SUCCESS -> advertise()
                    else -> refuse()
                }
            }
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            main.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    phones[device.address] = device
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    phones -= device.address
                    listener?.onGone(device.address)
                }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            // A message is never longer than one write.
            val isWhole = !preparedWrite && offset == 0
            if (isWhole) main.post { listener?.onMessage(device.address, value) }
            if (responseNeeded) respond(device, requestId, isWhole)
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) respond(device, requestId, isUnderstood = !preparedWrite)
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            main.post(::sendNext)
        }

        private fun respond(device: BluetoothDevice, requestId: Int, isUnderstood: Boolean) {
            val status = if (isUnderstood) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED
            main.post { attempt { server?.sendResponse(device, requestId, status, 0, null) } }
        }
    }

    private inline fun <T> attempt(ask: () -> T): T? = try {
        ask()
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalStateException) {
        // Bluetooth went off between the question and the asking.
        null
    }

    private companion object {
        /** Where a phone says that it wants to be told: Bluetooth's own number for that. */
        val SUBSCRIPTION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}

/** What Android wants a yes for before a phone can find this television. Up to Android 11 it asks nobody. */
internal val NEARBY_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        emptyArray()
    }

internal fun Context.mayBeFoundByPhones(): Boolean = NEARBY_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}
