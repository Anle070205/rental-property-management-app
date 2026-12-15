package com.example.rental_property_management_app.utils

import android.widget.Button
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.rental_property_management_app.databinding.ViewPaymentProofBinding
import com.example.rental_property_management_app.databinding.ViewPhotoFieldBinding
import com.example.rental_property_management_app.models.ImagePurpose
import com.example.rental_property_management_app.models.ImagePurpose.PAYMENT_PROOF
import com.example.rental_property_management_app.repositories.ImageRepository
import com.example.rental_property_management_app.viewmodels.PhotoViewModel
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException

// Construct with the fragment so every slot gets a stable Activity Result registration.
class PhotoForm(private val fragment: Fragment, vararg purposes: ImagePurpose) {
    private val model by fragment.viewModels<PhotoViewModel>()
    private val launchers = purposes.associateWith { purpose ->
        fragment.registerForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) model.pick(purpose, uri.toString())
        }
    }

    fun existing(purpose: ImagePurpose, url: String?) = model.existing(purpose, url)
    fun changed(purpose: ImagePurpose) = model[purpose].changed
    fun reset(purpose: ImagePurpose) = model.reset(purpose)

    fun bind(field: ViewPhotoFieldBinding, purpose: ImagePurpose, label: String) {
        field.label.text = label
        field.preview.contentDescription = label
        field.pick.setOnClickListener {
            launchers.getValue(purpose).launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        field.remove.setOnClickListener {
            if (model[purpose].removed) model.reset(purpose) else model.remove(purpose)
        }
        val scope = fragment.viewLifecycleOwner.lifecycleScope
        scope.launch {
            model.busy.collect { busy ->
                field.pick.isEnabled = !busy
                field.remove.isEnabled = !busy
            }
        }
        scope.launch {
            model.photos.map { model[purpose].copy(uploaded = null) }.distinctUntilChanged().collect { photo ->
                field.pick.text = if (photo.hasPhoto) "Thay ảnh" else "Chọn ảnh"
                field.remove.isVisible = photo.hasPhoto || photo.removed
                field.remove.text = if (photo.removed) "Khôi phục" else "Bỏ ảnh"
                field.hint.text = when {
                    photo.removed -> "Ảnh sẽ được xóa khi lưu"
                    photo.localUri != null -> "Đã chọn ảnh · Chạm để xem lớn"
                    photo.hasPhoto -> "Ảnh đã lưu · Chạm để xem lớn"
                    else -> "JPEG hoặc PNG, tối đa 8 MB"
                }
                if (photo.localUri != null) {
                    ImageLoader.preview(field.preview, photo.localUri) { field.hint.text = it }
                } else {
                    ImageLoader.load(field.preview, photo.original.takeIf { photo.hasPhoto }, hideOnFailure = !photo.hasPhoto)
                }
            }
        }
    }

    fun bindProof(proof: ViewPaymentProofBinding, send: (String?, String?) -> Unit) {
        bind(proof.receipt, PAYMENT_PROOF, "Ảnh biên lai")
        proof.btnConfirmTransfer.setOnClickListener {
            val note = proof.etTransferNote.text?.toString()?.trim()?.ifEmpty { null }
            if (note == null && model[PAYMENT_PROOF].localUri == null) {
                proof.tilTransferNote.error = "Nhập nội dung chuyển khoản hoặc chọn ảnh biên lai"
                return@setOnClickListener
            }
            proof.tilTransferNote.error = null
            submit(proof.btnConfirmTransfer) { send(note, it[PAYMENT_PROOF]) }
        }
    }

    fun submit(button: Button, send: (Map<ImagePurpose, String?>) -> Unit) {
        if (model.busy.value || !button.isEnabled) return
        val repo = ImageRepository(button.context.applicationContext.contentResolver)
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val label = button.text
            button.text = "Đang tải ảnh…"
            button.isEnabled = false
            val urls = try {
                model.prepare(launchers.keys.toList(), repo::upload)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is IOException -> "Không thể tải ảnh. Vui lòng kiểm tra kết nối mạng"
                    is IllegalArgumentException -> e.message ?: "Ảnh không hợp lệ"
                    else -> "Không thể tải ảnh. Vui lòng thử lại"
                }
                Snackbar.make(button, message, Snackbar.LENGTH_LONG)
                    .setAction("Thử lại") { if (button.isEnabled) button.performClick() }.show()
                return@launch
            } finally {
                button.text = label
                button.isEnabled = true
            }
            send(urls)
        }
    }
}
