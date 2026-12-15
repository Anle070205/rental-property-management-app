package com.example.rental_property_management_app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.rental_property_management_app.models.ImagePurpose
import com.example.rental_property_management_app.repositories.decodePhoto
import com.example.rental_property_management_app.repositories.imagePart
import com.example.rental_property_management_app.repositories.photoBytes
import com.example.rental_property_management_app.viewmodels.PhotoViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PhotoPickerInstrumentedTest {
    @Test
    fun selectedContentCanBePreviewedAndSentAsMultipart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("picker", ".png", context.cacheDir)
        try {
            file.outputStream().use {
                Bitmap.createBitmap(50, 32, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val picker = PickVisualMedia()
            assertNull(picker.parseResult(Activity.RESULT_CANCELED, Intent().setData(uri)))
            val selected = requireNotNull(picker.parseResult(Activity.RESULT_OK, Intent().setData(uri)))
            val bytes = context.contentResolver.photoBytes(selected)
            val preview = decodePhoto(bytes, 256)
            assertEquals(50, preview.width)
            assertEquals(32, preview.height)

            val model = PhotoViewModel()
            model.pick(ImagePurpose.INCIDENT, selected.toString())
            val remote = "/api/images/${UUID.randomUUID()}"
            val urls = model.prepare(listOf(ImagePurpose.INCIDENT)) { source, _ ->
                assertEquals(uri.toString(), source)
                val part = imagePart(bytes, "image/png")
                assertEquals(file.length(), part.body.contentLength())
                remote
            }
            assertEquals(remote, urls[ImagePurpose.INCIDENT])
        } finally {
            file.delete()
        }
    }
}
