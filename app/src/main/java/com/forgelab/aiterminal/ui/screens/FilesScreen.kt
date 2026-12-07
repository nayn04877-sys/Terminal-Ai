package com.forgelab.aiterminal.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.NavTab
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun FilesScreen(vm: MainViewModel) {
    val currentDir by vm.currentBrowserDir.collectAsState()
    val entries by vm.browserEntries.collectAsState()
    val settings by vm.settingsRepository.settings.collectAsState()
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var createDialogMode by remember { mutableStateOf<String?>(null) }
    var newItemName by remember { mutableStateOf("") }
    var renameTargetPath by remember { mutableStateOf<String?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }
    var showSafRationale by remember { mutableStateOf(false) }
    var storageStatusMsg by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "imported_file"
            vm.importDocumentUri(uri, fallbackName)
            storageStatusMsg = "Imported '$fallbackName' into $currentDir"
        } else {
            storageStatusMsg = "Import cancelled (no document selected)."
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        val src = pendingExportPath
        if (uri != null && src != null) {
            vm.exportFileToUri(src, uri)
            storageStatusMsg = "Exported file to Android shared storage."
        } else {
            storageStatusMsg = "Export cancelled."
        }
        pendingExportPath = null
    }

    val safTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                vm.updateSettings { it.copy(safStorageUri = uri.toString()) }
                storageStatusMsg = "Persistable SAF folder permission granted."
            } catch (e: SecurityException) {
                storageStatusMsg = "Could not retain folder access. Select the folder again and grant access. ${e.message.orEmpty()}"
            } catch (e: IllegalArgumentException) {
                storageStatusMsg = "The selected folder provider did not grant persistent access. Select another folder."
            }
        } else {
            storageStatusMsg = "Folder access cancelled or denied."
        }
    }

    val filteredEntries = remember(entries, searchQuery) {
        if (searchQuery.isBlank()) entries
        else entries.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Linux File Manager", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(currentDir, color = ForgeLabColors.NeonCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
            Row {
                IconButton(onClick = { createDialogMode = "file" }) {
                    Icon(Icons.Default.NoteAdd, contentDescription = "New File", tint = ForgeLabColors.NeonCyan)
                }
                IconButton(onClick = { createDialogMode = "dir" }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder", tint = ForgeLabColors.ForgePurple)
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search files by name...", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(onClick = { vm.refreshFiles("/home/forgelab") }) {
                Text("/home/forgelab", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
            }
            OutlinedButton(onClick = { vm.refreshFiles("/workspace") }) {
                Text("/workspace", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
            }
            OutlinedButton(onClick = { vm.refreshFiles("/workspace/python_projects") }) {
                Text("Python Projects", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
            }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                Text("Import File", fontSize = 11.sp, color = ForgeLabColors.NeonCyan)
            }
            OutlinedButton(onClick = { showSafRationale = true }) {
                Text("SAF Folder Access", fontSize = 11.sp, color = ForgeLabColors.ForgePurple)
            }
        }

        storageStatusMsg?.let { msg ->
            Text(msg, color = ForgeLabColors.NeonCyan, fontSize = 11.sp)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filteredEntries) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(6.dp))
                        .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(6.dp))
                        .clickable {
                            if (entry.isDirectory) {
                                vm.refreshFiles(entry.absolutePath)
                            } else {
                                vm.openFileInEditor(entry.absolutePath)
                                vm.selectTab(NavTab.CODE_EDITOR)
                            }
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                        contentDescription = null,
                        tint = if (entry.isDirectory) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, color = ForgeLabColors.TextPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        val perms = buildString {
                            append(if (entry.isDirectory) "d" else "-")
                            append(if (entry.isReadable) "r" else "-")
                            append(if (entry.isWritable) "w" else "-")
                            append(if (entry.isExecutable) "x" else "-")
                        }
                        Text(
                            text = if (entry.isDirectory) "$perms · directory" else "$perms · ${entry.sizeBytes} B",
                            color = ForgeLabColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(onClick = {
                        renameTargetPath = entry.absolutePath
                        renameValue = entry.name
                    }) {
                        Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename", tint = ForgeLabColors.TextSecondary)
                    }
                    if (!entry.isDirectory) {
                        IconButton(onClick = {
                            pendingExportPath = entry.absolutePath
                            exportLauncher.launch(entry.name)
                        }) {
                            Icon(Icons.Default.IosShare, contentDescription = "Export to Android Storage", tint = ForgeLabColors.NeonCyan)
                        }
                    }
                    if (entry.name.endsWith(".zip", ignoreCase = true)) {
                        TextButton(onClick = { vm.unzipEntry(entry.absolutePath) }) {
                            Text("Unzip", fontSize = 11.sp, color = ForgeLabColors.NeonCyan)
                        }
                    } else {
                        IconButton(onClick = { vm.zipEntry(entry.absolutePath) }) {
                            Icon(Icons.Default.Archive, contentDescription = "Zip", tint = ForgeLabColors.TextSecondary)
                        }
                    }
                    IconButton(onClick = { vm.deleteEntry(entry.absolutePath) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ForgeLabColors.CrimsonErr)
                    }
                }
            }
        }
    }

    createDialogMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { createDialogMode = null },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text(if (mode == "dir") "New Folder" else "New File", color = ForgeLabColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newItemName,
                    onValueChange = { newItemName = it },
                    placeholder = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newItemName.isNotBlank()) vm.createFileOrDir(newItemName, isDir = (mode == "dir"))
                    newItemName = ""
                    createDialogMode = null
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { createDialogMode = null }) { Text("Cancel") }
            }
        )
    }

    renameTargetPath?.let { path ->
        AlertDialog(
            onDismissRequest = { renameTargetPath = null },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text("Rename", color = ForgeLabColors.TextPrimary) },
            text = {
                OutlinedTextField(value = renameValue, onValueChange = { renameValue = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    if (renameValue.isNotBlank()) vm.renameEntry(path, renameValue)
                    renameTargetPath = null
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetPath = null }) { Text("Cancel") }
            }
        )
    }

    if (showSafRationale) {
        AlertDialog(
            onDismissRequest = { showSafRationale = false },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text("Shared Storage Access (SAF)", color = ForgeLabColors.NeonCyan) },
            text = {
                Text(
                    text = "ForgeLab uses Android Storage Access Framework (SAF) with persistable URI permissions so you only grant folder access once. " +
                        "Android does not grant unrestricted root storage access without user selection.\n\n" +
                        "Current granted URI: ${settings.safStorageUri ?: "None"}",
                    color = ForgeLabColors.TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSafRationale = false
                    safTreeLauncher.launch(null)
                }) { Text("Select Folder") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showSafRationale = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    }) { Text("App Settings") }
                    TextButton(onClick = { showSafRationale = false }) { Text("Cancel") }
                }
            }
        )
    }
}
