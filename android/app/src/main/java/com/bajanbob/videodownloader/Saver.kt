package com.bajanbob.videodownloader

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Copies finished downloads into the phone's public Downloads/VideoDownloader folder. */
object Saver {
    const val FOLDER = "VideoDownloader"

    fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    fun zip(files: List<File>, out: File): File {
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            for (f in files) {
                z.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        return out
    }

    /** Returns a content Uri for the saved copy. */
    fun publish(ctx: Context, src: File): Uri {
        val name = src.name
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mimeOf(name))
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val r = ctx.contentResolver
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Android refused to create $name in Downloads")
            r.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            r.update(uri, values, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
            dir.mkdirs()
            var dest = File(dir, name)
            var n = 1
            while (dest.exists()) dest = File(dir, "${name.substringBeforeLast('.')} (${n++}).${name.substringAfterLast('.')}")
            src.copyTo(dest)
            android.media.MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), null, null)
            Uri.fromFile(dest)
        }
    }
}
