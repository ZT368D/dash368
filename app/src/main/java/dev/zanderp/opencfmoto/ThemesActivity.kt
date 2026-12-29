// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

/** Every ready-made theme with its picture: tap to use, hold to delete. New ones come from the gallery or a file. */
class ThemesActivity : AppCompatActivity() {
    private class Item(val name: String, val pack: DashPackStore.Installed?, val design: DashboardMode.Design)

    private lateinit var list: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var turn = 0
    private val pictures = HashMap<String, Bitmap>()

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) add(uri, replace = false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(color(R.color.bg)) }
        root.addView(TextView(this).apply {
            setText(R.string.themes_title); textSize = 26f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(color(R.color.text_primary)); setPadding(dp(16), dp(12), dp(16), dp(8))
        })
        val top = LinearLayout(this).apply { setPadding(dp(16), 0, dp(16), dp(4)) }
        for ((i, b) in listOf<Pair<Int, () -> Unit>>(
            R.string.themes_more to { DashGalleryActivity.open(this) },
            R.string.themes_file to { pickFile.launch(arrayOf("*/*")) },
        ).withIndex()) top.addView(MaterialButton(this).apply {
            setText(b.first); isAllCaps = false; minHeight = dp(52)
            backgroundTintList = ColorStateList.valueOf(color(R.color.surface_high)); setTextColor(color(R.color.brand_orange))
            setOnClickListener { b.second() }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) })
        root.addView(top)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(16), dp(16)) }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(SafeInsets.BARS)
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
    }

    override fun onResume() { super.onResume(); render() }   // the gallery may have added some
    override fun onDestroy() { turn++; worker.shutdown(); super.onDestroy() }

    private fun render() {
        val mine = ++turn
        val app = applicationContext
        val hidden = Dash368.PREFIX + "my-"
        val items = DashPackStore.list(this).filter { !it.pack.id.startsWith(hidden) && it.pack.id != Dash368.PREFIX + "test" && DashPackUi.availableToday(it) }
            .sortedBy { it.pack.id.startsWith(Dash368.PREFIX) }   // the rider's own downloads first
            .map { Item(DashPackUi.name(this, it), it, DashboardMode.Design.SPORT) } +
            DashboardMode.Design.entries.map { Item(getString(DashStyleSheet.designLabelRes(it)), null, it) }
        val used = DashboardMode.activePack(this)?.pack?.id
        val design = DashboardMode.design(this)
        val full = Dash368.fullMap(this)
        list.removeAllViews()
        for (item in items) {
            val on = !full && if (item.pack != null) item.pack.pack.id == used else used == null && item.design == design
            val key = item.pack?.stamp ?: item.design.id
            val picture = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(color(R.color.surface)) }
                clipToOutline = true; outlineProvider = ViewOutlineProvider.BACKGROUND
                setImageBitmap(pictures[key])
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(8))
                background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(color(if (on) R.color.brand_orange else R.color.bg)) }
                isClickable = true; isFocusable = true
                contentDescription = item.name
                setOnClickListener {
                    if (item.pack != null) DashboardMode.setPack(app, item.pack.pack.id) else { DashboardMode.setDesign(app, item.design); Dash368.showScreens(app) }
                    finish()
                }
                if (item.pack != null) setOnLongClickListener { askDelete(item); true }
            }
            val width = resources.displayMetrics.widthPixels - dp(44)
            box.addView(picture, LinearLayout.LayoutParams(-1, width * Dash368.PANEL.second / Dash368.PANEL.first))
            box.addView(TextView(this).apply {
                text = if (on) getString(R.string.themes_in_use, item.name) else item.name
                textSize = 16f; setPadding(dp(8), dp(6), dp(8), 0)
                setTextColor(color(if (on) R.color.on_brand else R.color.text_primary))
            })
            list.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            if (pictures[key] == null) worker.execute {
                if (mine != turn) return@execute
                val bmp = try {
                    DashboardRenderer.render(app, 768, 318, DashboardMode.sampleNoObd(speedKmh = 87.0), false, item.design,
                        DashboardMode.visibleFields(app), standalone = true, pack = item.pack)
                } catch (e: Throwable) { LogBus.log("[MY368] theme picture failed: $e"); null }
                main.post { if (bmp != null && !isDestroyed) { pictures[key] = bmp; if (mine == turn) picture.setImageBitmap(bmp) } }
            }
        }
    }

    private fun askDelete(item: Item) {
        val id = item.pack?.pack?.id ?: return
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.dash_pack_delete_confirm, item.name))
            .setPositiveButton(R.string.dash_pack_delete) { _, _ ->
                if (DashboardMode.packId(this) == id) Dash368.useScreen(this, 1)
                DashPackStore.delete(this, id)
                DashboardMode.packsChanged()
                render()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun add(uri: Uri, replace: Boolean) {
        val app = applicationContext
        worker.execute {
            val r = DashPackStore.import(app, uri, replace = replace)
            DashboardMode.packsChanged()
            main.post {
                if (isDestroyed) return@post
                if (r is DashPackStore.Result.Failed && r.existing != null) {
                    MaterialAlertDialogBuilder(this).setMessage(DashPackUi.resultText(this, r))
                        .setPositiveButton(R.string.dash_pack_replace) { _, _ -> add(uri, replace = true) }
                        .setNegativeButton(android.R.string.cancel, null).show()
                    return@post
                }
                Toast.makeText(app, DashPackUi.resultText(app, r), Toast.LENGTH_LONG).show()
                if (r is DashPackStore.Result.Ok && DashPackUi.availableToday(r.installed)) DashboardMode.setPack(app, r.installed.pack.id)
                render()
            }
        }
    }

    private fun color(res: Int) = RideColors.of(this, res)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object { fun open(ctx: Context) = ctx.startActivity(Intent(ctx, ThemesActivity::class.java)) }
}
