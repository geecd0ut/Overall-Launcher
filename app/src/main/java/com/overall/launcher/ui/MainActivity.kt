package com.overall.launcher.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.overall.launcher.App
import com.overall.launcher.Backup
import com.overall.launcher.Fonts
import com.overall.launcher.startEdgeService

enum class Page(val title: String) {
    HOME("Overall Launcher"),
    HOTSPOTS("Edge hotspots"),
    LOOK("Look and feel"),
    CATEGORIES("Categories"),
    APPS("Apps"),
}

/** What the pages need from the activity. */
class UiState(
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
    val accessibilityOn: Boolean,
    val openAccessibilitySettings: () -> Unit,
    val versionName: String,
    val runSetup: () -> Unit,
    val requestOverlay: () -> Unit,
    val requestNotifications: () -> Unit,
    val exportBackup: () -> Unit,
    val importBackup: () -> Unit,
    val importFont: () -> Unit,
    val openServiceNotificationSettings: () -> Unit,
    val fontsVersion: Int,
)

class MainActivity : ComponentActivity() {

    private val overlayGranted = mutableStateOf(false)
    private val notificationsGranted = mutableStateOf(true)
    private val accessibilityOn = mutableStateOf(false)
    private val showSetup = mutableStateOf(false)
    private val page = mutableStateOf(Page.HOME)
    private val fontsVersion = mutableIntStateOf(0)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsGranted.value = it }

    private val exportDoc =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(Backup.export(this).toByteArray()) }
                toast("Backup saved")
            } catch (e: Exception) {
                toast("Couldn't save backup: ${e.message}")
            }
        }

    private val importDoc =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                val err = Backup.import(this, text)
                toast(err ?: "Backup restored")
                if (err == null) recreate()
            } catch (e: Exception) {
                toast("Couldn't read backup: ${e.message}")
            }
        }

    private val importFontDoc =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val key = try {
                Fonts.import(this, uri)
            } catch (e: Exception) {
                null
            }
            if (key == null) {
                toast("This is not a font file that Overall Launcher can use.")
            } else {
                fontsVersion.intValue++
                toast("Font added. Pick it under Font or Title font.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handlePageExtra(intent)
        val prefs = (application as App).prefs
        showSetup.value = !prefs.onboarded
        setContent {
            OverallTheme {
                val state = UiState(
                    overlayGranted = overlayGranted.value,
                    notificationsGranted = notificationsGranted.value,
                    accessibilityOn = accessibilityOn.value,
                    openAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    versionName = try {
                        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
                    } catch (e: Exception) {
                        "?"
                    },
                    runSetup = { showSetup.value = true },
                    requestOverlay = {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                        )
                    },
                    requestNotifications = {
                        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    exportBackup = { exportDoc.launch("overall-launcher-backup.json") },
                    importBackup = { importDoc.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    importFont = {
                        importFontDoc.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/octet-stream", "*/*"))
                    },
                    openServiceNotificationSettings = {
                        startActivity(
                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                                .putExtra(Settings.EXTRA_CHANNEL_ID, App.CH_SERVICE)
                        )
                    },
                    fontsVersion = fontsVersion.intValue,
                )
                if (showSetup.value) {
                    OnboardingScreen(state) {
                        prefs.onboarded = true
                        prefs.enabled = true
                        showSetup.value = false
                        page.value = Page.HOME
                        startEdgeService()
                    }
                } else {
                    Root(page = page.value, navigate = { page.value = it }, state = state)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePageExtra(intent)
    }

    override fun onResume() {
        super.onResume()
        overlayGranted.value = Settings.canDrawOverlays(this)
        accessibilityOn.value = com.overall.launcher.OverallAccessibilityService.instance != null
        notificationsGranted.value = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        startEdgeService()
    }

    private fun handlePageExtra(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_PAGE) ?: return
        Page.entries.firstOrNull { it.name == name }?.let { page.value = it }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_PAGE = "page"
    }
}

@Composable
fun OverallTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Root(page: Page, navigate: (Page) -> Unit, state: UiState) {
    BackHandler(enabled = page != Page.HOME) { navigate(Page.HOME) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page.title) },
                navigationIcon = {
                    if (page != Page.HOME) {
                        IconButton(onClick = { navigate(Page.HOME) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when (page) {
                Page.HOME -> HomePage(state, navigate)
                Page.HOTSPOTS -> HotspotsPage()
                Page.LOOK -> LookPage(state)
                Page.CATEGORIES -> CategoriesPage()
                Page.APPS -> AppsPage()
            }
        }
    }
}
