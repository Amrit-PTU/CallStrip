package com.callstrip

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Path
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.Executors

/** While a call is starting, mirrors Truecaller's popup into the small [Banner] and closes the popup. */
class CallerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }
    private val banner by lazy { Banner(this) { dismissed = true; hideBanner() } }
    private val worker = Executors.newSingleThreadExecutor()
    private var phoneListener: TelephonyCallback? = null

    private var callState = TelephonyManager.CALL_STATE_IDLE
    private var watchUntil = 0L
    private var callId = 0
    private var shown: CallerInfo? = null
    private var firstSeen = 0L
    private var lastChange = 0L
    private var closes = 0
    private var lastClose = 0L
    private var popupColor: Int? = null
    private var colorAskedAt = 0L
    private var colorDone = false
    private var dismissed = false

    private var afterCallUntil = 0L
    private var afterCallScreen = false
    private var afterCallTries = 0

    private val poll = object : Runnable {
        override fun run() {
            if (now() > watchUntil) return
            check()
            handler.postDelayed(this, POLL_MS)
        }
    }
    private val closeAfterCall = object : Runnable {
        override fun run() {
            if (!afterCallScreen || now() > afterCallUntil || afterCallTries >= MAX_AFTER_CALL_TRIES) return
            // Only ever act on Truecaller's own window, never on whatever is behind it.
            val root = rootInActiveWindow?.takeIf { it.packageName == TRUECALLER }
            if (root != null) {
                afterCallTries++
                val clicked = visible(root, "closeIcon")?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                if (!clicked) performGlobalAction(GLOBAL_ACTION_BACK)
                Log.i(TAG, "after-call close attempt $afterCallTries: ${if (clicked) "button" else "back"}")
            }
            handler.postDelayed(this, if (root == null) POLL_MS else AFTER_CALL_RETRY_MS)
        }
    }
    private val hideLater = Runnable { hideBanner() }

    override fun onServiceConnected() {
        instance = this
        banner // Build it now so that the first call does not wait for it.
        listenForCalls()
    }

    /** Safe to call repeatedly: the phone permission may be granted after the service is enabled. */
    fun listenForCalls() {
        if (phoneListener != null) return
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) = onCallState(state)
        }
        getSystemService(TelephonyManager::class.java).registerTelephonyCallback(mainExecutor, listener)
        phoneListener = listener
    }

    private fun onCallState(state: Int) {
        val previous = callState
        callState = state
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> startWatching()
            TelephonyManager.CALL_STATE_OFFHOOK ->
                if (previous == TelephonyManager.CALL_STATE_IDLE) {
                    startWatching() // Outgoing call.
                    handler.postDelayed(hideLater, OUTGOING_VISIBLE_MS)
                } else {
                    handler.postDelayed(hideLater, AFTER_ANSWER_MS)
                }
            else -> {
                watchUntil = 0
                hideBanner()
                if (previous != TelephonyManager.CALL_STATE_IDLE) {
                    afterCallUntil = now() + AFTER_CALL_WATCH_MS
                    afterCallScreen = false
                    afterCallTries = 0
                }
            }
        }
    }

    private fun startWatching() {
        handler.removeCallbacks(poll)
        handler.removeCallbacks(closeAfterCall)
        afterCallUntil = 0
        hideBanner()
        callId++
        firstSeen = 0
        closes = 0
        popupColor = null
        colorAskedAt = 0
        colorDone = false
        dismissed = false
        watchUntil = now() + WATCH_MS
        handler.post(poll)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (now() <= watchUntil) check()
        if (now() <= afterCallUntil && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            onScreenAfterCall(event.className?.toString().orEmpty())
        }
    }

    private fun onScreenAfterCall(screen: String) {
        Log.i(TAG, "screen after call: $screen")
        // Any other Truecaller screen was opened on purpose, so leave it alone.
        if (screen.startsWith(TRUECALLER)) afterCallScreen = screen in AFTER_CALL_SCREENS
        if (!afterCallScreen || !prefs.closeAfterCall) return
        handler.removeCallbacks(closeAfterCall)
        handler.post(closeAfterCall)
    }

    private fun check() {
        val now = now()
        if (closes > 0 && now - lastClose < CLOSING_MS) return // Fading out: its contents are incomplete.
        val popup = findPopup() ?: return
        val fields = readFields(popup)
        val info = CallerInfo.from(fields) ?: return
        if (firstSeen == 0L) firstSeen = now
        if (info.mayReplace(shown)) {
            shown = info
            lastChange = now
            Log.i(TAG, "fields: ${fields.filterValues { it.isNotBlank() }.keys} warning=${info.isSpam}")
        }
        val current = shown ?: return
        if (colorAskedAt == 0L && current.hasRealName) {
            colorAskedAt = now
            readPopupColor(popup)
        }
        // The colour can only be read while the popup is still there.
        val colorReady = colorDone || now - colorAskedAt >= COLOR_WAIT_MS
        val closing = prefs.closePopup && colorReady &&
            ClosePolicy.shouldClose(current, now - firstSeen, now - lastChange, closes) && closePopup(popup)
        // Drawing the banner takes a moment, so when the popup is about to be closed, do that first.
        val closeIsNear = prefs.closePopup && closes == 0 && current.hasRealName && now - firstSeen < BANNER_WAIT_MS
        if (!dismissed && (closing || !closeIsNear)) banner.show(current, popupColor)
    }

    /** Samples the popup's main colour from one screenshot, which is kept in memory only and then discarded. */
    private fun readPopupColor(popup: AccessibilityNodeInfo) {
        val card = Rect().also { visible(popup, "callerIdContainer")?.getBoundsInScreen(it) }
        val call = callId
        takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val color = screenshot.hardwareBuffer.use { dominantColor(it, screenshot.colorSpace, card) }
                handler.post { onColor(call, color) }
            }

            override fun onFailure(errorCode: Int) {
                handler.post { onColor(call, null) }
            }
        })
    }

    private fun dominantColor(buffer: HardwareBuffer, space: ColorSpace, card: Rect): Int? {
        val screen = Bitmap.wrapHardwareBuffer(buffer, space) ?: return null
        val area = Rect(card)
        if (!area.intersect(0, 0, screen.width, screen.height)) return null
        val pixels = Bitmap.createBitmap(screen, area.left, area.top, area.width(), area.height())
            .copy(Bitmap.Config.ARGB_8888, false) ?: return null
        val samples = IntArray(SAMPLES * SAMPLES) { i ->
            val x = (i % SAMPLES * 2 + 1) * pixels.width / (SAMPLES * 2)
            val y = (i / SAMPLES * 2 + 1) * pixels.height / (SAMPLES * 2)
            pixels.getPixel(x, y)
        }
        pixels.recycle()
        return PopupColor.dominant(samples)
    }

    private fun onColor(call: Int, color: Int?) {
        if (call != callId) return // Belongs to an earlier call.
        Log.i(TAG, "popup colour: ${color?.let { "#%06X".format(it and 0xFFFFFF) }}")
        popupColor = color
        colorDone = true
        shown?.let { if (closes > 0 && !dismissed) banner.show(it, color) }
        if (now() <= watchUntil) check()
    }

    /** Clicks the close button; if that had no effect, the second attempt taps it the way a finger would. */
    private fun closePopup(popup: AccessibilityNodeInfo): Boolean {
        val button = CLOSE_BUTTONS.firstNotNullOfOrNull { visible(popup, it) } ?: return false
        closes++
        lastClose = now()
        val bounds = Rect().also { button.getBoundsInScreen(it) }
        // Never log caller details.
        Log.i(TAG, "close attempt $closes: ${button.viewIdResourceName} clickable=${button.isClickable}")
        if (closes == 1 && button.isClickable && button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        if (bounds.isEmpty) return false
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val tap = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, TAP_DELAY_MS, TAP_MS))
            .build()
        banner.setTouchable(false)
        val sent = dispatchGesture(tap, null, null)
        handler.postDelayed({ banner.setTouchable(true) }, TAP_DELAY_MS + TAP_MS + 150)
        Log.i(TAG, "tap sent=$sent")
        return sent
    }

    /** The root of the Truecaller window that holds the caller ID card, if it is on screen. */
    private fun findPopup(): AccessibilityNodeInfo? = windows.firstNotNullOfOrNull { window ->
        window.root?.takeIf { it.packageName == TRUECALLER && visible(it, "callerIdContainer") != null }
    }

    private fun readFields(root: AccessibilityNodeInfo): Map<String, String> =
        FIELDS.mapNotNull { id -> visible(root, id)?.let { id to textOf(it) } }.toMap()

    /** The text of a view, or of everything inside it for Truecaller's custom views. */
    private fun textOf(node: AccessibilityNodeInfo): String {
        node.text?.takeIf { it.isNotBlank() }?.let { return it.toString() }
        val inner = (0 until node.childCount).mapNotNull { node.getChild(it) }
            .filter { it.isVisibleToUser }.map(::textOf).filter { it.isNotBlank() }.joinToString(" ")
        return inner.ifEmpty { node.contentDescription?.toString().orEmpty() }
    }

    private fun visible(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByViewId("$TRUECALLER:id/$id").firstOrNull { it.isVisibleToUser }

    /** Shows a sample banner from the settings screen. */
    fun preview() {
        handler.removeCallbacks(hideLater)
        banner.show(CallerInfo("Asha Verma", "Pune, India · Mobile", false))
        handler.postDelayed(hideLater, PREVIEW_MS)
    }

    private fun hideBanner() {
        handler.removeCallbacks(hideLater)
        shown = null
        banner.hide()
        if (callState != TelephonyManager.CALL_STATE_RINGING) watchUntil = 0
    }

    private fun now() = SystemClock.elapsedRealtime()

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        handler.removeCallbacksAndMessages(null)
        banner.hide()
        phoneListener?.let { getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(it) }
        phoneListener = null
        worker.shutdown()
        return super.onUnbind(intent)
    }

    companion object {
        /** Set while the service is enabled; used by [MainActivity] in the same process. */
        var instance: CallerService? = null
            private set

        private const val TAG = "CallStrip"
        private const val TRUECALLER = "com.truecaller"
        private val FIELDS = listOf(
            "title", "infoLineSpam", "infoLineOne", "infoLineTwo", "infoLineAddress", "carrierAndNumber",
        ) + CallerInfo.TAG_FIELDS

        /** The close button is in the header strip when there is one, otherwise on the card. */
        private val CLOSE_BUTTONS = listOf("btnClose", "closeBtn")
        private const val TAP_DELAY_MS = 60L // Time for the banner to become untouchable.
        private const val TAP_MS = 50L
        private const val POLL_MS = 100L
        private const val CLOSING_MS = 1_000L
        private const val BANNER_WAIT_MS = 700L
        private const val COLOR_WAIT_MS = 500L
        private const val SAMPLES = 24
        private const val WATCH_MS = 30_000L
        private const val AFTER_ANSWER_MS = 4_000L
        private const val OUTGOING_VISIBLE_MS = 10_000L
        private val AFTER_CALL_SCREENS = setOf(
            "com.truecaller.neo.acs.ui.popup.NeoPACSActivity",
            "com.truecaller.neo.acs.ui.fullscreen.NeoFACSActivity",
            "com.truecaller.acs.ui.popup.AfterCallPopupActivity",
            "com.truecaller.acs.ui.fullscreen.AfterCallScreenActivity",
        )
        private const val AFTER_CALL_WATCH_MS = 10_000L
        private const val AFTER_CALL_RETRY_MS = 500L
        private const val MAX_AFTER_CALL_TRIES = 3
        private const val PREVIEW_MS = 6_000L
    }
}
