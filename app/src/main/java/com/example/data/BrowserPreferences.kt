package com.example.data

import android.content.Context
import android.content.SharedPreferences

class BrowserPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var searchEngine: SearchEngine
        get() = SearchEngine.fromId(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.GOOGLE.id))
        set(value) {
            prefs.edit().putString(KEY_SEARCH_ENGINE, value.id).apply()
        }

    var javaScriptEnabled: Boolean
        get() = prefs.getBoolean(KEY_JS_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_JS_ENABLED, value).apply()
        }

    companion object {
        private const val PREFS_NAME = "brisa_prefs"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_JS_ENABLED = "js_enabled"
    }
}
