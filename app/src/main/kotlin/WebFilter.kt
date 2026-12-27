package com.goalguard.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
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
    private val fallback = FilterFallback()
    private var current: Network? = null
    private var validated = false

    private val setting = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            if (store.filterHost != null) fallback.turnedOn(SystemClock.uptimeMillis())
            keep()
        }
    }

    private val connection = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
            val works = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (n == current && works == validated) return
            if (n != current) fallback.reset()
            current = n
            validated = works
            fallback.verdict(works, SystemClock.uptimeMillis())
            keep()
        }

        override fun onLost(n: Network) {
            if (n != current) return
            current = null
            validated = false
            fallback.reset()
            keep()
        }
    }

    /** The moment [FilterFallback] asked for: blocking steps aside, or gets another try. */
    private val due = Runnable {
        val aside = fallback.relaxed
        fallback.due(SystemClock.uptimeMillis(), wanted = store.filterHost != null)
        if (fallback.relaxed && !aside) Log.w("GoalGuard", "No internet with website blocking on, so it steps aside")
        if (aside && !fallback.relaxed) Log.i("GoalGuard", "Website blocking is tried again on this network")
        keep()
    }

    fun start() {
        for (key in listOf(MODE, HOST)) context.contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, setting)
        network.registerDefaultNetworkCallback(connection, handler)
        handler.post { keep() }
    }

    fun stop() {
        context.contentResolver.unregisterContentObserver(setting)
        network.unregisterNetworkCallback(connection)
        handler.removeCallbacks(due)
    }

    /** Writes the setting as it should be now, and sets the timer for the next change. */
    private fun keep() {
        handler.removeCallbacks(due)
        // The same clock as the fallback's: it stands still while the phone sleeps.
        fallback.at?.let { handler.postAtTime(due, it) }
        val host = store.filterHost ?: return
        write(context, if (fallback.relaxed) OPPORTUNISTIC else STRICT, host)
    }

    companion object {
        /** Cloudflare for Families: refuses adult and malware websites. */
        const val DEFAULT_HOST = "family.cloudflare-dns.com"
        private const val MODE = "private_dns_mode"
        private const val HOST = "private_dns_specifier"
        private const val STRICT = "hostname"
        private const val OPPORTUNISTIC = "opportunistic"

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
