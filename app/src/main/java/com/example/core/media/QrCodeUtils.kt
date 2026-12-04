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

data class DecodedBarcode(
    val text: String,
    val format: String
)

/**
 * Pure ZXing barcode & QR utilities supporting:
 * - Real-time CameraX YUV_420_888 ImageProxy decoding (1D linear + 2D QR/DataMatrix/Aztec/PDF417)
 * - Static Bitmap decoding (from Android Photo Picker)
 * - QR code Bitmap rendering for single & multi-camera device linking
 */
object QrCodeUtils {

    private val allSupportedFormats = listOf(
        BarcodeFormat.QR_CODE,
        BarcodeFormat.DATA_MATRIX,
        BarcodeFormat.AZTEC,
        BarcodeFormat.PDF_417,
        BarcodeFormat.CODE_128,
        BarcodeFormat.CODE_39,
        BarcodeFormat.CODE_93,
        BarcodeFormat.EAN_13,
        BarcodeFormat.EAN_8,
        BarcodeFormat.UPC_A,
        BarcodeFormat.UPC_E,
        BarcodeFormat.ITF,
        BarcodeFormat.CODABAR
    )

    private fun buildReader(qrOnly: Boolean = false): MultiFormatReader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to if (qrOnly) listOf(BarcodeFormat.QR_CODE) else allSupportedFormats,
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    /** Decodes any supported 1D or 2D barcode from a CameraX YUV frame, with 90° rotation fallback for portrait 1D stickers. */
    fun decodeBarcodeFromImageProxy(image: ImageProxy): DecodedBarcode? {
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

            val reader = buildReader()
            // Pass 1: native orientation (landscape sensor)
            val direct = runCatching {
                val source = PlanarYUVLuminanceSource(lumaData, width, height, 0, 0, width, height, false)
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            }.getOrNull()
            if (direct != null && direct.text.isNotBlank()) {
                return DecodedBarcode(direct.text, direct.barcodeFormat.name)
            }

            // Pass 2: 90° rotated luma so horizontal 1D serial barcodes held in portrait scan reliably
            val rotated = rotateLuma90Cw(lumaData, width, height)
            reader.reset()
            val rotResult = runCatching {
                val source = PlanarYUVLuminanceSource(rotated, height, width, 0, 0, height, width, false)
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            }.getOrNull()
            rotResult?.takeIf { it.text.isNotBlank() }?.let {
                DecodedBarcode(it.text, it.barcodeFormat.name)
            }
        }.getOrNull()
    }

    fun decodeImageProxy(image: ImageProxy): String? = decodeBarcodeFromImageProxy(image)?.text

    fun decodeBarcodeFromBitmap(bitmap: Bitmap): DecodedBarcode? {
        return runCatching {
            val maxDim = 1280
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
            val res = buildReader().decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            DecodedBarcode(res.text, res.barcodeFormat.name)
        }.getOrNull()
    }

    fun decodeBitmap(bitmap: Bitmap): String? = decodeBarcodeFromBitmap(bitmap)?.text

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

    private fun rotateLuma90Cw(data: ByteArray, width: Int, height: Int): ByteArray {
        val out = ByteArray(width * height)
        var i = 0
        for (x in 0 until width) {
            for (y in height - 1 downTo 0) {
                val idx = y * width + x
                if (idx < data.size && i < out.size) {
                    out[i++] = data[idx]
                }
            }
        }
        return out
    }
}
