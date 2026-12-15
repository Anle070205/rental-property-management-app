package com.example.rental_property_management_app

import com.example.rental_property_management_app.models.ImagePurpose
import com.example.rental_property_management_app.models.ImagePurpose.*
import com.example.rental_property_management_app.models.managedImageId
import com.example.rental_property_management_app.repositories.imagePart
import com.example.rental_property_management_app.repositories.readImageBytes
import com.example.rental_property_management_app.viewmodels.PhotoViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.UUID

class PhotoUploadTest {
    private val model = PhotoViewModel()
    private val remote = "/api/images/${UUID.randomUUID()}"

    @Test
    fun noSelectionPreservesExistingImageAndCanExplicitlyRemoveOrRestore() = runBlocking {
        val legacy = "https://example.org/room.jpg"
        model.existing(ROOM, legacy)
        suspend fun value() = model.prepare(listOf(ROOM)) { _, _ -> error("Unexpected upload") }[ROOM]
        assertNull(value())
        assertEquals(legacy, model[ROOM].original)
        model.remove(ROOM)
        assertEquals("", value())
        model.reset(ROOM)
        assertNull(value())
        assertTrue(model[ROOM].hasPhoto)
        assertNull(model.prepare(listOf(INCIDENT)) { _, _ -> error("Description only") }[INCIDENT])
    }

    @Test
    fun partialFailureKeepsBothSelectionsAndRetriesOnlyMissingSide() = runBlocking {
        val sides = listOf(GUEST_FRONT, GUEST_BACK)
        val calls = mutableListOf<ImagePurpose>()
        model.pick(GUEST_FRONT, "content://picker/front")
        model.pick(GUEST_BACK, "content://picker/back")
        val failed = runCatching {
            model.prepare(sides) { _, purpose ->
                calls += purpose
                if (purpose == GUEST_BACK) throw IOException("offline")
                remote
            }
        }
        assertTrue(failed.exceptionOrNull() is IOException)
        assertFalse(model.busy.value)
        assertEquals("content://picker/back", model[GUEST_BACK].localUri)
        val back = "/api/images/${UUID.randomUUID()}"
        val result = model.prepare(sides) { _, purpose -> calls += purpose; back }
        assertEquals(listOf(GUEST_FRONT, GUEST_BACK, GUEST_BACK), calls)
        assertEquals(mapOf(GUEST_FRONT to remote, GUEST_BACK to back), result)
        assertEquals(result, model.prepare(sides) { _, _ -> error("Already uploaded") })
    }

    @Test
    fun paymentWaitsForUploadAndChangingPhotoInvalidatesPreviousUpload() = runBlocking {
        model.pick(PAYMENT_PROOF, "content://picker/a")
        val started = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<String>()
        val pending = async {
            model.prepare(listOf(PAYMENT_PROOF)) { uri, purpose ->
                assertEquals(PAYMENT_PROOF, purpose)
                assertEquals("content://picker/a", uri)
                started.complete(Unit)
                reply.await()
            }
        }
        started.await()
        assertTrue(model.busy.value)
        assertFalse(pending.isCompleted)
        model.remove(PAYMENT_PROOF)
        assertTrue(model[PAYMENT_PROOF].hasPhoto)
        reply.complete(remote)
        assertEquals(remote, pending.await()[PAYMENT_PROOF])
        model.pick(PAYMENT_PROOF, "content://picker/b")
        assertNull(model[PAYMENT_PROOF].uploaded)
        model.remove(PAYMENT_PROOF)
        assertFalse(model[PAYMENT_PROOF].hasPhoto)
    }

    @Test
    fun rejectsUntrustedUploadResponsesAndLocalPaths() = runBlocking {
        model.pick(INCIDENT, "content://picker/photo")
        for (url in listOf("content://image", "file:///sdcard/img", "https://elsewhere/img", "$remote/../other", "$remote?x")) {
            assertNull(managedImageId(url))
            assertTrue(runCatching { model.prepare(listOf(INCIDENT)) { _, _ -> url } }.isFailure)
            assertFalse(model.busy.value)
        }
        assertEquals(remote.substringAfterLast('/'), managedImageId(remote))
    }

    @Test
    fun multipartUsesFixedNamesAndBoundsUnknownLengthStreams() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(bytes, bytes.inputStream().readImageBytes(4))
        assertThrows(IllegalArgumentException::class.java) { bytes.inputStream().readImageBytes(3) }
        assertThrows(IllegalArgumentException::class.java) { byteArrayOf().inputStream().readImageBytes() }
        assertThrows(IllegalArgumentException::class.java) { imagePart(bytes, "text/html") }
        val part = imagePart(bytes, "image/jpeg")
        assertEquals("form-data; name=\"file\"; filename=\"photo.jpg\"", part.headers?.get("Content-Disposition"))
        assertEquals("image/jpeg", part.body.contentType().toString())
        assertEquals(4L, part.body.contentLength())
    }
}
