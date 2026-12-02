package com.compresso.app

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ProcessedFile(val sourceName: String, val output: File, val before: Long, val after: Long, val note: String = "") {
    val savedPercent: Int get() = if (before <= 0L) 0 else (((before - after).toDouble() / before) * 100).toInt().coerceAtLeast(0)
}

class CompressionEngine(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    private val outputDir = File(context.cacheDir, "compresso").apply { mkdirs() }

    fun displayName(uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "file"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    suspend fun compress(uri: Uri, quality: Int, maxDimension: Int): ProcessedFile = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val before = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }?.takeIf { it > 0 } ?: 0L
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when {
            ext in listOf("jpg", "jpeg", "png", "webp", "bmp") -> compressImage(uri, name, before, quality, maxDimension)
            ext == "pdf" -> compressPdf(uri, name, before)
            ext in listOf("mp4", "mov", "m4v", "mkv", "webm", "mp3", "m4a", "aac", "wav", "ogg", "3gp") ->
                transcodeMedia(uri, name, before)
            else -> copyUnchanged(uri, name, before, "این نوع فایل فعلاً فقط بدون افت کیفیت بسته‌بندی/کپی می‌شود.")
        }
    }

    private fun compressImage(uri: Uri, name: String, before: Long, quality: Int, maxDimension: Int): ProcessedFile {
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: error("تصویر قابل خواندن نیست: $name")
        val scale = minOf(1f, maxDimension.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
        val isPng = name.substringAfterLast('.', "").equals("png", true)
        val out = File(outputDir, safeBase(name) + if (isPng) ".png" else ".jpg")
        out.outputStream().use { stream ->
            scaled.compress(if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, quality, stream)
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        val actual = if (before > 0 && out.length() >= before) {
            out.delete()
            copyUriTo(uri, File(outputDir, safeBase(name) + "." + name.substringAfterLast('.', "bin").lowercase()))
        } else out
        return ProcessedFile(name, actual, before, actual.length(), if (actual == out) "تصویر با کیفیت انتخابی بازفشرده شد." else "فایل از قبل کوچک‌تر بود؛ نسخه اصلی حفظ شد.")
    }

    private fun compressPdf(uri: Uri, name: String, before: Long): ProcessedFile {
        PDFBoxResourceLoader.init(context)
        val source = File(outputDir, "input_${System.nanoTime()}.pdf")
        resolver.openInputStream(uri)?.use { input -> source.outputStream().use(input::copyTo) }
        val out = File(outputDir, safeBase(name) + "_optimized.pdf")
        PDDocument.load(source).use { it.save(out) }
        source.delete()
        if (before > 0 && out.length() >= before) {
            out.delete()
            val original = copyUriTo(uri, File(outputDir, safeBase(name) + ".pdf"))
            return ProcessedFile(name, original, before, original.length(), "PDF بدون کاهش حجم قابل توجه؛ نسخه اصلی نگه داشته شد.")
        }
        return ProcessedFile(name, out, before, out.length(), "ساختار PDF دوباره ذخیره شد؛ میزان کاهش به محتوای سند بستگی دارد.")
    }

    private suspend fun transcodeMedia(uri: Uri, name: String, before: Long): ProcessedFile {
        val output = File(outputDir, safeBase(name) + "_compressed.mp4")
        if (output.exists()) output.delete()
        suspendCancellableCoroutine<Unit> { continuation ->
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (continuation.isActive) continuation.resumeWithException(exportException)
                    }
                }).build()
            continuation.invokeOnCancellation { runCatching { transformer.cancel() } }
            try {
                transformer.start(EditedMediaItem.Builder(MediaItem.fromUri(uri)).build(), output.absolutePath)
            } catch (t: Throwable) {
                if (continuation.isActive) continuation.resumeWithException(t)
            }
        }
        if (before > 0 && output.length() >= before) {
            output.delete()
            val original = copyUriTo(uri, File(outputDir, safeBase(name) + "." + name.substringAfterLast('.', "bin")))
            return ProcessedFile(name, original, before, original.length(), "خروجی تبدیل کوچک‌تر نشد؛ نسخه اصلی حفظ شد.")
        }
        return ProcessedFile(name, output, before, output.length(), "رسانه با Media3 بازرمزگذاری شد؛ نتیجه به کدک و دستگاه بستگی دارد.")
    }

    private fun copyUnchanged(uri: Uri, name: String, before: Long, note: String): ProcessedFile {
        val out = copyUriTo(uri, File(outputDir, safeBase(name) + "." + name.substringAfterLast('.', "bin")))
        return ProcessedFile(name, out, before, out.length(), note)
    }

    private fun copyUriTo(uri: Uri, file: File): File {
        resolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: error("امکان خواندن فایل وجود ندارد.")
        return file
    }

    fun zip(files: List<ProcessedFile>): ProcessedFile {
        require(files.isNotEmpty())
        val out = File(outputDir, "Compresso_${System.currentTimeMillis()}.zip")
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            files.forEach { item ->
                zip.putNextEntry(ZipEntry(item.output.name))
                item.output.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return ProcessedFile("مجموعه فایل‌ها", out, files.sumOf { it.after }, out.length(), "فایل‌های انتخاب‌شده در یک ZIP قرار گرفتند.")
    }

    private fun safeBase(name: String) = name.substringBeforeLast('.', name).replace(Regex("[^A-Za-z0-9._-]"), "_").take(70).ifBlank { "compresso_file" }
}
