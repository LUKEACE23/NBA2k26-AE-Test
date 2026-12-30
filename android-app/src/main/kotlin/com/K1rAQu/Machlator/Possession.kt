package com.K1rAQu.Machlator

/**
 * NBA 2K26 Arcade Edition: the scoreboard has a red triangle under the score of the team with the ball.
 * No Android here, so a PC test can run it on screenshots.
 */
object Possession {
    enum class Side { LEFT, RIGHT }

    /** True while the player's team defends: the skin then shows its def_ pictures. */
    @Volatile var defense = false

    // Places in the 16:9 picture: from its middle and from its top, both in picture heights' or widths' fractions.
    private const val FROM_MIDDLE = 0.0635f // of the width
    private const val FROM_TOP = 0.0778f    // of the height

    /**
     * The side the player takes on the Quick Game team screen, or null on any other picture: the orange READY
     * diamond in the middle, and "P1" with its pad icon (white) under AWAY or under HOME.
     */
    fun team(width: Int, height: Int, pixel: (Int, Int) -> Int): Side? {
        val picW = minOf(width.toFloat(), height * 16f / 9f)
        val picH = picW * 9f / 16f
        val left = (width - picW) / 2f
        val top = (height - picH) / 2f
        // The share of a box's pixels that match; the box is in pixels of a 1920 x 1080 picture.
        fun share(x0: Int, y0: Int, x1: Int, y1: Int, match: (Int, Int, Int) -> Boolean): Float {
            var hits = 0
            var all = 0
            for (y in (top + picH * y0 / 1080f).toInt() until (top + picH * y1 / 1080f).toInt()) {
                for (x in (left + picW * x0 / 1920f).toInt() until (left + picW * x1 / 1920f).toInt()) {
                    val c = pixel(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1))
                    all++
                    if (match(c shr 16 and 255, c shr 8 and 255, c and 255)) hits++
                }
            }
            return if (all == 0) 0f else hits.toFloat() / all
        }
        val orange = { r: Int, g: Int, b: Int -> r > 200 && g in 111..214 && b < 110 }
        if (share(910, 850, 1010, 885, orange) < 0.8f || share(910, 950, 935, 975, orange) < 0.6f) return null
        val white = { r: Int, g: Int, b: Int -> r > 190 && g > 190 && b > 190 }
        // A lit wooden floor is orange too, so more of this screen has to be there: the black letters of READY,
        // the white VS diamond, and the chosen side's button in its colour (AWAY red, HOME blue).
        val dark = { r: Int, g: Int, b: Int -> r < 80 && g < 80 && b < 80 }
        if (share(895, 895, 1025, 940, dark) < 0.1f || share(945, 305, 975, 365, white) < 0.4f) return null
        val awayLit = share(600, 880, 620, 955, { r, g, b -> r > 190 && g < 150 && b < 150 }) >= 0.5f
        val homeLit = share(1300, 880, 1320, 955, { r, g, b -> b > 190 && r < 170 }) >= 0.5f
        val away = share(515, 976, 607, 1004, white)
        val home = share(1315, 976, 1407, 1004, white)
        return when {
            awayLit && !homeLit && away in 0.15f..0.5f && home < 0.05f -> Side.LEFT
            homeLit && !awayLit && home in 0.15f..0.5f && away < 0.05f -> Side.RIGHT
            else -> null
        }
    }

    /** The side whose triangle shows in a frame of [width] x [height], or null (menus, replays). */
    fun read(width: Int, height: Int, pixel: (Int, Int) -> Int): Side? {
        val picW = minOf(width.toFloat(), height * 16f / 9f)
        val picH = picW * 9f / 16f
        val y = (height - picH) / 2f + picH * FROM_TOP
        fun red(dx: Float): Boolean {
            val x = width / 2f + picW * dx
            var hits = 0
            for ((ox, oy) in listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val c = pixel((x.toInt() + ox).coerceIn(0, width - 1), (y.toInt() + oy).coerceIn(0, height - 1))
                if ((c shr 16 and 255) > 170 && (c shr 8 and 255) < 100 && (c and 255) < 110) hits++
            }
            return hits >= 3
        }
        val left = red(-FROM_MIDDLE)
        val right = red(FROM_MIDDLE)
        return if (left == right) null else if (left) Side.LEFT else Side.RIGHT
    }
}
