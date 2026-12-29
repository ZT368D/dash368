// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of Dash368 (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.content.Context
import java.io.File

/**
 * What this build adds for the Zontes 368: designs made for its wide 1024×425 panel, installed the first time the
 * app opens, with the first one chosen and shown on connecting. Everything stays editable and deletable in the app:
 * each design is installed once per [BUNDLED] version, so one the rider changed or removed is not put back.
 */
internal object Dash368 {
    const val PREFIX = "dash368-"
    /** The 368's panel, as logged by a 368K (see [KnownDashes]). */
    val PANEL = 1024 to 425

    private const val PREFS = "dash368"
    /** Raise when a bundled design changes: the new files are installed over the old ones. */
    private const val BUNDLED = 1
    private val IDS = listOf("tour", "sport", "twin", "test").map { PREFIX + it }

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt("bundled", 0) >= BUNDLED && prefs.getBoolean("screens", false)) return
        Thread({
            try {
                if (prefs.getInt("bundled", 0) < BUNDLED) {
                var ok = true
                for (id in IDS) ok = install(app, id) && ok
                if (!prefs.getBoolean("defaults", false) && DashPackStore.get(app, IDS.first()) != null) {
                    DashboardMode.setWindowCrop(app, 0)          // the wide panel shows Android Auto whole
                    DashboardMode.setPack(app, IDS.first())
                    DashboardMode.setStartInDashboard(app, true)
                    NavFeed.setArrow(app, true)               // the "next turn" box
                    prefs.edit().putBoolean("defaults", true).apply()
                }
                if (ok) prefs.edit().putInt("bundled", BUNDLED).apply()
                }
                if (!prefs.getBoolean("screens", false)) {
                    // Three screens ready to use, each with another layout; one the rider already made stays as it is.
                    for (n in 1..My368Store.SLOTS) if (DashPackStore.get(app, My368Store.packId(n)) == null) {
                        My368Store.install(app, n, My368Store.load(app, n))?.let { LogBus.log("[DASH368] screen $n: $it") }
                    }
                    if (DashboardMode.packId(app)?.startsWith(PREFIX + "my-") != true) DashboardMode.setPack(app, My368Store.packId(1))
                    ConnectMode.save(app, ConnectMode.ANDROID_AUTO)   // its switch left Home
                    prefs.edit().putBoolean("screens", true).apply()
                }
                DashboardMode.packsChanged()
                android.os.Handler(android.os.Looper.getMainLooper()).post { onReady?.invoke() }
            } catch (e: Exception) {
                LogBus.log("[DASH368] designs not installed: $e")
            }
        }, "dash368-designs").start()
    }

    /** Home redraws its preview when the first screens are made. */
    @Volatile var onReady: (() -> Unit)? = null

    // ── what the dash shows

    /** True when the dash shows Android Auto alone: now if it is up, else on the next connect. */
    fun fullMap(ctx: Context): Boolean =
        if (AaVideoBridge.pipeline != null && ConnectionState.phase == Phase.STREAMING) !DashboardMode.wanted else !DashboardMode.startInDashboard(ctx)

    fun useFullMap(ctx: Context) {
        DashboardMode.setStartInDashboard(ctx, false)
        DashboardMode.set(ctx, false)
    }

    /** False when that screen was never made (or was deleted). */
    fun useScreen(ctx: Context, slot: Int): Boolean {
        val id = My368Store.packId(slot)
        if (DashPackStore.get(ctx, id) == null) return false
        DashboardMode.setPack(ctx, id)
        return true
    }

    /** A theme or screen was chosen: it is what the dash shows, now if the bike is connected and on every connect. */
    fun showScreens(ctx: Context) {
        DashboardMode.setStartInDashboard(ctx, true)
        if (!DashboardMode.wanted) DashboardMode.set(ctx, true)      // refused quietly while the bike isn't connected
    }

    fun fullMapPicture(ctx: Context): android.graphics.Bitmap {
        val (w, h) = PANEL
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        c.drawColor(0xFF10151B.toInt())
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeCap = android.graphics.Paint.Cap.ROUND
        fun road(color: Int, width: Float, vararg xy: Float) {
            val path = android.graphics.Path().apply { moveTo(xy[0], xy[1]); for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1]) }
            p.color = color; p.strokeWidth = width; c.drawPath(path, p)
        }
        road(0xFF26313B.toInt(), 14f, 0f, 120f, 1024f, 80f); road(0xFF26313B.toInt(), 14f, 220f, 0f, 300f, 425f)
        road(0xFF26313B.toInt(), 18f, 0f, 340f, 1024f, 290f); road(0xFF26313B.toInt(), 14f, 780f, 0f, 720f, 425f)
        p.style = android.graphics.Paint.Style.FILL
        p.color = 0xFFF1F4EC.toInt(); p.textSize = 44f; p.textAlign = android.graphics.Paint.Align.CENTER
        c.drawText(ctx.getString(R.string.my368_full_map_picture), w / 2f, h / 2f + 15f, p)
        return b
    }

    private fun install(app: Context, id: String): Boolean {
        val tmp = File(app.cacheDir, "$id.rsdash")
        return try {
            app.assets.open("dashpacks/$id.rsdash").use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            when (val r = DashPackStore.importFile(app, tmp)) {
                is DashPackStore.Result.Ok -> true
                is DashPackStore.Result.Failed -> { LogBus.log("[DASH368] $id refused: ${r.reason}"); false }
            }
        } finally {
            tmp.delete()
        }
    }
}
