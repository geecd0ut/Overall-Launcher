package com.overall.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The edge strip and, once touched, the launcher itself.
 *
 * Two layouts:
 *  - Arc (default): categories on an arc around the point where your thumb came in,
 *    the chosen category's apps on wider arcs outside it. Optionally a small arc of
 *    Back / Home / Recents buttons sits between the edge and the categories.
 *  - Classic: the original column of categories down the edge with an icon grid beside it.
 *
 * All layout is in screen coordinates (MotionEvent.rawX/rawY); onDraw translates the canvas
 * by the window's on-screen position, so it doesn't matter whether the window is currently
 * the thin strip or full screen.
 */
@SuppressLint("ViewConstructor")
class LauncherView(context: Context, val side: Side, private val host: Host) : View(context) {

    enum class Side { LEFT, RIGHT }
    enum class Nav { BACK, HOME, RECENTS }

    interface Host {
        fun screenBounds(): Rect
        fun expand(v: LauncherView)
        fun collapse(v: LauncherView)
        fun launch(entry: AppEntry)
        fun navAvailable(): Boolean
        fun navAction(action: Nav)
    }

    private enum class State { IDLE, WAITING, OPEN, CLOSING }
    private enum class Kind { CATEGORY, HIDE, CANCEL }

    /** A bubble on the category bar/arc. HIDE and CANCEL only appear while moving an app. */
    private class Bubble(val kind: Kind, val cat: Category?, val cx: Float, val cy: Float, val angle: Float = 0f)

    private class NavItem(val nav: Nav, val cx: Float, val cy: Float, val angle: Float)

    private val prefs = context.app.prefs
    private val repo = context.app.repo
    private val density = resources.displayMetrics.density
    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    private val handler = Handler(Looper.getMainLooper())

    private var state = State.IDLE
    val isOpen get() = state != State.IDLE

    // ---- style snapshot (refreshed by reloadStyle) ----
    private var accent = 0
    private var textColor = Color.WHITE
    private var dimColor = 0
    private var shadowsOn = true
    private var glassOn = true
    private var themedOn = false
    private var forceThemedOn = true
    private var circleOn = false
    private var maxPerArc = 0
    private var stickyOn = true
    private var hintAlpha = 0.4f
    private var snapOn = true
    private var hapticsOn = true
    private var nameFollows = false
    private var showStrip = false
    private var hintOn = false
    private var arcMode = true
    private var animOn = true
    private var navOn = false
    private var titleAtTop = true
    private var edgeOffset = 0f
    private var iconPx = 0
    private var titlePx = 0f

    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val navPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = 0x80000000.toInt() }
    private val navPath = Path()

    companion object {
        /** Parses the saved top-to-bottom order, falling back to Recents, Back, Home. */
        fun navOrderOf(saved: String): List<Nav> {
            val parsed = saved.split(",").mapNotNull { n -> Nav.entries.firstOrNull { it.name.equals(n.trim(), true) } }.distinct()
            return if (parsed.size == Nav.entries.size) parsed else listOf(Nav.RECENTS, Nav.BACK, Nav.HOME)
        }

        private val warmer = Executors.newSingleThreadExecutor { r ->
            Thread(r, "overall-icons").apply { priority = Thread.MIN_PRIORITY + 1 }
        }
        private val warmGen = AtomicInteger()
        // Shared by every strip window (they're replaced often), keyed weakly by icon bitmap.
        private val shadowCache: MutableMap<Bitmap, Pair<Bitmap, IntArray>> =
            Collections.synchronizedMap(WeakHashMap())
    }

    // ---- per-open model ----
    private var screen = Rect()
    private var bubbles: List<Bubble> = emptyList()
    private var bubbleR = 0f
    private var activeIdx = -1
    private var apps: List<AppEntry> = emptyList()
    private var cells: List<RectF> = emptyList()
    private var cellSize = 0f
    private var hoverIdx = -1
    private var overflow = false

    // classic geometry
    private var barZone = 0f
    private var innerEdge = 0f

    // arc geometry
    private var pivotX = 0f
    private var pivotY = 0f
    private var pivotOff = 0f
    private var catRadius = 0f
    private var appZone = 0f          // distance from the pivot where the app arcs begin
    private var catDeadZone = 0f      // closer than this to the pivot selects no category
    private var bands = ArrayList<FloatArray>() // [radius, fromAngle, toAngle] per app arc, for drawing

    // nav arc (Back / Home / Recents)
    private var navItems: List<NavItem> = emptyList()
    private var navRadius = 0f
    private var navGap = 0f
    private var navHover = -1

    private val dir get() = if (side == Side.RIGHT) -1f else 1f   // +x direction "into" the screen
    private var entryY = 0f

    // finger, in screen coordinates
    private var fx = 0f
    private var fy = 0f
    // Recent direction of travel, sampled every ~12 dp so jitter doesn't count.
    private var dirX = 0f
    private var dirY = 0f
    private var moveDx = 0f
    private var moveDy = 0f

    // long-press → move/hide mode
    private var anchorX = 0f
    private var anchorY = 0f
    private var editing: AppEntry? = null
    private var editTarget = -1

    // animation progress: 0 = collapsed at the origin, 1 = in place (overshoots a little past 1)
    private var openT = 1f
    private var appsT = 1f
    private var openAnim: ValueAnimator? = null
    private var appsAnim: ValueAnimator? = null
    // selection "pop": 0 → 1 with an overshoot whenever a new category, app or nav button lights up
    private var catPop = 1f
    private var appPop = 1f
    private var navPop = 1f
    private var catPopAnim: ValueAnimator? = null
    private var appPopAnim: ValueAnimator? = null
    private var navPopAnim: ValueAnimator? = null

    private val loc = IntArray(2)
    private val tmp = RectF()

    private val openRunnable = Runnable { open() }
    private val longPressRunnable = Runnable { startEdit() }
    private val watchdogRunnable = Runnable { finishClose() }

    init {
        reloadStyle()
    }

    fun reloadStyle() {
        accent = if (prefs.accentColor != 0) prefs.accentColor
        else context.getColor(android.R.color.system_accent1_200)
        textColor = prefs.textColor
        val dimAlpha = (prefs.dimPercent.coerceIn(0, 100) * 255) / 100
        dimColor = ColorUtils.setAlphaComponent(prefs.dimColor, dimAlpha)
        shadowsOn = prefs.shadows
        glassOn = prefs.glassPanels
        themedOn = prefs.themedIcons
        forceThemedOn = prefs.forceThemed
        circleOn = prefs.iconShape == Prefs.SHAPE_CIRCLE
        maxPerArc = prefs.arcMaxPerRow
        stickyOn = prefs.stickySelect
        hintAlpha = prefs.hintOpacity.coerceIn(0, 100) / 100f
        snapOn = prefs.snap
        hapticsOn = prefs.haptics
        nameFollows = prefs.nameFollowsThumb
        showStrip = prefs.showHotspots
        hintOn = prefs.edgeHint
        arcMode = prefs.layoutStyle != Prefs.LAYOUT_CLASSIC
        animOn = prefs.animations
        navOn = arcMode && prefs.navArc && host.navAvailable()
        titleAtTop = prefs.titleCorner != Prefs.CORNER_BOTTOM
        edgeOffset = dp(prefs.edgeOffsetDp.toFloat())
        iconPx = (prefs.iconSizeDp * density).toInt()
        titlePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, prefs.titleSizeSp.toFloat(), resources.displayMetrics
        )

        val base = Fonts.typeface(context, prefs.fontFamily)
        titlePaint.typeface = Fonts.typeface(context, prefs.titleFont, prefs.titleWeight)
        titlePaint.textSize = titlePx
        titlePaint.color = textColor
        namePaint.typeface = Fonts.typeface(context, prefs.fontFamily, prefs.appNameWeight)
        namePaint.textSize = sp(26f)
        namePaint.color = textColor
        subPaint.typeface = base
        subPaint.textSize = sp(15f)
        subPaint.color = ColorUtils.setAlphaComponent(textColor, 190)
        labelPaint.typeface = Fonts.typeface(context, prefs.fontFamily, 500)
        labelPaint.textSize = sp(13f)
        labelPaint.color = textColor

        glyphPaint.color = accent
        ringPaint.color = accent
        navPaint.strokeWidth = dp(2.2f)
        glassStroke.strokeWidth = density
        glassStroke.color = 0x40FFFFFF

        val shadowed = listOf(titlePaint, namePaint, subPaint, labelPaint, glyphPaint, ringPaint, navPaint)
        for (p in shadowed) {
            if (shadowsOn) p.setShadowLayer(5 * density, 0f, 1.5f * density, 0xAA000000.toInt())
            else p.clearShadowLayer()
        }
        // (Icon shadows are keyed by the icon bitmap, so they never go stale and aren't cleared here.)
        invalidate()
    }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dp(v: Float) = v * density
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    // ---------------------------------------------------------------- touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        fx = e.rawX
        fy = e.rawY
        // Safety net: if the gesture ever ends without an UP/CANCEL, never leave a
        // full-screen overlay sitting on top of the phone.
        handler.removeCallbacks(watchdogRunnable)
        if (e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL) {
            handler.postDelayed(watchdogRunnable, 10_000)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (state == State.CLOSING) finishClose()
                if (state != State.IDLE) {
                    // A new gesture while we think we're open means we missed the last UP.
                    finishClose()
                    return true
                }
                entryY = e.rawY
                val delay = prefs.delayMs
                if (delay > 0) {
                    state = State.WAITING
                    handler.postDelayed(openRunnable, delay.toLong())
                } else open()
            }
            MotionEvent.ACTION_MOVE -> if (state == State.OPEN) track()
            MotionEvent.ACTION_UP -> {
                if (state == State.OPEN) release()
                close()
            }
            MotionEvent.ACTION_CANCEL -> close()
        }
        return true
    }

    private fun open() {
        handler.removeCallbacks(openRunnable)
        state = State.OPEN
        dirX = fx
        dirY = fy
        moveDx = 0f
        moveDy = 0f
        screen = host.screenBounds()
        reloadStyle()
        editing = null
        editTarget = -1
        activeIdx = -1
        hoverIdx = -1
        navHover = -1
        apps = emptyList()
        cells = emptyList()
        bands.clear()
        buildCategories(edit = false)
        host.expand(this)
        appsT = 1f
        if (animOn) {
            openAnim?.cancel()
            openT = 0f
            openAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 170
                interpolator = OvershootInterpolator(1.6f)
                addUpdateListener { openT = it.animatedValue as Float; invalidate() }
                start()
            }
        } else openT = 1f
        track()
    }

    /** Fly everything back toward the edge, then shrink the window to its strip. */
    private fun close() {
        handler.removeCallbacks(openRunnable)
        handler.removeCallbacks(longPressRunnable)
        if (state != State.OPEN || !animOn) {
            finishClose()
            return
        }
        state = State.CLOSING
        openAnim?.cancel()
        appsAnim?.cancel()
        openAnim = ValueAnimator.ofFloat(min(openT, 1f), 0f).apply {
            duration = 110
            interpolator = AccelerateInterpolator(1.4f)
            addUpdateListener { openT = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (state == State.CLOSING) finishClose()
                }
            })
            start()
        }
    }

    private fun finishClose() {
        handler.removeCallbacks(openRunnable)
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(watchdogRunnable)
        openAnim?.cancel()
        appsAnim?.cancel()
        val wasShowing = state == State.OPEN || state == State.CLOSING
        state = State.IDLE
        editing = null
        openT = 1f
        appsT = 1f
        listOf(catPopAnim, appPopAnim, navPopAnim).forEach { it?.cancel() }
        catPop = 1f; appPop = 1f; navPop = 1f
        if (wasShowing) host.collapse(this)
        invalidate()
    }

    private fun release() {
        val n = navItems.getOrNull(navHover)
        if (n != null) {
            host.navAction(n.nav)
            return
        }
        val e = editing
        if (e != null) {
            val b = bubbles.getOrNull(editTarget) ?: return
            when (b.kind) {
                Kind.HIDE -> {
                    repo.setHidden(e, true)
                    toast("${e.label} hidden. Bring it back in Overall Launcher settings → Apps.")
                }
                Kind.CANCEL -> {}
                Kind.CATEGORY -> {
                    val cat = b.cat ?: return
                    repo.setCategory(e, cat.id)
                    toast("${e.label} moved to ${cat.name}")
                }
            }
            return
        }
        val a = apps.getOrNull(hoverIdx) ?: return
        repo.recordLaunch(a)
        host.launch(a)
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    /** Is the finger in the category area (as opposed to the apps)? */
    private fun inCategoryZone(x: Float, y: Float): Boolean =
        if (arcMode) hypot(x - pivotX, y - pivotY) < appZone
        else if (side == Side.RIGHT) x > screen.right - barZone else x < screen.left + barZone

    /** In the band of the nav arc (between the edge and the categories)? */
    private fun inNavZone(x: Float, y: Float): Boolean {
        if (!navOn || navItems.isEmpty() || editing != null) return false
        val d = hypot(x - pivotX, y - pivotY)
        return d > navRadius - dp(28f) && d < navRadius + navReach()
    }

    /** How far out from the nav arc a touch still counts as on it: never into the categories. */
    private fun navReach() = min(dp(24f), max(dp(10f), navGap * 0.6f))

    /**
     * Is the thumb heading noticeably outward, away from the edge, as when sliding from a
     * category out to its apps? Sweeping along the arc to browse categories is (nearly)
     * sideways; reaching for the apps always has a clear outward part, even when the apps sit
     * lower than their category and the slide is diagonal.
     */
    private fun headingOutward(): Boolean {
        val len = hypot(moveDx, moveDy)
        if (len < 1f) return false
        val rx: Float
        val ry: Float
        if (arcMode) {
            val d = hypot(fx - pivotX, fy - pivotY)
            if (d < 1f) return false
            rx = (fx - pivotX) / d
            ry = (fy - pivotY) / d
        } else {
            rx = dir   // away from the edge, into the screen
            ry = 0f
        }
        val outward = moveDx * rx + moveDy * ry
        return outward > len * 0.35f   // more than ~20° off a purely sideways sweep
    }

    private fun track() {
        if (hypot(fx - dirX, fy - dirY) > dp(12f)) {
            moveDx = fx - dirX
            moveDy = fy - dirY
            dirX = fx
            dirY = fy
        }
        // Nav buttons first: they sit closest to the edge.
        if (inNavZone(fx, fy)) {
            handler.removeCallbacks(longPressRunnable)
            hoverIdx = -1
            val a = angleOf(fx, fy)
            var best = 0
            navItems.forEachIndexed { i, n -> if (abs(n.angle - a) < abs(navItems[best].angle - a)) best = i }
            if (best != navHover) {
                navHover = best
                popNav()
                tick()
            }
            invalidate()
            return
        }
        navHover = -1

        val inCats = inCategoryZone(fx, fy)
        if (editing != null) {
            val idx = if (inCats) nearestBubble(fx, fy, editTarget) else -1
            if (idx != editTarget) {
                editTarget = idx
                if (idx != -1) {
                    popCategory()
                    tick()
                }
            }
        } else if (inCats) {
            handler.removeCallbacks(longPressRunnable)
            hoverIdx = -1
            val idx = nearestBubble(fx, fy, activeIdx)
            // Sticky selection: while you're heading out toward the lit category's apps, crossing
            // other bubbles on the way doesn't switch to them.
            val holding = stickyOn && activeIdx != -1 && headingOutward()
            if (idx != -1 && idx != activeIdx && !holding) {
                activeIdx = idx
                layoutApps()
                popCategory()
                tick()
            }
        } else if (activeIdx != -1) {
            val h = cellAt(fx, fy)
            if (h != hoverIdx) {
                hoverIdx = h
                handler.removeCallbacks(longPressRunnable)
                if (h != -1) {
                    popApp()
                    tick()
                    armLongPress()
                }
            } else if (h != -1 && hypot(fx - anchorX, fy - anchorY) > 14 * density) {
                // Still on the same app but wandering: restart the long-press timer.
                handler.removeCallbacks(longPressRunnable)
                armLongPress()
            }
        }
        invalidate()
    }

    private fun armLongPress() {
        if (!prefs.longPressEdit) return
        anchorX = fx
        anchorY = fy
        handler.postDelayed(longPressRunnable, 550)
    }

    private fun startEdit() {
        val a = apps.getOrNull(hoverIdx) ?: return
        editing = a
        editTarget = -1
        buildCategories(edit = true)
        if (hapticsOn) vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        invalidate()
    }

    private fun pop(old: ValueAnimator?, set: (Float) -> Unit): ValueAnimator? {
        old?.cancel()
        if (!animOn) {
            set(1f)
            return null
        }
        set(0f)
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            interpolator = OvershootInterpolator(4f)
            addUpdateListener { set(it.animatedValue as Float); invalidate() }
            start()
        }
    }

    private fun popCategory() { catPopAnim = pop(catPopAnim) { catPop = it } }
    private fun popApp() { appPopAnim = pop(appPopAnim) { appPop = it } }
    private fun popNav() { navPopAnim = pop(navPopAnim) { navPop = it } }

    /** Size factor for a lit item: grows to [big] with a bounce. */
    private fun popScale(p: Float, big: Float) = 1f + (big - 1f) * p

    private fun tick() {
        if (hapticsOn) vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    // ---------------------------------------------------------------- layout

    private fun bubbleItems(edit: Boolean): List<Pair<Kind, Category?>> {
        val sort = prefs.sortMode
        val cats: List<Pair<Kind, Category?>> = repo.categories
            .filter { edit || repo.appsIn(it.id, sort).isNotEmpty() }
            .map { Kind.CATEGORY to it }
        return if (edit) cats + listOf(Kind.HIDE to null, Kind.CANCEL to null) else cats
    }

    private fun labelFor(b: Bubble) = when (b.kind) {
        Kind.CATEGORY -> b.cat?.name ?: ""
        Kind.HIDE -> "Hide"
        Kind.CANCEL -> "Cancel"
    }

    private fun buildCategories(edit: Boolean) {
        val items = bubbleItems(edit)
        if (arcMode) buildArc(items) else buildBar(items, edit)
    }

    /** Room kept clear at the top for the category name when it lives in a top corner. */
    private fun topReserve() = if (titleAtTop) dp(44f) + titlePx * 1.25f else dp(40f)
    private fun bottomReserve() = if (titleAtTop) dp(24f) else dp(44f) + titlePx * 1.25f

    // ---- classic

    private fun buildBar(items: List<Pair<Kind, Category?>>, edit: Boolean) {
        val n = max(1, items.size)
        val h = screen.height().toFloat()
        val margin = max(dp(2f), dp(14f) + edgeOffset)
        val spacingFactor = 2.5f
        bubbleR = min(dp(prefs.bubbleSizeDp.toFloat()), h * 0.84f / (n * spacingFactor))
        val spacing = bubbleR * spacingFactor
        val startY = screen.top + h / 2f - spacing * (n - 1) / 2f
        val cx = if (side == Side.RIGHT) screen.right - margin - bubbleR else screen.left + margin + bubbleR
        bubbles = items.mapIndexed { i, (k, c) -> Bubble(k, c, cx, startY + i * spacing) }
        // Labels sit beside the bubbles, so the grid starts beyond the widest one.
        val labelW = if (edit) {
            bubbles.maxOfOrNull { labelPaint.measureText(labelFor(it)) }?.plus(dp(12f)) ?: 0f
        } else 0f
        barZone = margin + bubbleR * 2 + dp(18f) + labelW
        val gap = dp(14f)
        innerEdge = if (side == Side.RIGHT) screen.right - barZone - gap else screen.left + barZone + gap
        navItems = emptyList()
    }

    // ---- arc

    private fun buildArc(items: List<Pair<Kind, Category?>>) {
        val n = max(1, items.size)
        bubbleR = dp(prefs.bubbleSizeDp.toFloat())
        var spacing = bubbleR * prefs.catSpacingPct / 100f
        // "Arc curve": the angle the categories sweep around the pivot. Less angle means a
        // bigger circle with its center further off-screen, so a gentler, flatter curve.
        val maxSpan = Math.toRadians(70.0 + 90.0 * prefs.arcCurvePct / 100.0).toFloat()
        // How far in from the edge the middle category sits.
        navGap = dp(prefs.navGapDp.toFloat())
        var inset = dp(82f) + bubbleR + edgeOffset
        if (navOn) inset = max(inset, dp(40f) + navGap + bubbleR)
        // Room the arc may take up and down the screen.
        val availH = screen.height() - dp(64f) - 2 * (bubbleR + dp(16f))

        fun radiusFor(sp: Float): Float {
            val len = (n - 1) * sp
            var r = max(inset + dp(36f), len / maxSpan)
            // The end bubbles, where the arc curls back toward the edge, stay on screen.
            var guard = 0
            while (guard++ < 400 && r * cos(len / r / 2f) - (r - inset) < bubbleR + dp(6f)) r += dp(6f)
            return r
        }
        catRadius = radiusFor(spacing)
        // A flatter arc is taller for the same spacing; if it won't fit, tighten the spacing.
        var guard = 0
        while (guard++ < 40 && n > 1 && 2 * catRadius * sin(min((n - 1) * spacing / catRadius / 2f, (PI / 2).toFloat())) > availH) {
            spacing *= 0.95f
            catRadius = radiusFor(spacing)
        }
        pivotOff = catRadius - inset
        // The nav arc hugs the inside of the categories, the gap set in Look and feel, and
        // stays at least 40 dp in from the screen edge.
        if (navOn) navRadius = max(pivotOff + dp(40f), catRadius - bubbleR - navGap)
        val dTheta = spacing / catRadius
        val half = (n - 1) * dTheta / 2f
        val extent = catRadius * sin(min(half, (PI / 2).toFloat())) + bubbleR + dp(16f)

        pivotX = if (side == Side.RIGHT) screen.right + pivotOff else screen.left - pivotOff
        val topLimit = screen.top + extent + dp(40f)
        val bottomLimit = screen.bottom - extent - dp(24f)
        pivotY = if (topLimit < bottomLimit) entryY.coerceIn(topLimit, bottomLimit) else screen.exactCenterY()

        bubbles = items.mapIndexed { i, (k, c) ->
            val a = (i - (n - 1) / 2f) * dTheta
            Bubble(k, c, pivotX + dir * catRadius * cos(a), pivotY + catRadius * sin(a), a)
        }
        appZone = catRadius + bubbleR + dp(16f)

        // Back / Home / Recents on a small arc between the edge and the categories.
        if (navOn) {
            val step = dp(68f) / navRadius
            val order = navOrderOf(prefs.navOrder)
            navItems = order.mapIndexed { i, nav ->
                val a = (i - 1) * step
                NavItem(nav, pivotX + dir * navRadius * cos(a), pivotY + navRadius * sin(a), a)
            }
            catDeadZone = navRadius + navReach()
        } else {
            navItems = emptyList()
            // The first stretch of the swipe in from the edge selects nothing.
            catDeadZone = pivotOff + inset * 0.5f
        }
    }

    private fun angleOf(x: Float, y: Float) = atan2(y - pivotY, dir * (x - pivotX))

    /**
     * The bubble under the thumb. [current] is the one already lit: with sticky selection we
     * only switch away from it once the thumb is clearly closer to a neighbor, so resting on
     * the boundary between two categories doesn't flicker back and forth.
     */
    private fun nearestBubble(x: Float, y: Float, current: Int): Int {
        if (bubbles.isEmpty()) return -1
        val dists: List<Float>
        val step: Float
        val reach: Float
        if (arcMode) {
            // Ignore the first stretch of the swipe, right at the edge (and the nav arc).
            if (hypot(x - pivotX, y - pivotY) < catDeadZone) return -1
            val a = angleOf(x, y)
            dists = bubbles.map { abs(it.angle - a) }
            step = if (bubbles.size > 1) abs(bubbles[1].angle - bubbles[0].angle) else 1f
            reach = step * 0.6f
        } else {
            dists = bubbles.map { abs(it.cy - y) }
            step = if (bubbles.size > 1) abs(bubbles[1].cy - bubbles[0].cy) else bubbleR * 2.5f
            reach = bubbleR * 1.25f
        }
        var best = 0
        for (i in dists.indices) if (dists[i] < dists[best]) best = i
        if (!snapOn && dists[best] > reach) return -1
        if (stickyOn && current in dists.indices && current != best &&
            dists[current] - dists[best] < step * 0.35f
        ) return current
        return best
    }

    private fun layoutApps() {
        val cat = bubbles.getOrNull(activeIdx)?.cat ?: return
        apps = repo.appsIn(cat.id, prefs.sortMode)
        if (arcMode) layoutArcApps() else layoutGrid()
        if (animOn) {
            appsAnim?.cancel()
            appsT = 0f
            appsAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 150
                interpolator = OvershootInterpolator(1.4f)
                addUpdateListener { appsT = it.animatedValue as Float; invalidate() }
                start()
            }
        }
    }

    private fun layoutGrid() {
        cellSize = iconPx + dp(22f)
        val availW = abs(innerEdge - if (side == Side.RIGHT) screen.left.toFloat() else screen.right.toFloat()) - dp(12f)
        val fit = max(1, (availW / cellSize).toInt())
        val cols = if (prefs.gridColumns > 0) min(prefs.gridColumns, fit) else fit
        val rows = ceil(apps.size / cols.toFloat()).toInt()
        // Keep clear of the category name and of the app name that floats above your thumb.
        val gridTopLimit = screen.top + topReserve() + dp(56f)
        val bottomLimit = screen.bottom - bottomReserve() - dp(32f)
        val maxRows = max(1, ((bottomLimit - gridTopLimit) / cellSize).toInt())
        val shownRows = min(rows, maxRows)
        overflow = rows > maxRows
        val gridH = shownRows * cellSize
        val anchor = bubbles[activeIdx].cy
        val top = (anchor - cellSize / 2f).coerceAtMost(bottomLimit - gridH).coerceAtLeast(gridTopLimit)
        val count = min(apps.size, shownRows * cols)
        cells = (0 until count).map { i ->
            val r = i / cols
            val c = i % cols
            val left = if (side == Side.RIGHT) innerEdge - (c + 1) * cellSize else innerEdge + c * cellSize
            RectF(left, top + r * cellSize, left + cellSize, top + (r + 1) * cellSize)
        }
    }

    /**
     * Apps on concentric arcs outside the category arc, each centered on the chosen category.
     * Every icon is kept fully on screen, and when more than one arc is needed the apps are
     * shared out evenly (8 apps over two arcs is 4 + 4, not 6 + 2).
     */
    private fun layoutArcApps() {
        cellSize = iconPx + dp(16f)
        val center = bubbles[activeIdx].angle
        val appR = cellSize / 2f
        val maxAngle = (80.0 * PI / 180.0).toFloat()
        val reachLimit = screen.width() + pivotOff - dp(12f) - appR

        // 1. Work out the arcs: radius, usable angle range, and how many apps each can hold.
        class Ring(val radius: Float, val lo: Float, val hi: Float, val step: Float, val cap: Int)
        val rings = ArrayList<Ring>()
        var radius = appZone + appR + dp(4f)
        var room = 0
        while (room < apps.size && radius <= reachLimit) {
            // Vertical: stay below the top reserve and above the bottom.
            val up = (pivotY - screen.top - topReserve() - appR) / radius
            val down = (screen.bottom - bottomReserve() - appR - pivotY) / radius
            // Horizontal: near the ends the arc curls back toward the edge; stop before it leaves the screen.
            val edgeLimit = acos(((pivotOff + appR + dp(6f)) / radius).coerceIn(-1f, 1f))
            val lo = -minOf(maxAngle, asin(up.coerceIn(0f, 1f)), edgeLimit)
            val hi = minOf(maxAngle, asin(down.coerceIn(0f, 1f)), edgeLimit)
            val step = cellSize / radius
            var cap = if (hi > lo) floor((hi - lo) / step).toInt() + 1 else 0
            if (maxPerArc > 0) cap = min(cap, maxPerArc)
            if (cap > 0) {
                rings += Ring(radius, lo, hi, step, cap)
                room += cap
            }
            radius += cellSize + dp(4f)
        }

        // 2. Share the apps out as evenly as the arcs allow, inner arcs first.
        val out = ArrayList<RectF>()
        bands.clear()
        var remaining = apps.size
        rings.forEachIndexed { idx, ring ->
            if (remaining <= 0) return@forEachIndexed
            val share = ceil(remaining / (rings.size - idx).toFloat()).toInt()
            val count = min(share, ring.cap)
            val span = (count - 1) * ring.step
            val start = (center - span / 2f).coerceIn(ring.lo, max(ring.lo, ring.hi - span))
            for (k in 0 until count) {
                val a = start + k * ring.step
                val cx = pivotX + dir * ring.radius * cos(a)
                val cy = pivotY + ring.radius * sin(a)
                out += RectF(cx - appR, cy - appR, cx + appR, cy + appR)
            }
            bands += floatArrayOf(ring.radius, start, start + span)
            remaining -= count
        }
        overflow = remaining > 0
        cells = out
    }

    private fun cellAt(x: Float, y: Float): Int {
        if (snapOn) {
            var best = -1
            var bestD = Float.MAX_VALUE
            cells.forEachIndexed { i, r ->
                val d = hypot(r.centerX() - x, r.centerY() - y)
                if (d < bestD) {
                    bestD = d; best = i
                }
            }
            if (bestD > cellSize * 0.85f) return -1
            // Sticky: stay on the lit app until the thumb is clearly nearer another one.
            val cur = cells.getOrNull(hoverIdx)
            if (stickyOn && cur != null && hoverIdx != best &&
                hypot(cur.centerX() - x, cur.centerY() - y) - bestD < cellSize * 0.3f
            ) return hoverIdx
            return best
        }
        return cells.indexOfFirst { it.contains(x, y) }
    }

    // ---------------------------------------------------------------- drawing

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // While collapsed, ask the system not to treat this strip as a Back-gesture area.
        systemGestureExclusionRects =
            if (state == State.IDLE) listOf(Rect(0, 0, width, height)) else emptyList()
    }

    /** Where things fly in from: the point on the edge where your thumb came in. */
    private fun originX() = if (side == Side.RIGHT) screen.right.toFloat() else screen.left.toFloat()
    private fun originY() = if (arcMode) pivotY else entryY

    override fun onDraw(c: Canvas) {
        if (state == State.IDLE || state == State.WAITING) {
            drawStrip(c)
            return
        }
        getLocationOnScreen(loc)
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())

        val fade = openT.coerceIn(0f, 1f)
        fillPaint.color = ColorUtils.setAlphaComponent(dimColor, (Color.alpha(dimColor) * fade).toInt())
        c.drawRect(screen, fillPaint)

        if (editing == null) drawApps(c)
        drawNav(c)
        drawBubbles(c)
        if (editing != null) drawEdit(c) else drawTitle(c)
        c.restore()
    }

    private fun drawStrip(c: Canvas) {
        if (showStrip) {
            fillPaint.color = ColorUtils.setAlphaComponent(accent, 110)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)
        } else if (hintOn) {
            // A faint frosted pill along the edge, so you can see where to swipe.
            val w = min(width.toFloat() - dp(4f), dp(10f))
            val inset = dp(2f)
            val l = if (side == Side.RIGHT) width - inset - w else inset
            tmp.set(l, height * 0.04f, l + w, height * 0.96f)
            glassPaint.shader = LinearGradient(
                tmp.left, 0f, tmp.right, 0f,
                ColorUtils.setAlphaComponent(Color.WHITE, (0x55 * hintAlpha).toInt()),
                ColorUtils.setAlphaComponent(Color.WHITE, (0x22 * hintAlpha).toInt()),
                Shader.TileMode.CLAMP
            )
            c.drawRoundRect(tmp, w / 2f, w / 2f, glassPaint)
            glassPaint.shader = null
            glassStroke.color = ColorUtils.setAlphaComponent(Color.WHITE, (0x70 * hintAlpha).toInt())
            c.drawRoundRect(tmp, w / 2f, w / 2f, glassStroke)
            glassStroke.color = 0x40FFFFFF
        }
    }

    /** Frosted backing behind the category bubbles: a curved band in arc mode, a pill in classic. */
    private fun drawCategoryGlass(c: Canvas) {
        if (!glassOn || bubbles.isEmpty()) return
        val alpha = (0x1F * openT.coerceIn(0f, 1f)).toInt()
        if (arcMode) {
            val r = lerp(0f, catRadius, openT.coerceIn(0f, 1.2f))
            if (r <= 1f) return
            val first = bubbles.first().angle
            val last = bubbles.last().angle
            val pad = (bubbleR + dp(8f)) / catRadius
            val from = Math.toDegrees((first - pad).toDouble()).toFloat()
            val to = Math.toDegrees((last + pad).toDouble()).toFloat()
            bandPaint.strokeWidth = bubbleR * 2f + dp(16f)
            bandPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
            tmp.set(pivotX - r, pivotY - r, pivotX + r, pivotY + r)
            val start = if (side == Side.RIGHT) 180f - to else from
            c.drawArc(tmp, start, to - from, false, bandPaint)
        } else {
            val ox = originX()
            val t = openT
            val b0 = bubbles.first()
            val b1 = bubbles.last()
            val cx = lerp(ox, b0.cx, t)
            val pad = dp(10f)
            tmp.set(cx - bubbleR - pad, b0.cy - bubbleR - pad, cx + bubbleR + pad, b1.cy + bubbleR + pad)
            glassPaint.alpha = (255 * t.coerceIn(0f, 1f)).toInt()
            glass(c, tmp, bubbleR + pad)
            glassPaint.alpha = 255
        }
    }

    private fun drawBubbles(c: Canvas) {
        drawCategoryGlass(c)
        val t = openT
        val fade = t.coerceIn(0f, 1f)
        val ox = originX()
        val oy = originY()
        bubbles.forEachIndexed { i, b ->
            val bx = lerp(ox, b.cx, t)
            val by = lerp(oy, b.cy, t)
            val active = if (editing != null) i == editTarget else i == activeIdx
            val r = (if (active) bubbleR * popScale(catPop, 1.16f) else bubbleR) * t.coerceIn(0f, 1.15f)
            if (r <= 0.5f) return@forEachIndexed
            val color = when (b.kind) {
                Kind.HIDE -> 0xFFFF8A80.toInt()
                Kind.CANCEL -> textColor
                Kind.CATEGORY -> accent
            }
            if (glassOn || active) {
                val fillA = if (active) 70 else 0x26
                fillPaint.color = ColorUtils.setAlphaComponent(if (active) color else Color.WHITE, (fillA * fade).toInt())
                c.drawCircle(bx, by, r, fillPaint)
            }
            ringPaint.strokeWidth = dp(if (active) 3f else 2f)
            ringPaint.color = ColorUtils.setAlphaComponent(color, (255 * fade).toInt())
            c.drawCircle(bx, by, r, ringPaint)
            glyphPaint.color = ringPaint.color
            val icon = when (b.kind) {
                Kind.HIDE -> CategoryIcons.HIDE
                Kind.CANCEL -> CategoryIcons.CANCEL
                Kind.CATEGORY -> b.cat?.icon ?: "apps"
            }
            CategoryIcons.draw(c, icon, bx, by, r * 1.15f, glyphPaint)

            if (editing != null && fade > 0.6f) {
                val label = labelFor(b)
                val ty = by + labelPaint.textSize / 3f
                // Classic: labels face into the screen. Arc: labels sit on the edge side of the
                // arc, out of the way of the apps.
                val toward = if (arcMode) -dir else dir
                if (toward < 0) {
                    labelPaint.textAlign = Paint.Align.RIGHT
                    c.drawText(label, bx - r - dp(8f), ty, labelPaint)
                } else {
                    labelPaint.textAlign = Paint.Align.LEFT
                    c.drawText(label, bx + r + dp(8f), ty, labelPaint)
                }
            }
        }
    }

    /** Back / Home / Recents, drawn as plain outline glyphs like a modern nav bar. */
    private fun drawNav(c: Canvas) {
        if (navItems.isEmpty()) return
        val t = openT
        val fade = t.coerceIn(0f, 1f)
        val ox = originX()
        val oy = originY()
        navItems.forEachIndexed { i, n ->
            val x = lerp(ox, n.cx, t)
            val y = lerp(oy, n.cy, t)
            val hot = i == navHover
            val s = dp(11f) * (if (hot) popScale(navPop, 1.3f) else 1f) * t.coerceIn(0f, 1.15f)
            if (hot) {
                fillPaint.color = ColorUtils.setAlphaComponent(accent, (60 * fade).toInt())
                c.drawCircle(x, y, s * 2f, fillPaint)
            }
            navPaint.color = ColorUtils.setAlphaComponent(if (hot) accent else textColor, ((if (hot) 255 else 200) * fade).toInt())
            navPath.reset()
            when (n.nav) {
                Nav.BACK -> {
                    // A plain "<" chevron, like the Back button on a nav bar.
                    navPath.moveTo(x + s * 0.35f, y - s * 0.75f)
                    navPath.lineTo(x - s * 0.45f, y)
                    navPath.lineTo(x + s * 0.35f, y + s * 0.75f)
                    c.drawPath(navPath, navPaint)
                }
                Nav.HOME -> c.drawCircle(x, y, s * 0.8f, navPaint)
                Nav.RECENTS -> {
                    tmp.set(x - s * 0.7f, y - s * 0.7f, x + s * 0.7f, y + s * 0.7f)
                    c.drawRoundRect(tmp, s * 0.25f, s * 0.25f, navPaint)
                }
            }
        }
    }

    private fun drawApps(c: Canvas) {
        if (cells.isEmpty()) return
        val t = min(appsT, openT)
        val fade = t.coerceIn(0f, 1f)
        val active = bubbles.getOrNull(activeIdx)
        val ox = if (active != null) lerp(originX(), active.cx, openT) else originX()
        val oy = if (active != null) lerp(originY(), active.cy, openT) else originY()
        if (glassOn && fade > 0.05f) {
            if (arcMode) {
                // A frosted band along each arc of apps.
                bandPaint.strokeWidth = cellSize * 0.92f * fade
                bandPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, (0x1F * fade).toInt())
                for (b in bands) {
                    val r = b[0]
                    tmp.set(pivotX - r, pivotY - r, pivotX + r, pivotY + r)
                    val from = Math.toDegrees(b[1].toDouble()).toFloat()
                    val to = Math.toDegrees(b[2].toDouble()).toFloat()
                    val start = if (side == Side.RIGHT) 180f - to else from
                    c.drawArc(tmp, start, max(0.1f, to - from), false, bandPaint)
                }
            } else {
                tmp.set(cells[0])
                cells.forEach { tmp.union(it) }
                tmp.inset(-dp(10f), -dp(10f))
                glassPaint.alpha = (255 * fade).toInt()
                glass(c, tmp, dp(24f))
                glassPaint.alpha = 255
            }
        }
        val themedBg = ColorUtils.blendARGB(accent, Color.BLACK, 0.72f)
        iconPaint.alpha = (255 * fade).toInt()
        shadowPaint.alpha = (0x80 * fade).toInt()
        cells.forEachIndexed { i, r ->
            val bmp = repo.icon(apps[i], iconPx, themedOn, forceThemedOn, accent, themedBg, circleOn)
            val x = lerp(ox, r.centerX(), t)
            val y = lerp(oy, r.centerY(), t)
            val hovered = i == hoverIdx
            if (hovered) {
                fillPaint.color = ColorUtils.setAlphaComponent(accent, 80)
                c.drawCircle(x, y, cellSize * 0.56f * (0.7f + 0.3f * appPop), fillPaint)
            }
            val size = iconPx * (if (hovered) popScale(appPop, 1.22f) else 1f) * t.coerceIn(0.2f, 1.15f)
            drawIcon(c, bmp, x, y, size)
        }
        iconPaint.alpha = 255
        shadowPaint.alpha = 0x80
        if (overflow && fade > 0.9f) {
            subPaint.textAlign = if (side == Side.RIGHT) Paint.Align.RIGHT else Paint.Align.LEFT
            val x = if (side == Side.RIGHT) screen.right - dp(20f) else screen.left + dp(20f)
            val y = if (titleAtTop) screen.bottom - dp(28f) else screen.top + dp(56f)
            c.drawText("Not every app fits. Try a smaller icon size.", x, y, subPaint)
        }
    }

    /** The big category name, in the top or bottom corner away from the edge you swiped from. */
    private fun drawCategoryName(c: Canvas, text: String, paint: TextPaint) {
        val alignLeft = side == Side.RIGHT
        val line = TextUtils.ellipsize(text, paint, screen.width() - dp(48f), TextUtils.TruncateAt.END).toString()
        paint.textAlign = if (alignLeft) Paint.Align.LEFT else Paint.Align.RIGHT
        val x = if (alignLeft) screen.left + dp(24f) else screen.right - dp(24f)
        val y = if (titleAtTop) screen.top + dp(44f) - paint.ascent()
        else screen.bottom - dp(44f) - paint.descent()
        val oldAlpha = paint.alpha
        paint.alpha = (255 * openT.coerceIn(0f, 1f)).toInt()
        c.drawText(line, x, y, paint)
        paint.alpha = oldAlpha
    }

    private fun drawTitle(c: Canvas) {
        val nav = navItems.getOrNull(navHover)
        if (nav != null) {
            drawCategoryName(c, when (nav.nav) {
                Nav.BACK -> "Back"
                Nav.HOME -> "Home"
                Nav.RECENTS -> "Recent apps"
            }, titlePaint)
            return
        }
        val cat = bubbles.getOrNull(activeIdx)?.cat ?: return
        drawCategoryName(c, cat.name, titlePaint)
        if (state == State.OPEN) drawHoverName(c)
    }

    /**
     * The hovered app's name. By default it sits still, just above the lit icon; with
     * "follow thumb" on it floats above your fingertip instead.
     */
    private fun drawHoverName(c: Canvas) {
        val a = apps.getOrNull(hoverIdx) ?: return
        val cell = cells.getOrNull(hoverIdx) ?: return
        val h = namePaint.descent() - namePaint.ascent()
        val padX = dp(12f)
        val padY = dp(6f)
        // A small copy of the app's icon leads the name, so you can still see what you're on
        // while your thumb covers the real one.
        val chip = h * 1.05f
        val gap = dp(8f)
        val maxText = screen.width() - dp(32f) - padX * 2 - chip - gap
        val name = TextUtils.ellipsize(a.label, namePaint, maxText, TextUtils.TruncateAt.END).toString()
        val textW = namePaint.measureText(name)
        val w = padX + chip + gap + textW + padX
        // Above the icon (and, when following the thumb, above the fingertip too), kept on screen.
        val iconTop = cell.centerY() - iconPx * 0.62f
        var bottom = if (nameFollows) min(iconTop - dp(10f), fy - dp(64f)) else iconTop - dp(22f)
        bottom = max(bottom, screen.top + dp(48f) + h + padY * 2)
        val cx = cell.centerX().coerceIn(screen.left + w / 2f + dp(8f), screen.right - w / 2f - dp(8f))
        val left = cx - w / 2f
        tmp.set(left, bottom - h - padY * 2, left + w, bottom)
        fillPaint.color = 0x99000000.toInt()
        c.drawRoundRect(tmp, tmp.height() / 2f, tmp.height() / 2f, fillPaint)
        val midY = tmp.centerY()
        val bmp = themedIcon(a)
        tmp.set(left + padX, midY - chip / 2f, left + padX + chip, midY + chip / 2f)
        c.drawBitmap(bmp, null, tmp, iconPaint)
        namePaint.textAlign = Paint.Align.LEFT
        c.drawText(name, left + padX + chip + gap, bottom - padY - namePaint.descent(), namePaint)
    }

    private fun themedIcon(a: AppEntry) =
        repo.icon(a, iconPx, themedOn, forceThemedOn, accent, ColorUtils.blendARGB(accent, Color.BLACK, 0.72f), circleOn)

    private fun drawEdit(c: Canvas) {
        val e = editing ?: return
        val target = bubbles.getOrNull(editTarget)
        val msg = when (target?.kind) {
            null -> "Drop on a category to move ${e.label}"
            Kind.HIDE -> "Let go to hide ${e.label}"
            Kind.CANCEL -> "Let go to leave it where it is"
            Kind.CATEGORY -> "Let go to move it to ${target?.cat?.name}"
        }
        drawCategoryName(c, msg, namePaint)
        drawIcon(c, themedIcon(e), fx, fy - iconPx * 0.6f, iconPx * 1.3f)
    }

    private fun makeShadow(b: Bitmap): Pair<Bitmap, IntArray> {
        val o = IntArray(2)
        val p = Paint().apply { maskFilter = BlurMaskFilter(4 * density, BlurMaskFilter.Blur.NORMAL) }
        return b.extractAlpha(p, o) to o
    }

    /**
     * Renders every visible app's icon, and its shadow, on a background thread with the current
     * look, so opening the launcher never has to stop and draw icons first. Called when the
     * overlay starts, when the screen turns on, after app installs and after look changes.
     */
    fun prewarm() {
        val gen = warmGen.incrementAndGet()
        val size = iconPx
        val themed = themedOn
        val force = forceThemedOn
        val tint = accent
        val themedBg = ColorUtils.blendARGB(accent, Color.BLACK, 0.72f)
        val circle = circleOn
        val shadows = shadowsOn
        warmer.execute {
            try {
                val list = repo.allApps().filter { !repo.isHidden(it) }
                for (a in list) {
                    if (warmGen.get() != gen) return@execute   // a newer warm-up took over
                    val b = repo.icon(a, size, themed, force, tint, themedBg, circle)
                    if (shadows && !shadowCache.containsKey(b)) shadowCache[b] = makeShadow(b)
                }
            } catch (e: Exception) {
                // Best effort: anything missed is simply drawn on first use.
            }
        }
    }

    /** A frosted panel: translucent gradient fill, hairline border. Sits over the blurred background. */
    private fun glass(c: Canvas, r: RectF, radius: Float) {
        val a = glassPaint.alpha
        glassPaint.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            0x38FFFFFF, 0x10FFFFFF, Shader.TileMode.CLAMP
        )
        glassPaint.alpha = a
        c.drawRoundRect(r, radius, radius, glassPaint)
        glassPaint.shader = null
        c.drawRoundRect(r, radius, radius, glassStroke)
    }

    private fun drawIcon(c: Canvas, b: Bitmap, cx: Float, cy: Float, size: Float) {
        if (size <= 1f) return
        val s = size / b.width
        if (shadowsOn) {
            val (sb, off) = shadowCache.getOrPut(b) { makeShadow(b) }
            val l = cx - size / 2f + off[0] * s
            val t = cy - size / 2f + off[1] * s + 2 * density
            tmp.set(l, t, l + sb.width * s, t + sb.height * s)
            c.drawBitmap(sb, null, tmp, shadowPaint)
        }
        tmp.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        c.drawBitmap(b, null, tmp, iconPaint)
    }
}
