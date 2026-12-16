package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

data class GeoLocationResult(
  val city: String,
  val country: String,
  val state: String = "",
  val latitude: Double,
  val longitude: Double,
  val isSuccess: Boolean = true,
  val errorMessage: String? = null
)

object LocationHelper {


  fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  suspend fun getCurrentLocation(context: Context): GeoLocationResult = withContext(Dispatchers.IO) {
    val unavailable = GeoLocationResult("", "", latitude = 0.0, longitude = 0.0,
      isSuccess = false, errorMessage = "Location unavailable. Enter your city manually.")
    if (!hasLocationPermission(context)) return@withContext unavailable
    val location = getFusedDeviceLocation(context) ?: getSystemLocationManagerLocation(context)
      ?: return@withContext unavailable
    if (!hasLocationPermission(context)) return@withContext unavailable
    try {
      @Suppress("DEPRECATION")
      val address = Geocoder(context, Locale.getDefault())
        .getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
        ?: return@withContext unavailable
      val city = listOf(address.locality, address.subAdminArea, address.adminArea)
        .firstOrNull { !it.isNullOrBlank() } ?: return@withContext unavailable
      GeoLocationResult(city, address.countryName.orEmpty(), address.adminArea.orEmpty(),
        location.latitude, location.longitude)
    } catch (_: java.io.IOException) {
      unavailable
    } catch (_: RuntimeException) {
      unavailable
    }
  }

  private suspend fun getFusedDeviceLocation(context: Context): Location? {
    val cancellation = CancellationTokenSource()
    return try {
      withTimeoutOrNull(5000L) {
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token).await()
          ?: client.lastLocation.await()
      }
    } catch (_: SecurityException) {
      null
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    } finally {
      cancellation.cancel()
    }
  }

  private fun getSystemLocationManagerLocation(context: Context): Location? {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    return try {
      manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: SecurityException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }
  }
}
