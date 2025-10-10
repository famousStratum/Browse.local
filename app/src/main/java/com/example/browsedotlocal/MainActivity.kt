package com.example.browsedotlocal

// *** IMPORTS ***
import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.URL
import android.app.AlertDialog
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.text.InputType
import android.util.Log
import androidx.activity.OnBackPressedCallback
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.RequiresExtension
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
// *******************

class MainActivity : AppCompatActivity() {

    // --- VIEW PROPERTIES ---
    private val webView: WebView by lazy { findViewById(R.id.main_webview) }
    private val recyclerView: RecyclerView by lazy { findViewById(R.id.service_list_recyclerview) }
    private val toolbar: Toolbar by lazy { findViewById(R.id.toolbar) }
    private val fabAddManual: FloatingActionButton by lazy { findViewById(R.id.fab_add_manual) }
    private val swipeRefreshLayout: SwipeRefreshLayout by lazy { findViewById(R.id.swipe_refresh_layout) }
    private lateinit var backPressCallback: OnBackPressedCallback
    // *******************

    // --- NSD PROPERTIES ---
    private val tag = "BrowseLocalNSD"
    private val serviceType = "_http._tcp."
    private lateinit var nsdManager: NsdManager
    private val discoveredServices = mutableListOf<ServiceData>()
    private val activeServiceCallbacks =
        mutableMapOf<String, NsdManager.ServiceInfoCallback>()
    private lateinit var serviceAdapter: ServiceAdapter
    private var currentBaseUrl: String = ""
    private fun fetchFavicon(service: ServiceData) {
        // We launch a coroutine on an IO thread for network operation
        lifecycleScope.launch(Dispatchers.IO) {
            // Try to construct the standard favicon URL
            val faviconUrl = "http://${service.ipAddress}:${service.port}/favicon.ico"

            try {
                val url = URL(faviconUrl)
                val connection = url.openConnection()
                connection.connectTimeout = 5000 // 5 second timeout
                connection.readTimeout = 5000

                val inputStream = connection.getInputStream()
                val bitmap = BitmapFactory.decodeStream(inputStream)

                // Once downloaded, update the ServiceData object on the main thread
                launch(Dispatchers.Main) {
                    service.favicon = bitmap
                    // Tell the RecyclerView to redraw the specific item
                    val index = discoveredServices.indexOf(service)
                    if (index != -1) {
                        serviceAdapter.notifyItemChanged(index)
                    }
                }
            } catch (e: Exception) {
                // Log error if favicon doesn't exist or connection fails
                Log.e(tag, "Failed to download favicon for ${service.instanceName}", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // *** Top Bar Setup ***
        setSupportActionBar(toolbar) // Set the Toolbar as the standard Action Bar
        supportActionBar?.title = getString(R.string.app_name) // Set the title (optional, usually default)
        // **************************

        nsdManager = getSystemService(NSD_SERVICE) as NsdManager

        // --- RecyclerView Setup ---
        serviceAdapter = ServiceAdapter(discoveredServices) { url -> onServiceClicked(url) }
        recyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = serviceAdapter
        }

        // *** NEW: SwipeRefreshLayout Setup ***
        swipeRefreshLayout.setOnRefreshListener {
            startDiscovery()
        }
        // ************************************

        // *** NEW: FAB Click Listener Setup ***
        fabAddManual.setOnClickListener {
            showManualEntryDialog()
        }
        // ***********************************

        backPressCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                // This logic is identical to your old onBackPressed()

                // 1. Check if the WebView is visible AND can navigate back
                if (webView.canGoBack()) {
                    webView.goBack() // Navigate back within the WebView
                    return
                }

                // 2. WebView is visible, but cannot navigate back; go to list
                showServiceList()
            }
        }

        // Register the callback with the dispatcher. It's lifecycle-aware!
        onBackPressedDispatcher.addCallback(this, backPressCallback)

        // Start scanning
        startDiscovery()
    }

    // --------------------------------------------
    // -------------- NSD  LISTENERS --------------
    // --------------------------------------------
    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(service: NsdServiceInfo) {
            if (service.serviceType == serviceType) {

                // 1. Check for T Extensions v7 availability
                val isModernApiAvailable = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7)

                if (isModernApiAvailable) {
                    // *** USE NEW API (Continuous Update) ***

                    // 2. Create the unique callback for this service
                    val serviceCallback = createServiceInfoCallback(service)
                    activeServiceCallbacks[service.serviceName] = serviceCallback // Store for cleanup

                    nsdManager.registerServiceInfoCallback(
                        service,
                        ContextCompat.getMainExecutor(this@MainActivity),
                        serviceCallback // Use the unique, new callback object
                    )
                } else {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(service, resolveListener)
                }
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {
            Log.e(tag, "Service lost: ${service.serviceName}")

            // Remove from displayed list
            runOnUiThread {
                val index = discoveredServices.indexOfFirst { it.instanceName == service.serviceName }
                if (index != -1) {
                    discoveredServices.removeAt(index)
                    serviceAdapter.notifyItemRemoved(index)
                }
            }

            // Unregister the callback if it exists
            activeServiceCallbacks[service.serviceName]?.let { callback ->
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7) {
                        nsdManager.unregisterServiceInfoCallback(callback)
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Error unregistering callback", e)
                }
                activeServiceCallbacks.remove(service.serviceName)
            }
        }

        override fun onDiscoveryStarted(serviceType: String) {
            Log.d(tag, "Service discovery started")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.d(tag, "Discovery stopped")
            runOnUiThread {
                swipeRefreshLayout.isRefreshing = false
            }
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(tag, "Discovery start failed: $errorCode")
            nsdManager.stopServiceDiscovery(this)
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e(tag, "Discovery stop failed: $errorCode")
            runOnUiThread {
                swipeRefreshLayout.isRefreshing = false
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 7)
    private fun createServiceInfoCallback(service: NsdServiceInfo): NsdManager.ServiceInfoCallback {
        return object : NsdManager.ServiceInfoCallback {
            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                Log.d(tag, "Service updated: ${serviceInfo.serviceName}")

                // Handle the resolved service info here (same logic as onServiceResolved)
                val hostAddresses = serviceInfo.hostAddresses
                val port = serviceInfo.port

                // Get the first available IP address
                val ipAddress = hostAddresses.firstOrNull()?.hostAddress

                if (ipAddress != null) {
                    Log.i(tag, "Service resolved: ${serviceInfo.serviceName} at $ipAddress:$port")

                    val data = ServiceData(
                        instanceName = serviceInfo.serviceName,
                        serviceType = serviceInfo.serviceType,
                        ipAddress = ipAddress,
                        port = port,
                        isResolved = true
                    )
                    runOnUiThread {
                        val existingIndex = discoveredServices.indexOfFirst { it.instanceName == data.instanceName }
                        if (existingIndex == -1) {
                            discoveredServices.add(data)
                            serviceAdapter.notifyItemInserted(discoveredServices.size - 1)
                        } else {
                            discoveredServices[existingIndex] = data
                            serviceAdapter.notifyItemChanged(existingIndex)
                        }
                        fetchFavicon(data)
                    }
                }
            }

            override fun onServiceLost() {
                Log.d(tag, "Service lost: ${service.serviceName}")
                activeServiceCallbacks.remove(service.serviceName)
            }

            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                Log.e(tag, "Service info callback registration failed for ${service.serviceName}: $errorCode")
                activeServiceCallbacks.remove(service.serviceName)
            }

            override fun onServiceInfoCallbackUnregistered() {
                Log.d(tag, "Service info callback unregistered: ${service.serviceName}")
                activeServiceCallbacks.remove(service.serviceName)
            }
        }
    }

    private val resolveListener = object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            Log.e(tag, "Resolve failed: $errorCode for ${serviceInfo.serviceName}")
        }

        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            val ipAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                serviceInfo.hostAddresses.firstOrNull()?.hostAddress
            } else {
                @Suppress("DEPRECATION")
                serviceInfo.host?.hostAddress
            }

            val port = serviceInfo.port

            if (ipAddress != null) {
                Log.i(tag, "Service resolved: ${serviceInfo.serviceName} at $ipAddress:$port")

                val data = ServiceData(
                    instanceName = serviceInfo.serviceName,
                    serviceType = serviceInfo.serviceType,
                    ipAddress = ipAddress,
                    port = port,
                    isResolved = true
                )
                runOnUiThread {
                    val existingIndex = discoveredServices.indexOfFirst { it.instanceName == data.instanceName }
                    if (existingIndex == -1) {
                        discoveredServices.add(data)
                        serviceAdapter.notifyItemInserted(discoveredServices.size - 1)
                    } else {
                        discoveredServices[existingIndex] = data
                        serviceAdapter.notifyItemChanged(existingIndex)
                    }
                    fetchFavicon(data)
                }
            }
        }
    }

    // -----------------------------------------------------------------
    // --- CONTROL FUNCTIONS & LIFECYCLE (Code is unchanged) ---
    // -----------------------------------------------------------------

    fun startDiscovery() {
        Log.i(tag, "Starting NSD Discovery for $serviceType")
        val itemCount = discoveredServices.size
        discoveredServices.clear()
        serviceAdapter.notifyItemRangeRemoved(0, itemCount)
        nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        swipeRefreshLayout.isRefreshing = true
    }

    override fun onPause() {
        super.onPause()
        try {
            nsdManager.stopServiceDiscovery(discoveryListener)
        } catch (e: Exception) {
            Log.e(tag, "Failed to stop discovery", e)
        }
    }

    // -----------------------------------------------------------------
    // --- WEBVIEW HANDLER (Code is unchanged) ---
    // -----------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    fun onServiceClicked(url: String) {
        if (url.isEmpty()) return

        currentBaseUrl = url.substringBeforeLast(":")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true

            // Security restrictions
            allowFileAccess = false
            allowContentAccess = false

            // These are deprecated in newer versions but still important for older devices
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                databaseEnabled = false
            }

            setGeolocationEnabled(false)

            // Allow HTTP for local IoT devices
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }

        webView.webViewClient = MyWebViewClient(this, currentBaseUrl)

        recyclerView.visibility = View.GONE
        webView.visibility = View.VISIBLE

        toolbar.visibility = View.GONE
        fabAddManual.visibility = View.GONE
        swipeRefreshLayout.visibility = View.GONE

        backPressCallback.isEnabled = true

        webView.loadUrl(url)
    }

    private fun showServiceList() {
        webView.visibility = View.GONE
        recyclerView.visibility = View.VISIBLE

        toolbar.visibility = View.VISIBLE
        fabAddManual.visibility = View.VISIBLE
        swipeRefreshLayout.visibility = View.VISIBLE

        backPressCallback.isEnabled = false
    }

    private fun showManualEntryDialog() {
        val context = this
        val builder = AlertDialog.Builder(context)
        builder.setTitle("Add Service Manually")

        val container = LinearLayout(context)
        container.orientation = LinearLayout.VERTICAL
        // Convert DP padding to pixels (approx 10dp)
        val padding = (10 * resources.displayMetrics.density).toInt()
        container.setPadding(padding * 4, padding * 2, padding * 4, padding * 2)

        val ipInput = EditText(context).apply {
            hint = "IP Address (e.g., 192.168.1.50)"
            inputType = InputType.TYPE_CLASS_PHONE
        }
        container.addView(ipInput)

        val portInput = EditText(context).apply {
            hint = "Port (e.g., 80 or 8080)"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        container.addView(portInput)

        builder.setView(container)

        builder.setPositiveButton("Connect") { dialog, which ->
            val ip = ipInput.text.toString().trim()
            val portStr = portInput.text.toString().trim()

            if (ip.isNotEmpty() && portStr.isNotEmpty()) {
                val port = portStr.toIntOrNull()
                if (port != null && port > 0 && port <= 65535) {
                    val url = "http://$ip:$port"
                    onServiceClicked(url)
                } else {
                    Toast.makeText(context, "Invalid port number", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "IP and Port required", Toast.LENGTH_SHORT).show()
            }
        }

        builder.setNegativeButton("Cancel") { dialog, which -> dialog.cancel() }

        builder.show()
    }

    override fun onDestroy() {
        super.onDestroy()

        // Unregister all active service info callbacks
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7) {
            activeServiceCallbacks.values.forEach { callback ->
                try {
                    nsdManager.unregisterServiceInfoCallback(callback)
                } catch (e: Exception) {
                    Log.e(tag, "Error unregistering callback", e)
                }
            }
        }
        activeServiceCallbacks.clear()
    }
}