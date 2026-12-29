// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import dev.zanderp.opencfmoto.aa.AaInput
import java.util.Locale

/**
 * Where the rider wants to go. With the bike connected the route starts at once in Waze / Google Maps (which Android
 * Auto shows on the dash) and 368D comes back; without it the place waits for the next connection.
 */
internal object RideNav {
    /** Chosen before the bike was connected. Kept in memory only. */
    @Volatile var waiting: MapPlace? = null
    private var starting = false

    fun go(activity: Activity, place: MapPlace) {
        addRecent(activity, place)
        when {
            // The app's own map is on the bike: it takes the place itself.
            GpxSession.active && DashRemote.isAvailable -> DestinationFlow.goPlace(activity, place)
            AaVideoBridge.pipeline != null && ConnectionState.phase == Phase.STREAMING -> { waiting = null; NavHandOffActivity.open(activity, place) }
            else -> waiting = place
        }
    }

    /** The bike has just connected: give Android Auto a moment to be up, then start. */
    fun startWaiting(activity: Activity) {
        if (starting) return
        starting = true
        Handler(Looper.getMainLooper()).postDelayed({
            starting = false
            val place = waiting
            if (place != null && !activity.isDestroyed && ConnectionState.phase == Phase.STREAMING) { waiting = null; NavHandOffActivity.open(activity, place) }
        }, 6_000)
    }

    /** Home or Work as a place; null when it is not set, or was typed as text that is not a position. */
    fun saved(ctx: Context, slot: Int): MapPlace? =
        DestinationFlow.coords(SavedPlaces.query(ctx, slot))?.let { (lat, lon) -> MapPlace(SavedPlaces.name(ctx, slot), lat, lon) }

    // ── the last places, only on this phone

    private const val RECENT = 4
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("ride_nav", Context.MODE_PRIVATE)

    fun recent(ctx: Context): List<MapPlace> = prefs(ctx).getString("recent", null).orEmpty().split('\n').mapNotNull { line ->
        val f = line.split('\t')
        val at = f.getOrNull(1)?.let { DestinationFlow.coords(it) } ?: return@mapNotNull null
        MapPlace(f[0], at.first, at.second)
    }

    private fun addRecent(ctx: Context, p: MapPlace) {
        fun line(m: MapPlace) = m.name.replace('\t', ' ').replace('\n', ' ') + "\t" + String.format(Locale.US, "%.6f,%.6f", m.lat, m.lon)
        val savedNames = listOf(QuickDestinations.SLOT_HOME, QuickDestinations.SLOT_WORK).mapNotNull { saved(ctx, it) }.map { line(it) }
        val new = line(p)
        if (new in savedNames) return
        prefs(ctx).edit().putString("recent", (listOf(new) + recent(ctx).map { line(it) }.filter { it != new }).take(RECENT).joinToString("\n")).apply()
    }
}

/**
 * Invisible: opens the route in the navigation app, waits until that app has taken it, brings 368D back to the front
 * and presses the car's "navigation" button so the map is what the dash shows. Android lets an app return by itself
 * only shortly after it opened a screen of its own, which is why this is a screen.
 */
class NavHandOffActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lat = intent.getDoubleExtra("lat", Double.NaN)
        val lon = intent.getDoubleExtra("lon", Double.NaN)
        if (savedInstanceState != null || lat.isNaN() || lon.isNaN()) { finish(); return }
        if (!NavLauncher.navigateLatLon(this, lat, lon, intent.getStringExtra("name"), LogBus::log)) {
            Toast.makeText(this, R.string.go_no_app, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        Toast.makeText(this, getString(R.string.go_starting, NavApps.label(this)), Toast.LENGTH_LONG).show()
        main.postDelayed({
            try {
                applicationContext.startActivity(
                    Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
                LogBus.log("[NAV] back to 368D")
            } catch (e: Exception) { LogBus.log("[NAV] could not come back: $e") }
            finish()
            main.postDelayed({ AaVideoBridge.keySink?.invoke(AaInput.KEY_NAVIGATION) }, 800)
        }, STAY_MS)
    }

    companion object {
        /** Long enough for Waze to start from cold and take the route, inside Android's 10 s limit to come back. */
        private const val STAY_MS = 6_500L

        internal fun open(ctx: Context, p: MapPlace) = ctx.startActivity(
            Intent(ctx, NavHandOffActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("lat", p.lat).putExtra("lon", p.lon).putExtra("name", p.name),
        )
    }
}
