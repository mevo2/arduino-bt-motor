package com.example.arduinobtmotor

import android.app.Application
import android.bluetooth.BluetoothDevice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LogMessage(
    val text: String,
    val type: LogType,
    val timestamp: Long = System.currentTimeMillis()
)

enum class LogType { SYSTEM, SENT, RECEIVED, ERROR }

data class UiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val isMotorRunning: Boolean = false,
    val speedLevel: Int = 2,
    val direction: String = "—",
    val currentPulse: Long = 0,
    val pulseDataPoints: List<Float> = emptyList(), // Store last 100 points
    val logs: List<LogMessage> = emptyList(),
    val isDemoMode: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val bluetoothManager = BluetoothManager(application)
    
    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var rxBuffer = ""
    private var pulseGeneratorJob: Job? = null

    init {
        addLog("System ready. Pair a device.", LogType.SYSTEM)
        
        viewModelScope.launch {
            bluetoothManager.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
                
                when (state) {
                    is ConnectionState.Connected -> {
                        addLog("✓ Connected: ${state.device.name ?: state.device.address}", LogType.RECEIVED)
                    }
                    is ConnectionState.Disconnected -> {
                        addLog("Disconnected.", LogType.ERROR)
                        _uiState.update { it.copy(isMotorRunning = false, direction = "—") }
                    }
                    is ConnectionState.Error -> {
                        addLog(state.message, LogType.ERROR)
                        _uiState.update { it.copy(isMotorRunning = false, direction = "—") }
                    }
                    ConnectionState.Connecting -> {
                        addLog("Connecting...", LogType.SYSTEM)
                    }
                }
            }
        }

        viewModelScope.launch {
            bluetoothManager.receivedData.collect { data ->
                processReceivedData(data)
            }
        }
    }

    fun getPairedDevices(): List<BluetoothDevice> {
        return bluetoothManager.getPairedDevices()
    }

    fun connectToDevice(device: BluetoothDevice) {
        viewModelScope.launch {
            bluetoothManager.connectToDevice(device)
        }
    }

    fun disconnect() {
        bluetoothManager.disconnect()
    }
    
    fun toggleDemoMode() {
        _uiState.update { it.copy(isDemoMode = !it.isDemoMode) }
        val status = if (_uiState.value.isDemoMode) "ON" else "OFF"
        addLog("Demo Mode $status", LogType.SYSTEM)
    }

    fun sendCommand(cmd: String) {
        // Update UI optimistically
        when (cmd) {
            "U", "R" -> _uiState.update { it.copy(isMotorRunning = true, direction = "→ Right") }
            "D", "L" -> _uiState.update { it.copy(isMotorRunning = true, direction = "← Left") }
            "0" -> _uiState.update { it.copy(isMotorRunning = false, direction = "—") }
            "1" -> _uiState.update { it.copy(speedLevel = 1) }
            "2" -> _uiState.update { it.copy(speedLevel = 2) }
            "3" -> _uiState.update { it.copy(speedLevel = 3) }
            "4" -> _uiState.update { it.copy(speedLevel = 4) }
        }

        when (cmd) {
            "U", "R", "D", "L" -> startPulseGenerator(cmd)
            "0" -> stopPulseGenerator()
            "1", "2", "3", "4" -> restartPulseGeneratorIfRunning()
        }

        if (_uiState.value.connectionState is ConnectionState.Connected) {
            viewModelScope.launch {
                bluetoothManager.sendData(cmd)
                addLog("Sent: $cmd", LogType.SENT)
            }
        } else if (_uiState.value.isDemoMode) {
            addLog("[Demo] Sent: $cmd", LogType.SENT)
        } else {
            addLog("Error: Device not connected", LogType.ERROR)
        }
    }

    private fun startPulseGenerator(cmd: String) {
        val direction = when (cmd) {
            "L", "D" -> -1
            else -> 1
        }

        if (!_uiState.value.isMotorRunning) {
            stopPulseGenerator()
            return
        }

        pulseGeneratorJob?.cancel()
        pulseGeneratorJob = viewModelScope.launch {
            while (isActive && _uiState.value.isMotorRunning) {
                val increment = getPulseIncrementPerTick(_uiState.value.speedLevel)
                val nextPulse = if (direction > 0) {
                    _uiState.value.currentPulse + increment
                } else {
                    (_uiState.value.currentPulse - increment).coerceAtLeast(0L)
                }
                updateGraphData(nextPulse)
                delay(getPulseTickDelayMs())
            }
        }
    }

    private fun stopPulseGenerator() {
        pulseGeneratorJob?.cancel()
        pulseGeneratorJob = null
    }

    private fun restartPulseGeneratorIfRunning() {
        if (_uiState.value.isMotorRunning) {
            val dirCommand = when (_uiState.value.direction) {
                "→ Sağ" -> "R"
                "← Sol" -> "L"
                else -> null
            }
            dirCommand?.let { startPulseGenerator(it) }
        }
    }

    private fun getStepDelayMicros(speedLevel: Int): Long {
        return when (speedLevel) {
            1 -> 8000L
            2 -> 5000L
            3 -> 3000L
            4 -> 1000L
            else -> 5000L
        }
    }

    private fun getPulseTickDelayMs(): Long = 50L

    private fun getPulseIncrementPerTick(speedLevel: Int): Long {
        val microsPerPulse = getStepDelayMicros(speedLevel)
        return (50000L / microsPerPulse).coerceAtLeast(1L)
    }

    fun sendAngle(command: String) {
        val trimmed = command.trim()
        val baseSequence = when {
            trimmed.startsWith("*") && trimmed.endsWith("#") -> trimmed
            trimmed.startsWith("*") -> "$trimmed#"
            trimmed.endsWith("#") -> "*$trimmed"
            else -> "*$trimmed#"
        }
        val sequence = if (baseSequence.endsWith("\n") || baseSequence.endsWith("\r")) {
            baseSequence
        } else {
            "$baseSequence\n"
        }
        val angleValue = trimmed.filter { it.isDigit() }.toIntOrNull()
        val pulseCount = angleValue?.let { calculatePulseCountForAngle(it) } ?: 0L

        if (_uiState.value.connectionState is ConnectionState.Connected) {
            viewModelScope.launch {
                for (char in sequence) {
                    bluetoothManager.sendData(char.toString())
                    delay(30L)
                }
                addLog("Angle command sent: $sequence", LogType.SENT)
            }
        } else if (_uiState.value.isDemoMode) {
            addLog("[Demo] Angle command sent: $sequence", LogType.SENT)
        } else {
            addLog("Error: Device not connected", LogType.ERROR)
        }

        if (pulseCount > 0) {
            updateGraphData(_uiState.value.currentPulse + pulseCount)
        }
    }

    private fun calculatePulseCountForAngle(angle: Int): Long {
        return ((angle * 3200L) / 360L).coerceAtLeast(0L)
    }

    private fun processReceivedData(data: String) {
        rxBuffer += data.replace("\r", "\n")
        while (rxBuffer.contains("\n")) {
            val newlineIndex = rxBuffer.indexOf("\n")
            val line = rxBuffer.substring(0, newlineIndex).trim()
            rxBuffer = rxBuffer.substring(newlineIndex + 1)

            if (line.isEmpty()) continue

            if (line.startsWith("pulse:")) {
                val pulseValue = line.substringAfter("pulse:").trim().toLongOrNull()
                if (pulseValue != null) {
                    updateGraphData(pulseValue)
                }
            } else {
                addLog(line, LogType.RECEIVED)
                parseStatusMessage(line)
            }
        }
    }

    private fun updateGraphData(pulse: Long) {
        _uiState.update { state ->
            val newPoints = state.pulseDataPoints.toMutableList()
            newPoints.add(pulse.toFloat())
            if (newPoints.size > 100) {
                newPoints.removeAt(0)
            }
            state.copy(
                currentPulse = pulse,
                pulseDataPoints = newPoints
            )
        }
    }

    private fun parseStatusMessage(msg: String) {
        val lower = msg.lowercase()
        when {
            lower.contains("right") -> _uiState.update { it.copy(isMotorRunning = true, direction = "→ Sağ") }
            lower.contains("left") -> _uiState.update { it.copy(isMotorRunning = true, direction = "← Sol") }
            lower.contains("stopped") || lower.contains("stop") -> _uiState.update { it.copy(isMotorRunning = false, direction = "—") }
        }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
        addLog("Console cleared.", LogType.SYSTEM)
    }
    
    fun clearGraph() {
        _uiState.update { it.copy(pulseDataPoints = emptyList(), currentPulse = 0) }
        addLog("Chart cleared.", LogType.SYSTEM)
    }

    private fun addLog(text: String, type: LogType) {
        _uiState.update { state ->
            val newLogs = state.logs.toMutableList()
            newLogs.add(LogMessage(text, type))
            if (newLogs.size > 100) {
                newLogs.removeAt(0) // Keep last 100 logs
            }
            state.copy(logs = newLogs)
        }
    }
    
    // Simple demo simulation for UI testing
    private fun simulateDemoAction(cmd: String) {
        if (cmd == "U" || cmd == "R" || cmd == "D" || cmd == "L") {
            viewModelScope.launch {
                val dir = if (cmd == "U" || cmd == "R") 1 else -1
                val currentPulse = _uiState.value.currentPulse
                val nextPulse = if (currentPulse == 0L) 50L else currentPulse + (10 * dir)
                updateGraphData(nextPulse.coerceAtLeast(0L))
            }
        }
    }
}
