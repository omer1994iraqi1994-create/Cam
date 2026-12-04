package com.example.core.ai

import android.graphics.Bitmap
import com.example.data.local.EventCategory
import com.example.data.local.EventSeverity
import kotlinx.coroutines.delay

data class AiClassificationResult(
    val category: EventCategory,
    val severity: EventSeverity,
    val confidencePercent: Int,
    val summary: String,
    val isFalseAlarmLikely: Boolean,
    val isPlaceholder: Boolean,
    val noticeMessage: String
)

/**
 * Abstraction for AI snapshot event classification (person, vehicle, motion, false-alarm reduction).
 * Can be backed by Firebase AI Logic (Gemini) once Firebase is provisioned.
 */
interface AiRepository {
    val isCloudAiConnected: Boolean
    suspend fun classifySnapshot(
        bitmap: Bitmap?,
        cameraName: String,
        isArabic: Boolean,
        allowExternalCloud: Boolean
    ): AiClassificationResult
}

/**
 * Placeholder implementation active while Firebase setup is declined.
 * Never transmits frames off-device; inspects basic local luminance statistics and returns
 * a clearly labeled sample classification alongside a Firebase-required notice.
 */
class LocalPlaceholderAiRepository : AiRepository {
    override val isCloudAiConnected: Boolean = false

    override suspend fun classifySnapshot(
        bitmap: Bitmap?,
        cameraName: String,
        isArabic: Boolean,
        allowExternalCloud: Boolean
    ): AiClassificationResult {
        delay(350)
        val avgLuma = bitmap?.let { sampleAverageLuma(it) } ?: 128f
        val notice = if (isArabic) {
            "نتيجة تجريبية (وضع محلي): يتطلب التعرف الحقيقي على الأشخاص والمركبات عبر Gemini تفعيل Firebase AI Logic."
        } else {
            "Sample placeholder output (local mode): Live Gemini person & vehicle recognition requires enabling Firebase AI Logic."
        }

        if (!allowExternalCloud) {
            return AiClassificationResult(
                category = EventCategory.MOTION,
                severity = EventSeverity.LOW,
                confidencePercent = 0,
                summary = if (isArabic) {
                    "[$cameraName] تم فحص الإطار محلياً فقط (متوسط السطوع ${avgLuma.toInt()}/255). إرسال اللقطات للسحابة متوقف حفاظاً على الخصوصية."
                } else {
                    "[$cameraName] Local pixel stats only (avg brightness ${avgLuma.toInt()}/255). Cloud upload is disabled by your privacy settings."
                },
                isFalseAlarmLikely = avgLuma < 22f,
                isPlaceholder = true,
                noticeMessage = notice
            )
        }

        val (category, severity, conf, summary, falseAlarm) = when {
            avgLuma < 35f -> Quintuple(
                EventCategory.FALSE_ALARM,
                EventSeverity.INFO,
                42,
                if (isArabic) "[عينة تجريبية] إضاءة منخفضة جداً — يُحتمل تغير ظل أو ضوضاء رؤية ليلية."
                else "[Sample] Very low brightness — likely shadow shift or IR night-vision noise.",
                true
            )
            avgLuma < 120f -> Quintuple(
                EventCategory.PERSON,
                EventSeverity.HIGH,
                78,
                if (isArabic) "[عينة تجريبية] تصنيف افتراضي: حركة محتملة لشخص بالقرب من $cameraName."
                else "[Sample] Placeholder classification: possible person activity near $cameraName.",
                false
            )
            else -> Quintuple(
                EventCategory.VEHICLE,
                EventSeverity.MEDIUM,
                74,
                if (isArabic) "[عينة تجريبية] تصنيف افتراضي: حركة محتملة لمركبة في مجال $cameraName."
                else "[Sample] Placeholder classification: possible vehicle activity in $cameraName.",
                false
            )
        }

        return AiClassificationResult(
            category = category,
            severity = severity,
            confidencePercent = conf,
            summary = summary,
            isFalseAlarmLikely = falseAlarm,
            isPlaceholder = true,
            noticeMessage = notice
        )
    }

    private fun sampleAverageLuma(bitmap: Bitmap): Float {
        val tiny = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        val px = IntArray(256)
        tiny.getPixels(px, 0, 16, 0, 0, 16, 16)
        if (tiny !== bitmap) tiny.recycle()
        var total = 0f
        for (c in px) {
            total += 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
        }
        return total / px.size
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
