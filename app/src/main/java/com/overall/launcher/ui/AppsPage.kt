package com.overall.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.overall.launcher.AppEntry
import com.overall.launcher.app

@Composable
fun AppsPage() {
    val repo = LocalContext.current.app.repo
    val version = rememberRepoVersion()
    var query by rememberSaveable { mutableStateOf("") }
    var hiddenOnly by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<AppEntry?>(null) }

    val all = remember(version) { repo.allApps() }
    val shown = all.filter {
        (query.isBlank() || it.label.contains(query, ignoreCase = true)) && (!hiddenOnly || repo.isHidden(it))
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text("Search apps") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            FilterChip(selected = hiddenOnly, onClick = { hiddenOnly = !hiddenOnly }, label = { Text("Hidden only") })
            Text(
                "Tap an app to rename it or change its category. The switch shows or hides it in the launcher.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.key }) { a ->
                AppRow(a, version) { picking = a }
            }
        }
    }

    picking?.let { a ->
        AppDialog(a, version, onDone = { picking = null })
    }
}

/** Rename an app and pick its category. Category taps apply immediately; Done saves the name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppDialog(a: AppEntry, version: Int, onDone: () -> Unit) {
    val repo = LocalContext.current.app.repo
    var name by remember(a.key) { mutableStateOf(a.label) }
    val current = remember(a.key, version) { repo.categoryOf(a) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(a.originalLabel) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name in Overall Launcher") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (name != a.originalLabel) {
                    TextButton(onClick = { name = a.originalLabel }) { Text("Use the app's own name") }
                }
                Text("Category", style = MaterialTheme.typography.labelLarge)
                // Every category as a chip, so they're all visible without scrolling.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    repo.categories.forEach { c ->
                        FilterChip(
                            selected = c.id == current,
                            onClick = { repo.setCategory(a, c.id) },
                            label = { Text(if (c.id == a.autoCategory) "${c.name} (auto)" else c.name) },
                            leadingIcon = { GlyphIcon(c.icon, MaterialTheme.colorScheme.primary, 18.dp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.trim() != a.label) repo.setCustomLabel(a, name)
                onDone()
            }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

@Composable
private fun AppRow(a: AppEntry, version: Int, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val repo = ctx.app.repo
    val px = with(LocalDensity.current) { 40.dp.roundToPx() }
    val icon = remember(a.key, version) { repo.icon(a, px, false, false, 0, 0).asImageBitmap() }
    val hidden = repo.isHidden(a)
    val cat = repo.categoryName(repo.categoryOf(a))
    ListItem(
        leadingContent = { Image(icon, contentDescription = null, modifier = Modifier.size(40.dp)) },
        headlineContent = { Text(a.label) },
        supportingContent = {
            val renamed = if (a.label != a.originalLabel) " · was “${a.originalLabel}”" else ""
            Text((if (hidden) "Hidden · $cat" else cat) + renamed)
        },
        trailingContent = {
            Switch(checked = !hidden, onCheckedChange = { show -> repo.setHidden(a, !show) })
        },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
