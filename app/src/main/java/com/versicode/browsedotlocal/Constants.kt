package com.versicode.browsedotlocal

// Constants for SharedPreferences (Shared between MainActivity and ShortcutActivity)
const val PREFS_NAME = "BrowseDotLocalPrefs"
const val FAVORITE_KEY = "FavoriteServiceUrls"

// Constants for NSD Service Types (Must match the type used in startDiscovery)
const val SERVICE_TYPE = "_http._tcp."