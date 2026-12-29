package com.K1rAQu.Machlator

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.InputStream

/** The imported skin of the on-screen gamepad: its folder and its decoded pictures. */
object Skin {
    private const val MAX_SIDE = 1024

    @Volatile private var images: Map<String, Bitmap> = emptyMap()

    val isLoaded: Boolean get() = images.isNotEmpty()

    private fun dir(ctx: Context) = File(ctx.filesDir, "skin")

    val hasDefense: Boolean get() = images.keys.any { it.startsWith("def_") }

    /** The picture of [slot]; on defense its def_ picture, where the pack has one. */
    fun get(slot: String): Bitmap? {
        if (Possession.defense) {
            images["def_" + slot]?.let { return it }
            // A def_ button without a pressed picture keeps its own look, not the offense one.
            if (slot.endsWith("_pressed") && "def_" + slot.removeSuffix("_pressed") in images) return null
        }
        return images[slot]
    }

    fun load(ctx: Context) {
        images = dir(ctx).listFiles().orEmpty().mapNotNull { file ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth !in 1..MAX_SIDE || bounds.outHeight !in 1..MAX_SIDE) null
            else BitmapFactory.decodeFile(file.path)?.let { file.nameWithoutExtension to it }
        }.toMap()
    }

    /** Replaces the skin with the pack in [input]. Returns how many pictures it has; 0 keeps the old skin. */
    fun install(ctx: Context, input: InputStream): Int {
        val staging = File(ctx.filesDir, "skin.new")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            val count = SkinPack.unpack(input, staging)
            if (count == 0) return 0
            dir(ctx).deleteRecursively()
            val moved = staging.renameTo(dir(ctx))
            load(ctx)
            return if (moved) count else 0
        } finally {
            staging.deleteRecursively()
        }
    }

    fun remove(ctx: Context) {
        dir(ctx).deleteRecursively()
        images = emptyMap()
    }
}
