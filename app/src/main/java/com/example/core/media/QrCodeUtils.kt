package com.example.core.media

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Pure ZXing QR code utilities supporting:
 * - Real-time CameraX YUV_420_888 ImageProxy decoding
 * - Static Bitmap decoding (from Android Photo Picker)
 * - QR code Bitmap rendering for authorized camera sharing
 */
object QrCodeUtils {

    private fun buildReader(): MultiFormatReader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    fun decodeImageProxy(image: ImageProxy): String? {
        return runCatching {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val width = image.width
            val height = image.height
            val rowStride = plane.rowStride

            val lumaData = if (rowStride == width) {
                data
            } else {
                ByteArray(width * height).also { out ->
                    for (y in 0 until height) {
                        val srcOffset = y * rowStride
                        val length = minOf(width, data.size - srcOffset)
                        if (length > 0) System.arraycopy(data, srcOffset, out, y * width, length)
                    }
                }
            }

            val source = PlanarYUVLuminanceSource(
                lumaData, width, height, 0, 0, width, height, false
            )
            val binary = BinaryBitmap(HybridBinarizer(source))
            buildReader().decodeWithState(binary).text
        }.getOrNull()
    }

    fun decodeBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val maxDim = 1024
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== bitmap) scaled.recycle()
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            buildReader().decodeWithState(binary).text
        }.getOrNull()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            bmp
        }.getOrNull()
    }
}
