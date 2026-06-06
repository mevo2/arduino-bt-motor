package com.example.arduinobtmotor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp

@Composable
fun RealtimeChart(
    dataPoints: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = Color(0xFF00D4FF),
    backgroundColor: Color = Color(0x33000000)
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (dataPoints.isEmpty()) {
            Text(
                "No chart data. Enable demo mode or send pulse data from Arduino.",
                color = Color.LightGray,
                modifier = Modifier.wrapContentSize()
            )
            return@Box
        }

        var offsetX by remember { mutableStateOf(0f) }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                    }
                }
            ) {
            val width = size.width
            val height = size.height

            val maxVal = dataPoints.maxOrNull() ?: 0f
            val minVal = dataPoints.minOrNull() ?: 0f
            
            // Add some padding to left so labels don't overlap the line
            val leftPadding = 40.dp.toPx()
            val rightPadding = 8.dp.toPx()

            // Add some padding to Y axis so line doesn't touch edges
            val range = if (maxVal == minVal) 10f else (maxVal - minVal) * 1.2f
            val adjustedMin = if (maxVal == minVal) minVal - 5f else minVal - ((maxVal - minVal) * 0.1f)

            val effectiveWidth = (width - leftPadding - rightPadding).coerceAtLeast(1f)
            val pointSpacing = if (dataPoints.size > 1) effectiveWidth / (dataPoints.size - 1) else effectiveWidth
            val countMinusOne = (dataPoints.size - 1).coerceAtLeast(0)
            val totalDataWidth = pointSpacing * countMinusOne.toFloat()

            // clamp offset so user can't pan past data
            val minOffset = minOf(0f, effectiveWidth - totalDataWidth)
            val maxOffset = 0f
            offsetX = offsetX.coerceIn(minOffset, maxOffset)

            // Draw horizontal grid lines only
            val gridPaintColor = Color(0x22666666)
            val verticalBars = 6
            for (j in 0..verticalBars) {
                val x = leftPadding + j * (effectiveWidth / verticalBars) + offsetX
                drawLine(color = gridPaintColor, start = Offset(x, 0f), end = Offset(x, height), strokeWidth = 1f)
            }

            val gridLines = 4
            for (i in 0..gridLines) {
                val y = i * (height / gridLines)
                drawLine(color = gridPaintColor, start = Offset(leftPadding, y), end = Offset(width - rightPadding, y), strokeWidth = 1f)
            }

            // draw the line as a single continuous blue path
            val path = Path()
            dataPoints.forEachIndexed { index, value ->
                val x = leftPadding + index * pointSpacing + offsetX
                val y = height - ((value - adjustedMin) / range * height)
                if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x, y)
            }

            if (!path.isEmpty) {
                drawPath(path = path, color = lineColor, style = Stroke(width = 3.dp.toPx()))
            }

            // draw endpoint dot
            if (dataPoints.isNotEmpty()) {
                val lastIndex = dataPoints.size - 1
                val lastXPos = leftPadding + lastIndex * pointSpacing + offsetX
                val lastYPos = height - ((dataPoints[lastIndex] - adjustedMin) / range * height)
                drawCircle(color = lineColor, radius = 5.dp.toPx(), center = Offset(lastXPos, lastYPos))
            }

            // Draw labels on top of the chart (numbers only on left, units on bottom)
            val labelTextSize = 12.dp.toPx()
            val textPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.LTGRAY
                textSize = labelTextSize
                isAntiAlias = true
            }

            for (i in 0 until gridLines) {
                val y = i * (height / gridLines)
                val valueAtY = adjustedMin + ((height - y) / height) * range
                val label = valueAtY.roundToInt().toString()
                drawContext.canvas.nativeCanvas.drawText(label, 8f, (y + labelTextSize / 2).toFloat(), textPaint)
            }

            // bottom labels: start, center title with unit, end
            val bottomY = height - 4.dp.toPx()
            val durationSeconds = dataPoints.size * 0.05f
            val durationLabel = if (durationSeconds % 1f == 0f) {
                "${durationSeconds.toInt()}s"
            } else {
                "${(durationSeconds * 10).roundToInt() / 10f}s"
            }
            val lastX = leftPadding + if (dataPoints.size > 1) (dataPoints.size - 1) * pointSpacing else 0f
            drawContext.canvas.nativeCanvas.drawText("Start: 0", leftPadding, bottomY.toFloat(), textPaint)
            drawContext.canvas.nativeCanvas.drawText("Pulse (counts)", (width / 2f) - 30f, bottomY.toFloat(), textPaint)
            drawContext.canvas.nativeCanvas.drawText("Time: $durationLabel", ((lastX - 140f).coerceAtLeast(leftPadding + 4f)).toFloat(), bottomY.toFloat(), textPaint)
            }

        }
    }
}
