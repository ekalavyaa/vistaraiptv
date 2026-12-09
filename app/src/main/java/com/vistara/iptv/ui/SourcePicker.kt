package com.vistara.iptv.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vistara.iptv.source.Source
import com.vistara.iptv.source.SourceValidator

/** Source selector shown in the header: current source name with a dropdown of all sources. */
@Composable
fun SourcePicker(
    sources: List<Source>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onAddRequest: () -> Unit,
    onRemove: (Source) -> Unit,
    hideInsecure: Boolean,
    insecureCount: Int,
    onHideInsecureChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = sources.firstOrNull { it.id == selectedId }

    Box(modifier) {
        Row(
            Modifier
                .focusRing(RoundedCornerShape(8.dp), MaterialTheme.colorScheme.primary)
                .clickable { expanded = true }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                selected?.name ?: "Choose source",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = "Change source",
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sources.forEach { source ->
                DropdownMenuItem(
                    text = {
                        Text(
                            source.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (source.id == selectedId) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                    },
                    leadingIcon = {
                        if (source.id == selectedId) {
                            Icon(Icons.Default.Done, contentDescription = "Selected", modifier = Modifier.size(18.dp))
                        } else {
                            Box(Modifier.size(18.dp))
                        }
                    },
                    trailingIcon = if (!source.builtIn) {
                        {
                            IconButton(onClick = {
                                expanded = false
                                onRemove(source)
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Remove ${source.name}")
                            }
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(source.id)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Add playlist URL") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = {
                    expanded = false
                    onAddRequest()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (hideInsecure) "Hiding $insecureCount non-https channels" else "Hide non-https channels ($insecureCount)",
                    )
                },
                leadingIcon = {
                    Switch(checked = hideInsecure, onCheckedChange = null, modifier = Modifier.size(width = 40.dp, height = 24.dp))
                },
                onClick = { onHideInsecureChange(!hideInsecure) },
            )
        }
    }
}

@Composable
fun AddSourceDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String) -> String?,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val message = onAdd(name, url)
        if (message == null) onDismiss() else error = message
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add playlist") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        error = null
                    },
                    label = { Text("Playlist URL (.m3u / .m3u8)") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (SourceValidator.isInsecure(url)) {
                    Text(
                        "This link is not encrypted. Anyone on your network can read it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    "Only add playlists you are allowed to watch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = ::submit) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun RemoveSourceDialog(
    source: Source,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove playlist?") },
        text = { Text("\"${source.name}\" will be removed from your sources. Favorites you saved stay saved.") },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
