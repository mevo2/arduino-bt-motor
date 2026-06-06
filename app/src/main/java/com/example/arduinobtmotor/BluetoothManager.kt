package com.example.arduinobtmotor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothManager(private val context: Context) {

    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var bluetoothSocket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    // SPP UUID
    private val MY_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val _connectionState = MutableSharedFlow<ConnectionState>(replay = 1)
    val connectionState: SharedFlow<ConnectionState> = _connectionState.asSharedFlow()

    private val _receivedData = MutableSharedFlow<String>()
    val receivedData: SharedFlow<String> = _receivedData.asSharedFlow()

    @Volatile
    private var isReading = false

    init {
        _connectionState.tryEmit(ConnectionState.Disconnected)
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        return bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
    }

    @SuppressLint("MissingPermission")
    suspend fun connectToDevice(device: BluetoothDevice) {
        withContext(Dispatchers.IO) {
            try {
                _connectionState.emit(ConnectionState.Connecting)
                bluetoothSocket = device.createRfcommSocketToServiceRecord(MY_UUID)
                bluetoothSocket?.connect()
                
                inputStream = bluetoothSocket?.inputStream
                outputStream = bluetoothSocket?.outputStream
                
                _connectionState.emit(ConnectionState.Connected(device))
                startReading()
            } catch (e: IOException) {
                Log.e("BluetoothManager", "Connection failed", e)
                closeConnection()
                _connectionState.emit(ConnectionState.Error("Connection failed: ${e.message}"))
            }
        }
    }

    fun disconnect() {
        closeConnection()
        _connectionState.tryEmit(ConnectionState.Disconnected)
    }

    private fun closeConnection() {
        isReading = false
        try {
            inputStream?.close()
            outputStream?.close()
            bluetoothSocket?.close()
        } catch (e: IOException) {
            Log.e("BluetoothManager", "Error closing connection", e)
        } finally {
            inputStream = null
            outputStream = null
            bluetoothSocket = null
        }
    }

    private suspend fun startReading() {
        isReading = true
        withContext(Dispatchers.IO) {
            val buffer = ByteArray(1024)
            var bytes: Int

            while (isReading) {
                try {
                    bytes = inputStream?.read(buffer) ?: 0
                    if (bytes > 0) {
                        val message = String(buffer, 0, bytes)
                        _receivedData.emit(message)
                    }
                } catch (e: IOException) {
                    Log.e("BluetoothManager", "Error reading data", e)
                    isReading = false
                    _connectionState.emit(ConnectionState.Error("Connection lost"))
                    closeConnection()
                    break
                }
            }
        }
    }

    suspend fun sendData(data: String) {
        withContext(Dispatchers.IO) {
            try {
                val out = outputStream
                if (out == null) {
                    Log.e("BluetoothManager", "Error sending data: output stream is null")
                    _connectionState.emit(ConnectionState.Error("Failed to send data: no output stream"))
                    return@withContext
                }
                out.write(data.toByteArray())
                out.flush()
            } catch (e: IOException) {
                Log.e("BluetoothManager", "Error sending data", e)
                _connectionState.emit(ConnectionState.Error("Failed to send data"))
            }
        }
    }
}

sealed class ConnectionState {
    object Disconnected : ConnectionState()
    object Connecting : ConnectionState()
    data class Connected(val device: BluetoothDevice) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}
