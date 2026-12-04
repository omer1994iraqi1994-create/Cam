package com.example.core.ai

import android.graphics.Bitmap
import kotlin.math.abs

data class MotionAnalysisResult(
    val motionDetected: Boolean,
    val changePercent: Float,
    val changedBlocks: Int,
    val totalBlocks: Int,
    val suppressedAsFalseAlarm: Boolean,
    val reason: String
)

/**
 * Pure on-device luminance macro-block frame-differencing motion detector.
 * Runs locally without transmitting any video frames off-device, and includes
 * minimum block area + global lighting-change rejection to reduce false alarms.
 */
class MotionDetector(
    private val gridCols: Int = 16,
    private val gridRows: Int = 12
) {
    private var previousLuma: FloatArray? = null
    private var lastAlertEpochMs: Long = 0L

    fun reset() {
        previousLuma = null
        lastAlertEpochMs = 0L
    }

    /**
     * Compares [frame] against the previous frame.
     * @param sensitivity 1..100 (higher = smaller luminance delta triggers)
     * @param cooldownMs minimum elapsed time between motion alerts
     * @param reduceFalseAlarms rejects tiny 1-block noise & sudden uniform exposure shifts (>80% frame)
     */
    fun analyzeFrame(
        frame: Bitmap,
        sensitivity: Int = 65,
        cooldownMs: Long = 10_000L,
        reduceFalseAlarms: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): MotionAnalysisResult {
        val current = computeMacroBlockLuma(frame)
        val prev = previousLuma
        previousLuma = current

        if (prev == null || prev.size != current.size) {
            return MotionAnalysisResult(
                motionDetected = false,
                changePercent = 0f,
                changedBlocks = 0,
                totalBlocks = current.size,
                suppressedAsFalseAlarm = false,
                reason = "Baseline frame captured"
            )
        }

        return compareLumaGrids(
            previous = prev,
            current = current,
            sensitivity = sensitivity,
            cooldownMs = cooldownMs,
            reduceFalseAlarms = reduceFalseAlarms,
            nowMs = nowMs
        )
    }

    /** Directly testable luminance comparison used by both live frame sampling and JVM unit tests. */
    fun compareLumaGrids(
        previous: FloatArray,
        current: FloatArray,
        sensitivity: Int,
        cooldownMs: Long,
        reduceFalseAlarms: Boolean,
        nowMs: Long
    ): MotionAnalysisResult {
        val total = minOf(previous.size, current.size).coerceAtLeast(1)
        val clampedSens = sensitivity.coerceIn(1, 100)
        // Map sensitivity 1..100 -> pixel delta threshold 58..8 (on 0..255 scale)
        val blockDeltaThreshold = 58f - (clampedSens * 0.50f)

        var changed = 0
        var sumDiff = 0f
        for (i in 0 until total) {
            val diff = abs(current[i] - previous[i])
            sumDiff += diff
            if (diff >= blockDeltaThreshold) changed++
        }
        val ratio = (changed.toFloat() / total.toFloat()) * 100f

        // Global flicker / auto-exposure / IR night-vision switch filter
        if (reduceFalseAlarms && ratio >= 82f) {
            return MotionAnalysisResult(
                motionDetected = false,
                changePercent = ratio,
                changedBlocks = changed,
                totalBlocks = total,
                suppressedAsFalseAlarm = true,
                reason = "Filtered: sudden global lighting / IR switch (${ratio.toInt()}%)"
            )
        }

        val minBlocks = if (reduceFalseAlarms) (total * 0.04f).toInt().coerceAtLeast(3) else 1
        if (changed < minBlocks) {
            val isNoise = changed > 0 && reduceFalseAlarms
            return MotionAnalysisResult(
                motionDetected = false,
                changePercent = ratio,
                changedBlocks = changed,
                totalBlocks = total,
                suppressedAsFalseAlarm = isNoise,
                reason = if (isNoise) "Filtered: micro-noise ($changed block)" else "Scene steady"
            )
        }

        if (nowMs - lastAlertEpochMs < cooldownMs) {
            return MotionAnalysisResult(
                motionDetected = false,
                changePercent = ratio,
                changedBlocks = changed,
                totalBlocks = total,
                suppressedAsFalseAlarm = true,
                reason = "Cooldown active — duplicate alert suppressed"
            )
        }

        lastAlertEpochMs = nowMs
        return MotionAnalysisResult(
            motionDetected = true,
            changePercent = ratio,
            changedBlocks = changed,
            totalBlocks = total,
            suppressedAsFalseAlarm = false,
            reason = "Motion across $changed/$total blocks (${String.format("%.1f", ratio)}%)"
        )
    }

    private fun computeMacroBlockLuma(bitmap: Bitmap): FloatArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, gridCols, gridRows, true)
        val pixels = IntArray(gridCols * gridRows)
        scaled.getPixels(pixels, 0, gridCols, 0, 0, gridCols, gridRows)
        if (scaled !== bitmap) scaled.recycle()
        return FloatArray(pixels.size) { idx ->
            val px = pixels[idx]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            0.299f * r + 0.587f * g + 0.114f * b
        }
    }
}
