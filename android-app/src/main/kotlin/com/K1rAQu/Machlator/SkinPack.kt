package com.K1rAQu.Machlator

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * A skin pack (.mskin, .pnc or .zip): a ZIP of PNG pictures named after the control they are for.
 * No Android here, so tests/test_controls runs it on a PC.
 */
object SkinPack {
    private const val MAX_PICTURE = 8 shl 20
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

    private val SLOTS: Set<String> = buildSet {
        for (button in listOf("a", "b", "x", "y", "l", "r", "zl", "zr", "l3", "r3", "plus", "minus")) {
            add(button)
            add(button + "_pressed")
            add("def_" + button)
            add("def_" + button + "_pressed")
        }
        add("dpad")
        for (stick in listOf("stick_l", "stick_r")) {
            add(stick + "_base")
            add(stick + "_knob")
            add(stick + "_knob_pressed")
        }
    }

    /** The picture's name for a pad button. Packs name places as a Nintendo pad does: "a" is right, "b" is bottom. */
    fun slot(code: Int): String? = when (code) {
        PadButtons.A -> "b"
        PadButtons.B -> "a"
        PadButtons.X -> "y"
        PadButtons.Y -> "x"
        PadButtons.LB -> "l"
        PadButtons.RB -> "r"
        PadButtons.LT -> "zl"
        PadButtons.RT -> "zr"
        PadButtons.L3 -> "l3"
        PadButtons.R3 -> "r3"
        PadButtons.MENU -> "plus"
        PadButtons.OPTIONS -> "minus"
        else -> null
    }

    /** Writes the known pictures of [input] into [dir] and returns how many there are. */
    fun unpack(input: InputStream, dir: File): Int {
        val written = HashSet<String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // Only known names are written, so an entry cannot choose its own path.
                val name = entry.name.substringAfterLast('/').lowercase()
                if (!name.endsWith(".png") || name.removeSuffix(".png") !in SLOTS) continue
                val bytes = read(zip) ?: continue
                if (bytes.size < PNG.size || !bytes.copyOf(PNG.size).contentEquals(PNG)) continue
                File(dir, name).writeBytes(bytes)
                written.add(name)
            }
        }
        return written.size
    }

    /** The current entry's bytes, or null when it is larger than a button picture may be. */
    private fun read(zip: ZipInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(65536)
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > MAX_PICTURE) return null
            out.write(buffer, 0, n)
        }
    }
}
