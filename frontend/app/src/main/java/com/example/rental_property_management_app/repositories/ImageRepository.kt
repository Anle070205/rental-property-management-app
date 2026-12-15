package com.example.rental_property_management_app.repositories

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.rental_property_management_app.models.ImagePurpose
import com.example.rental_property_management_app.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

private const val MAX_BYTES = 8 * 1024 * 1024

internal fun InputStream.readImageBytes(limit: Int = MAX_BYTES): ByteArray {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(count <= limit - bytes.size()) { "Ảnh vượt quá ${limit / 1024 / 1024} MB" }
        bytes.write(buffer, 0, count)
    }
    require(bytes.size() > 0) { "Tệp ảnh trống" }
    return bytes.toByteArray()
}

internal fun imagePart(data: ByteArray, mime: String): MultipartBody.Part {
    require(data.size <= MAX_BYTES) { "Ảnh vượt quá 8 MB" }
    val name = when (mime) {
        "image/jpeg" -> "photo.jpg"
        "image/png" -> "photo.png"
        else -> throw IllegalArgumentException("Vui lòng chọn ảnh JPEG hoặc PNG")
    }
    return MultipartBody.Part.createFormData("file", name, data.toRequestBody(mime.toMediaType()))
}

internal fun ContentResolver.photoBytes(uri: Uri): ByteArray {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Vui lòng chọn lại ảnh từ thiết bị" }
    return openInputStream(uri)?.use { it.readImageBytes() }
        ?: throw IOException("Không thể đọc ảnh")
}

internal fun imageBounds(bytes: ByteArray) = BitmapFactory.Options().apply {
    inJustDecodeBounds = true
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
    require(outWidth > 0 && outHeight > 0) { "Không đọc được ảnh, vui lòng chọn lại" }
}

private fun orientation(bytes: ByteArray): Matrix {
    val exif = try {
        ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    } catch (_: IOException) { 1 }
    return Matrix().apply {
        when (exif) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(270f); postScale(-1f, 1f) }
            8 -> setRotate(270f)
        }
    }
}

internal fun decodePhoto(bytes: ByteArray, maxSide: Int): Bitmap {
    val options = imageBounds(bytes)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSide) {
        options.inSampleSize *= 2
    }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)) {
        "Không đọc được ảnh, vui lòng chọn lại"
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, orientation(bytes), true)
}

class ImageRepository(private val resolver: ContentResolver) {
    suspend fun upload(uri: String, purpose: ImagePurpose): String = withContext(Dispatchers.IO) {
        val part = try {
            val bytes = resolver.photoBytes(Uri.parse(uri))
            val bounds = imageBounds(bytes)
            val mime = bounds.outMimeType.orEmpty()
            require(mime == "image/jpeg" || mime == "image/png") { "Vui lòng chọn ảnh JPEG hoặc PNG" }
            // Bake in orientation before the server strips metadata. Limit decoded memory for large shots.
            if (orientation(bytes).isIdentity && maxOf(bounds.outWidth, bounds.outHeight) <= 4096) {
                imagePart(bytes, mime)
            } else {
                val bitmap = decodePhoto(bytes, 2560)
                val buffer = ByteArrayOutputStream()
                val format = if (mime == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                require(bitmap.compress(format, 92, buffer)) { "Không thể xử lý ảnh" }
                imagePart(buffer.toByteArray(), mime)
            }
        } catch (e: IOException) {
            throw IllegalArgumentException("Không đọc được ảnh. Vui lòng chọn lại", e)
        } catch (e: SecurityException) {
            throw IllegalArgumentException("Không còn quyền đọc ảnh. Vui lòng chọn lại", e)
        }
        val response = RetrofitClient.apiService.uploadImage(purpose, part)
        val body = response.body()
        if (response.isSuccessful && body?.success == true && body.data != null) {
            body.data.url
        } else {
            val message = response.errorBody()?.use {
                runCatching { JSONObject(it.string()).optString("message") }.getOrNull()
            }
            throw IllegalArgumentException(message?.takeIf { it.isNotBlank() } ?: "Không thể tải ảnh lên")
        }
    }
}
