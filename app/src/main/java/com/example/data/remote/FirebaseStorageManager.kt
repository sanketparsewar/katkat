package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Handles uploading photos directly to Firebase Cloud Storage.
 *
 * All photos uploaded here yield public HTTPS download URLs that are shareable across devices.
 * Under no circumstances does this class return local device paths (e.g. file:// or content://)
 * as valid cloud URLs.
 */
class FirebaseStorageManager {
  private val tag = "FirebaseStorageManager"

  var lastErrorMessage: String? = null
    private set

  var hasStoragePermissionError = false
    private set

  val isAvailable get() = runCatching { FirebaseStorage.getInstance() }.isSuccess

  suspend fun uploadProfileImage(context: Context, userId: String, imageUri: Uri): String =
    withContext(Dispatchers.IO) { upload(userId, compressImageUriToBytes(context, imageUri)) }

  suspend fun uploadBitmap(context: Context, userId: String, bitmap: Bitmap): String =
    withContext(Dispatchers.IO) { upload(userId, compressBitmapToBytes(bitmap)) }

  private suspend fun upload(userId: String, bytes: ByteArray?): String {
    hasStoragePermissionError = false
    lastErrorMessage = null
    if (bytes == null || bytes.isEmpty()) {
      lastErrorMessage = "Could not read this photo. Try another photo."
      return ""
    }
    if (userId.isBlank() || PhoneAuthManager().currentUserId != userId) {
      lastErrorMessage = "Sign in again before uploading a photo."
      return ""
    }
    return try {
      val photo = FirebaseStorage.getInstance().reference
        .child("users").child(userId).child("photos").child("${UUID.randomUUID()}.jpg")
      val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
      photo.putBytes(bytes, metadata).await()
      val url = photo.downloadUrl.await()
      check(url.scheme == "https")
      url.toString()
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Exception) {
      hasStoragePermissionError = (e as? StorageException)?.errorCode == StorageException.ERROR_NOT_AUTHORIZED
      lastErrorMessage = "Photo upload failed. Please try again."
      ""
    }
  }

  /**
   * Compresses image at given URI to a lightweight, high-quality JPEG byte array (max 1280px dimension).
   * Employs memory-safe two-pass decoding (inJustDecodeBounds -> inSampleSize) to prevent OOM.
   */
  private fun compressImageUriToBytes(context: Context, uri: Uri): ByteArray? {
    return try {
      val maxDim = 1280

      // Pass 1: Decode bounds only
      val boundsOptions = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
      }
      context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOptions)
      }

      val origW = boundsOptions.outWidth
      val origH = boundsOptions.outHeight
      if (origW <= 0 || origH <= 0) {
        // Fallback simple decode if bounds couldn't be read
        val directStream = context.contentResolver.openInputStream(uri) ?: return null
        val directBitmap = BitmapFactory.decodeStream(directStream)
        directStream.close()
        return directBitmap?.let { compressBitmapToBytes(it) }
      }

      // Calculate inSampleSize
      var sampleSize = 1
      while ((origW / sampleSize) > maxDim * 1.5 || (origH / sampleSize) > maxDim * 1.5) {
        sampleSize *= 2
      }

      // Pass 2: Decode sampled bitmap
      val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.RGB_565 // Half the memory of ARGB_8888
      }
      val sampledBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOptions)
      } ?: return null

      // Scale to exact max dimension if still needed
      val finalBitmap = if (sampledBitmap.width > maxDim || sampledBitmap.height > maxDim) {
        val ratio = sampledBitmap.width.toFloat() / sampledBitmap.height.toFloat()
        val (newW, newH) = if (ratio > 1f) {
          maxDim to (maxDim / ratio).toInt().coerceAtLeast(1)
        } else {
          (maxDim * ratio).toInt().coerceAtLeast(1) to maxDim
        }
        val scaled = Bitmap.createScaledBitmap(sampledBitmap, newW, newH, true)
        if (scaled != sampledBitmap) {
          sampledBitmap.recycle()
        }
        scaled
      } else {
        sampledBitmap
      }

      val outputStream = ByteArrayOutputStream()
      finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
      finalBitmap.recycle()
      outputStream.toByteArray()
    } catch (e: Throwable) {
      Log.w(tag, "Error compressing image from URI: ${e.message}")
      null
    }
  }

  /**
   * Compresses a Bitmap to a JPEG byte array (max 1280px dimension).
   */
  private fun compressBitmapToBytes(bitmap: Bitmap): ByteArray {
    return try {
      val maxDim = 1280
      val width = bitmap.width
      val height = bitmap.height
      val scaledBitmap = if (width > maxDim || height > maxDim) {
        val ratio = width.toFloat() / height.toFloat()
        val (newW, newH) = if (ratio > 1f) {
          maxDim to (maxDim / ratio).toInt().coerceAtLeast(1)
        } else {
          (maxDim * ratio).toInt().coerceAtLeast(1) to maxDim
        }
        Bitmap.createScaledBitmap(bitmap, newW, newH, true)
      } else {
        bitmap
      }

      val outputStream = ByteArrayOutputStream()
      scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
      if (scaledBitmap != bitmap) {
        scaledBitmap.recycle()
      }
      outputStream.toByteArray()
    } catch (e: Throwable) {
      Log.w(tag, "Error compressing bitmap: ${e.message}")
      ByteArray(0)
    }
  }
}

