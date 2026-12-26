package com.overall.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.overall.launcher.Category
import com.overall.launcher.CategoryIcons
import com.overall.launcher.Defaults
import com.overall.launcher.Prefs
import com.overall.launcher.app

@Composable
fun CategoriesPage() {
    val repo = LocalContext.current.app.repo
    val version = rememberRepoVersion()
    val cats = remember(version) { repo.categories }
    val counts = remember(version) { cats.associate { it.id to repo.appsIn(it.id, Prefs.SORT_ALPHA).size } }

    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    var confirmDefaults by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            HintText("Categories with no visible apps are left off the launcher bar automatically. Other is where anything unrecognized goes, so it can't be deleted. A category you create only gets the apps you move into it.")
        }
        itemsIndexed(cats, key = { _, c -> c.id }) { i, c ->
            ListItem(
                leadingContent = { GlyphIcon(c.icon, MaterialTheme.colorScheme.primary, 32.dp) },
                headlineContent = { Text(c.name) },
                supportingContent = {
                    val n = counts[c.id] ?: 0
                    Text(if (n == 1) "1 app" else "$n apps")
                },
                trailingContent = {
                    Row {
                        IconButton(onClick = { repo.moveCategory(c.id, -1) }, enabled = i > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                        }
                        IconButton(onClick = { repo.moveCategory(c.id, 1) }, enabled = i < cats.size - 1) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                        }
                        IconButton(onClick = { editing = c }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { deleting = c }, enabled = c.id != Defaults.LOST) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete")
                        }
                    }
                },
                modifier = Modifier.clickable { editing = c }
            )
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Button(onClick = { adding = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("Add category", Modifier.padding(start = 6.dp))
                }
                TextButton(onClick = { confirmDefaults = true }) { Text("Restore defaults") }
            }
        }
    }

    editing?.let { c ->
        CategoryDialog(
            title = "Edit category",
            initialName = c.name,
            initialIcon = c.icon,
            onDismiss = { editing = null },
            onSave = { name, icon ->
                repo.updateCategory(c.id, name, icon)
                editing = null
            }
        )
    }
    if (adding) {
        CategoryDialog(
            title = "New category",
            initialName = "",
            initialIcon = "star",
            onDismiss = { adding = false },
            onSave = { name, icon ->
                repo.addCategory(name, icon)
                adding = false
            }
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${c.name}?") },
            text = { Text("Apps you moved into it go back to their automatic category. Apps that would normally land here go to Lost.") },
            confirmButton = {
                TextButton(onClick = {
                    repo.deleteCategory(c.id)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
    if (confirmDefaults) {
        AlertDialog(
            onDismissRequest = { confirmDefaults = false },
            title = { Text("Restore default categories?") },
            text = { Text("Brings back the standard categories with their original names and icons. Categories you made are removed.") },
            confirmButton = {
                TextButton(onClick = {
                    repo.resetCategories()
                    confirmDefaults = false
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmDefaults = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CategoryDialog(
    title: String,
    initialName: String,
    initialIcon: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(initialIcon) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Icon (scroll for more)", style = MaterialTheme.typography.labelLarge)
                // Fixed height that cuts the last visible row in half, so it's obvious there's more.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(48.dp),
                    modifier = Modifier.height(212.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(CategoryIcons.pickable) { key ->
                        val selected = key == icon
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { icon = key }
                        ) {
                            GlyphIcon(
                                key,
                                if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                26.dp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), icon) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
