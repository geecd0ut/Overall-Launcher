@file:OptIn(ExperimentalMaterial3Api::class)

package com.overall.launcher.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import com.overall.launcher.LauncherView
import android.graphics.Typeface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.overall.launcher.Fonts
import com.overall.launcher.Prefs
import com.overall.launcher.app
import com.overall.launcher.startEdgeService
import com.overall.launcher.stopEdgeService
import kotlin.math.roundToInt

// ------------------------------------------------------------------ Home

@Composable
fun HomePage(state: UiState, navigate: (Page) -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.app.prefs
    var enabled by prefState({ prefs.enabled }, { prefs.enabled = it })
    var boot by prefState({ prefs.startOnBoot }, { prefs.startOnBoot = it })
    var notify by prefState({ prefs.notifyNewApps }, { prefs.notifyNewApps = it })
    var haptics by prefState({ prefs.haptics }, { prefs.haptics = it })
    var snap by prefState({ prefs.snap }, { prefs.snap = it })
    var longPress by prefState({ prefs.longPressEdit }, { prefs.longPressEdit = it })
    var sort by prefState({ prefs.sortMode }, { prefs.sortMode = it })
    var delay by prefState({ prefs.delayMs }, { prefs.delayMs = it })
    var orientation by prefState({ prefs.orientation }, { prefs.orientation = it })
    var layout by prefState({ prefs.layoutStyle }, { prefs.layoutStyle = it })
    var advanced by prefState({ prefs.advanced }, { prefs.advanced = it })
    var mode by prefState({ prefs.overlayMode }, { prefs.overlayMode = it })
    var navArc by prefState({ prefs.navArc }, { prefs.navArc = it })
    var navGap by prefState({ prefs.navGapDp }, { prefs.navGapDp = it })
    var navOrder by prefState({ prefs.navOrder }, { prefs.navOrder = it })
    var confirmReset by remember { mutableStateOf(false) }
    var showLicense by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize()) {
        val accessMode = mode == Prefs.MODE_ACCESSIBILITY
        if (accessMode && !state.accessibilityOn) item {
            PermissionCard(
                "Turn on the Overall Launcher accessibility service",
                "You picked accessibility mode. Find Overall Launcher under Accessibility (it may be in " +
                    "Downloaded apps or Installed apps) and turn it on.",
                "Open accessibility settings",
                state.openAccessibilitySettings
            )
        }
        if (!accessMode && !state.overlayGranted) item {
            PermissionCard(
                "Allow display over other apps",
                "Overall Launcher needs this to show the launcher on top of whatever you're doing. " +
                    "Find Overall Launcher in the list and turn it on.",
                "Open settings",
                state.requestOverlay
            )
        }
        if (!state.notificationsGranted && advanced) item {
            PermissionCard(
                "Allow notifications (optional)",
                "Used for the \"new app was sorted into…\" messages.",
                "Allow",
                state.requestNotifications
            )
        }

        item {
            SwitchRow("Overall Launcher enabled", "Swipe in from the screen edge to open the launcher", enabled) {
                enabled = it
                if (it) ctx.startEdgeService() else ctx.stopEdgeService()
            }
            ChoiceRow(
                "Launcher style",
                listOf(
                    Prefs.LAYOUT_ARC to "Arc: categories curve around your thumb",
                    Prefs.LAYOUT_CLASSIC to "Classic: column on the edge, grid of apps",
                ),
                layout
            ) { layout = it }

            SectionHeader("Customize")
            NavRow("Edge hotspots", "Which edges open the launcher, and where") { navigate(Page.HOTSPOTS) }
            NavRow("Look and feel", "Sizes, colors, fonts and effects") { navigate(Page.LOOK) }
            NavRow("Categories", "Rename, add, remove and reorder categories") { navigate(Page.CATEGORIES) }
            NavRow("Apps", "Rename apps, move them between categories, or hide them") { navigate(Page.APPS) }

            SectionHeader("Behavior")
            SwitchRow("Haptic feedback", "A little tick as you move over categories and apps", haptics) { haptics = it }
            SwitchRow("Touch snap", "Snap to the closest category or app", snap) { snap = it }
            SwitchRow("Start on boot", "Have the launcher ready after the phone restarts", boot) { boot = it }

            if (advanced) {
                SwitchRow(
                    "Hold to move or hide apps",
                    "In the launcher, keep your thumb on an app for a moment. Then drag it onto another " +
                        "category to move it, onto Hide to take it out of the launcher, or onto Cancel.",
                    longPress
                ) { longPress = it }
                ChoiceRow(
                    "Sort apps",
                    listOf(Prefs.SORT_ALPHA to "Alphabetically", Prefs.SORT_LAUNCHES to "Most launched first"),
                    sort
                ) { sort = it }
                ChoiceRow(
                    "Launcher delay",
                    listOf(0 to "None", 100 to "0.1 s", 200 to "0.2 s", 500 to "0.5 s", 1000 to "1 s", 2000 to "2 s"),
                    delay
                ) { delay = it }
                ChoiceRow(
                    "Active orientation",
                    listOf(Prefs.ORIENT_BOTH to "Portrait and landscape", Prefs.ORIENT_PORTRAIT to "Portrait only", Prefs.ORIENT_LANDSCAPE to "Landscape only"),
                    orientation
                ) { orientation = it }

                SectionHeader("How the launcher is drawn")
                ChoiceRow(
                    "Overlay mode",
                    listOf(
                        Prefs.MODE_STANDARD to "Standard: \"display over other apps\"",
                        Prefs.MODE_ACCESSIBILITY to "Accessibility: no system notice",
                    ),
                    mode
                ) {
                    mode = it
                    ctx.startEdgeService()
                }
                HintText(
                    "Accessibility mode draws the launcher through an accessibility service, so Android's " +
                        "\"displaying over other apps\" notice goes away. The service only draws the launcher " +
                        "and presses Back, Home and Recents for the nav arc; it doesn't read your screen."
                )
                SwitchRow(
                    "Nav arc",
                    if (state.accessibilityOn) "Back, Home and Recents on a small arc inside the categories (arc style)"
                    else "Back, Home and Recents on a small arc. Needs the accessibility service turned on.",
                    navArc
                ) { navArc = it }
                if (navArc) {
                    SliderRow("Nav buttons to categories", navGap.toFloat(), 12f..60f, steps = 11, valueLabel = { "${it.roundToInt()} dp" }) {
                        navGap = it.roundToInt()
                    }
                    HintText("Smaller tucks the nav buttons right up under the categories; larger moves them toward the edge.")
                    NavOrderEditor(navOrder) { navOrder = it }
                }
                if (navArc && !state.accessibilityOn) {
                    NavRow("Open accessibility settings", "Turn on Overall Launcher there") { state.openAccessibilitySettings() }
                }

                SectionHeader("Notifications")
                SwitchRow("Announce new apps", "Notify when a newly installed app is sorted into a category", notify) { notify = it }
                NavRow(
                    "Hide the \"Overall Launcher is ready\" notification",
                    "Turn off this notification's category. The launcher keeps working."
                ) { state.openServiceNotificationSettings() }
                HintText(
                    "Android may also show its own \"displaying over other apps\" notice. To hide that one, " +
                        "long-press it in your notification shade and turn it off."
                )

                SectionHeader("Maintenance")
                ListItem(
                    headlineContent = { Text("Re-sort all apps") },
                    supportingContent = { Text("Forget every manual move and hide, and go back to automatic categories") },
                    modifier = Modifier.clickable { confirmReset = true }
                )
                ListItem(
                    headlineContent = { Text("Back up settings") },
                    supportingContent = { Text("Save settings, categories and app choices to a file") },
                    modifier = Modifier.clickable { state.exportBackup() }
                )
                ListItem(
                    headlineContent = { Text("Restore from backup") },
                    modifier = Modifier.clickable { state.importBackup() }
                )
            }

            SectionHeader("Settings view")
            SwitchRow(
                "Show advanced settings",
                if (advanced) "Every option is shown" else "Only the essentials are shown. Turn on for the full set.",
                advanced
            ) { advanced = it }
            NavRow("Run setup again", "Permissions, and standard vs accessibility mode") { state.runSetup() }
            HintText("Overall Launcher, a fresh take on 5Primes' ReLaunch.\nBy gee.c, with assistance from Claude Code.")

            SectionHeader("Version ${state.versionName}")
            ReleaseNotes.forEach { HintText(it) }

            SectionHeader("Licenses")
            NavRow(
                "Google Sans Flex",
                "Copyright 2015 The Google Sans Flex Authors. SIL Open Font License 1.1."
            ) { showLicense = true }
        }
    }

    if (showLicense) {
        val text = remember {
            try {
                ctx.assets.open("OFL.txt").bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                "Google Sans Flex is licensed under the SIL Open Font License, Version 1.1 (openfontlicense.org)."
            }
        }
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("Google Sans Flex") },
            text = {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("Close") } }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Re-sort all apps?") },
            text = { Text("Every app goes back to its automatic category, and hidden apps come back. Your categories stay as they are.") },
            confirmButton = {
                TextButton(onClick = {
                    ctx.app.repo.resetManualChoices()
                    confirmReset = false
                }) { Text("Re-sort") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}

/** Top / middle / bottom list of the nav arc buttons, each with up and down arrows. */
@Composable
private fun NavOrderEditor(saved: String, onChange: (String) -> Unit) {
    val order = LauncherView.navOrderOf(saved)
    fun move(i: Int, by: Int) {
        val j = i + by
        if (j !in order.indices) return
        val m = order.toMutableList()
        m[i] = m[j].also { m[j] = m[i] }
        onChange(m.joinToString(",") { it.name.lowercase() })
    }
    Text(
        "Nav button order",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
    )
    order.forEachIndexed { i, nav ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                listOf("Top", "Middle", "Bottom")[i],
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(72.dp)
            )
            Text(
                when (nav) {
                    LauncherView.Nav.BACK -> "Back"
                    LauncherView.Nav.HOME -> "Home"
                    LauncherView.Nav.RECENTS -> "Recent apps"
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { move(i, -1) }, enabled = i > 0) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
            }
            IconButton(onClick = { move(i, 1) }, enabled = i < order.lastIndex) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
            }
        }
    }
    HintText("The middle button sits straight in from where your thumb comes in, so a swipe that was meant to be a Back gesture lands on it.")
}

/** Shown at the bottom of the main screen: this version's changes only. */
private val ReleaseNotes = listOf("Initial public release.")

// ------------------------------------------------------------------ Hotspots

@Composable
fun HotspotsPage() {
    val ctx = LocalContext.current
    val prefs = ctx.app.prefs
    val config = LocalConfiguration.current
    // Which physical screen this page is on: a foldable's cover and inner screens each keep their own set.
    val screen = remember(config) { Prefs.screenOf(ctx) }
    var hs by remember(screen) { mutableStateOf(prefs.hotspot(screen)) }
    var hint by prefState({ prefs.edgeHint }, { prefs.edgeHint = it })
    var hintOpacity by prefState({ prefs.hintOpacity }, { prefs.hintOpacity = it })
    fun update(n: com.overall.launcher.Hotspot) {
        hs = n
        prefs.setHotspot(screen, n)
    }

    // Tint the strips while this page is actually on screen: not after you've gone Home,
    // folded the phone or switched apps.
    val lifecycle = (ctx as androidx.activity.ComponentActivity).lifecycle
    DisposableEffect(lifecycle, screen) {
        prefs.noteScreen(screen)
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> prefs.showHotspots = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> prefs.showHotspots = false
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            prefs.showHotspots = false
        }
    }

    val lengthDp = ((hs.bottom - hs.top) * config.screenHeightDp).roundToInt()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            val others = prefs.knownScreens().filter { it.key != screen.key }
            val largest = others.all { it.areaPx < screen.areaPx }
            SectionHeader(
                when {
                    others.isEmpty() -> "This screen"
                    largest -> "Larger screen (inner)"
                    else -> "Smaller screen (cover)"
                }
            )
            HintText(
                if (others.isEmpty())
                    "Each screen keeps its own hotspots. On a foldable, open this page on the other screen to set that one separately."
                else
                    "Each screen keeps its own hotspots, so changing these won't move the other screen's. Open this page on the other screen to set that one."
            )
            others.maxByOrNull { it.areaPx }?.let { o ->
                NavRow(
                    if (o.areaPx > screen.areaPx) "Copy from the larger screen" else "Copy from the smaller screen",
                    "Same edges, width and position (as a share of the screen's height)"
                ) { update(prefs.hotspot(o)) }
            }
            HintText("The strips are tinted while this page is open so you can see them.")

            SwitchRow("Left edge", null, hs.leftOn) { update(hs.copy(leftOn = it)) }
            SwitchRow("Right edge", null, hs.rightOn) { update(hs.copy(rightOn = it)) }
            SwitchRow("Show edge hint", "A faint frosted strip on the edge marking where to swipe", hint) { hint = it }
            if (hint) {
                SliderRow("Hint visibility", hintOpacity.toFloat(), 10f..100f, steps = 17, valueLabel = { "${it.roundToInt()}%" }) {
                    hintOpacity = it.roundToInt()
                }
            }

            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row {
                    Text("Position on the edge", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("about $lengthDp dp long", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RangeSlider(
                    value = hs.top..hs.bottom,
                    onValueChange = { r ->
                        if (r.endInclusive - r.start >= 0.05f) update(hs.copy(top = r.start, bottom = r.endInclusive))
                    },
                    valueRange = 0f..1f
                )
                Row {
                    Text("Top of screen", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("Bottom", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (lengthDp > 200) {
                HintText(
                    "With gesture navigation, Android only lets an app claim about 200 dp of each edge from the " +
                        "Back gesture, so the strip is trimmed to 200 dp around the middle of this range. " +
                        "(With 3-button navigation it uses the full range.)"
                )
            }
            SliderRow(
                "Strip width",
                hs.widthDp.toFloat(),
                8f..40f,
                steps = 31,
                valueLabel = { "${it.roundToInt()} dp" }
            ) { update(hs.copy(widthDp = it.roundToInt())) }
            HintText("Wider is easier to hit but more likely to catch taps meant for apps underneath.")
        }
    }
}

// ------------------------------------------------------------------ Look & feel

@Composable
fun LookPage(state: UiState) {
    val ctx = LocalContext.current
    val prefs = ctx.app.prefs
    var iconSize by prefState({ prefs.iconSizeDp }, { prefs.iconSizeDp = it })
    var bubbleSize by prefState({ prefs.bubbleSizeDp }, { prefs.bubbleSizeDp = it })
    var gridColumns by prefState({ prefs.gridColumns }, { prefs.gridColumns = it })
    var titleSize by prefState({ prefs.titleSizeSp }, { prefs.titleSizeSp = it })
    var font by prefState({ prefs.fontFamily }, { prefs.fontFamily = it })
    var themed by prefState({ prefs.themedIcons }, { prefs.themedIcons = it })
    var forceThemed by prefState({ prefs.forceThemed }, { prefs.forceThemed = it })
    var shape by prefState({ prefs.iconShape }, { prefs.iconShape = it })
    var perArc by prefState({ prefs.arcMaxPerRow }, { prefs.arcMaxPerRow = it })
    var edge by prefState({ prefs.edgeOffsetDp }, { prefs.edgeOffsetDp = it })
    var curve by prefState({ prefs.arcCurvePct }, { prefs.arcCurvePct = it })
    var catSpacing by prefState({ prefs.catSpacingPct }, { prefs.catSpacingPct = it })
    var corner by prefState({ prefs.titleCorner }, { prefs.titleCorner = it })
    var anims by prefState({ prefs.animations }, { prefs.animations = it })
    var sticky by prefState({ prefs.stickySelect }, { prefs.stickySelect = it })
    var nameWeight by prefState({ prefs.appNameWeight }, { prefs.appNameWeight = it })
    var titleFont by prefState({ prefs.titleFont }, { prefs.titleFont = it })
    var titleWeight by prefState({ prefs.titleWeight }, { prefs.titleWeight = it })
    var shadows by prefState({ prefs.shadows }, { prefs.shadows = it })
    var glass by prefState({ prefs.glassPanels }, { prefs.glassPanels = it })
    var blur by prefState({ prefs.blurDp }, { prefs.blurDp = it })
    var dim by prefState({ prefs.dimPercent }, { prefs.dimPercent = it })
    var dimColor by prefState({ prefs.dimColor }, { prefs.dimColor = it })
    var accent by prefState({ prefs.accentColor }, { prefs.accentColor = it })
    var text by prefState({ prefs.textColor }, { prefs.textColor = it })
    var nameFollows by prefState({ prefs.nameFollowsThumb }, { prefs.nameFollowsThumb = it })
    val advanced = prefs.advanced
    val classic = prefs.layoutStyle == Prefs.LAYOUT_CLASSIC
    val fonts = remember(state.fontsVersion) { Fonts.all(ctx) }
    val fontOf: (String) -> FontFamily = { FontFamily(Fonts.typeface(ctx, it)) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionHeader("Size and reach")
            SliderRow("App icon size", iconSize.toFloat(), 32f..88f, steps = 13, valueLabel = { "${it.roundToInt()} dp" }) {
                iconSize = it.roundToInt()
            }
            SliderRow("Category bubble size", bubbleSize.toFloat(), 16f..36f, steps = 9, valueLabel = { "${(it * 2).roundToInt()} dp" }) {
                bubbleSize = it.roundToInt()
            }
            if (classic) {
                ChoiceRow(
                    "App grid width",
                    listOf(0 to "As wide as fits", 2 to "2 columns", 3 to "3 columns", 4 to "4 columns", 5 to "5 columns", 6 to "6 columns"),
                    gridColumns
                ) { gridColumns = it }
                HintText("Fewer columns keeps the apps close to the edge, within reach of your thumb.")
            } else {
                ChoiceRow(
                    "Apps per arc",
                    listOf(0 to "As many as fit") + (3..10).map { it to "Up to $it, then start another arc" },
                    perArc
                ) { perArc = it }
                HintText("Each arc is centered on the category you're on, so the apps are a short slide away. Smaller icons and bubbles also pull everything closer to your thumb.")
                SliderRow("Arc curve", curve.toFloat(), 0f..100f, steps = 19, valueLabel = {
                    val v = it.roundToInt()
                    when {
                        v <= 20 -> "Gentle"
                        v >= 80 -> "Round"
                        else -> "$v%"
                    }
                }) { curve = it.roundToInt() }
                SliderRow("Category spacing", catSpacing.toFloat(), 220f..340f, steps = 11, valueLabel = {
                    val v = it.roundToInt()
                    when {
                        v <= 230 -> "Tight"
                        v >= 330 -> "Roomy"
                        else -> "${((v - 220) / 1.2f).roundToInt()}%"
                    }
                }) { catSpacing = it.roundToInt() }
                HintText(
                    "A gentler curve and more spacing both make the arc taller. If it won't fit on the screen, " +
                        "the spacing is tightened automatically. Fewer or smaller category bubbles leave more room."
                )
            }

            SliderRow("Distance from edge", edge.toFloat(), -8f..100f, steps = 26, valueLabel = {
                val v = it.roundToInt()
                if (v == 0) "Default" else if (v > 0) "$v dp further in" else "${-v} dp closer"
            }) { edge = it.roundToInt() }
            HintText("Moves the categories away from the edge you swipe from, if they feel too close.")
            ChoiceRow(
                "Category title position",
                listOf(Prefs.CORNER_TOP to "Top corner", Prefs.CORNER_BOTTOM to "Bottom corner"),
                corner
            ) { corner = it }
            HintText("The title sits in the corner away from your swiping edge, and the apps make room for it.")

            SwitchRow(
                "Sticky selection",
                "Once a category or app is lit, it stays lit until your thumb is clearly on the next one, and heading out toward a category's apps never switches categories on the way",
                sticky
            ) { sticky = it }

            SectionHeader("Colors")
            ColorRow("Accent", accent, allowSystem = true) { accent = it }
            ColorRow("Text", text) { text = it }

            SectionHeader("Background")
            SliderRow("Background dimming", dim.toFloat(), 0f..95f, steps = 18, valueLabel = { "${it.roundToInt()}%" }) {
                dim = it.roundToInt()
            }
            SliderRow("Background blur", blur.toFloat(), 0f..60f, steps = 11, valueLabel = { if (it < 1f) "Off" else "${it.roundToInt()} dp" }) {
                blur = it.roundToInt()
            }
            HintText("Blur turns itself off in battery saver. You'll just get the dimming then.")
            if (advanced) {
                ColorRow("Dimming color", dimColor) { dimColor = it }
            }

            SectionHeader("App icons")
            ChoiceRow(
                "Icon shape",
                listOf(Prefs.SHAPE_ORIGINAL to "As the app or phone draws it", Prefs.SHAPE_CIRCLE to "Circle"),
                shape
            ) { shape = it }
            SwitchRow("Themed app icons", "Single-color icons tinted to your accent color (always round)", themed) { themed = it }
            if (advanced) {
                SwitchRow(
                    "Re-theme the rest",
                    "For apps that don't include a themed icon, make one from their normal icon",
                    forceThemed,
                    enabled = themed
                ) { forceThemed = it }
            }

            if (advanced) {
                SectionHeader("Text")
                ChoiceRow("Font", fonts, font, fontOf = fontOf) { font = it }
                SwitchRow(
                    "App name follows your thumb",
                    "On: the name floats above your fingertip. Off: it sits still, just above the lit app.",
                    nameFollows
                ) { nameFollows = it }
                ChoiceRow(
                    "App name weight",
                    listOf(300 to "Light", 400 to "Regular", 500 to "Medium", 700 to "Bold", 900 to "Black"),
                    nameWeight
                ) { nameWeight = it }

                SectionHeader("Category title")
                SliderRow("Title size", titleSize.toFloat(), 28f..96f, steps = 16, valueLabel = { "${it.roundToInt()} sp" }) {
                    titleSize = it.roundToInt()
                }
                ChoiceRow("Title font", fonts, titleFont, fontOf = fontOf) { titleFont = it }
                ChoiceRow(
                    "Title weight",
                    listOf(100 to "Thin", 300 to "Light", 400 to "Regular", 500 to "Medium", 700 to "Bold", 900 to "Black"),
                    titleWeight
                ) { titleWeight = it }
                NavRow(
                    "Add a font file",
                    "Use any .ttf or .otf font, for example one downloaded from fonts.google.com"
                ) { state.importFont() }
                HintText("Imported fonts show up at the bottom of both font lists. Not every font has every weight.")

                SectionHeader("Effects")
                SwitchRow("Frosted glass", "Frosted panels behind the categories and the apps", glass) { glass = it }
                SwitchRow("Drop shadows", "Soft shadows under icons and text", shadows) { shadows = it }
                SwitchRow(
                    "Animations",
                    "Fly-in and fly-out, apps fanning out, and a little bounce when something lights up",
                    anims
                ) { anims = it }
            } else {
                HintText("Fonts, text weights and frosted glass are under Show advanced settings on the main screen.")
            }
        }
    }
}
