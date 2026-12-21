package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class CapturedLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String,
)

object LocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): CapturedLocation? {
        if (!hasLocationPermission(context)) return null
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val cts = CancellationTokenSource()
            val fresh = try {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
            } catch (_: Exception) {
                null
            }
            val location = fresh ?: try {
                client.lastLocation.await()
            } catch (_: Exception) {
                null
            } ?: return null

            val label = reverseGeocode(context, location.latitude, location.longitude)
                ?: String.format(Locale.US, "%.4f, %.4f", location.latitude, location.longitude)

            CapturedLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                label = label.take(180)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String? {
        if (!Geocoder.isPresent()) return null
        return withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lng, 1) { addresses ->
                            val formatted = addresses.firstOrNull()?.let { a ->
                                listOfNotNull(
                                    a.subLocality ?: a.featureName,
                                    a.locality ?: a.subAdminArea,
                                    a.adminArea
                                ).distinct().take(2).joinToString(", ")
                            }
                            if (cont.isActive) cont.resume(formatted?.takeIf { it.isNotBlank() })
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(lat, lng, 1)
                    addresses?.firstOrNull()?.let { a ->
                        listOfNotNull(
                            a.subLocality ?: a.featureName,
                            a.locality ?: a.subAdminArea,
                        ).distinct().take(2).joinToString(", ")
                    }?.takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
