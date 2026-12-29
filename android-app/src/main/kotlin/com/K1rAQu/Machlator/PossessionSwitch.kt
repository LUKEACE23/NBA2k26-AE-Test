package com.K1rAQu.Machlator

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView

/**
 * Switches the skin between offense and defense by reading the game's picture. The player's side is read from the
 * team screen and kept; until then it is home (the scoreboard's right). Only started when the skin has def_ pictures.
 */
class PossessionSwitch(private val game: SurfaceView, private val changed: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var frame: Bitmap? = null
    private val prefs = game.context.getSharedPreferences("possession", Context.MODE_PRIVATE)
    private var mine = if (prefs.getBoolean("away", false)) Possession.Side.LEFT else Possession.Side.RIGHT

    private val tick = object : Runnable {
        override fun run() {
            if (!game.isAttachedToWindow) return
            if (game.holder.surface.isValid && game.isShown) copy() else again()
        }
    }

    init {
        Possession.defense = false
        handler.postDelayed(tick, 1000)
    }

    private fun again() {
        handler.postDelayed(tick, 400)
    }

    private fun copy() {
        val surface = game.holder.surfaceFrame
        if (surface.width() <= 0 || surface.height() <= 0) {
            again()
            return
        }
        // A smaller copy of the game's own surface: the buttons over it are not in it.
        val w = 960
        val h = (w * surface.height() / surface.width()).coerceAtLeast(1)
        val bitmap = frame?.takeIf { it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { frame = it }
        val asked = runCatching {
            PixelCopy.request(game, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) {
                    val pixel = { x: Int, y: Int -> bitmap.getPixel(x, y) }
                    val team = Possession.team(w, h, pixel)
                    if (team != null && team != mine) {
                        mine = team
                        prefs.edit().putBoolean("away", team == Possession.Side.LEFT).apply()
                    }
                    // On the team screen no game runs: show the offense set.
                    val side = if (team != null) mine else Possession.read(w, h, pixel)
                    val defense = side != mine
                    if (side != null && defense != Possession.defense) {
                        Possession.defense = defense
                        changed()
                    }
                }
                again()
            }, handler)
        }.isSuccess
        if (!asked) again()
    }
}
