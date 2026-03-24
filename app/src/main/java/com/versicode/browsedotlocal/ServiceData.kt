// ServiceData.kt
package com.versicode.browsedotlocal

import android.graphics.Bitmap

data class ServiceData(
    val instanceName: String,   // e.g., "My-IoT-Device"
    val serviceType: String,    // e.g., "_http._tcp."
    var ipAddress: String? = null, // e.g., "192.168.1.100"
    var port: Int? = null,
    var isResolved: Boolean = false,
    var favicon: Bitmap? = null,

    // NEW PROPERTY: Tracks if the service is marked as a favorite.
    var isFavorite: Boolean = false
) {
    val fullUrl: String
        get() = if (ipAddress != null && port != null) "http://$ipAddress:$port" else ""
}