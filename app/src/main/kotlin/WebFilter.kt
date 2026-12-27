package com.goalguard.app

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log

/**
 * Blocks adult websites with Android's own Private DNS setting instead of Accessibility access. The laptop turns it on and
 * grants the permission for it. GoalGuard itself still has no internet access.
 *
 * Some networks block private DNS, which would leave the phone without internet. There blocking steps aside and comes
 * back by itself; [FilterFallback] decides when. Everything here runs on [handler]'s thread.
 */
class WebFilter(private val context: Context, private val handler: Handler) {
    private val store = Store(context)
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val fallback = FilterFallback()
    private var current: Network? = null
    private var validated = false

    /** The service blocking was last seen turned on with, to notice when the owner turns it off or picks another. */
    private var host = store.filterHost

    /** A try came due while the screen was off, and waits for [screenOn]. */
    private var waiting = false

    private val setting = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = changed()
    }

    // Blocking can be turned on without the phone's setting changing, when the phone already had this very setting.
    private val wanted = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Store.FILTER_HOST) handler.post(::changed)
    }

    private val connection = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
            val works = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (n == current && works == validated) return
            val now = SystemClock.uptimeMillis()
            current = n
            validated = works
            val aside = fallback.relaxed
            // Android takes any other network with internet over mobile data.
            fallback.network(n, works, now, rank = if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) 0 else 1)
            if (fallback.relaxed && !aside) Log.i("GoalGuard", "Website blocking stays aside on this network, which did not work with it")
            if (aside && !fallback.relaxed) Log.i("GoalGuard", "Another network, so website blocking is on again")
            asleep()
            keep()
        }

        override fun onLost(n: Network) {
            if (n != current) return
            current = null
            validated = false
            fallback.network(null, false, SystemClock.uptimeMillis())
            keep()
        }
    }

    /** The moment [FilterFallback] asked for: blocking steps aside, or gets another try. */
    private val due = Runnable {
        // The screen can be on before this monitor is told so.
        if (power.isInteractive) fallback.screenOn()
        val aside = fallback.relaxed
        // A try can cost the phone its internet for some seconds, and on this clock those do not pass while it sleeps.
        // So blocking is tried again when the screen is on, which is also when there is somebody to block.
        if (aside && store.filterHost != null && !power.isInteractive) {
            waiting = true
            return@Runnable
        }
        fallback.due(SystemClock.uptimeMillis(), wanted = store.filterHost != null)
        if (fallback.relaxed && !aside) Log.w("GoalGuard", "No internet with website blocking on, so it steps aside")
        if (aside && !fallback.relaxed) Log.i("GoalGuard", "Website blocking is tried again on this network")
        keep()
    }

    fun start() {
        synchronized(running) { running += this }
        for (key in listOf(MODE, HOST)) context.contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, setting)
        network.registerDefaultNetworkCallback(connection, handler)
        store.watch(wanted)
        handler.post { keep() }
    }

    fun stop() {
        context.contentResolver.unregisterContentObserver(setting)
        network.unregisterNetworkCallback(connection)
        store.unwatch(wanted)
        handler.removeCallbacks(due)
        // If another monitor is still running, the setting is its to keep again.
        val next = synchronized(running) {
            running -= this
            running.lastOrNull()
        }
        next?.let { it.handler.post(it::keep) }
    }

    /** The screen came on. Call on [handler]'s thread. */
    fun screenOn() {
        fallback.screenOn()
        waiting = false
        keep()
    }

    /** The screen went off. Call on [handler]'s thread. */
    fun screenOff() {
        asleep()
        keep()
    }

    /** With the screen off nothing is waited for: a sleeping phone without internet misses its messages. */
    private fun asleep() {
        if (power.isInteractive || store.filterHost == null) return
        val aside = fallback.relaxed
        fallback.screenOff(SystemClock.uptimeMillis())
        if (fallback.relaxed && !aside) Log.i("GoalGuard", "The screen is off, so website blocking steps aside without waiting")
    }

    /** The setting changed, or the owner turned blocking on or off. */
    private fun changed() {
        val wanted = store.filterHost
        if (wanted != host) {
            host = wanted
            fallback.forget()
        }
        if (wanted != null) fallback.turnedOn(SystemClock.uptimeMillis())
        asleep()
        keep()
    }

    /** Writes the setting as it should be now, and sets the timer for the next change. */
    private fun keep() {
        handler.removeCallbacks(due)
        // The same clock as the fallback's: it stands still while the phone sleeps.
        fallback.at?.let { handler.postAtTime(due, it) }
        val host = store.filterHost ?: return
        // While one monitor hands over to the next, both run for a moment. Only the newer one writes, so that they
        // cannot write against each other.
        if (synchronized(running) { running.lastOrNull() } !== this) return
        write(context, if (fallback.relaxed) OPPORTUNISTIC else STRICT, host)
    }

    companion object {
        /** Cloudflare for Families: refuses adult and malware websites. */
        const val DEFAULT_HOST = "family.cloudflare-dns.com"
        private const val MODE = "private_dns_mode"
        private const val HOST = "private_dns_specifier"
        private const val STRICT = "hostname"
        private const val OPPORTUNISTIC = "opportunistic"

        /** The filters that are running, newest last. */
        private val running = ArrayList<WebFilter>()

        /** The laptop turned blocking on. It can still be paused on the network the phone is on right now. */
        fun isWanted(context: Context): Boolean = Store(context).filterHost != null

        /** Blocking is doing its work on this network. */
        fun isOn(context: Context): Boolean {
            val host = Store(context).filterHost ?: return false
            return read(context, MODE) == STRICT && read(context, HOST) == host
        }

        /** Turned on, but stepped aside because this network left the phone without internet. It comes back by itself. */
        fun isPaused(context: Context): Boolean = isWanted(context) && !isOn(context)

        /** Only the laptop calls this. Null when it worked, otherwise what is wrong. */
        fun turnOn(context: Context, host: String): String? {
            if (!DomainRules.isDnsHost(host)) return "that is not a DNS host name"
            if (!mayWrite(context)) return "the permission is missing"
            val store = Store(context)
            if (store.filterHost == null) store.dnsBefore = "${read(context, MODE).orEmpty()}|${read(context, HOST).orEmpty()}"
            store.filterHost = host
            write(context, STRICT, host)
            return null
        }

        /** Puts back the Private DNS setting the owner had before. */
        fun turnOff(context: Context): String? {
            val store = Store(context)
            if (store.filterHost == null) return null
            if (!mayWrite(context)) return "the permission is missing"
            val (mode, host) = store.dnsBefore.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            store.filterHost = null
            write(context, mode.ifEmpty { OPPORTUNISTIC }, host)
            return null
        }

        private fun mayWrite(context: Context) =
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        private fun read(context: Context, key: String): String? = Settings.Global.getString(context.contentResolver, key)

        private fun write(context: Context, mode: String, host: String) = try {
            if (read(context, HOST).orEmpty() != host) Settings.Global.putString(context.contentResolver, HOST, host)
            if (read(context, MODE) != mode) Settings.Global.putString(context.contentResolver, MODE, mode)
            Unit
        } catch (e: RuntimeException) {
            // Without the permission, or on a phone whose settings refuse the value. Blocking stays as it was.
            Log.e("GoalGuard", "Website blocking could not be set", e)
            Unit
        }
    }
}
