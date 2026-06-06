package com.example.arduinobtmotor.ui

import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.arduinobtmotor.ConnectionState
import com.example.arduinobtmotor.LogType
import com.example.arduinobtmotor.MainViewModel
import com.example.arduinobtmotor.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatItem(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlScreen(
    viewModel: MainViewModel,
    devices: List<BluetoothDevice>,
    uiState: UiState,
    onConnectClick: (BluetoothDevice) -> Unit,
    onDisconnectClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var selectedDevice by remember { mutableStateOf<BluetoothDevice?>(null) }
    var angleInput by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()
    var isTaskRunning by remember { mutableStateOf(false) }

    val bgColor = Color(0xFF06060E)
    val cardColor = Color(0xFF151522)
    val accentCyan = Color(0xFF00D4FF)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Arduino Motor Control", color = Color.White) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = bgColor
                ),
                actions = {
                    TextButton(onClick = { viewModel.toggleDemoMode() }) {
                        Text(
                            text = if (uiState.isDemoMode) "Demo: ON" else "Demo: OFF",
                            color = if (uiState.isDemoMode) Color(0xFFFFB300) else Color.Gray
                        )
                    }
                }
            )
        },
        containerColor = bgColor
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Connection Card
            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Bluetooth Connection", color = Color.Gray, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    if (uiState.connectionState !is ConnectionState.Connected) {
                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = !expanded }
                        ) {
                            OutlinedTextField(
                                value = selectedDevice?.name ?: selectedDevice?.address ?: "Select Device",
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                )
                            )
                            ExposedDropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false }
                            ) {
                                devices.forEach { device ->
                                    DropdownMenuItem(
                                        text = { Text(device.name ?: device.address) },
                                        onClick = {
                                            selectedDevice = device
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Button(
                            onClick = { selectedDevice?.let { onConnectClick(it) } },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = selectedDevice != null && uiState.connectionState !is ConnectionState.Connecting,
                            colors = ButtonDefaults.buttonColors(containerColor = accentCyan)
                        ) {
                            Text(if (uiState.connectionState is ConnectionState.Connecting) "Connecting..." else "Connect")
                        }
                    } else {
                        val connectedDevice = (uiState.connectionState as ConnectionState.Connected).device
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color.Green))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connected: ${connectedDevice.name ?: connectedDevice.address}", color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onDisconnectClick,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red.copy(alpha = 0.8f))
                        ) {
                            Text("Disconnect")
                        }
                    }
                }
            }

            // Realtime Graph Card
            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Real-Time Chart", color = Color.Gray, fontSize = 14.sp)
                        TextButton(onClick = { viewModel.clearGraph() }) {
                            Text("Clear", color = accentCyan, fontSize = 12.sp)
                        }
                    }
                    
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatItem("Pulse", uiState.currentPulse.toString(), accentCyan)
                        StatItem("Direction", uiState.direction, Color.White)
                        StatItem("Speed", uiState.speedLevel.toString(), Color.White)
                        StatItem("Status", if (uiState.isMotorRunning) "Running" else "Stopped", if (uiState.isMotorRunning) Color.Green else Color.Gray)
                    }

                    RealtimeChart(
                        dataPoints = uiState.pulseDataPoints,
                        modifier = Modifier.fillMaxWidth().height(150.dp)
                    )
                }
            }

            // Controls Row (D-Pad and Speed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // D-Pad
                Card(
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Direction", color = Color.Gray, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { viewModel.sendCommand("L") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("←")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { viewModel.sendCommand("R") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("→")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = { viewModel.sendCommand("0") },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth(0.6f)
                        ) {
                            Text("■")
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF101119)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Auto Task", color = Color.Gray, fontSize = 12.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        if (!isTaskRunning) {
                                            coroutineScope.launch {
                                                isTaskRunning = true
                                                val directions = listOf("R", "L")
                                                val speeds = listOf(1, 2, 3, 4)
                                                val speedDelay = mapOf(1 to 3000L, 2 to 2250L, 3 to 1500L, 4 to 750L)

                                                for (dir in directions) {
                                                    viewModel.sendCommand(dir)
                                                    delay(1250L)
                                                    for (s in speeds) {
                                                        viewModel.sendCommand(s.toString())
                                                        delay(speedDelay[s] ?: 2000L)
                                                    }
                                                    delay(1250L)
                                                    for (s in speeds.reversed()) {
                                                        viewModel.sendCommand(s.toString())
                                                        delay(1250L)
                                                    }
                                                    delay(1250L)
                                                }

                                                viewModel.sendCommand("0")
                                                isTaskRunning = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = if (isTaskRunning) Color.Gray else accentCyan)
                                ) {
                                    Text(if (isTaskRunning) "Running..." else "Start")
                                }
                            }
                        }
                    }
                }

                // Speed
                Card(
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Speed", color = Color.Gray, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(16.dp))
                        
                        listOf(1 to "Very Slow", 2 to "Slow", 3 to "Medium", 4 to "Fast").forEach { (level, label) ->
                            val isActive = uiState.speedLevel == level
                            OutlinedButton(
                                onClick = { viewModel.sendCommand(level.toString()) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isActive) accentCyan.copy(alpha = 0.2f) else Color.Transparent,
                                    contentColor = if (isActive) accentCyan else Color.White
                                ),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, if (isActive) accentCyan else Color.DarkGray
                                )
                            ) {
                                Text("$level - $label", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Angle Input
            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Angle Input", color = Color.Gray, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = angleInput,
                            onValueChange = {
                                if (it.length <= 10 && it.all { char -> char.isDigit() || char == '*' || char == '#' }) {
                                    angleInput = it
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Enter degrees or *90#") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (angleInput.isNotBlank()) {
                                    viewModel.sendAngle(angleInput)
                                    angleInput = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                        ) {
                            Text("Send")
                        }
                    }
                }
            }

            // Console Log
            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                modifier = Modifier.fillMaxWidth().height(200.dp)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Console", color = Color.Gray, fontSize = 14.sp)
                        TextButton(onClick = { viewModel.clearLogs() }) {
                            Text("Clear", color = accentCyan, fontSize = 12.sp)
                        }
                    }
                    
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).padding(8.dp)) {
                        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                        
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(uiState.logs) { log ->
                                val color = when (log.type) {
                                    LogType.SYSTEM -> Color.Gray
                                    LogType.SENT -> accentCyan
                                    LogType.RECEIVED -> Color.Green
                                    LogType.ERROR -> Color.Red
                                }
                                val prefix = when (log.type) {
                                    LogType.SENT -> "▸ "
                                    LogType.RECEIVED -> "◂ "
                                    LogType.ERROR -> "✕ "
                                    LogType.SYSTEM -> ""
                                }
                                
                                Text(
                                    text = "[${sdf.format(Date(log.timestamp))}] $prefix${log.text}",
                                    color = color,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
