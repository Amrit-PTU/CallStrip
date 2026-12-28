package com.callstrip

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** The small pill: name on top, one line of detail below. Drag to move, tap to dismiss. */
class Banner(private val service: AccessibilityService, private val onDismiss: () -> Unit) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val prefs = Prefs(service)
    private val density = service.resources.displayMetrics.density
    private val background = GradientDrawable().apply { cornerRadius = 18 * density }
    private val nameView = line(16f).apply { typeface = Typeface.DEFAULT_BOLD }
    private val detailView = line(13f).apply { alpha = 0.85f }
    private var attached = false

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        title = "CallStrip"
    }

    private val view = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        background = this@Banner.background
        setPadding(dp(18), dp(9), dp(18), dp(9))
        addView(nameView)
        addView(detailView)
        setOnClickListener { onDismiss() }
    }

    init {
        enableDragging()
    }

    /** [color] is the popup's own colour, or null if it is not known. */
    fun show(info: CallerInfo, color: Int? = null) {
        nameView.text = info.name
        detailView.text = info.detail
        detailView.visibility = if (info.detail.isEmpty()) View.GONE else View.VISIBLE
        val fill = color ?: Color.parseColor(if (info.isSpam) "#B91C1C" else "#1F2937")
        background.setColor(fill)
        nameView.setTextColor(PopupColor.textOn(fill))
        detailView.setTextColor(PopupColor.textOn(fill))
        if (attached) return
        val height = windows.currentWindowMetrics.bounds.height()
        // The default sits below the dialer's incoming-call notification, so Answer/Decline stay reachable.
        val y = prefs.bannerY.takeIf { it >= 0 } ?: (height * 0.3f).toInt()
        params.y = y.coerceIn(0, (height - dp(120)).coerceAtLeast(0))
        windows.addView(view, params)
        attached = true
    }

    /** Lets a tap sent to the popup pass through the banner if they overlap. */
    fun setTouchable(touchable: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (touchable) params.flags and flag.inv() else params.flags or flag
        if (attached) windows.updateViewLayout(view, params)
    }

    fun hide() {
        if (!attached) return
        windows.removeView(view)
        attached = false
    }

    @SuppressLint("ClickableViewAccessibility") // Taps still go through performClick().
    private fun enableDragging() {
        val slop = ViewConfiguration.get(service).scaledTouchSlop
        var downY = 0f
        var startY = 0
        var dragging = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val moved = event.rawY - downY
                    if (abs(moved) > slop) dragging = true
                    if (dragging && attached) {
                        val limit = windows.currentWindowMetrics.bounds.height() - v.height
                        params.y = (startY + moved.toInt()).coerceIn(0, limit.coerceAtLeast(0))
                        windows.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) prefs.bannerY = params.y else v.performClick()
            }
            true
        }
    }

    private fun line(size: Float) = TextView(service).apply {
        textSize = size
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        maxWidth = (service.resources.displayMetrics.widthPixels * 0.75f).toInt()
    }

    private fun dp(value: Int) = (value * density).toInt()
}
