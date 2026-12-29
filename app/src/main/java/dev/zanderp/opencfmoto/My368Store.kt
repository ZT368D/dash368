// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The rider's choices for each "My 368D" screen, their photo and logo, and the design made from them. */
internal object My368Store {
    const val SLOTS = 3
    enum class Logo { NAME, PICTURE, NONE }

    class Choices(
        val layout: My368Layout.Layout, val boxes: List<String>, val colour: String, val logo: Logo,
        /** Percent the photo is darkened, and where it is cut (0 = top / left, 100 = bottom / right). */
        val dark: Int, val position: Int,
    )

    private const val BACKGROUND = "bg.jpg"
    private const val K = 2f
    private val counter = AtomicInteger((System.currentTimeMillis() / 1000).toInt())

    /** What each screen looks like until the rider changes it. */
    private val FIRST = listOf(My368Layout.Layout.MAP_LEFT, My368Layout.Layout.DIAL, My368Layout.Layout.MAP_CENTRE)

    fun packId(slot: Int) = "${Dash368.PREFIX}my-$slot"
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("my368", Context.MODE_PRIVATE)
    private fun photoKey(slot: Int) = "my368_${slot}_photo"
    private fun logoKey(slot: Int) = "my368_${slot}_logo"

    fun load(ctx: Context, slot: Int): Choices {
        val p = prefs(ctx)
        val layout = p.getString("layout$slot", null)?.let { My368Layout.Layout.byId(it) } ?: FIRST[(slot - 1).coerceIn(0, FIRST.size - 1)]
        return Choices(
            layout, boxes(ctx, slot, layout),
            p.getString("colour$slot", null)?.takeIf { it in My368Layout.COLOURS } ?: My368Layout.COLOURS[0],
            Logo.entries.firstOrNull { it.name == p.getString("logo$slot", null) } ?: Logo.NAME,
            p.getInt("dark$slot", 35), p.getInt("position$slot", 50),
        )
    }

    /** Each layout keeps its own boxes, so trying another one loses nothing. */
    fun boxes(ctx: Context, slot: Int, layout: My368Layout.Layout): List<String> =
        prefs(ctx).getString("boxes$slot-${layout.id}", null)?.split(',') ?: layout.boxes

    fun save(ctx: Context, slot: Int, c: Choices) {
        prefs(ctx).edit().putString("layout$slot", c.layout.id).putString("boxes$slot-${c.layout.id}", c.boxes.joinToString(","))
            .putString("colour$slot", c.colour).putString("logo$slot", c.logo.name)
            .putInt("dark$slot", c.dark).putInt("position$slot", c.position).apply()
    }

    // ── pictures (kept only on the phone, see [DashBackgroundStore])

    fun hasPhoto(ctx: Context, slot: Int) = DashBackgroundStore.file(ctx, photoKey(slot)).isFile
    fun hasLogo(ctx: Context, slot: Int) = DashBackgroundStore.file(ctx, logoKey(slot)).isFile
    /** Off the UI thread. */
    fun importPhoto(ctx: Context, slot: Int, uri: Uri) = DashBackgroundStore.import(ctx, uri, photoKey(slot))
    fun importLogo(ctx: Context, slot: Int, uri: Uri) = DashBackgroundStore.import(ctx, uri, logoKey(slot))
    fun removePhoto(ctx: Context, slot: Int) {
        val dir = DashBackgroundStore.file(ctx, photoKey(slot)).parentFile ?: return
        for (png in listOf(true, false)) File(dir, DashBackground.fileName(photoKey(slot), png)).delete()
    }

    // ── making the design

    /** Writes the design for [c] into a folder and returns it, ready to draw. Off the UI thread, one at a time. */
    @Synchronized
    fun make(ctx: Context, slot: Int, c: Choices): DashPackStore.Installed {
        val folder = File(ctx.cacheDir, "my368-preview").apply { mkdirs() }
        val photo = decode(DashBackgroundStore.file(ctx, photoKey(slot)))
        val picture = if (c.logo == Logo.PICTURE) decode(DashBackgroundStore.file(ctx, logoKey(slot))) else null
        val spec = My368Layout.Spec(c.layout, c.boxes, c.colour, c.logo != Logo.NONE, photo != null)
        val r = My368Layout.build(spec, packId(slot), ctx.getString(R.string.my368_name, slot), counter.incrementAndGet(), BACKGROUND)
        val bmp = Bitmap.createBitmap((My368Layout.BG_W * K).toInt(), (My368Layout.BG_H * K).toInt(), Bitmap.Config.ARGB_8888)
        try {
            paint(ctx, Canvas(bmp), c, r, photo, picture)
            File(folder, BACKGROUND).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally {
            bmp.recycle(); photo?.recycle(); picture?.recycle()
        }
        File(folder, DashPack.MANIFEST).writeText(r.json)
        return DashPackStore.Installed(DashPack.parse(r.json), folder)
    }

    /** Makes the design and puts it in the app's list like any other. Null when it worked, else the reason. */
    @Synchronized
    fun install(ctx: Context, slot: Int, c: Choices): String? {
        val made = make(ctx, slot, c)
        val zip = File(ctx.cacheDir, "my368.rsdash")
        try {
            ZipOutputStream(zip.outputStream()).use { z ->
                for (name in listOf(DashPack.MANIFEST, BACKGROUND)) {
                    z.putNextEntry(ZipEntry(name)); made.file(name).inputStream().use { it.copyTo(z) }; z.closeEntry()
                }
            }
            return when (val r = DashPackStore.importFile(ctx, zip)) {
                is DashPackStore.Result.Ok -> null
                is DashPackStore.Result.Failed -> r.reason
            }
        } finally { zip.delete() }
    }

    private fun decode(f: File): Bitmap? = if (f.isFile) BitmapFactory.decodeFile(f.path) else null

    private fun paint(ctx: Context, c: Canvas, ch: Choices, r: My368Layout.Result, photo: Bitmap?, picture: Bitmap?) {
        val w = My368Layout.BG_W * K; val h = My368Layout.BG_H * K
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (photo != null) {
            val s = maxOf(w / photo.width, h / photo.height)
            val at = ch.position.coerceIn(0, 100) / 100f
            val sw = w / s; val sh = h / s
            val x = (photo.width - sw) * at; val y = (photo.height - sh) * at
            c.drawColor(Color.BLACK)
            c.drawBitmap(photo, Rect(x.toInt(), y.toInt(), (x + sw).toInt(), (y + sh).toInt()), RectF(0f, 0f, w, h), p)
            c.drawColor(Color.argb((ch.dark.coerceIn(0, 80) * 255) / 100, 0, 0, 0))
        } else {
            p.shader = LinearGradient(0f, 0f, 0f, h, 0xFF10151B.toInt(), 0xFF06080B.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }
        c.save()
        c.scale(K, K); c.translate(-My368Layout.BG_X, 0f)
        // Over a photo the boxes let it show through, but stay dark enough to read in the sun.
        p.color = if (photo != null) 0xB00B0F14.toInt() else 0xFF1B222A.toInt()
        for (b in r.cards) c.drawRoundRect(b.x, b.y, b.x + b.w, b.y + b.h, 12f, 12f, p)
        r.logo?.let { box -> if (picture != null) logoPicture(c, picture, box, p) else logoName(ctx, c, box, Color.parseColor(ch.colour), photo != null) }
        c.restore()
    }

    private fun logoPicture(c: Canvas, b: Bitmap, box: My368Layout.Rect, p: Paint) {
        val s = minOf(box.w / b.width, box.h / b.height)
        val w = b.width * s; val h = b.height * s
        val x = box.x + (box.w - w) / 2; val y = box.y + (box.h - h) / 2
        p.color = Color.WHITE
        c.drawBitmap(b, null, RectF(x, y, x + w, y + h), p)
    }

    /** "368" in white and "D" in the chosen colour, like the app's icon. */
    private fun logoName(ctx: Context, c: Canvas, box: My368Layout.Rect, colour: Int, shadow: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.typeface = ResourcesCompat.getFont(ctx, R.font.barlow_condensed_bold_italic)
        p.textSize = 100f
        val s = minOf(box.w / p.measureText("368D"), box.h / 72f)
        p.textSize = 100f * s
        if (shadow) p.setShadowLayer(3f, 0f, 1f, Color.BLACK)
        val x = box.x + (box.w - p.measureText("368D")) / 2
        val y = box.y + box.h / 2 + 35f * s
        p.color = Color.WHITE; c.drawText("368", x, y, p)
        p.color = colour; c.drawText("D", x + p.measureText("368"), y, p)
    }
}
