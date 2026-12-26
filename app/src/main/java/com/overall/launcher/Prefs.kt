package com.overall.launcher

import android.content.Context
import android.content.SharedPreferences
import android.view.WindowManager
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Where the edge trigger strips sit. top/bottom are fractions of the screen height (0..1). */
data class Hotspot(
    val leftOn: Boolean,
    val rightOn: Boolean,
    val top: Float,
    val bottom: Float,
    val widthDp: Int,
)

/** One physical screen: key like "s1080x2520", its smallest width in dp, and its pixel area. */
data class Screen(val key: String, val smallestDp: Int, val areaPx: Long)

/** All user settings, backed by one SharedPreferences file. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // General
    var enabled by bool("enabled", true)
    var startOnBoot by bool("start_on_boot", true)
    var notifyNewApps by bool("notify_new_apps", true)

    // Behavior
    var haptics by bool("haptics", true)
    var snap by bool("snap", true)
    var longPressEdit by bool("long_press_edit", true)
    var sortMode by string("sort_mode", SORT_ALPHA)
    var delayMs by int("delay_ms", 0)
    var orientation by int("orientation", ORIENT_BOTH)

    // Look
    var iconSizeDp by int("icon_size_dp", 52)
    var titleSizeSp by int("title_size_sp", 56)
    var fontFamily by string("font_family", Fonts.GOOGLE_SANS)
    var accentColor by int("accent_color", 0) // 0 = follow system (Material You)
    var textColor by int("text_color", 0xFFFFFFFF.toInt())
    var dimColor by int("dim_color", 0xFF000000.toInt())
    var dimPercent by int("dim_percent", 50)
    var blurDp by int("blur_dp", 24)
    var glassPanels by bool("glass_panels", true)
    var shadows by bool("shadows", true)
    var themedIcons by bool("themed_icons", false)
    var forceThemed by bool("force_themed", true) // re-theme apps that don't ship a monochrome icon
    var iconShape by string("icon_shape", SHAPE_ORIGINAL)
    var titleFont by string("title_font", Fonts.GOOGLE_SANS)
    var titleWeight by int("title_weight", 500)
    var bubbleSizeDp by int("bubble_size_dp", 30)     // radius of the category bubbles
    var gridColumns by int("grid_columns", 0)          // 0 = as many as fit
    var edgeHint by bool("edge_hint", false)           // faint marker showing where the strip is
    var layoutStyle by string("layout_style", LAYOUT_ARC)
    var arcMaxPerRow by int("arc_max_per_row", 0)       // 0 = as many as fit
    var stickySelect by bool("sticky_select", true)
    var arcCurvePct by int("arc_curve_pct", 50)         // 0 = gentlest curve, 100 = near half circle
    var catSpacingPct by int("cat_spacing_pct", 260)    // gap between category centers, % of bubble radius
    var animations by bool("animations", true)          // every animation: fly-in/out, app fan-out, selection bounce
    var nameFollowsThumb by bool("name_follows_thumb", true) // app name floats above the thumb (off: sits above the icon)
    var onboarded by bool("onboarded", false)
    var navArc by bool("nav_arc", false)                // Back / Home / Recents arc (needs the accessibility service)
    /** Nav arc buttons from top to bottom, e.g. "recents,back,home". The middle one sits straight in from the edge. */
    var navOrder by string("nav_order", "recents,back,home")
    var navGapDp by int("nav_gap_dp", 24)               // space between the nav arc and the category bubbles
    var edgeOffsetDp by int("edge_offset_dp", 0)        // move the categories in from the edge (+) or out (-)
    var titleCorner by string("title_corner", CORNER_TOP)
    var overlayMode by string("overlay_mode", MODE_STANDARD)
    var appNameWeight by int("app_name_weight", 400)
    var hintOpacity by int("hint_opacity", 40)
    var advanced by bool("advanced_settings", false)  // show every option in the settings app

    // Shown while the hotspot screen is open, so you can see the strips.
    var showHotspots by bool("show_hotspots", false)

    /**
     * Hotspots for one physical screen (see [screenKey]). A screen that hasn't been set up
     * yet starts from the older phone/large-screen set, so existing setups carry over.
     */
    fun hotspot(screen: Screen): Hotspot {
        val p = if (sp.contains("hs_${screen.key}_top")) screen.key else profileFor(screen.smallestDp)
        return Hotspot(
            leftOn = sp.getBoolean("hs_${p}_left", false),
            rightOn = sp.getBoolean("hs_${p}_right", true),
            top = sp.getFloat("hs_${p}_top", 0.40f),
            bottom = sp.getFloat("hs_${p}_bottom", 0.62f),
            widthDp = sp.getInt("hs_${p}_width", 18),
        )
    }

    fun setHotspot(screen: Screen, h: Hotspot) = setHotspot(screen.key, h)

    /** Remembers every screen the launcher has run on, so settings can name them and copy between them. */
    fun noteScreen(screen: Screen) {
        val all = sp.getStringSet("screens_seen", emptySet())!!
        if (all.none { it.startsWith(screen.key + "|") }) {
            sp.edit().putStringSet("screens_seen", all + "${screen.key}|${screen.smallestDp}|${screen.areaPx}").apply()
        }
    }

    fun knownScreens(): List<Screen> =
        sp.getStringSet("screens_seen", emptySet())!!.mapNotNull {
            val parts = it.split("|")
            if (parts.size == 3) Screen(parts[0], parts[1].toIntOrNull() ?: 0, parts[2].toLongOrNull() ?: 0L) else null
        }

    private fun setHotspot(profile: String, h: Hotspot) {
        sp.edit()
            .putBoolean("hs_${profile}_left", h.leftOn)
            .putBoolean("hs_${profile}_right", h.rightOn)
            .putFloat("hs_${profile}_top", h.top)
            .putFloat("hs_${profile}_bottom", h.bottom)
            .putInt("hs_${profile}_width", h.widthDp)
            .apply()
    }

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            sp.edit().putBoolean(key, value).apply()
        }
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            sp.edit().putInt(key, value).apply()
        }
    }

    private fun string(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            sp.edit().putString(key, value).apply()
        }
    }

    companion object {
        const val FILE = "settings"
        const val CORNER_TOP = "top"
        const val CORNER_BOTTOM = "bottom"
        const val MODE_STANDARD = "standard"          // "display over other apps"
        const val MODE_ACCESSIBILITY = "accessibility" // accessibility overlay, no system notice
        const val SHAPE_ORIGINAL = "original"
        const val SHAPE_CIRCLE = "circle"
        const val LAYOUT_ARC = "arc"
        const val LAYOUT_CLASSIC = "classic"
        const val SORT_ALPHA = "alpha"
        const val SORT_LAUNCHES = "launches"
        const val ORIENT_BOTH = 0
        const val ORIENT_PORTRAIT = 1
        const val ORIENT_LANDSCAPE = 2
        const val PROFILE_COMPACT = "compact"
        const val PROFILE_LARGE = "large"

        /** The older two-way split, used only as a starting point for a screen not set up yet. */
        fun profileFor(smallestWidthDp: Int) =
            if (smallestWidthDp >= 600) PROFILE_LARGE else PROFILE_COMPACT

        /**
         * Which physical screen [ctx] is on, by its full pixel size (portrait-normalized, so
         * rotating doesn't count as another screen). A foldable's cover and inner screens
         * always differ, whatever their display-size setting.
         */
        fun screenOf(ctx: Context): Screen {
            val b = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            val short = minOf(b.width(), b.height())
            val long = maxOf(b.width(), b.height())
            return Screen("s${short}x$long", ctx.resources.configuration.smallestScreenWidthDp, short.toLong() * long)
        }
    }
}
