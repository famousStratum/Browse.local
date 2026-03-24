package com.versicode.browsedotlocal

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.net.toUri

class MyWebViewClient(private val context: Context, private val baseUrl: String) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url.toString()

        // Only handle HTTP/HTTPS schemes for web content
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            // Let the system handle non-web schemes (mailto:, tel:, etc.)
            return try {
                val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                Log.e("MyWebViewClient", "No app found to handle: $url")
                Toast.makeText(context, "Cannot open this link", Toast.LENGTH_SHORT).show()
                true
            }
        }

        // Allow navigation within the same base URL (same device)
        if (url.startsWith(baseUrl)) {
            return false // Load in WebView
        }

        // Allow navigation to other local network addresses (.local domains)
        if (url.contains(".local/") || url.contains(".local:") || url.endsWith(".local") || isLocalIpAddress(url)) {
            return false // Load in WebView (other IoT devices on network)
        }

        // External internet link: Open in system browser
        return try {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            context.startActivity(intent)
            Toast.makeText(context, "Opening in browser", Toast.LENGTH_SHORT).show()
            true // We handled it
        } catch (_: ActivityNotFoundException) {
            Log.e("MyWebViewClient", "No browser found")
            Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun isLocalIpAddress(url: String): Boolean {
        val withoutProtocol = url.removePrefix("https://").removePrefix("http://")
        return  withoutProtocol.startsWith("192.168.") ||
                withoutProtocol.startsWith("10.") ||
                withoutProtocol.startsWith("172.16.") ||
                withoutProtocol.startsWith("172.17.") ||
                withoutProtocol.startsWith("172.18.") ||
                withoutProtocol.startsWith("172.19.") ||
                withoutProtocol.startsWith("172.20.") ||
                withoutProtocol.startsWith("172.21.") ||
                withoutProtocol.startsWith("172.22.") ||
                withoutProtocol.startsWith("172.23.") ||
                withoutProtocol.startsWith("172.24.") ||
                withoutProtocol.startsWith("172.25.") ||
                withoutProtocol.startsWith("172.26.") ||
                withoutProtocol.startsWith("172.27.") ||
                withoutProtocol.startsWith("172.28.") ||
                withoutProtocol.startsWith("172.29.") ||
                withoutProtocol.startsWith("172.30.") ||
                withoutProtocol.startsWith("172.31.") ||
                withoutProtocol.startsWith("127.0.0.1") ||
                withoutProtocol.startsWith("localhost")
    }
}