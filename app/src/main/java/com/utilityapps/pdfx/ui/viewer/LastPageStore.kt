package com.utilityapps.pdfx.ui.viewer

import android.content.Context

interface LastPageStore {
    fun get(key: String): Int
    fun set(key: String, page: Int)
}

class SharedPrefsLastPageStore(ctx: Context) : LastPageStore {
    private val prefs = ctx.applicationContext.getSharedPreferences("viewer_last_page", Context.MODE_PRIVATE)
    override fun get(key: String) = prefs.getInt(key, 0)
    override fun set(key: String, page: Int) = prefs.edit().putInt(key, page).apply()
}
