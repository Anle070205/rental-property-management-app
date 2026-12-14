package com.example.rental_property_management_app.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object ImageLoader {

    private val cache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(24) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun load(imageView: ImageView, source: String?, hideOnFailure: Boolean = false) {
        val raw = source?.trim().orEmpty()
        if (raw.isEmpty()) {
            if (hideOnFailure) imageView.visibility = View.GONE
            return
        }
        cache.get(raw)?.let { cached ->
            imageView.visibility = View.VISIBLE
            imageView.setImageBitmap(cached)
            return
        }

        val previousJob = imageView.tag as? Job
        previousJob?.cancel()

        val appCtx = imageView.context.applicationContext
        val job = CoroutineScope(Dispatchers.IO).launch {
            val bmp = try {
                if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
                    val conn = (URL(raw).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 7000
                        instanceFollowRedirects = true
                    }
                    conn.inputStream.use { BitmapFactory.decodeStream(it) }
                } else if (raw.startsWith("content://") || raw.startsWith("file://")) {
                    appCtx.contentResolver.openInputStream(Uri.parse(raw))?.use {
                        BitmapFactory.decodeStream(it)
                    }
                } else {
                    BitmapFactory.decodeFile(raw)
                }
            } catch (_: Exception) {
                null
            }

            if (bmp != null) {
                cache.put(raw, bmp)
            }
            withContext(Dispatchers.Main) {
                if (bmp != null) {
                    imageView.visibility = View.VISIBLE
                    imageView.setImageBitmap(bmp)
                } else if (hideOnFailure) {
                    imageView.visibility = View.GONE
                }
            }
        }
        imageView.tag = job
    }
}
