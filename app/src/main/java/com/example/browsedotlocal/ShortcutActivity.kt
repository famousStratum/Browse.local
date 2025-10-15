package com.example.browsedotlocal

import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit

class ShortcutActivity : AppCompatActivity() {
    private lateinit var nsdManager: NsdManager
    private var resolveListener: NsdManager.ResolveListener? = null
    companion object {
        private const val TAG = "ShortcutActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setupLoadingUI()

        val uri = intent.data
        val serviceName = uri?.getQueryParameter("name")

        if (serviceName.isNullOrEmpty()) {
            Toast.makeText(this, "Shortcut link invalid.", Toast.LENGTH_SHORT).show()
            launchMainActivityList()
            return
        }

        nsdManager = getSystemService(NSD_SERVICE) as NsdManager

        // Start the resolution process
        startServiceResolution(serviceName)
    }

    // --- NSD Resolution Logic ---

    // Suppress deprecation warning for nsdManager.resolveService()
    @Suppress("DEPRECATION")
    private fun startServiceResolution(serviceName: String) {
        val serviceInfo = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
        }

        val listenerInstance = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "Resolve failed: $errorCode for $serviceName")
                handleResolutionFailure(serviceName)
            }

            @Suppress("DEPRECATION")
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                // Suppress deprecation warning for serviceInfo.host.hostAddress
                val host = serviceInfo.host.hostAddress
                val port = serviceInfo.port
                val newUrl = "http://$host:$port"

                Log.d(TAG, "Resolved successfully to: $newUrl")

                updateSavedUrl(serviceName, newUrl)

                launchMainActivity(newUrl)

                resolveListener = null
            }
        }

        resolveListener = listenerInstance

        // nsdManager.resolveService is deprecated without an Executor,
        // but this suppression addresses the warning without needing API 26+ thread management.
        nsdManager.resolveService(serviceInfo, listenerInstance)

        // Set a timeout (2 seconds)
        window.decorView.postDelayed({
            if (resolveListener != null) {
                Log.w(TAG, "Resolution timed out for $serviceName. Falling back.")
                handleResolutionFailure(serviceName)
            }
        }, 2000)
    }

    private fun handleResolutionFailure(serviceName: String) {
        if (resolveListener == null) return

        resolveListener = null

        val oldUrl = loadOldUrl(serviceName)

        if (oldUrl.isNotEmpty()) {
            runOnUiThread {
                Toast.makeText(this, getString(R.string.service_not_found_fallback), Toast.LENGTH_SHORT).show()
            }
            launchMainActivity(oldUrl)
        } else {
            runOnUiThread {
                Toast.makeText(this, getString(R.string.service_not_found_no_fallback), Toast.LENGTH_LONG).show()
            }
            launchMainActivityList()
        }
    }

    // --- Launch Helpers (omitted for brevity, unchanged) ---
    private fun launchMainActivity(url: String) {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("LAUNCH_URL", url)
        }
        startActivity(mainIntent)
        finish()
    }

    private fun launchMainActivityList() {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(mainIntent)
        finish()
    }

    // --- Persistence Mirroring (omitted for brevity, unchanged) ---
    private fun loadOldUrl(serviceName: String): String {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val set = prefs.getStringSet(FAVORITE_KEY, emptySet()) ?: emptySet()

        val favoritesMap = set.associate {
            val parts = it.split("|", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else "" to ""
        }.filterKeys { it.isNotEmpty() }

        return favoritesMap[serviceName] ?: ""
    }

    private fun updateSavedUrl(serviceName: String, url: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        val set = prefs.getStringSet(FAVORITE_KEY, emptySet()) ?: emptySet()
        val favoritesMap = set.associate {
            val parts = it.split("|", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else "" to ""
        }.filterKeys { it.isNotEmpty() }.toMutableMap()

        favoritesMap[serviceName] = url

        val newSet = favoritesMap.entries.map { "${it.key}|${it.value}" }.toSet()
        prefs.edit { putStringSet(FAVORITE_KEY, newSet) }
    }

    // --- UI Setup ---

    private fun setupLoadingUI() {
        val container = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(resources.getColor(android.R.color.white, theme))
        }

        val progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 32 }
        }

        val textView = TextView(this).apply {
            // FIX: Use string resource instead of hardcoded literal
            text = getString(R.string.locating_service)
            textSize = 18f
        }

        container.addView(progressBar)
        container.addView(textView)
        setContentView(container)
    }
}
