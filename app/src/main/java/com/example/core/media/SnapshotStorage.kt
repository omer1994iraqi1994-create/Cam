package com.example.core.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.core.security.InputValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedMediaFile(
    val filePath: String,
    val fileSizeBytes: Long,
    val galleryExported: Boolean
)

/**
 * Manages scoped local storage for live snapshots and recording files without requesting
 * broad storage permissions. Uses app-private external directories and FileProvider for sharing,
 * plus MediaStore (API 29+) when exporting copies to device gallery.
 */
class SnapshotStorage(private val context: Context) {

    fun picturesDir(): File =
        (context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: File(context.filesDir, "captures"))
            .apply { if (!exists()) mkdirs() }

    fun moviesDir(): File =
        (context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "captures"))
            .apply { if (!exists()) mkdirs() }

    suspend fun saveSnapshot(
        bitmap: Bitmap,
        cameraName: String,
        exportToGallery: Boolean = false
    ): Result<SavedMediaFile> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = cameraName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "cam" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val filename = "SCP_${safeName}_$stamp.jpg"
            val dir = picturesDir()
            val target = File(dir, filename)
            require(InputValidator.isFileConfinedToDir(target, dir)) { "Disallowed file path" }

            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }

            val exported = if (exportToGallery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportImageToMediaStore(target, filename)
            } else {
                false
            }

            SavedMediaFile(
                filePath = target.absolutePath,
                fileSizeBytes = target.length(),
                galleryExported = exported
            )
        }
    }

    private fun exportImageToMediaStore(source: File, displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SmartCamPro")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        }.getOrDefault(false)
    }

    fun calculateUsedStorageBytes(): Long {
        val pics = picturesDir().walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val movs = moviesDir().walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return pics + movs
    }

    fun deleteFileSafely(filePath: String): Boolean {
        if (filePath.isBlank()) return false
        val target = File(filePath)
        val allowed = InputValidator.isFileConfinedToDir(target, picturesDir()) ||
            InputValidator.isFileConfinedToDir(target, moviesDir())
        if (!allowed || !target.exists()) return false
        return runCatching { target.delete() }.getOrDefault(false)
    }

    fun buildShareIntent(filePath: String, mimeType: String, title: String): Intent? {
        val target = File(filePath)
        val allowed = InputValidator.isFileConfinedToDir(target, picturesDir()) ||
            InputValidator.isFileConfinedToDir(target, moviesDir())
        if (!allowed || !target.exists()) return null
        val uri: Uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrNull() ?: return null

        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
