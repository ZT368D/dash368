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
        if (prefs.getInt("bundled", 0) >= BUNDLED) return
        Thread({
            try {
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
                DashboardMode.packsChanged()
            } catch (e: Exception) {
                LogBus.log("[DASH368] designs not installed: $e")
            }
        }, "dash368-designs").start()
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
