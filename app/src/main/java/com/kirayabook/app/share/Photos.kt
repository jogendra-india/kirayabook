package com.kirayabook.app.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * ID, document, meter and bill photos in app-private storage (files/photos), never the gallery
 * (spec: Privacy). Pictures are made smaller on the way in (longest side 1600 px, JPEG 80), so a
 * backup with photos stays small enough to send on WhatsApp.
 */
object Photos {
    const val MAX_SIDE = 1600

    fun dir(ctx: Context): File = File(ctx.filesDir, "photos").apply { mkdirs() }
    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    /** A fresh file for the camera to write into; [save] turns it into a kept photo. */
    fun cameraTarget(ctx: Context): File = File(File(dir(ctx), "tmp").apply { mkdirs() }, "camera.jpg").apply { delete() }
    fun cameraUri(ctx: Context, f: File): Uri = Share.uriFor(ctx, f)

    /** Copies a picture (camera file or picked image) into files/photos, smaller. Returns the new file name. */
    fun save(ctx: Context, source: Uri, png: Boolean = false): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = ctx.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        bmp = rotateByExif(ctx, source, bmp)
        bmp = scaleDown(bmp, MAX_SIDE)
        val name = UUID.randomUUID().toString() + if (png) ".png" else ".jpg"
        FileOutputStream(file(ctx, name)).use { out ->
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 80, out)
        }
        name
    }.getOrNull()

    fun save(ctx: Context, source: File, png: Boolean = false): String? =
        if (!source.exists() || source.length() == 0L) null else save(ctx, Uri.fromFile(source), png).also { source.delete() }

    private fun scaleDown(b: Bitmap, max: Int): Bitmap {
        val side = maxOf(b.width, b.height)
        if (side <= max) return b
        val f = max.toFloat() / side
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    private fun rotateByExif(ctx: Context, source: Uri, b: Bitmap): Bitmap {
        val deg = runCatching {
            ctx.contentResolver.openInputStream(source)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        if (deg == 0) return b
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
    }

    /** A small bitmap for a thumbnail or the PDF, or null when the file is gone. */
    fun load(ctx: Context, name: String, maxSide: Int): Bitmap? {
        val f = file(ctx, name)
        if (name.isBlank() || !f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Base64 of each file that exists, for the backup. */
    fun encode(ctx: Context, names: Collection<String>): Map<String, String> =
        names.filter { it.isNotBlank() }.distinct().mapNotNull { n ->
            val f = file(ctx, n)
            if (f.exists()) n to Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) else null
        }.toMap()

    /** Writes photos from a backup; only plain file names are accepted. */
    fun decode(ctx: Context, files: Map<String, String>): Int {
        var n = 0
        files.forEach { (name, b64) ->
            if (!SAFE_NAME.matches(name)) return@forEach
            runCatching { file(ctx, name).writeBytes(Base64.decode(b64, Base64.NO_WRAP)); n++ }
        }
        return n
    }

    /** Removes photo files that nothing points at any more. */
    fun purge(ctx: Context, keep: Set<String>) {
        dir(ctx).listFiles()?.filter { it.isFile && it.name !in keep }?.forEach { it.delete() }
    }

    private val SAFE_NAME = Regex("[A-Za-z0-9-]{1,64}\\.(jpg|png)")
}
