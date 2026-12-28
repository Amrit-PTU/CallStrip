package com.callstrip

import android.content.Context

class Prefs(context: Context) {
    private val store = context.getSharedPreferences("callstrip", Context.MODE_PRIVATE)

    var closePopup: Boolean
        get() = store.getBoolean("closePopup", true)
        set(value) = store.edit().putBoolean("closePopup", value).apply()

    var closeAfterCall: Boolean
        get() = store.getBoolean("closeAfterCall", true)
        set(value) = store.edit().putBoolean("closeAfterCall", value).apply()

    /** Top of the banner in pixels, or -1 for the default position. */
    var bannerY: Int
        get() = store.getInt("bannerY", -1)
        set(value) = store.edit().putInt("bannerY", value).apply()
}
