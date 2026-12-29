// SPDX-License-Identifier: AGPL-3.0-or-later
// Part of 368D (fork of RideScreen AA / OpenCfMoto). Free software under the GNU AGPL v3 or later.
package dev.zanderp.opencfmoto

/**
 * "My 368D": turns the rider's choices (layout, boxes, colour, logo, photo) into a dash pack ([DashPack]) for the
 * 368's 1024×425 panel. Pure Kotlin, no Android types. Coordinates are the 800×416 design space, where that panel
 * shows x from -101 to 901; the picture behind it runs from [BG_X] over [BG_W].
 */
object My368Layout {
    const val BG_X = -112f
    const val BG_W = 1024f
    const val BG_H = 416f

    enum class Layout(val id: String, val boxes: List<String>) {
        MAP_LEFT("left", listOf("next_turn_m", "clock", "phone_battery", "trip_km", "avg_kmh", "max_kmh", "altitude")),
        DIAL("dial", listOf("clock", "next_turn_m", "trip_km", "avg_kmh", "max_kmh", "altitude", "phone_battery")),
        MAP_CENTRE("centre", listOf("clock", "trip_km", "next_turn_m", "phone_battery", "avg_kmh", "max_kmh", "altitude", "outside", "heading")),
        /** No map: the photo is the screen. */
        PHOTO("photo", listOf("clock", "phone_battery", "trip_km", "avg_kmh", "max_kmh", "altitude"));

        companion object { fun byId(id: String?): Layout = entries.firstOrNull { it.id == id } ?: MAP_LEFT }
    }

    /** What a box can show: reading, its label on the dash, unit, decimals. */
    class Reading(val bind: String, val label: String, val unit: String, val decimals: Int = 0)
    val READINGS = listOf(
        Reading("clock", "TIME", ""), Reading("next_turn_m", "NEXT TURN", " m"), Reading("trip_km", "TRIP", " km", 1),
        Reading("avg_kmh", "AVERAGE", " km/h"), Reading("max_kmh", "TOP SPEED", " km/h"), Reading("altitude", "ALTITUDE", " m"),
        Reading("phone_battery", "PHONE", " %"), Reading("outside", "OUTSIDE", " °C"), Reading("heading", "HEADING", "°"),
        Reading("rpm", "RPM", ""), Reading("coolant", "COOLANT", " °C"), Reading("volt", "BATTERY", " V", 1),
        Reading("throttle", "THROTTLE", " %"),
    )
    fun reading(bind: String): Reading = READINGS.firstOrNull { it.bind == bind } ?: READINGS[0]

    val COLOURS = listOf("#FF9A2E", "#FF4D4D", "#FFD23F", "#3CD070", "#2FC9C9", "#4C9BFF", "#B57BFF", "#F4F6F8")

    class Spec(val layout: Layout, val boxes: List<String>, val colour: String, val logo: Boolean, val photo: Boolean) {
        /** The saved boxes, completed with the layout's own when some are missing. */
        fun box(i: Int): String = boxes.getOrNull(i)?.takeIf { b -> READINGS.any { it.bind == b } } ?: layout.boxes[i]
    }

    class Rect(val x: Float, val y: Float, val w: Float, val h: Float)
    /** [json] is dash.json; [cards] and [logo] are painted into the background picture by the caller. */
    class Result(val json: String, val cards: List<Rect>, val logo: Rect?)

    fun build(s: Spec, id: String, name: String, version: Int, background: String): Result {
        val cards = ArrayList<Rect>()
        val l = ArrayList<Map<String, Any>>()
        var logo: Rect? = null
        var next = 0
        l += mapOf("type" to "image", "src" to background, "x" to BG_X, "y" to 0, "w" to BG_W, "h" to BG_H)

        fun map(x: Int, y: Int, w: Int, h: Int) {
            l += mapOf("type" to "screen", "x" to x, "y" to y, "w" to w, "h" to h, "fit" to "contain", "color" to "#0B0E12")
        }
        fun text(t: String, x: Float, y: Float, size: Float) {
            l += mapOf("type" to "text", "text" to t, "x" to x, "y" to y, "size" to size, "font" to "archivo-semibold", "align" to "center", "color" to DIM)
        }
        fun speed(x: Float, y: Float, size: Float, room: Float, unitY: Float) {
            l += mapOf("type" to "text", "bind" to "speed", "x" to x, "y" to y, "size" to size, "font" to "archivo-black",
                "align" to "center", "color" to TEXT, "maxWidth" to room)
            text("km/h", x, unitY, 17f)
        }
        /** [n] boxes side by side, taking the next readings of the spec. */
        fun boxes(x: Float, y: Float, w: Float, h: Float, n: Int) {
            val each = (w - GAP * (n - 1)) / n
            for (i in 0 until n) {
                val bx = x + i * (each + GAP)
                val r = reading(s.box(next++))
                cards += Rect(bx, y, each, h)
                text(r.label, bx + each / 2, y + 19f, 14f)
                l += mapOf("type" to "text", "bind" to r.bind, "x" to bx + each / 2, "y" to y + h - 11f, "size" to minOf(30f, h * .5f),
                    "font" to "archivo-extrabold", "align" to "center", "color" to TEXT, "maxWidth" to each - 14f,
                    "decimals" to r.decimals, "unit" to r.unit, "unitSize" to 14)
            }
        }

        when (s.layout) {
            Layout.MAP_LEFT -> {
                map(-92, 10, 692, 306)
                if (s.logo) {
                    cards += Rect(610f, 10f, 282f, 108f); speed(751f, 82f, 92f, 262f, 106f)
                    logo = Rect(631f, 123f, 240f, 34f)
                } else { cards += Rect(610f, 10f, 282f, 146f); speed(751f, 112f, 116f, 262f, 140f) }
                boxes(610f, 164f, 282f, 56f, 1)
                boxes(610f, 227f, 282f, 56f, 2)
                l += bar("speed", 612f, 295f, 278f, 12f, s.colour)
                boxes(-92f, 328f, 984f, 78f, 4)
            }
            Layout.DIAL -> {
                map(184, 10, 708, 306)
                val cx = 40f; val cy = 142f
                l += mapOf("type" to "arc", "bind" to "speed", "min" to 0, "max" to 160, "scale" to "speed", "cx" to cx, "cy" to cy, "r" to 118,
                    "width" to 16, "start" to 140, "sweep" to 260, "color" to s.colour, "track" to TRACK, "cap" to "round")
                l += mapOf("type" to "ticks", "scale" to "speed", "cx" to cx, "cy" to cy, "r" to 90, "start" to 140, "sweep" to 260,
                    "size" to 15, "font" to "archivo-semibold", "color" to DIM, "every" to 0)
                speed(cx, cy + 21f, 72f, 122f, cy + 45f)
                if (s.logo) logo = Rect(-12f, 212f, 104f, 40f)
                boxes(-92f, 262f, 264f, 58f, 2)
                boxes(-92f, 328f, 984f, 78f, 5)
            }
            Layout.MAP_CENTRE -> {
                map(90, 18, 620, 290)
                cards += Rect(-92f, 10f, 172f, 142f); speed(-6f, 104f, 88f, 156f, 132f)
                boxes(-92f, 160f, 172f, 74f, 1)
                boxes(-92f, 242f, 172f, 74f, 1)
                if (s.logo) {
                    logo = Rect(722f, 12f, 168f, 44f)
                    for (y in listOf(66f, 141f, 216f)) boxes(720f, y, 172f, 67f, 1)
                } else for (y in listOf(10f, 102f, 194f)) boxes(720f, y, 172f, 84f, 1)
                boxes(-92f, 328f, 984f, 78f, 4)
            }
            Layout.PHOTO -> {
                cards += Rect(-92f, 170f, 262f, 146f); speed(39f, 272f, 114f, 242f, 300f)
                boxes(178f, 242f, 300f, 74f, 2)
                if (s.logo) logo = Rect(690f, 14f, 200f, 56f)
                l += bar("speed", 184f, 224f, 288f, 10f, s.colour)
                boxes(-92f, 328f, 984f, 78f, 4)
            }
        }
        val json = json(mapOf("format" to 1, "id" to id, "name" to name.take(DashPack.MAX_TEXT), "author" to "", "version" to version,
            "night" to mapOf("layers" to l)))
        return Result(json, cards, logo)
    }

    private fun bar(bind: String, x: Float, y: Float, w: Float, h: Float, colour: String) = mapOf("type" to "bar", "bind" to bind,
        "min" to 0, "max" to 160, "scale" to "speed", "x" to x, "y" to y, "w" to w, "h" to h, "color" to colour, "track" to TRACK, "radius" to h / 2)

    private fun json(v: Any): String = when (v) {
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { "${json(it.key as String)}:${json(it.value as Any)}" }
        is List<*> -> v.joinToString(",", "[", "]") { json(it as Any) }
        is String -> buildString {
            append('"')
            for (ch in v) when {
                ch == '"' || ch == '\\' -> append('\\').append(ch)
                ch < ' ' -> append(' ')
                else -> append(ch)
            }
            append('"')
        }
        else -> v.toString()
    }

    private const val GAP = 8f
    private const val TEXT = "#F4F6F8"
    private const val DIM = "#B4BFC9"
    private const val TRACK = "#66808C98"
}
