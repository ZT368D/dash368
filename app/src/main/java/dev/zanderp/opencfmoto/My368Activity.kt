// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

/** "My 368D": the rider makes their own screen (layout, photo, logo, colour, boxes) and sees it before saving. */
class My368Activity : AppCompatActivity() {
    private var slot = 1
    private lateinit var choices: My368Store.Choices
    private lateinit var preview: ImageView
    private lateinit var host: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var wanted = 0
    /** Logo and boxes are shown only when asked for. */
    private var more = false

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) take(uri, logo = false) }
    private val pickLogo = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) take(uri, logo = true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))   // light icons: the page is always dark
        slot = (savedInstanceState?.getInt("slot") ?: intent.getIntExtra("slot", 1)).coerceIn(1, My368Store.SLOTS)
        choices = My368Store.load(this, slot)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(RideColors.of(this@My368Activity, R.color.bg)) }
        // The preview stays on top while the choices scroll under it.
        preview = ImageView(this).apply {
            adjustViewBounds = true
            setBackgroundColor(Color.BLACK)
            minimumHeight = dp(120)
            contentDescription = getString(R.string.my368_title)
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, -2))
        host = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(24)) }
        root.addView(ScrollView(this).apply { addView(host) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(MaterialButton(this).apply {
            setText(R.string.my368_done); isAllCaps = false; textSize = 17f; minHeight = dp(56)
            setOnClickListener { save(this) }
            // Back keeps the changes too: what the preview shows is what the dash gets.
            onBackPressedDispatcher.addCallback(this@My368Activity, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { if (isEnabled && this@apply.isEnabled) save(this@apply) }
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(4), dp(16), dp(8)) })
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(SafeInsets.BARS)
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        render()
        draw()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("slot", slot)
    }

    override fun onDestroy() {
        wanted++
        worker.shutdown()
        super.onDestroy()
    }

    // ── choices

    private fun change(
        layout: My368Layout.Layout = choices.layout, boxes: List<String> = choices.boxes, colour: String = choices.colour,
        logo: My368Store.Logo = choices.logo, dark: Int = choices.dark, position: Int = choices.position, redraw: Boolean = true,
    ) {
        choices = My368Store.Choices(layout, boxes, colour, logo, dark, position)
        My368Store.save(this, slot, choices)
        if (redraw) render()
        draw()
    }

    private fun render() {
        host.removeAllViews()
        title(R.string.my368_layout)
        val names = listOf(
            My368Layout.Layout.MAP_LEFT to R.string.my368_layout_left, My368Layout.Layout.DIAL to R.string.my368_layout_dial,
            My368Layout.Layout.MAP_CENTRE to R.string.my368_layout_centre, My368Layout.Layout.PHOTO to R.string.my368_layout_photo,
        )
        for (pair in names.chunked(2)) row(pair.map { (l, label) ->
            choice(getString(label), l == choices.layout) { change(layout = l, boxes = My368Store.boxes(this, slot, l)) }
        })
        title(R.string.my368_photo)
        val hasPhoto = My368Store.hasPhoto(this, slot)
        val photo = mutableListOf(choice(getString(if (hasPhoto) R.string.my368_change else R.string.my368_choose), false) {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        if (hasPhoto) photo += choice(getString(R.string.my368_remove), false) { My368Store.removePhoto(this, slot); render(); draw() }
        row(photo)
        if (hasPhoto) {
            slider(R.string.my368_dark, 80, choices.dark) { change(dark = it, redraw = false) }
            slider(R.string.my368_position, 100, choices.position) { change(position = it, redraw = false) }
        }
        title(R.string.my368_colour)
        for (part in My368Layout.COLOURS.chunked(4)) row(part.map { c ->
            choice(if (c == choices.colour) "✓" else " ", false) { change(colour = c) }.apply {
                backgroundTintList = ColorStateList.valueOf(Color.parseColor(c)); setTextColor(Color.BLACK)
                contentDescription = getString(R.string.my368_colour) + " " + c
            }
        })
        if (!more) {
            row(listOf(choice(getString(R.string.my368_more), false) { more = true; render() }))
            return
        }
        title(R.string.my368_logo)
        row(listOf(
            choice("368D", choices.logo == My368Store.Logo.NAME) { change(logo = My368Store.Logo.NAME) },
            choice(getString(R.string.my368_logo_own), choices.logo == My368Store.Logo.PICTURE) {
                pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            choice(getString(R.string.my368_logo_none), choices.logo == My368Store.Logo.NONE) { change(logo = My368Store.Logo.NONE) },
        ))
        title(R.string.my368_boxes)
        val spec = My368Layout.Spec(choices.layout, choices.boxes, choices.colour, true, hasPhoto)
        val current = choices.layout.boxes.indices.map { spec.box(it) }
        for (part in current.indices.chunked(2)) row(part.map { i ->
            choice("${i + 1}. ${readingName(current[i])}", false) { pickReading(i, current) }
        })
    }

    private fun readingName(bind: String): String =
        resources.getStringArray(R.array.my368_readings)[My368Layout.READINGS.indexOfFirst { it.bind == bind }.coerceAtLeast(0)]

    private fun pickReading(box: Int, current: List<String>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.my368_box, box + 1))
            .setItems(resources.getStringArray(R.array.my368_readings)) { _, which ->
                change(boxes = current.toMutableList().also { it[box] = My368Layout.READINGS[which].bind })
            }
            .show()
    }

    private fun take(uri: Uri, logo: Boolean) {
        val app = applicationContext
        val n = slot
        worker.execute {
            val ok = if (logo) My368Store.importLogo(app, n, uri) else My368Store.importPhoto(app, n, uri)
            main.post {
                if (isDestroyed) return@post
                if (!ok) { Toast.makeText(app, R.string.my368_picture_failed, Toast.LENGTH_LONG).show(); return@post }
                if (n != slot) return@post
                if (logo) change(logo = My368Store.Logo.PICTURE) else { render(); draw() }
            }
        }
    }

    // ── preview and save

    private fun draw() {
        val turn = ++wanted
        val app = applicationContext
        val n = slot
        main.postDelayed({
            if (turn != wanted || isDestroyed) return@postDelayed
            val c = choices
            worker.execute {
                if (turn != wanted) return@execute
                val bmp = try {
                    val made = My368Store.make(app, n, c)
                    DashboardRenderer.render(app, Dash368.PANEL.first, Dash368.PANEL.second, DashboardMode.sampleNoObd(speedKmh = 87.0), false,
                        DashboardMode.Design.SPORT, emptySet(), standalone = true, pack = made).also { nameMap(it, made.pack) }
                } catch (e: Throwable) { LogBus.log("[MY368] preview failed: $e"); null }
                main.post { if (bmp != null && turn == wanted && !isDestroyed) preview.setImageBitmap(bmp) }
            }
        }, 120)
    }

    /** The map comes from Android Auto on the bike: here its place is only named. */
    private fun nameMap(bmp: Bitmap, pack: DashPack.Pack) {
        val at = pack.screen(false) ?: return
        val k = minOf(bmp.width / DashPack.W, bmp.height / DashPack.H)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8794A1.toInt(); textSize = 30f; textAlign = Paint.Align.CENTER }
        Canvas(bmp).drawText("Android Auto", (bmp.width - DashPack.W * k) / 2 + (at.x + at.w / 2) * k, (bmp.height - DashPack.H * k) / 2 + (at.y + at.h / 2) * k, p)
    }

    private fun save(button: View) {
        button.isEnabled = false
        val app = applicationContext
        val n = slot
        val c = choices
        worker.execute {
            val error = try { My368Store.install(app, n, c) } catch (e: Throwable) { e.message ?: e.javaClass.simpleName }
            main.post {
                if (error == null) { DashboardMode.packsChanged(); Dash368.useScreen(app, n) }
                else Toast.makeText(app, app.getString(R.string.my368_failed, error), Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    // ── small UI helpers

    private fun title(label: Int) = host.addView(TextView(this).apply {
        setText(label); textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(RideColors.of(this@My368Activity, R.color.text_primary))
        setPadding(0, dp(16), 0, dp(2))
    })

    private fun choice(label: String, selected: Boolean, click: () -> Unit) = MaterialButton(this).apply {
        text = label; isAllCaps = false; textSize = 14f; gravity = Gravity.CENTER
        minHeight = dp(48)
        backgroundTintList = ColorStateList.valueOf(RideColors.of(this@My368Activity, if (selected) R.color.brand_orange else R.color.surface_high))
        setTextColor(RideColors.of(this@My368Activity, if (selected) R.color.on_brand else R.color.text_primary))
        setOnClickListener { click() }
    }

    private fun row(items: List<View>) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { i, v -> r.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) }) }
        host.addView(r, LinearLayout.LayoutParams(-1, -2))
    }

    private fun slider(label: Int, top: Int, value: Int, changed: (Int) -> Unit) {
        host.addView(TextView(this).apply { setText(label); textSize = 14f; setTextColor(RideColors.of(this@My368Activity, R.color.text_secondary)); setPadding(0, dp(8), 0, 0) })
        host.addView(SeekBar(this).apply {
            max = top; progress = value
            contentDescription = getString(label)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) changed(v) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }, LinearLayout.LayoutParams(-1, dp(44)))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object { fun open(ctx: Context, slot: Int = 1) = ctx.startActivity(Intent(ctx, My368Activity::class.java).putExtra("slot", slot)) }
}
