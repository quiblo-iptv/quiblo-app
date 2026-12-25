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
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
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
import dev.quiblo.core.remote.RemoteProtocol
import java.util.UUID

/**
 * Bluetooth Low Energy, towards the service Quiblo has of its own (`FREEZE.md` Amendment 19).
 *
 * Nothing is paired in the phone's settings. The permission can be taken back at any time, which is what [attempt] is
 * for.
 */
@SuppressLint("MissingPermission")
internal class BluetoothQuibloRadio(private val context: Context) : QuibloRadio {

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private var listener: QuibloRadio.Listener? = null
    private var isLooking = false
    private val found = mutableMapOf<String, BluetoothDevice>()
    private val lines = mutableMapOf<String, Line>()

    override fun start(listener: QuibloRadio.Listener): RadioState {
        this.listener = listener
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
            !context.mayUseBluetooth() -> RadioState.NOT_ALLOWED
            !adapter.isEnabled -> RadioState.OFF
            else -> RadioState.ON
        }
    }

    override fun look(isLooking: Boolean) {
        if (isLooking == this.isLooking) return
        this.isLooking = isLooking
        val scanner = adapter?.bluetoothLeScanner ?: return
        attempt { if (isLooking) scanner.startScan(QUIBLOS, AT_ONCE, scanning) else scanner.stopScan(scanning) }
    }

    override fun call(address: String) {
        val device = found[address]
        if (device == null) listener?.onClosed(address) else lines[address] = Line(address).apply { open(device) }
    }

    override fun send(address: String, message: ByteArray) = lines[address]?.send(message) ?: Unit

    override fun isBehind(address: String): Boolean = lines[address]?.waiting?.isNotEmpty() == true

    override fun hangUp(address: String) = lines.remove(address)?.close() ?: Unit

    override fun stop() {
        if (listener == null) return
        listener = null
        main.removeCallbacksAndMessages(null)
        if (adapter != null) runCatching { context.unregisterReceiver(power) }
        look(false)
        lines.values.forEach { it.close() }
        lines.clear()
        found.clear()
    }

    /** The line went dead, as opposed to being hung up on. */
    private fun lose(line: Line) {
        if (lines[line.address] !== line) return
        hangUp(line.address)
        listener?.onClosed(line.address)
    }

    private val scanning = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!isLooking) return
            found[result.device.address] = result.device
            listener?.onFound(result.device.address)
        }

        /** Android lets an app begin to look five times in half a minute, and no more. */
        override fun onScanFailed(errorCode: Int) {
            main.postDelayed({
                if (isLooking) {
                    isLooking = false
                    look(true)
                }
            }, LOOK_AGAIN_MILLIS)
        }
    }

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            if (state != BluetoothAdapter.STATE_ON && state != BluetoothAdapter.STATE_OFF) return
            lines.values.toList().forEach(::lose)
            look(false)
            found.clear()
            listener?.onChange(if (state == BluetoothAdapter.STATE_ON) RadioState.ON else RadioState.OFF)
        }
    }

    /** One connection. Android calls it on the main thread, because that is the one it is given. */
    private inner class Line(val address: String) : BluetoothGattCallback() {
        private var gatt: BluetoothGatt? = null
        private var toQuiblo: BluetoothGattCharacteristic? = null
        private var isOpen = false
        private var isSending = false

        /** Android refuses a message before the one ahead of it has arrived. */
        val waiting = ArrayDeque<ByteArray>()

        fun open(device: BluetoothDevice) {
            gatt = attempt {
                // What replaces it is Android 17 and later, and does the same.
                @Suppress("DEPRECATION")
                device.connectGatt(
                    context,
                    false,
                    this,
                    BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK,
                    main,
                )
            }
            if (gatt == null) main.post { lose(this) }
        }

        fun close() {
            attempt { gatt?.disconnect() }
            attempt { gatt?.close() }
            gatt = null
            waiting.clear()
        }

        fun send(message: ByteArray) {
            waiting += message
            if (!isSending) sendNext()
        }

        private fun sendNext() {
            isSending = false
            val next = waiting.removeFirstOrNull() ?: return
            isSending = attempt { write(next) } == true
            if (!isSending) lose(this)
        }

        private fun write(message: ByteArray): Boolean {
            val gatt = gatt ?: return false
            val to = toQuiblo ?: return false
            val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return gatt.writeCharacteristic(to, message, type) == BluetoothStatusCodes.SUCCESS
            }
            to.writeType = type
            @Suppress("DEPRECATION")
            to.value = message
            @Suppress("DEPRECATION")
            return gatt.writeCharacteristic(to)
        }

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                attempt { gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
                orLose { gatt.requestMtu(WANTED_MTU) }
            } else {
                lose(this)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            // A second one can come when the other side asks too.
            if (toQuiblo == null) orLose { mtu >= RemoteProtocol.NEEDED_MTU && gatt.discoverServices() }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val service = gatt.getService(RemoteProtocol.SERVICE)
            val toPhone = service?.getCharacteristic(RemoteProtocol.TO_PHONE)
            toQuiblo = service?.getCharacteristic(RemoteProtocol.TO_QUIBLO)
            orLose { toQuiblo != null && toPhone != null && listen(gatt, toPhone) }
        }

        /** What was found is not there any more, as when Quiblo was closed and opened again. */
        override fun onServiceChanged(gatt: BluetoothGatt) {
            orLose { gatt.discoverServices() }
        }

        private fun listen(gatt: BluetoothGatt, toPhone: BluetoothGattCharacteristic): Boolean {
            val subscription = toPhone.getDescriptor(SUBSCRIPTION)
            val isHeard = subscription != null && gatt.setCharacteristicNotification(toPhone, true)
            return isHeard && subscribe(gatt, subscription)
        }

        private fun subscribe(gatt: BluetoothGatt, subscription: BluetoothGattDescriptor): Boolean {
            val yes = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return gatt.writeDescriptor(subscription, yes) == BluetoothStatusCodes.SUCCESS
            }
            @Suppress("DEPRECATION")
            subscription.value = yes
            @Suppress("DEPRECATION")
            return gatt.writeDescriptor(subscription)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                lose(this)
            } else if (!isOpen) {
                isOpen = true
                listener?.onOpen(address)
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, to: BluetoothGattCharacteristic, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) sendNext() else lose(this)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, from: BluetoothGattCharacteristic, value: ByteArray) {
            if (this.gatt != null) listener?.onMessage(address, value)
        }

        /** Up to Android 12 only this one is called, and afterwards only the other. */
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, from: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCharacteristicChanged(gatt, from, from.value)
        }

        private inline fun orLose(ask: () -> Boolean) {
            if (attempt(ask) != true) lose(this)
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

        /** As much as Android can ask for. Quiblo answers with what it can do. */
        const val WANTED_MTU = 517
        const val LOOK_AGAIN_MILLIS = 10_000L

        val QUIBLOS: List<ScanFilter> =
            listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(RemoteProtocol.SERVICE)).build())

        val AT_ONCE: ScanSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    }
}

internal fun Context.mayUseBluetooth(): Boolean =
    has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT)

/** All of them are "Nearby devices", which Android asks about once. */
internal val NEARBY_PERMISSIONS: Array<String> = listOfNotNull(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.ACCESS_LOCAL_NETWORK.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN },
).toTypedArray()

internal fun Context.mayLookNearby(): Boolean = mayUseBluetooth() && mayUseHomeNetwork()
