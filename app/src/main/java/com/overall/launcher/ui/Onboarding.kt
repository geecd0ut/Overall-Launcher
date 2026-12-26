package com.overall.launcher.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.overall.launcher.Prefs
import com.overall.launcher.app

private enum class Step { WELCOME, MODE, PERMISSION, NOTIFICATIONS, DONE }

/**
 * First-run setup: what Overall Launcher is, the choice between standard and accessibility mode,
 * the permission that mode needs, optional notifications, and how to open the launcher.
 * Can be run again from the main settings screen.
 */
@Composable
fun OnboardingScreen(state: UiState, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.app.prefs
    var stepIdx by remember { mutableIntStateOf(0) }
    var mode by prefState({ prefs.overlayMode }, { prefs.overlayMode = it })
    var navArc by prefState({ prefs.navArc }, { prefs.navArc = it })
    val step = Step.entries[stepIdx]
    val needsNotifications = Build.VERSION.SDK_INT >= 33 && !state.notificationsGranted

    fun next() {
        var n = stepIdx + 1
        if (Step.entries[n] == Step.NOTIFICATIONS && !needsNotifications) n++
        stepIdx = n
    }

    fun back() {
        var n = stepIdx - 1
        if (n >= 0 && Step.entries[n] == Step.NOTIFICATIONS && !needsNotifications) n--
        stepIdx = n.coerceAtLeast(0)
    }

    BackHandler(enabled = stepIdx > 0) { back() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Progress dots
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Step.entries.forEachIndexed { i, _ ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (i <= stepIdx) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (i == stepIdx) 22.dp else 8.dp, height = 8.dp)
                    ) {}
                }
            }
            Spacer(Modifier.height(24.dp))

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                when (step) {
                    Step.WELCOME -> Welcome()
                    Step.MODE -> ModeChoice(mode) { mode = it }
                    Step.PERMISSION -> PermissionStep(state, mode, navArc) { navArc = it }
                    Step.NOTIFICATIONS -> NotificationsStep(state)
                    Step.DONE -> Done()
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                when (step) {
                    Step.WELCOME -> TextButton(onClick = onFinish) { Text("Skip setup") }
                    else -> TextButton(onClick = { back() }) { Text("Back") }
                }
                Spacer(Modifier.weight(1f))
                val granted = if (mode == Prefs.MODE_ACCESSIBILITY) state.accessibilityOn else state.overlayGranted
                val label = when (step) {
                    Step.WELCOME -> "Get started"
                    Step.PERMISSION -> if (granted) "Continue" else "Do this later"
                    Step.NOTIFICATIONS -> if (state.notificationsGranted) "Continue" else "Skip"
                    Step.DONE -> "Finish"
                    else -> "Continue"
                }
                Button(onClick = { if (step == Step.DONE) onFinish() else next() }) { Text(label) }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Welcome() {
    Title("Welcome to Overall Launcher")
    Body(
        "Your apps, one swipe away from any screen. Slide your thumb in from the edge, onto a " +
            "category, onto an app, and let go to open it."
    )
    Body("Setup takes about a minute: pick how the launcher is drawn, then give it the permission it needs.")
}

@Composable
private fun ModeChoice(mode: String, onPick: (String) -> Unit) {
    Title("How should it be drawn?")
    Body("Android gives apps two ways to appear on top of other apps. Both work the same once they're on.")
    ModeCard(
        selected = mode == Prefs.MODE_STANDARD,
        title = "Standard mode",
        subtitle = "Uses \"Display over other apps\"",
        points = listOf(
            "+ One switch to turn on",
            "− Android shows a \"displaying over other apps\" notice, and Play Protect may flag the app now and then",
            "− No Back / Home / Recents buttons",
        ),
    ) { onPick(Prefs.MODE_STANDARD) }
    Spacer(Modifier.height(12.dp))
    ModeCard(
        selected = mode == Prefs.MODE_ACCESSIBILITY,
        title = "Accessibility mode",
        subtitle = "Uses an accessibility service",
        points = listOf(
            "+ No system notice",
            "+ Unlocks the nav arc: Back, Home and Recents right inside the launcher",
            "− A few more taps to turn on, and Android shows its standard (scary-sounding) accessibility warning",
        ),
    ) { onPick(Prefs.MODE_ACCESSIBILITY) }
    Spacer(Modifier.height(12.dp))
    Body(
        "Either way, Overall Launcher never reads what's on your screen. The accessibility service only draws " +
            "the launcher and presses Back, Home and Recents when you ask. You can switch later under " +
            "advanced settings."
    )
}

@Composable
private fun ModeCard(selected: Boolean, title: String, subtitle: String, points: List<String>, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp)) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                points.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun PermissionStep(state: UiState, mode: String, navArc: Boolean, onNavArc: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    if (mode == Prefs.MODE_ACCESSIBILITY) {
        Title("Turn on the accessibility service")
        Status(state.accessibilityOn, "Accessibility service is on", "Not on yet")
        Body(
            "1. Tap the button below.\n" +
                "2. Find Overall Launcher. It may be under Downloaded apps or Installed apps.\n" +
                "3. Turn it on and accept Android's warning."
        )
        Button(onClick = state.openAccessibilitySettings) { Text("Open accessibility settings") }
        Spacer(Modifier.height(16.dp))
        Body(
            "Is the switch grayed out with a \"Restricted setting\" message? Android does that for apps " +
                "installed outside the Play Store. Open App info, tap ⋮ in the top corner, choose " +
                "\"Allow restricted settings\", then try again."
        )
        OutlinedButton(onClick = {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            )
        }) { Text("Open App info") }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onNavArc(!navArc) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Add the nav arc", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Back, Home and Recents on a small arc inside the categories",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = navArc, onCheckedChange = onNavArc)
        }
    } else {
        Title("Allow display over other apps")
        Status(state.overlayGranted, "Permission granted", "Not granted yet")
        Body("Tap the button, find Overall Launcher in the list if asked, and turn the switch on. Then come back here.")
        Button(onClick = state.requestOverlay) { Text("Open settings") }
    }
}

@Composable
private fun Status(ok: Boolean, okText: String, notText: String) {
    Text(
        if (ok) "✓  $okText" else "•  $notText",
        style = MaterialTheme.typography.titleSmall,
        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun NotificationsStep(state: UiState) {
    Title("Notifications (optional)")
    Status(state.notificationsGranted, "Notifications allowed", "Not allowed")
    Body(
        "Overall Launcher can tell you which category a newly installed app went into, so you can move it " +
            "with one tap. It also keeps a quiet \"Overall Launcher is ready\" notification, which you can " +
            "hide later in settings."
    )
    Button(onClick = state.requestNotifications) { Text("Allow notifications") }
}

@Composable
private fun Done() {
    Title("You're set")
    Body(
        "Try it now: swipe in from the right edge of the screen, about halfway down. Slide onto a " +
            "category, then onto an app, and let go."
    )
    Body(
        "Edges, sizes, colors, fonts and everything else are in settings. Turn on Show advanced " +
            "settings at the bottom of the main screen for the full set."
    )
}
