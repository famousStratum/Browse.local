package com.example.browsedotlocal

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.floatingactionbutton.FloatingActionButton
import androidx.appcompat.widget.Toolbar
import androidx.core.net.toUri

class MainActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "MainActivity"
    }
    private lateinit var nsdManager: NsdManager
    private val discoveredServices = mutableListOf<ServiceData>()
    private lateinit var serviceAdapter: ServiceAdapter

    private lateinit var toolbar: Toolbar
    private lateinit var recyclerView: RecyclerView
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var fabAddManual: FloatingActionButton
    private lateinit var webView: WebView
    private lateinit var listContainer: View

    private lateinit var favoriteServiceMap: MutableMap<String, String>
    private lateinit var backPressCallback: OnBackPressedCallback


    // --- Lifecycle and Initialization ---

    @RequiresApi(Build.VERSION_CODES.N_MR1)
    @SuppressLint("SetJavaScriptEnabled") // Suppress warning for Issue 1
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // *** View Initialization ***
        toolbar = findViewById(R.id.toolbar)
        recyclerView = findViewById(R.id.recyclerView)
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout)
        fabAddManual = findViewById(R.id.fabAddManual)
        webView = findViewById(R.id.webView)
        listContainer = swipeRefreshLayout
        // ***************************************************************

        // *** Top Bar Setup ***
        setSupportActionBar(toolbar)
        supportActionBar?.title = getString(R.string.app_name)
        // **************************

        // Load favorites using the new Map structure
        favoriteServiceMap = loadFavoritesMap().toMutableMap()

        nsdManager = getSystemService(NSD_SERVICE) as NsdManager

        // --- RecyclerView Setup ---
        serviceAdapter = ServiceAdapter(
            discoveredServices,
            { url -> onServiceClicked(url) },
            { serviceData -> handleShortcutAction(serviceData) }
        )
        recyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = serviceAdapter
        }

        // --- WebView Setup ---
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                swipeRefreshLayout.isRefreshing = true
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefreshLayout.isRefreshing = false
            }
        }
        // FIX for Issue 1: JavaScript is needed for modern web pages, we suppress the warning.
        webView.settings.javaScriptEnabled = true


        // *** Essential UI Listener Setup (Always Run) ***
        swipeRefreshLayout.setOnRefreshListener {
            startDiscovery()
        }

        fabAddManual.setOnClickListener {
            showManualEntryDialog()
        }

        // *** Back Press Callback Setup (Always Run) ***
        backPressCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                    return
                }
                showServiceList()
            }
        }
        onBackPressedDispatcher.addCallback(this, backPressCallback)
        // ****************************************************


        // *** Shortcut Launch Check (Conditional) ***
        val launchUrl = intent.getStringExtra("LAUNCH_URL")
        if (launchUrl != null && launchUrl.isNotEmpty()) {
            navigateToUrl(launchUrl)
            return
        }
        // **********************************************

        // *** Default Launch Action ***
        startDiscovery()
    }

    override fun onStop() {
        super.onStop()
        nsdManager.stopServiceDiscovery(discoveryListener)
    }

    // --- NSD Discovery Logic ---

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) { Log.d(TAG, "Service discovery started") }
        override fun onDiscoveryStopped(serviceType: String) { Log.d(TAG, "Service discovery stopped") }
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (serviceInfo.serviceType == SERVICE_TYPE) {
                // Suppress deprecation warning for nsdManager.resolveService() (Issue 2)
                @Suppress("DEPRECATION")
                nsdManager.resolveService(serviceInfo, resolveListener)
            }
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            Log.e(TAG, "Service lost: $serviceInfo")
            runOnUiThread {
                // 1. Find the index of the service to be removed
                val index = discoveredServices.indexOfFirst { it.instanceName == serviceInfo.serviceName }

                if (index != -1) {
                    // 2. Remove the service from the list
                    discoveredServices.removeAt(index)

                    // 3. Notify the adapter using the specific change event (notifyItemRemoved)
                    serviceAdapter.notifyItemRemoved(index)
                }
            }
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { Log.e(TAG, "Discovery failed: $errorCode") }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { Log.e(TAG, "Stop discovery failed: $errorCode") }
    }

    private val resolveListener = object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.e(TAG, "Resolve failed $errorCode: $serviceInfo")
        }

        // Suppress deprecation warning for serviceInfo.host.hostAddress (Issue 4)
        @Suppress("DEPRECATION")
        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            val host = serviceInfo.host.hostAddress
            val port = serviceInfo.port
            val serviceName = serviceInfo.serviceName

            runOnUiThread {
                val existingService = discoveredServices.find { it.instanceName == serviceName }
                val isFavorite = favoriteServiceMap.containsKey(serviceName)

                if (existingService == null) {
                    val newService = ServiceData(serviceName, SERVICE_TYPE, host, port, true, isFavorite = isFavorite)
                    if (isFavorite) {
                        checkAndUpdateFavoriteUrl(newService)
                    }
                    discoveredServices.add(newService)
                    serviceAdapter.notifyItemInserted(discoveredServices.size - 1)
                } else {
                    existingService.ipAddress = host
                    existingService.port = port

                    existingService.isResolved = true
                    existingService.isFavorite = isFavorite

                    if (isFavorite) {
                        checkAndUpdateFavoriteUrl(existingService)
                    }

                    serviceAdapter.notifyItemChanged(discoveredServices.indexOf(existingService))
                }
            }
        }
    }

    private fun checkAndUpdateFavoriteUrl(service: ServiceData) {
        val savedUrl = favoriteServiceMap[service.instanceName]
        val currentUrl = service.fullUrl

        if (savedUrl != null && savedUrl != currentUrl) {
            Log.w(TAG, "IP Change detected for ${service.instanceName}. Updating saved URL.")
            saveFavoriteUrl(service.instanceName, currentUrl)
            Toast.makeText(this, "Favorite ${service.instanceName} IP updated.", Toast.LENGTH_SHORT).show()
        }
    }

    // Suppress warning for Issue 3 where full list reset is intended

    fun startDiscovery() {
        swipeRefreshLayout.isRefreshing = true

        val oldSize = discoveredServices.size
        discoveredServices.clear()

        try {
            nsdManager.stopServiceDiscovery(discoveryListener)
        } catch (e: IllegalArgumentException) {
            // This is safe to ignore: The listener was likely already inactive.
            Log.w(TAG, "Stop discovery failed (was not active): ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop discovery: ${e.message}")
        }

        // 2. Start the new discovery, wrapped in a try-catch to prevent the crash
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: IllegalArgumentException) {
            // This specifically catches the "listener already in use" crash.
            Log.e(TAG, "Failed to start discovery: Listener already in use or illegal state. ${e.message}")
            // Inform the user that the restart failed
            Toast.makeText(this, "Discovery failed to restart. Try again.", Toast.LENGTH_SHORT).show()
        }

        // Update the UI
        if (oldSize > 0) {
            serviceAdapter.notifyItemRangeRemoved(0, oldSize)
        }

        swipeRefreshLayout.isRefreshing = false
    }

    // --- UI Navigation ---

    private fun onServiceClicked(url: String) {
        navigateToUrl(url)
    }

    private fun navigateToUrl(url: String) {
        webView.loadUrl(url)

        webView.visibility = View.VISIBLE
        listContainer.visibility = View.GONE
        toolbar.visibility = View.GONE
        fabAddManual.visibility = View.GONE

        backPressCallback.isEnabled = true
    }

    private fun showServiceList() {
        webView.visibility = View.GONE

        listContainer.visibility = View.VISIBLE
        toolbar.visibility = View.VISIBLE
        fabAddManual.visibility = View.VISIBLE

        backPressCallback.isEnabled = false
        webView.stopLoading()
        webView.clearHistory()
    }

    private fun showManualEntryDialog() {
        // Implementation for showing manual entry dialog...
    }

    // --- Favorites and Shortcut Logic ---

    @RequiresApi(Build.VERSION_CODES.N_MR1)
    fun handleShortcutAction(service: ServiceData) {
        val wasFavorite = service.isFavorite

        toggleFavorite(service.instanceName)

        if (service.isFavorite && service.isResolved && service.fullUrl.isNotEmpty()) {
            requestPinShortcut(service)
        } else if (!service.isFavorite && wasFavorite) {
            Toast.makeText(this,
                "Service removed from favorites. Please manually remove any associated Home Screen shortcut.",
                Toast.LENGTH_LONG
            ).show()
        } else if (service.isFavorite && !service.isResolved) {
            Toast.makeText(this, "Service will be added to favorites, but wait for resolution to create a shortcut.", Toast.LENGTH_LONG).show()
        }
    }


    @RequiresApi(Build.VERSION_CODES.N_MR1)
    private fun requestPinShortcut(service: ServiceData) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(this, "Shortcut pinning requires Android 8.0 (API 26) or higher.", Toast.LENGTH_SHORT).show()
            return
        }

        val shortcutManager = getSystemService(ShortcutManager::class.java)

        if (shortcutManager != null && shortcutManager.isRequestPinShortcutSupported) {

            val deepLinkUri = "browsedotlocal://service?name=${service.instanceName}".toUri()

            val shortcutIntent = Intent(Intent.ACTION_VIEW, deepLinkUri, this, ShortcutActivity::class.java).apply {
                action = Intent.ACTION_VIEW
            }

            val shortcutIcon = Icon.createWithResource(this, R.drawable.ic_launcher_foreground)

            val pinShortcutInfo = ShortcutInfo.Builder(this, service.instanceName)
                .setShortLabel(service.instanceName)
                .setIcon(shortcutIcon)
                .setIntent(shortcutIntent)
                .build()

            shortcutManager.requestPinShortcut(pinShortcutInfo, null)
        } else {
            Toast.makeText(this, "Shortcut pinning is not supported on this device.", Toast.LENGTH_SHORT).show()
        }
    }


    // --- Persistence ---

    fun toggleFavorite(serviceName: String) {
        val service = discoveredServices.find { it.instanceName == serviceName }
        if (service == null) return

        if (service.isFavorite) {
            service.isFavorite = false
            favoriteServiceMap.remove(serviceName)
            saveFavoriteUrl(serviceName, "")
        } else {
            service.isFavorite = true
            favoriteServiceMap[serviceName] = service.fullUrl
            saveFavoriteUrl(serviceName, service.fullUrl)
        }

        serviceAdapter.notifyItemChanged(discoveredServices.indexOfFirst { it.instanceName == serviceName })
    }

    private fun saveFavoriteUrl(serviceName: String, url: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        if (url.isEmpty()) {
            favoriteServiceMap.remove(serviceName)
        } else {
            favoriteServiceMap[serviceName] = url
        }

        val set = favoriteServiceMap.entries.map { "${it.key}|${it.value}" }.toSet()
        prefs.edit { putStringSet(FAVORITE_KEY, set) }
    }

    private fun loadFavoritesMap(): Map<String, String> {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val set = prefs.getStringSet(FAVORITE_KEY, emptySet()) ?: emptySet()

        return set.associate {
            val parts = it.split("|", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else "" to ""
        }.filterKeys { it.isNotEmpty() }
    }
}