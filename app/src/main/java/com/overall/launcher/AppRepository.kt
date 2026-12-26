package com.overall.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.min

data class Category(val id: String, val name: String, val icon: String)

object Defaults {
    const val LOST = "lost" // shown as "Other"; kept as "lost" so older setups still line up

    val categories = listOf(
        Category("messages", "Messages", "forum"),
        Category("social", "Social", "groups"),
        Category("entertainment", "Entertainment", "movie"),
        Category("music", "Music", "music"),
        Category("games", "Games", "games"),
        Category("photos", "Photos", "camera"),
        Category("money", "Money", "money"),
        Category("shopping", "Shopping", "shopping_bag"),
        Category("health", "Health", "health"),
        Category("travel", "Travel", "flight"),
        Category("home", "Home", "home"),
        Category("work", "Work", "work"),
        Category("tools", "Tools", "build"),
        Category(LOST, "Other", "apps"),
    )

    /** First-version category ids and where their apps belong now. */
    val legacyIds = mapOf(
        "talk" to "messages", "play" to "games", "seek" to "travel", "relax" to "entertainment",
        "setup" to "tools", "live" to "health", "read" to "entertainment",
    )
}

class AppEntry(
    val key: String,
    /** The name the app itself uses. */
    val originalLabel: String,
    /** What Overall Launcher shows: the user's custom name if they set one, otherwise [originalLabel]. */
    var label: String,
    val packageName: String,
    val component: ComponentName,
    val user: UserHandle,
    val version: String,
    val info: LauncherActivityInfo,
    val autoCategory: String,
)

/**
 * The list of installed apps plus everything the user decided about them:
 * categories, per-app category overrides, hidden apps and launch counts.
 */
class AppRepository(private val ctx: Context) {

    private val launcherApps = ctx.getSystemService(LauncherApps::class.java)
    private val userManager = ctx.getSystemService(UserManager::class.java)
    private val sp = ctx.getSharedPreferences("apps", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    // Sized by bytes, not count: about 1/16 of what the app may use, which is plenty
    // for every icon at the launcher's size plus a few variants.
    private val iconCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceIn(8 shl 20, 48 shl 20)
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** Frees half the icon cache. Whatever goes is redrawn by the next warm-up or on first use. */
    fun trimCaches() = iconCache.trimToSize(iconCache.maxSize() / 2)

    var categories: List<Category> = loadCategories()
        private set
    private val overrides: MutableMap<String, String> = loadStringMap(KEY_OVERRIDES)
    private val hidden: MutableSet<String> = loadSet(KEY_HIDDEN)
    private val launches: MutableMap<String, Int> = loadIntMap(KEY_LAUNCHES)
    private val customLabels: MutableMap<String, String> = loadStringMap(KEY_LABELS)

    init {
        migrateCategories()
    }

    /**
     * Moves setups made with the first version's categories (Talk, Play, Seek…) onto the
     * current defaults, keeping any categories the user created and re-pointing their moves.
     */
    private fun migrateCategories() {
        if (sp.getInt(KEY_CAT_VERSION, 1) >= 2) return
        val stored = categories
        if (stored.any { it.id in Defaults.legacyIds }) {
            val oldDefaults = Defaults.legacyIds.keys + setOf("work", Defaults.LOST)
            val custom = stored.filter { it.id !in oldDefaults && Defaults.categories.none { d -> d.id == it.id } }
                .map { it.copy(icon = CategoryIcons.normalize(it.icon)) }
            categories = Defaults.categories.dropLast(1) + custom + Defaults.categories.last()
            for ((k, v) in overrides.toMap()) Defaults.legacyIds[v]?.let { overrides[k] = it }
            saveCategories()
            saveStringMap(KEY_OVERRIDES, overrides)
        } else {
            categories = stored.map { it.copy(icon = CategoryIcons.normalize(it.icon)) }
            saveCategories()
        }
        sp.edit().putInt(KEY_CAT_VERSION, 2).apply()
    }

    @Volatile
    private var apps: List<AppEntry> = emptyList()
    private var loaded = false

    // ---- listeners ----

    fun addListener(l: () -> Unit) = listeners.add(l)
    fun removeListener(l: () -> Unit) = listeners.remove(l)
    fun notifyChanged() = main.post { listeners.forEach { it() } }

    // ---- apps ----

    fun allApps(): List<AppEntry> {
        if (!loaded) synchronized(this) { if (!loaded) refresh() }
        return apps
    }

    @Synchronized
    fun refresh() {
        val list = ArrayList<AppEntry>()
        for (user in userManager.userProfiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val activities = try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                emptyList()
            }
            for (info in activities) {
                val cn = info.componentName
                val label = info.label?.toString()?.takeIf { it.isNotBlank() } ?: cn.packageName
                val version = try {
                    ctx.packageManager.getPackageInfo(cn.packageName, 0).versionName ?: ""
                } catch (e: Exception) {
                    ""
                }
                list += AppEntry(
                    key = cn.flattenToShortString() + "#" + serial,
                    originalLabel = label,
                    label = customLabels[cn.flattenToShortString() + "#" + serial] ?: label,
                    packageName = cn.packageName,
                    component = cn,
                    user = user,
                    version = version,
                    info = info,
                    autoCategory = Categorizer.categorize(info.applicationInfo, label),
                )
            }
        }
        list.sortBy { it.label.lowercase() }
        apps = list
        loaded = true
        iconCache.evictAll()
    }

    fun categoryOf(app: AppEntry): String {
        val id = overrides[app.key] ?: app.autoCategory
        return if (categories.any { it.id == id }) id else Defaults.LOST
    }

    fun categoryName(id: String) = categories.firstOrNull { it.id == id }?.name ?: id

    fun isHidden(app: AppEntry) = app.key in hidden

    fun appsIn(catId: String, sortMode: String): List<AppEntry> {
        val list = allApps().filter { !isHidden(it) && categoryOf(it) == catId }
        return if (sortMode == Prefs.SORT_LAUNCHES) {
            list.sortedWith(
                compareByDescending<AppEntry> { launches[it.key] ?: 0 }
                    .thenBy { it.label.lowercase() }
            )
        } else list
    }

    fun setCategory(app: AppEntry, catId: String) {
        if (catId == app.autoCategory) overrides.remove(app.key) else overrides[app.key] = catId
        saveStringMap(KEY_OVERRIDES, overrides)
        notifyChanged()
    }

    fun setHidden(app: AppEntry, hide: Boolean) {
        if (hide) hidden.add(app.key) else hidden.remove(app.key)
        saveSet(KEY_HIDDEN, hidden)
        notifyChanged()
    }

    /** Give an app a custom name in Overall Launcher; null or blank restores its own name. */
    fun setCustomLabel(app: AppEntry, name: String?) {
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty() || clean == app.originalLabel) customLabels.remove(app.key) else customLabels[app.key] = clean
        app.label = customLabels[app.key] ?: app.originalLabel
        apps = apps.sortedBy { it.label.lowercase() }
        saveStringMap(KEY_LABELS, customLabels)
        notifyChanged()
    }

    fun hasCustomLabel(app: AppEntry) = app.key in customLabels

    fun recordLaunch(app: AppEntry) {
        launches[app.key] = (launches[app.key] ?: 0) + 1
        saveIntMap(KEY_LAUNCHES, launches)
    }

    /** Forget every manual choice (moves and hides). Categories themselves are kept. */
    fun resetManualChoices() {
        overrides.clear()
        hidden.clear()
        saveStringMap(KEY_OVERRIDES, overrides)
        saveSet(KEY_HIDDEN, hidden)
        notifyChanged()
    }

    // ---- categories ----

    fun addCategory(name: String, icon: String): Category {
        val c = Category("c" + System.currentTimeMillis(), name, icon)
        // New categories go just above "Lost" so Lost stays at the end.
        val lostIdx = categories.indexOfFirst { it.id == Defaults.LOST }
        categories = if (lostIdx >= 0) {
            categories.toMutableList().apply { add(lostIdx, c) }
        } else categories + c
        saveCategories()
        notifyChanged()
        return c
    }

    fun updateCategory(id: String, name: String, icon: String) {
        categories = categories.map { if (it.id == id) it.copy(name = name, icon = icon) else it }
        saveCategories()
        notifyChanged()
    }

    fun deleteCategory(id: String) {
        if (id == Defaults.LOST) return
        categories = categories.filterNot { it.id == id }
        overrides.entries.removeAll { it.value == id }
        saveCategories()
        saveStringMap(KEY_OVERRIDES, overrides)
        notifyChanged()
    }

    fun moveCategory(id: String, delta: Int) {
        val list = categories.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        list.add(j, list.removeAt(i))
        categories = list
        saveCategories()
        notifyChanged()
    }

    fun resetCategories() {
        categories = Defaults.categories
        saveCategories()
        notifyChanged()
    }

    // ---- icons ----

    /**
     * App icon as a bitmap. With [themed], apps that ship a monochrome icon layer
     * (Android 13+) are drawn as a tinted glyph on a colored circle, like system themed icons.
     */
    fun icon(app: AppEntry, sizePx: Int, themed: Boolean, force: Boolean, tint: Int, themedBg: Int, circle: Boolean = false): Bitmap {
        val ck = "${app.key}|$sizePx|$themed|$force|$tint|$themedBg|$circle"
        iconCache.get(ck)?.let { return it }

        val d: Drawable = try {
            app.info.getBadgedIcon(0)
        } catch (e: Exception) {
            ctx.packageManager.defaultActivityIcon
        }
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val adaptive = d as? AdaptiveIconDrawable
        val mono = if (themed && Build.VERSION.SDK_INT >= 33) adaptive?.monochrome else null
        val half = sizePx / 2f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = themedBg }

        when {
            mono != null -> {
                c.drawCircle(half, half, half, bgPaint)
                // Adaptive layers are 1.5x the visible icon, centered.
                val inset = (sizePx * 0.25f).toInt()
                val m = mono.mutate()
                m.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
                m.setTint(tint)
                m.draw(c)
            }
            themed && force -> {
                c.drawCircle(half, half, half, bgPaint)
                val mask = themedMask(d, adaptive, sizePx)
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                }
                c.drawBitmap(mask, 0f, 0f, p)
            }
            circle -> {
                // The app's own colors, but cut to a perfect circle whatever shape the phone uses.
                val inner = render(sizePx) { ic ->
                    if (adaptive != null) {
                        val inset = (sizePx * 0.25f).toInt()
                        adaptive.background?.let { it.setBounds(-inset, -inset, sizePx + inset, sizePx + inset); it.draw(ic) }
                        adaptive.foreground?.let { it.setBounds(-inset, -inset, sizePx + inset, sizePx + inset); it.draw(ic) }
                    } else {
                        // Old-style icon: sit it on a light disc.
                        ic.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F2F2.toInt() })
                        val pad = (sizePx * 0.17f).toInt()
                        d.setBounds(pad, pad, sizePx - pad, sizePx - pad)
                        d.draw(ic)
                    }
                }
                // Opaque disc first, then the icon kept only where the disc is (smooth edges).
                c.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG))
                c.drawBitmap(inner, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                })
            }
            else -> {
                d.setBounds(0, 0, sizePx, sizePx)
                d.draw(c)
            }
        }
        iconCache.put(ck, bmp)
        return bmp
    }

    /**
     * Makes a single-color mask for an app that doesn't ship a monochrome icon.
     * Prefers the silhouette of the adaptive foreground layer (usually the logo itself);
     * if that layer fills most of the icon, or the icon isn't adaptive, falls back to
     * picking out the parts that contrast with the icon's average brightness.
     */
    private fun themedMask(full: Drawable, adaptive: AdaptiveIconDrawable?, size: Int): Bitmap {
        val fg = adaptive?.foreground
        if (fg != null) {
            val layer = render(size) { c ->
                val inset = (size * 0.25f).toInt()
                fg.setBounds(-inset, -inset, size + inset, size + inset)
                fg.draw(c)
            }
            val px = pixels(layer)
            var covered = 0
            for (p in px) if ((p ushr 24) > 128) covered++
            // Only use the silhouette if the logo leaves real gaps (not a full-bleed layer).
            if (covered < px.size * 0.55f) {
                for (i in px.indices) px[i] = (px[i] ushr 24) shl 24
                layer.setPixels(px, 0, size, 0, 0, size, size)
                return shrink(layer, size, 0.86f)
            }
        }

        // Contrast mask from the full icon.
        val img = render(size) { c ->
            val inset = if (adaptive != null) (size * 0.25f).toInt() else 0
            if (adaptive != null) {
                adaptive.background?.let { it.setBounds(-inset, -inset, size + inset, size + inset); it.draw(c) }
                adaptive.foreground?.let { it.setBounds(-inset, -inset, size + inset, size + inset); it.draw(c) }
            } else {
                full.setBounds(0, 0, size, size)
                full.draw(c)
            }
        }
        val px = pixels(img)
        var sum = 0.0
        var n = 0
        for (p in px) if ((p ushr 24) > 128) {
            sum += luminance(p); n++
        }
        val avg = if (n > 0) sum / n else 0.5
        for (i in px.indices) {
            val p = px[i]
            val a = (p ushr 24) / 255.0
            val v = (a * min(1.0, abs(luminance(p) - avg) * 3.0) * 255).toInt()
            px[i] = v shl 24
        }
        img.setPixels(px, 0, size, 0, 0, size, size)
        return shrink(img, size, 0.7f)
    }

    private inline fun render(size: Int, draw: (Canvas) -> Unit): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(b))
        return b
    }

    private fun pixels(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px
    }

    private fun luminance(p: Int): Double {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    }

    /** Scales a mask down around its center so the glyph sits inside the circle. */
    private fun shrink(src: Bitmap, size: Int, factor: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val m = size * (1f - factor) / 2f
        Canvas(out).drawBitmap(
            src, null, android.graphics.RectF(m, m, size - m, size - m),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        return out
    }

    // ---- backup ----

    fun exportJson(): JSONObject = JSONObject()
        .put("categories", categoriesToJson(categories))
        .put(KEY_OVERRIDES, JSONObject(overrides as Map<*, *>))
        .put(KEY_HIDDEN, JSONArray(hidden.toList()))
        .put(KEY_LAUNCHES, JSONObject(launches as Map<*, *>))
        .put(KEY_LABELS, JSONObject(customLabels as Map<*, *>))

    fun importJson(o: JSONObject) {
        o.optJSONArray("categories")?.let { categories = categoriesFromJson(it) }
        overrides.clear()
        o.optJSONObject(KEY_OVERRIDES)?.let { j -> j.keys().forEach { overrides[it] = j.getString(it) } }
        hidden.clear()
        o.optJSONArray(KEY_HIDDEN)?.let { a -> for (i in 0 until a.length()) hidden.add(a.getString(i)) }
        launches.clear()
        o.optJSONObject(KEY_LAUNCHES)?.let { j -> j.keys().forEach { launches[it] = j.getInt(it) } }
        customLabels.clear()
        o.optJSONObject(KEY_LABELS)?.let { j -> j.keys().forEach { customLabels[it] = j.getString(it) } }
        saveStringMap(KEY_LABELS, customLabels)
        refresh()
        if (categories.none { it.id == Defaults.LOST }) categories = categories + Defaults.categories.last()
        saveCategories()
        saveStringMap(KEY_OVERRIDES, overrides)
        saveSet(KEY_HIDDEN, hidden)
        saveIntMap(KEY_LAUNCHES, launches)
        notifyChanged()
    }

    // ---- persistence ----

    private fun loadCategories(): List<Category> {
        val raw = sp.getString(KEY_CATEGORIES, null) ?: return Defaults.categories
        return try {
            categoriesFromJson(JSONArray(raw)).ifEmpty { Defaults.categories }
        } catch (e: Exception) {
            Defaults.categories
        }
    }

    private fun saveCategories() {
        sp.edit().putString(KEY_CATEGORIES, categoriesToJson(categories).toString()).apply()
    }

    private fun categoriesToJson(list: List<Category>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon)) }
    }

    private fun categoriesFromJson(a: JSONArray): List<Category> = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Category(o.getString("id"), o.getString("name"), o.optString("icon", "star"))
    }

    private fun loadStringMap(key: String): MutableMap<String, String> {
        val m = HashMap<String, String>()
        try {
            val o = JSONObject(sp.getString(key, "{}") ?: "{}")
            o.keys().forEach { m[it] = o.getString(it) }
        } catch (e: Exception) {
        }
        return m
    }

    private fun loadIntMap(key: String): MutableMap<String, Int> {
        val m = HashMap<String, Int>()
        try {
            val o = JSONObject(sp.getString(key, "{}") ?: "{}")
            o.keys().forEach { m[it] = o.getInt(it) }
        } catch (e: Exception) {
        }
        return m
    }

    private fun loadSet(key: String): MutableSet<String> {
        val s = HashSet<String>()
        try {
            val a = JSONArray(sp.getString(key, "[]") ?: "[]")
            for (i in 0 until a.length()) s.add(a.getString(i))
        } catch (e: Exception) {
        }
        return s
    }

    private fun saveStringMap(key: String, m: Map<String, String>) =
        sp.edit().putString(key, JSONObject(m as Map<*, *>).toString()).apply()

    private fun saveIntMap(key: String, m: Map<String, Int>) =
        sp.edit().putString(key, JSONObject(m as Map<*, *>).toString()).apply()

    private fun saveSet(key: String, s: Set<String>) =
        sp.edit().putString(key, JSONArray(s.toList()).toString()).apply()

    companion object {
        private const val KEY_CATEGORIES = "categories"
        private const val KEY_OVERRIDES = "overrides"
        private const val KEY_HIDDEN = "hidden"
        private const val KEY_LAUNCHES = "launches"
        private const val KEY_LABELS = "labels"
        private const val KEY_CAT_VERSION = "categories_version"
    }
}
