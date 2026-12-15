package com.example.rental_property_management_app.models

enum class ImagePurpose { ROOM, INCIDENT, PAYMENT_PROOF, GUEST_FRONT, GUEST_BACK }

data class UploadedImage(val url: String)

private val imagePath = Regex("/api/images/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})")

fun managedImageId(source: String): String? = imagePath.matchEntire(source)?.groupValues?.get(1)
