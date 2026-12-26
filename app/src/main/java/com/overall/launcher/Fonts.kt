package com.overall.launcher

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Built-in font families plus any .ttf/.otf files the user has imported.
 * Imported fonts are stored as "file:<name>" and live in the app's private storage.
 * Google Sans Flex ships inside the app (SIL Open Font License 1.1) and is the default.
 */
object Fonts {

    const val GOOGLE_SANS = "google-sans"
    private const val GOOGLE_SANS_ASSET = "fonts/GoogleSansFlex.ttf"

    val builtIn = listOf(
        GOOGLE_SANS to "Google Sans (default)",
        "sans-serif" to "System sans",
        "sans-serif-condensed" to "Condensed",
        "serif" to "Serif",
        "monospace" to "Monospace",
        "serif-monospace" to "Typewriter",
        "casual" to "Casual",
        "cursive" to "Cursive",
        "sans-serif-smallcaps" to "Small caps",
    )

    private const val PREFIX = "file:"
    private val cache = HashMap<String, Typeface>()

    private fun dir(ctx: Context) = File(ctx.filesDir, "fonts").apply { mkdirs() }

    /** Every choice to offer: built-ins first, then imported files. */
    fun all(ctx: Context): List<Pair<String, String>> =
        builtIn + (dir(ctx).listFiles()?.sortedBy { it.name.lowercase() }?.map {
            (PREFIX + it.name) to it.nameWithoutExtension
        } ?: emptyList())

    fun typeface(ctx: Context, key: String): Typeface {
        if (key == GOOGLE_SANS) return googleSans(ctx, 400)
        if (!key.startsWith(PREFIX)) return Typeface.create(key, Typeface.NORMAL)
        return cache.getOrPut(key) {
            try {
                Typeface.createFromFile(File(dir(ctx), key.removePrefix(PREFIX)))
            } catch (e: Exception) {
                Typeface.DEFAULT
            }
        }
    }

    /**
     * The font at a given weight. Google Sans Flex is a variable font, so its weight axis is
     * set exactly (no faked bold); other fonts use Android's closest weight.
     */
    fun typeface(ctx: Context, key: String, weight: Int): Typeface {
        val w = weight.coerceIn(1, 1000)
        if (key == GOOGLE_SANS) return googleSans(ctx, w)
        return Typeface.create(typeface(ctx, key), w, false)
    }

    private fun googleSans(ctx: Context, weight: Int): Typeface {
        val w = weight.coerceIn(100, 1000)
        return cache.getOrPut("$GOOGLE_SANS@$w") {
            try {
                // The copy bundled in the app; failing that, a Google Sans file the user imported.
                val builder = try {
                    ctx.assets.open(GOOGLE_SANS_ASSET).close()
                    Font.Builder(ctx.assets, GOOGLE_SANS_ASSET)
                } catch (e: Exception) {
                    val imported = dir(ctx).listFiles()?.firstOrNull { isGoogleSansName(it.name) }
                        ?: throw e
                    Font.Builder(imported)
                }
                val font = builder
                    .setFontVariationSettings("'wght' $w")
                    .setWeight(w)
                    .build()
                Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build())
                    .setSystemFallback("sans-serif")
                    .build()
            } catch (e: Exception) {
                Typeface.create(Typeface.SANS_SERIF, w, false)
            }
        }
    }

    /**
     * One-time switch for people who imported Google Sans themselves before it was built in:
     * point their choices at the built-in copy.
     */
    fun adoptBuiltInGoogleSans(prefs: Prefs) {
        fun isGoogleSans(key: String) = key.startsWith(PREFIX) && isGoogleSansName(key)
        if (isGoogleSans(prefs.fontFamily)) prefs.fontFamily = GOOGLE_SANS
        if (isGoogleSans(prefs.titleFont)) prefs.titleFont = GOOGLE_SANS
    }

    private fun isGoogleSansName(name: String) =
        name.lowercase().replace(Regex("[^a-z]"), "").contains("googlesans")

    /** Copies a font file the user picked into app storage. Returns its key, or null if it isn't a usable font. */
    fun import(ctx: Context, uri: Uri): String? {
        var name = "font.ttf"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0) ?: name
        }
        name = name.replace(Regex("[^A-Za-z0-9 ._-]"), "_")
        if (!name.endsWith(".ttf", true) && !name.endsWith(".otf", true)) name += ".ttf"
        val out = File(dir(ctx), name)
        ctx.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
            ?: return null
        return try {
            val tf = Typeface.createFromFile(out)
            if (tf == Typeface.DEFAULT) throw IllegalArgumentException()
            cache.remove(PREFIX + name)
            PREFIX + name
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    fun remove(ctx: Context, key: String) {
        if (!key.startsWith(PREFIX)) return
        File(dir(ctx), key.removePrefix(PREFIX)).delete()
        cache.remove(key)
    }
}
