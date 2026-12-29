// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import java.util.Locale

/** "Where to?": one search box and a list. With [EXTRA_SLOT] the place picked is kept as Home or Work instead. */
class GoActivity : AppCompatActivity() {
    private lateinit var field: EditText
    private lateinit var list: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private var turn = 0
    private var slot = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        slot = savedInstanceState?.getInt(EXTRA_SLOT) ?: intent.getIntExtra(EXTRA_SLOT, -1)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(color(R.color.bg)) }
        field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 18f
            setTextColor(color(R.color.text_primary)); setHintTextColor(color(R.color.text_secondary))
            backgroundTintList = ColorStateList.valueOf(color(R.color.brand_orange))
            minHeight = dp(60)
            setOnEditorActionListener { _, _, _ -> search(full = true); true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { main.removeCallbacks(typed); main.postDelayed(typed, 350) }
            })
        }
        root.addView(field, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(8), dp(16), 0) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(16)) }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(SafeInsets.BARS or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        start()
        field.requestFocus()
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt(EXTRA_SLOT, slot) }
    override fun onDestroy() { main.removeCallbacks(typed); turn++; super.onDestroy() }

    /** Before typing: Home, Work, the last places and which app opens the route. */
    private fun start() {
        turn++
        list.removeAllViews()
        field.setHint(when (slot) {
            QuickDestinations.SLOT_HOME -> R.string.go_set_home
            QuickDestinations.SLOT_WORK -> R.string.go_set_work
            else -> R.string.go_hint
        })
        if (slot >= 0) return
        for ((s, name, empty) in listOf(
            Triple(QuickDestinations.SLOT_HOME, R.string.dest_home, R.string.go_home_empty),
            Triple(QuickDestinations.SLOT_WORK, R.string.dest_work, R.string.go_work_empty),
        )) {
            val place = RideNav.saved(this, s)
            if (place == null) line(getString(empty), "") { keepAs(s) }
            else line(getString(name), "", getString(R.string.go_change), { keepAs(s) }) { choose(place) }
        }
        val recent = RideNav.recent(this)
        if (recent.isNotEmpty()) { note(getString(R.string.go_recent)); for (p in recent) line(p.name, "") { choose(p) } }
        if (NavApps.installed(this, NavApps.WAZE_PKG) && NavApps.installed(this, NavApps.GOOGLE_PKG)) {
            note(getString(R.string.go_open_with))
            val row = LinearLayout(this)
            for ((i, app) in listOf(NavApps.WAZE to "Waze", NavApps.GOOGLE to "Google Maps").withIndex()) {
                val on = NavApps.current(this) == app.first
                row.addView(MaterialButton(this).apply {
                    text = app.second; isAllCaps = false; minHeight = dp(52)
                    backgroundTintList = ColorStateList.valueOf(color(if (on) R.color.brand_orange else R.color.surface_high))
                    setTextColor(color(if (on) R.color.on_brand else R.color.text_primary))
                    setOnClickListener { NavApps.remember(this@GoActivity, app.first); start() }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) })
            }
            list.addView(row)
        }
    }

    private fun keepAs(s: Int) { slot = s; field.setText(""); start() }

    private val typed = Runnable { if (field.text.isNullOrBlank()) start() else search(full = false) }

    private fun search(full: Boolean) {
        val q = field.text?.toString()?.trim().orEmpty()
        val near = DestinationFlow.lastKnownLatLon(this)
        // While typing only the service that allows it is asked, and it needs to know roughly where we are.
        if (q.length < 3 || (!full && near == null)) return
        main.removeCallbacks(typed)
        val mine = ++turn
        if (list.childCount == 0 || full) { list.removeAllViews(); note(getString(R.string.go_searching)) }
        fun show(block: () -> Unit) = runOnUiThread { if (mine == turn && !isDestroyed) { list.removeAllViews(); block() } }
        NominatimSearch.searchAsync(
            query = q, nearLat = near?.first, nearLon = near?.second, liveOnly = !full, source = "go",
            onResult = { places -> show { if (places.isEmpty()) note(getString(R.string.go_none)) else for (p in places.take(8)) line(p.name, p.subtitle) { choose(p) } } },
            onError = { show { note(getString(R.string.go_failed)) } },
        )
    }

    private fun choose(p: MapPlace) {
        if (slot >= 0) {
            val name = getString(if (slot == QuickDestinations.SLOT_HOME) R.string.dest_home else R.string.dest_work)
            SavedPlaces.set(this, slot, name, String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon))
        } else RideNav.go(this, p)
        finish()
    }

    // ── small UI helpers

    private fun line(title: String, sub: String, side: String? = null, onSide: () -> Unit = {}, click: () -> Unit) {
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply { text = title; textSize = 17f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTextColor(color(R.color.text_primary)) })
        if (sub.isNotBlank()) texts.addView(TextView(this).apply { text = sub; textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setTextColor(color(R.color.text_secondary)) })
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(64)
            setPadding(dp(4), dp(8), 0, dp(8))
            isClickable = true; isFocusable = true
            setOnClickListener { click() }
        }
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (side != null) row.addView(TextView(this).apply {
            text = side; textSize = 15f; gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(12), 0, dp(8), 0)
            setTextColor(color(R.color.brand_orange)); setOnClickListener { onSide() }
        })
        list.addView(row)
        list.addView(View(this).apply { setBackgroundColor(color(R.color.outline)) }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun note(text: String) = list.addView(TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(color(R.color.text_secondary)); setPadding(dp(4), dp(20), 0, dp(8))
    })

    private fun color(res: Int) = RideColors.of(this, res)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_SLOT = "slot"
        fun open(ctx: Context, slot: Int = -1) = ctx.startActivity(Intent(ctx, GoActivity::class.java).putExtra(EXTRA_SLOT, slot))
    }
}
