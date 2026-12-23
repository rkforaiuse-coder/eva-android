package com.rushikesh.eva.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream

object ImageUtils {

    fun bitmapToJpegBase64(
        bitmap: Bitmap,
        maxDim: Int = 1280,
        quality: Int = 78
    ): Pair<Bitmap, String> {
        val safeSrc = if (bitmap.config == Bitmap.Config.HARDWARE || bitmap.config == null) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val maxSide = maxOf(safeSrc.width, safeSrc.height).coerceAtLeast(1)
        val scaled = if (maxSide > maxDim) {
            val ratio = maxDim.toFloat() / maxSide.toFloat()
            val w = (safeSrc.width * ratio).toInt().coerceAtLeast(1)
            val h = (safeSrc.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(safeSrc, w, h, true)
        } else {
            safeSrc
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return scaled to b64
    }

    fun uriToJpegBase64(
        context: Context,
        uri: Uri,
        maxDim: Int = 1280,
        quality: Int = 78
    ): Pair<Bitmap, String>? = runCatching {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
        bitmapToJpegBase64(bmp, maxDim, quality)
    }.getOrNull()

    fun base64ToBitmap(b64: String): Bitmap? = runCatching {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    fun saveImageToGallery(
        context: Context,
        bytes: ByteArray,
        prefix: String = "Eva"
    ): Result<String> = runCatching {
        val name = "${prefix}_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Eva")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore entry")
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Could not write image")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "Saved to Pictures/Eva/$name"
    }
}
