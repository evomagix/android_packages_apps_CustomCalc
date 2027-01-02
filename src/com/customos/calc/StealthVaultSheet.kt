/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun VaultPinSetupDialog(
    isChangePin: Boolean,
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
        title = {
            Text(
                stringResource(
                    if (isChangePin) R.string.vault_change_pin_title else R.string.vault_setup_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(
                        if (isChangePin) R.string.vault_change_pin_desc else R.string.vault_setup_desc
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(StealthVaultStore.MAX_PIN_LENGTH)
                        pin = digits
                        errorRes = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.vault_pin_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(StealthVaultStore.MAX_PIN_LENGTH)
                        confirmPin = digits
                        errorRes = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.vault_pin_confirm_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = errorRes != null,
                    supportingText = errorRes?.let { res -> { Text(stringResource(res)) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        !StealthVaultStore.isValidPin(pin) -> {
                            errorRes = R.string.vault_pin_error_length
                        }
                        pin != confirmPin -> {
                            errorRes = R.string.vault_pin_error_mismatch
                        }
                        else -> onPinConfirmed(pin)
                    }
                }
            ) {
                Text(stringResource(R.string.vault_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vault_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StealthVaultScreen(
    store: StealthVaultStore,
    onLock: () -> Unit,
) {
    BackHandler { onLock() }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var vaultData by remember { mutableStateOf(store.loadVault()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showChangePin by remember { mutableStateOf(false) }

    var editingNote by remember { mutableStateOf<VaultNote?>(null) }
    var showAddNote by remember { mutableStateOf(false) }

    var editingLink by remember { mutableStateOf<VaultLink?>(null) }
    var showAddLink by remember { mutableStateOf(false) }

    var showAppPicker by remember { mutableStateOf(false) }

    fun persist(updated: VaultData) {
        vaultData = updated
        store.saveVault(updated)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.vault_title),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showChangePin = true }) {
                        Icon(
                            Icons.Rounded.Key,
                            contentDescription = stringResource(R.string.vault_change_pin_title),
                        )
                    }
                    IconButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLock()
                    }) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.vault_lock),
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    when (selectedTab) {
                        0 -> {
                            editingNote = null
                            showAddNote = true
                        }
                        1 -> {
                            editingLink = null
                            showAddLink = true
                        }
                        2 -> showAppPicker = true
                    }
                }
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.vault_add),
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.vault_tab_notes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.vault_tab_links), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.vault_tab_apps), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
                )
            }

            when (selectedTab) {
                0 -> VaultNotesTab(
                    notes = vaultData.notes,
                    onEdit = { note ->
                        editingNote = note
                        showAddNote = true
                    },
                    onCopy = { note ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        copySensitive(context, note.body.ifBlank { note.title }, sensitive = true)
                    },
                    onDelete = { note ->
                        persist(vaultData.copy(notes = vaultData.notes.filterNot { it.id == note.id }))
                    },
                )
                1 -> VaultLinksTab(
                    links = vaultData.links,
                    onEdit = { link ->
                        editingLink = link
                        showAddLink = true
                    },
                    onCopy = { link ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        copySensitive(context, link.value, sensitive = link.isSecret)
                    },
                    onOpen = { link ->
                        openLinkSafely(context, link.value)
                    },
                    onDelete = { link ->
                        persist(vaultData.copy(links = vaultData.links.filterNot { it.id == link.id }))
                    },
                )
                2 -> VaultAppsTab(
                    apps = vaultData.apps,
                    onLaunch = { app ->
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                        if (launchIntent != null) {
                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(launchIntent) }
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.vault_app_not_installed),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onRemove = { app ->
                        persist(vaultData.copy(apps = vaultData.apps.filterNot { it.packageName == app.packageName }))
                    },
                )
            }
        }
    }

    if (showAddNote) {
        VaultNoteEditorDialog(
            initial = editingNote,
            onDismiss = {
                showAddNote = false
                editingNote = null
            },
            onSave = { title, body ->
                val now = System.currentTimeMillis()
                val existing = editingNote
                val nextNotes = if (existing != null) {
                    vaultData.notes.map {
                        if (it.id == existing.id) it.copy(title = title, body = body, updatedAt = now) else it
                    }
                } else {
                    listOf(VaultNote(title = title, body = body, updatedAt = now)) + vaultData.notes
                }
                persist(vaultData.copy(notes = nextNotes))
                showAddNote = false
                editingNote = null
            }
        )
    }

    if (showAddLink) {
        VaultLinkEditorDialog(
            initial = editingLink,
            onDismiss = {
                showAddLink = false
                editingLink = null
            },
            onSave = { label, value, isSecret ->
                val now = System.currentTimeMillis()
                val existing = editingLink
                val nextLinks = if (existing != null) {
                    vaultData.links.map {
                        if (it.id == existing.id) {
                            it.copy(label = label, value = value, isSecret = isSecret, updatedAt = now)
                        } else {
                            it
                        }
                    }
                } else {
                    listOf(
                        VaultLink(label = label, value = value, isSecret = isSecret, updatedAt = now)
                    ) + vaultData.links
                }
                persist(vaultData.copy(links = nextLinks))
                showAddLink = false
                editingLink = null
            }
        )
    }

    if (showAppPicker) {
        VaultAppPickerDialog(
            selectedPackages = vaultData.apps.map { it.packageName }.toSet(),
            onDismiss = { showAppPicker = false },
            onSave = { selected ->
                persist(vaultData.copy(apps = selected))
                showAppPicker = false
            }
        )
    }

    if (showChangePin) {
        VaultPinSetupDialog(
            isChangePin = true,
            onDismiss = { showChangePin = false },
            onPinConfirmed = { newPin ->
                if (store.changePin(newPin)) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.vault_pin_updated),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                showChangePin = false
            }
        )
    }
}

@Composable
private fun VaultNotesTab(
    notes: List<VaultNote>,
    onEdit: (VaultNote) -> Unit,
    onCopy: (VaultNote) -> Unit,
    onDelete: (VaultNote) -> Unit,
) {
    if (notes.isEmpty()) {
        VaultEmptyState(
            icon = Icons.Rounded.Description,
            message = stringResource(R.string.vault_notes_empty),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(notes, key = { it.id }) { note ->
            Card(
                onClick = { onEdit(note) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = note.title.ifBlank { stringResource(R.string.vault_untitled_note) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (note.body.isNotBlank()) {
                            Text(
                                text = note.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row {
                        IconButton(onClick = { onCopy(note) }) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onDelete(note) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.vault_delete),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun VaultLinksTab(
    links: List<VaultLink>,
    onEdit: (VaultLink) -> Unit,
    onCopy: (VaultLink) -> Unit,
    onOpen: (VaultLink) -> Unit,
    onDelete: (VaultLink) -> Unit,
) {
    if (links.isEmpty()) {
        VaultEmptyState(
            icon = Icons.Rounded.Link,
            message = stringResource(R.string.vault_links_empty),
        )
        return
    }
    val revealed = remember { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(links, key = { it.id }) { item ->
            val isRevealed = !item.isSecret || (revealed[item.id] == true)
            val isUrl = looksLikeUrl(item.value)

            Card(
                onClick = { onEdit(item) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = item.label.ifBlank { stringResource(R.string.vault_untitled_entry) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isRevealed) item.value else "••••••••••••",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = if (item.isSecret) FontFamily.Monospace else FontFamily.Default,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row {
                        if (item.isSecret) {
                            IconButton(onClick = { revealed[item.id] = !isRevealed }) {
                                Icon(
                                    if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(R.string.vault_toggle_reveal),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (isUrl) {
                            IconButton(onClick = { onOpen(item) }) {
                                Icon(
                                    Icons.Rounded.OpenInNew,
                                    contentDescription = stringResource(R.string.vault_open_link),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        IconButton(onClick = { onCopy(item) }) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onDelete(item) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.vault_delete),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun VaultAppsTab(
    apps: List<VaultAppShortcut>,
    onLaunch: (VaultAppShortcut) -> Unit,
    onRemove: (VaultAppShortcut) -> Unit,
) {
    if (apps.isEmpty()) {
        VaultEmptyState(
            icon = Icons.Rounded.Apps,
            message = stringResource(R.string.vault_apps_empty),
        )
        return
    }
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(apps, key = { it.packageName }) { app ->
            val iconBitmap = remember(app.packageName) {
                loadAppIconBitmap(context, app.packageName)
            }
            Card(
                onClick = { onLaunch(app) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Apps,
                                contentDescription = null,
                                modifier = Modifier.size(36.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { onRemove(app) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.vault_delete),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun VaultEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VaultNoteEditorDialog(
    initial: VaultNote?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember { mutableStateOf(initial?.body.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.vault_new_note else R.string.vault_edit_note
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.vault_note_title_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    minLines = 4,
                    maxLines = 8,
                    label = { Text(stringResource(R.string.vault_note_body_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() || body.isNotBlank(),
                onClick = { onSave(title.trim(), body.trim()) }
            ) {
                Text(stringResource(R.string.vault_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vault_cancel))
            }
        }
    )
}

@Composable
private fun VaultLinkEditorDialog(
    initial: VaultLink?,
    onDismiss: () -> Unit,
    onSave: (label: String, value: String, isSecret: Boolean) -> Unit,
) {
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var value by remember { mutableStateOf(initial?.value.orEmpty()) }
    var isSecret by remember { mutableStateOf(initial?.isSecret ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.vault_new_link else R.string.vault_edit_link
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.vault_link_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    minLines = 1,
                    maxLines = 4,
                    label = { Text(stringResource(R.string.vault_link_value_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.vault_mask_value),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = isSecret,
                        onCheckedChange = { isSecret = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onSave(label.trim(), value.trim(), isSecret) }
            ) {
                Text(stringResource(R.string.vault_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vault_cancel))
            }
        }
    )
}

@Composable
private fun VaultAppPickerDialog(
    selectedPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (List<VaultAppShortcut>) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<VaultAppShortcut>?>(null) }
    val checked = remember {
        mutableStateMapOf<String, Boolean>().apply {
            selectedPackages.forEach { put(it, true) }
        }
    }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val lbl = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    VaultAppShortcut(packageName = pkg, label = lbl)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_pick_apps_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text(stringResource(R.string.vault_search_apps)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val all = installedApps
                if (all == null) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(240.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    val filtered = remember(all, query) {
                        val q = query.trim().lowercase()
                        if (q.isEmpty()) all
                        else all.filter {
                            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                        }
                    }
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isSelected = checked[app.packageName] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { checked[app.packageName] = !isSelected }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked[app.packageName] = it },
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val all = installedApps.orEmpty()
                    val selected = all.filter { checked[it.packageName] == true }
                    onSave(selected)
                }
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.vault_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vault_cancel))
            }
        }
    )
}

private fun looksLikeUrl(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
}

private fun openLinkSafely(context: Context, rawUrl: String) {
    val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return
    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun copySensitive(context: Context, text: String, sensitive: Boolean) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("Vault", text).apply {
        if (sensitive) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
}

private fun loadAppIconBitmap(context: Context, packageName: String): ImageBitmap? = runCatching {
    context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
}.getOrNull()
