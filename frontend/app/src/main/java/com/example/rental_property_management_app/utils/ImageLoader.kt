package com.example.rental_property_management_app.utils

import android.app.Dialog
import android.graphics.Bitmap
import android.net.Uri
import android.widget.ImageView
import androidx.core.view.isVisible
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.rental_property_management_app.RoomCareApplication
import com.example.rental_property_management_app.models.managedImageId
import com.example.rental_property_management_app.network.RetrofitClient
import com.example.rental_property_management_app.repositories.decodePhoto
import com.example.rental_property_management_app.repositories.photoBytes
import com.example.rental_property_management_app.repositories.readImageBytes
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request

object ImageLoader {
    // Absolute legacy links must never use the Retrofit bearer interceptor.
    private val legacyClient by lazy { OkHttpClient() }
    private val downloads = Semaphore(2)

    fun load(imageView: ImageView, source: String?, hideOnFailure: Boolean = false, thumbnail: Boolean = false) {
        val raw = source?.trim().orEmpty()
        if (raw.isEmpty()) {
            clear(imageView, hideOnFailure)
            return
        }
        val id = managedImageId(raw)
        val remote = raw.startsWith("https://", true) || raw.startsWith("http://", true)
        val session = RoomCareApplication.prefsManager.getAccessToken()
        render(imageView, hideOnFailure, thumbnail, session) {
            when {
                id != null && session != null -> RetrofitClient.apiService.image(id).body()?.use {
                    it.byteStream().readImageBytes()
                }
                remote -> legacyClient.newCall(Request.Builder().url(raw).build()).execute().use {
                    if (it.isSuccessful) it.body?.byteStream()?.readImageBytes(20 * 1024 * 1024) else null
                }
                else -> null
            }
        }
    }

    // Only an explicit picker result may be opened through ContentResolver.
    fun preview(imageView: ImageView, uri: String, onError: (String) -> Unit) {
        val resolver = imageView.context.applicationContext.contentResolver
        render(imageView, false, false, RoomCareApplication.prefsManager.getAccessToken(), onError) {
            resolver.photoBytes(Uri.parse(uri))
        }
    }

    private fun clear(view: ImageView, hide: Boolean) {
        (view.tag as? Job)?.cancel()
        view.tag = null
        view.setImageDrawable(null)
        view.setOnClickListener(null)
        view.isClickable = false
        view.isVisible = !hide
    }

    private fun render(
        view: ImageView, hideOnFailure: Boolean, thumbnail: Boolean, session: String?,
        onError: ((String) -> Unit)? = null, bytes: suspend () -> ByteArray?
    ) {
        clear(view, hideOnFailure)
        val scope = view.findViewTreeLifecycleOwner()?.lifecycleScope ?: CoroutineScope(Dispatchers.Main)
        view.tag = scope.launch {
            val bitmap = try {
                withContext(Dispatchers.IO) {
                    downloads.withPermit {
                        bytes()?.let { decodePhoto(it, if (thumbnail) 256 else 1920) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError?.invoke((e as? IllegalArgumentException)?.message ?: "Không đọc được ảnh. Vui lòng chọn lại")
                null
            }
            if (session != RoomCareApplication.prefsManager.getAccessToken()) return@launch
            if (bitmap != null) {
                view.isVisible = true
                view.setImageBitmap(bitmap)
                if (!thumbnail) view.setOnClickListener { enlarge(view, bitmap) }
            } else if (!hideOnFailure) {
                view.setImageResource(android.R.drawable.ic_menu_report_image)
            }
        }
    }

    private fun enlarge(view: ImageView, bitmap: Bitmap) {
        val dialog = Dialog(view.context, android.R.style.Theme_Black_NoTitleBar)
        dialog.setContentView(ImageView(view.context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = view.contentDescription
            setImageBitmap(bitmap)
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }
}
