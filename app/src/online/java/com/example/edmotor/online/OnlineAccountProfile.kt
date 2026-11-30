package com.example.edmotor.online

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

internal data class OnlineAccountProfile(
    val phone: String?,
    val birthDate: String?,
    val avatarVersion: String?,
    val alternatePhone: String? = null
)

internal data class OnlineAccountProfileDetails(
    val phone: String?,
    val birthDate: String?,
    val alternatePhone: String?
)

internal data class OnlineAccountProfileState(
    val data: OnlineAccountProfile? = null,
    val avatar: ByteArray? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null
)

internal data class OnlineAppointmentCustomerProfile(
    val displayName: String,
    val avatarVersion: String?,
    val avatar: ByteArray? = null,
    val photoUnavailable: Boolean = false
)

internal const val MAX_ACCOUNT_AVATAR_BYTES = 1024 * 1024
private const val ACCOUNT_AVATAR_SIDE = 512

internal fun readAccountAvatar(resolver: ContentResolver, uri: Uri): ByteArray {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw OnlineInputError("Elige una foto del teléfono.")
    val bitmap = try {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (width, height) = avatarSize(info.size.width, info.size.height)
                decoder.setTargetSize(width, height)
            }
        } else {
            decodeLegacyAvatar(resolver, uri)
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    } ?: throw OnlineInputError("No pudimos abrir esa foto. Elige otra imagen.")

    return try {
        val output = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output) ||
            output.size() == 0 || output.size() > MAX_ACCOUNT_AVATAR_BYTES
        ) throw OnlineInputError("No pudimos preparar esa foto. Elige otra imagen.")
        output.toByteArray()
    } finally {
        bitmap.recycle()
    }
}

private fun avatarSize(width: Int, height: Int): Pair<Int, Int> {
    val scale = minOf(1f, ACCOUNT_AVATAR_SIDE.toFloat() / maxOf(width, height))
    return (width * scale).roundToInt().coerceAtLeast(1) to
        (height * scale).roundToInt().coerceAtLeast(1)
}

private fun decodeLegacyAvatar(resolver: ContentResolver, uri: Uri): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = Integer.highestOneBit(maxOf(options.outWidth, options.outHeight) / ACCOUNT_AVATAR_SIDE)
        .coerceAtLeast(1)
    options.inJustDecodeBounds = false
    val orientation = resolver.openInputStream(uri)?.use {
        try {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val (width, height) = avatarSize(decoded.width, decoded.height)
    val matrix = Matrix().apply {
        setScale(width.toFloat() / decoded.width, height.toFloat() / decoded.height)
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(-90f)
        }
    }
    val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (result !== decoded) decoded.recycle()
    return result
}
