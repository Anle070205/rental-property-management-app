package com.example.rental_property_management_app.viewmodels

import androidx.lifecycle.ViewModel
import com.example.rental_property_management_app.models.ImagePurpose
import com.example.rental_property_management_app.models.managedImageId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PhotoDraft(
    val original: String? = null,
    val localUri: String? = null,
    val removed: Boolean = false,
    val uploaded: String? = null
) {
    val changed get() = removed || localUri != null
    val hasPhoto get() = localUri != null || (!removed && !original.isNullOrBlank())
}

class PhotoViewModel : ViewModel() {
    private val _photos = MutableStateFlow<Map<ImagePurpose, PhotoDraft>>(emptyMap())
    val photos = _photos.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    operator fun get(purpose: ImagePurpose) = photos.value[purpose] ?: PhotoDraft()

    private fun set(purpose: ImagePurpose, draft: PhotoDraft) {
        _photos.value = _photos.value + (purpose to draft)
    }

    fun existing(purpose: ImagePurpose, url: String?) {
        set(purpose, get(purpose).copy(original = url))
    }

    fun pick(purpose: ImagePurpose, uri: String) {
        if (!busy.value) set(purpose, PhotoDraft(get(purpose).original, localUri = uri))
    }

    fun remove(purpose: ImagePurpose) {
        if (!busy.value) set(purpose, PhotoDraft(get(purpose).original, removed = !get(purpose).original.isNullOrBlank()))
    }

    fun reset(purpose: ImagePurpose) {
        if (!busy.value) set(purpose, PhotoDraft(get(purpose).original))
    }

    // Null means unchanged/absent. An empty string explicitly clears a previously saved photo.
    suspend fun prepare(
        purposes: List<ImagePurpose>,
        upload: suspend (String, ImagePurpose) -> String
    ): Map<ImagePurpose, String?> {
        check(!busy.value)
        _busy.value = true
        try {
            return purposes.associateWith { purpose ->
                val draft = get(purpose)
                when {
                    draft.removed -> ""
                    draft.localUri == null -> null
                    draft.uploaded != null -> draft.uploaded
                    else -> {
                        val url = upload(draft.localUri, purpose)
                        require(managedImageId(url) != null) { "Phản hồi tải ảnh không hợp lệ" }
                        // Keep completed uploads when a subsequent photo or the business request fails.
                        set(purpose, get(purpose).copy(uploaded = url))
                        url
                    }
                }
            }
        } finally {
            _busy.value = false
        }
    }
}
