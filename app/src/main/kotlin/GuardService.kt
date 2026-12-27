package com.goalguard.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Waits in the background and locks the screen when a blocked website, or Instagram after its limit, is opened.
 * Of a browser it reads only the address bar, and uses its tab menu to close a blocked page. No address is logged, stored or sent.
 */
class GuardService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastStop = -STOP_GAP_MS
    private var monitor: Monitor? = null
    private var cover: View? = null
    private var closing = false
    private var pending: Runnable? = null

    override fun onServiceConnected() {
        // As the phone's manager GoalGuard needs no Accessibility access, so it gives it back.
        if (Enforcer.isDeviceOwner(this)) return disableSelf()
        instance = this
        Store(this).guardWanted = true
        clearGuardOff(this)
        MonitorService.createChannels(this)
        MonitorService.scheduleReset(this)
        monitor?.stop()
        monitor = Monitor(this, woken = true).also { it.start() }
        // This service is allowed to run without a notification, so the fallback can go.
        MonitorService.retire(this)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val app = event.packageName?.toString() ?: return
        if (app == INSTAGRAM) {
            monitor?.wake()
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && Store(this).block() != Block.NONE) stop(null)
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            checkPage(app)
        } else if (pending == null) {
            // Scrolling sends many events a second. One look covers them all, which saves battery.
            pending = Runnable {
                pending = null
                checkPage(app)
            }.also { handler.postDelayed(it, PAGE_GAP_MS) }
        }
    }

    private fun checkPage(browser: String) {
        if (DomainRules.isBlockedAddress(address(browser))) stop(browser)
    }

    /** The address of the open page, or null while the owner is still typing in the bar. */
    private fun address(browser: String): String? {
        val root = rootInActiveWindow?.takeIf { it.packageName == browser } ?: return null
        val bar = root.findAccessibilityNodeInfosByViewId("$browser:id/url_bar").firstOrNull()?.takeIf { it.refresh() } ?: return null
        return if (bar.isFocused) null else bar.text?.toString()
    }

    private fun stop(browser: String?) {
        val now = SystemClock.elapsedRealtime()
        if (closing || now - lastStop < STOP_GAP_MS || !getSystemService(PowerManager::class.java).isInteractive) return
        lastStop = now
        if (browser == null) return lock(website = false)
        showCover()
        closing = true
        closeBlockedTabs(browser, 0)
    }

    /** Behind the blocked tab there can be more of them. Without this, each one would lock the phone again on the next visit. */
    private fun closeBlockedTabs(browser: String, count: Int) {
        closeTab(browser) { closed ->
            val total = if (closed) count + 1 else count
            if (closed && total < MAX_TABS && DomainRules.isBlockedAddress(address(browser))) return@closeTab closeBlockedTabs(browser, total)
            Log.i("GoalGuard", "Closed $total blocked tabs, empty tab needed: ${!closed}")
            if (!closed) leavePage(browser)
            closing = false
            lastStop = SystemClock.elapsedRealtime()
            lock(website = true)
        }
    }

    private fun lock(website: Boolean) {
        // During a call the screen stays usable, and only the reminder opens.
        val inCall = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
        val off = !inCall && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        // Opened behind the lock screen, so the owner's words are the first thing seen after unlocking.
        handler.postDelayed({
            hideCover()
            showReminder(this, website)
        }, if (off || website) REMINDER_DELAY_MS else 0L)
    }

    /**
     * Uses the browser's own controls: hold the tabs button, then "Close tab". A page opened inside another app has only
     * a close button. Always answers within [CLOSE_LIMIT_MS], so the lock never waits for a slow browser.
     */
    private fun closeTab(browser: String, done: (closed: Boolean) -> Unit) {
        val root = rootInActiveWindow?.takeIf { it.packageName == browser } ?: return done(false)
        fun press(id: String, action: Int) =
            root.findAccessibilityNodeInfosByViewId("$browser:id/$id").any { it.isVisibleToUser && it.performAction(action) }
        val held = TAB_BUTTONS.any { press(it, AccessibilityNodeInfo.ACTION_LONG_CLICK) }
        if (!held) return done(press("close_button", AccessibilityNodeInfo.ACTION_CLICK))
        val giveUp = SystemClock.elapsedRealtime() + CLOSE_LIMIT_MS
        fun chooseClose() {
            when {
                clickCloseTab(browser) -> handler.postDelayed({ done(true) }, TAB_SETTLE_MS)
                SystemClock.elapsedRealtime() < giveUp -> handler.postDelayed(::chooseClose, 50)
                else -> done(false)
            }
        }
        handler.postDelayed(::chooseClose, 50)
    }

    private fun clickCloseTab(browser: String): Boolean {
        val menu = rootInActiveWindow?.takeIf { it.packageName == browser } ?: return false
        val item = menu.findAccessibilityNodeInfosByText(CLOSE_TAB).firstOrNull { CLOSE_TAB.equals(it.text?.toString(), ignoreCase = true) }
        return generateSequence(item) { it.parent }.firstOrNull { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Black at once, so the page is gone while its tab is being closed. */
    private fun showCover() {
        if (cover != null) return
        val view = View(this).apply { setBackgroundColor(Color.BLACK) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable, so the browser below stays the active window.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )
        try {
            getSystemService(WindowManager::class.java).addView(view, params)
            cover = view
        } catch (e: RuntimeException) {
            Log.w("GoalGuard", "Could not cover the page", e)
        }
    }

    private fun hideCover() {
        cover?.let { getSystemService(WindowManager::class.java).removeViewImmediate(it) }
        cover = null
    }

    /** Fallback: an empty tab in front. Otherwise the browser would reopen the blocked page and lock the phone every time. */
    private fun leavePage(browser: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("about:blank")).setPackage(browser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Log.w("GoalGuard", "The browser would not open an empty tab", e)
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        Store(this).guardWanted = false
        monitor?.stop()
        monitor = null
        if (!Enforcer.isDeviceOwner(this)) {
            if (Store(this).filterHost == null) notifyGuardOff(this)
            MonitorService.start(this)
        }
        return false
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        hideCover()
        monitor?.stop()
        monitor = null
        super.onDestroy()
    }

    companion object {
        private const val STOP_GAP_MS = 2_500L
        private const val REMINDER_DELAY_MS = 700L
        private const val CLOSE_LIMIT_MS = 900L
        private const val TAB_SETTLE_MS = 400L // Long enough for the address bar to show the next tab.
        private const val PAGE_GAP_MS = 300L
        private const val MAX_TABS = 15
        private const val CLOSE_TAB = "Close tab" // Menu text of Chrome and Brave in English. Other languages use the fallback.
        private val TAB_BUTTONS = listOf("tab_switcher_button", "bottom_tab_switcher_button")

        // Android keeps one instance for as long as the access is on. Cleared in onUnbind and onDestroy.
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: GuardService? = null
        val running: Boolean get() = instance != null

        /** Gives the Accessibility access back once something else does its work. */
        fun retire(context: Context) {
            Store(context).guardWanted = false
            clearGuardOff(context)
            instance?.let { guard -> guard.handler.post { guard.disableSelf() } }
        }

        fun screenOff() {
            instance?.let { guard -> guard.handler.postDelayed({ guard.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }, 150) }
        }

        /** For the moment the limit is reached inside Instagram. False when the guard is not switched on. */
        fun stopInstagram(): Boolean {
            val guard = instance ?: return false
            guard.handler.post { guard.stop(null) }
            return true
        }
    }
}
