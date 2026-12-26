package com.overall.launcher

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/**
 * Category icons, using Google's Material Symbols (rounded style, Apache 2.0 licensed).
 * Each icon is turned into a plain android.graphics.Path once, so the launcher can draw
 * it on its own Canvas in whatever color and size it likes.
 */
object CategoryIcons {

    private val icons: Map<String, ImageVector> = linkedMapOf(
        "forum" to Icons.Rounded.Forum,
        "call" to Icons.Rounded.Call,
        "mail" to Icons.Rounded.Mail,
        "groups" to Icons.Rounded.Groups,
        "movie" to Icons.Rounded.Movie,
        "tv" to Icons.Rounded.Tv,
        "music" to Icons.Rounded.MusicNote,
        "headphones" to Icons.Rounded.Headphones,
        "games" to Icons.Rounded.SportsEsports,
        "camera" to Icons.Rounded.PhotoCamera,
        "palette" to Icons.Rounded.Palette,
        "money" to Icons.Rounded.AttachMoney,
        "payments" to Icons.Rounded.Payments,
        "bank" to Icons.Rounded.AccountBalance,
        "savings" to Icons.Rounded.Savings,
        "shopping_bag" to Icons.Rounded.ShoppingBag,
        "cart" to Icons.Rounded.ShoppingCart,
        "food" to Icons.Rounded.Restaurant,
        "health" to Icons.Rounded.Favorite,
        "fitness" to Icons.Rounded.FitnessCenter,
        "spa" to Icons.Rounded.Spa,
        "flight" to Icons.Rounded.Flight,
        "map" to Icons.Rounded.Map,
        "explore" to Icons.Rounded.Explore,
        "car" to Icons.Rounded.DirectionsCar,
        "home" to Icons.Rounded.Home,
        "lightbulb" to Icons.Rounded.Lightbulb,
        "work" to Icons.Rounded.Work,
        "school" to Icons.Rounded.School,
        "build" to Icons.Rounded.Build,
        "settings" to Icons.Rounded.Settings,
        "book" to Icons.Rounded.AutoStories,
        "news" to Icons.Rounded.Newspaper,
        "globe" to Icons.Rounded.Public,
        "cloud" to Icons.Rounded.Cloud,
        "code" to Icons.Rounded.Code,
        "science" to Icons.Rounded.Science,
        "brush" to Icons.Rounded.Brush,
        "bolt" to Icons.Rounded.Bolt,
        "star" to Icons.Rounded.Star,
        "pets" to Icons.Rounded.Pets,
        "folder" to Icons.Rounded.Folder,
        "apps" to Icons.Rounded.Apps,
        HIDE to Icons.Rounded.VisibilityOff,
        CANCEL to Icons.Rounded.Close,
    )

    /** Icon keys from the first version's hand-drawn set, mapped to their closest replacement. */
    private val legacy = mapOf(
        "chat" to "forum", "game" to "games", "briefcase" to "work", "compass" to "explore",
        "gear" to "settings", "leaf" to "spa", "question" to "apps", "people" to "groups",
        "play_circle" to "movie", "pen" to "brush", "heart" to "health", "eye_off" to HIDE,
    )

    const val HIDE = "hide"
    const val CANCEL = "cancel"

    /** Keys shown in the icon picker. */
    val pickable: List<String> get() = icons.keys.filter { it != HIDE && it != CANCEL }

    fun normalize(key: String): String = legacy[key] ?: key.takeIf { it in icons } ?: "apps"

    private class Glyph(val path: Path, val viewport: Float)

    private val cache = HashMap<String, Glyph>()
    private var evenOdd = false

    private fun glyph(key: String): Glyph = cache.getOrPut(normalize(key)) {
        val v = icons.getValue(normalize(key))
        val out = Path()
        collect(v.root, out)
        if (evenOdd) out.fillType = Path.FillType.EVEN_ODD
        evenOdd = false
        Glyph(out, v.viewportWidth)
    }

    private fun collect(node: VectorNode, out: Path) {
        when (node) {
            is VectorGroup -> node.forEach { collect(it, out) }
            is VectorPath -> {
                val p = node.pathData.toPath().asAndroidPath()
                if (node.pathFillType == PathFillType.EvenOdd) evenOdd = true
                out.addPath(p)
            }
        }
    }

    /** Draws icon [key] centered at (cx, cy), [size] pixels across, filled with [paint]'s color. */
    fun draw(c: Canvas, key: String, cx: Float, cy: Float, size: Float, paint: Paint) {
        val g = glyph(key)
        val scale = size / g.viewport
        val oldStyle = paint.style
        val shadowR = paint.shadowLayerRadius
        val dx = paint.shadowLayerDx
        val dy = paint.shadowLayerDy
        val sc = paint.shadowLayerColor
        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(scale, scale)
        if (shadowR > 0f) paint.setShadowLayer(shadowR / scale, dx / scale, dy / scale, sc)
        paint.style = Paint.Style.FILL
        c.drawPath(g.path, paint)
        c.restore()
        paint.style = oldStyle
        if (shadowR > 0f) paint.setShadowLayer(shadowR, dx, dy, sc)
    }
}
