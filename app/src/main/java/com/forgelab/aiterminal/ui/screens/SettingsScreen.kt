package com.forgelab.aiterminal.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.config.AppInfo
import com.forgelab.aiterminal.data.model.LinuxDistro
import com.forgelab.aiterminal.data.model.TerminalThemeId
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.NavTab
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val settings by vm.settingsRepository.settings.collectAsState()
    val diag by vm.diagnostics.collectAsState()
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val notificationPrefs = remember(context) {
        context.getSharedPreferences("runtime-permissions", 0)
    }

    var shellInput by remember(settings.defaultShell) { mutableStateOf(settings.defaultShell) }
    var cwdInput by remember(settings.defaultWorkingDir) { mutableStateOf(settings.defaultWorkingDir) }
    var rootfsUrl by remember(settings.rootfsDownloadUrl) { mutableStateOf(settings.rootfsDownloadUrl) }
    var repoMirror by remember(settings.packageRepoMirror) { mutableStateOf(settings.packageRepoMirror) }
    var safStatusMessage by remember { mutableStateOf<String?>(null) }
    var safAccessAvailable by remember(settings.safStorageUri, context) {
        mutableStateOf(
            settings.safStorageUri?.let { savedUri ->
                context.contentResolver.persistedUriPermissions.any { it.uri.toString() == savedUri }
            } == true
        )
    }
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationPermissionRequested by rememberSaveable {
        mutableStateOf(notificationPrefs.getBoolean("post_notifications_requested", false))
    }
    var notificationDeniedPermanently by rememberSaveable { mutableStateOf(false) }
    var showNotificationRationale by remember { mutableStateOf(false) }
    var showNotificationSettings by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
        notificationDeniedPermanently = !granted &&
            notificationPermissionRequested &&
            activity?.let {
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    it,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            } == true
    }

    DisposableEffect(lifecycleOwner, context, settings.safStorageUri, notificationPermissionRequested) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                safAccessAvailable = settings.safStorageUri?.let { savedUri ->
                    context.contentResolver.persistedUriPermissions.any { it.uri.toString() == savedUri }
                } == true
                notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (notificationsGranted) notificationDeniedPermanently = false
                else if (notificationPermissionRequested && activity != null) {
                    notificationDeniedPermanently =
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                vm.updateSettings { it.copy(safStorageUri = uri.toString()) }
                safAccessAvailable = true
                safStatusMessage = "Persistent folder access granted."
            } catch (e: SecurityException) {
                safAccessAvailable = false
                safStatusMessage = "Could not retain folder access. Select the folder again and grant access. ${e.message.orEmpty()}"
            } catch (e: IllegalArgumentException) {
                safAccessAvailable = false
                safStatusMessage = "The selected folder provider did not grant persistent access. Select another folder."
            }
        } else {
            safStatusMessage = "Folder access was cancelled."
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Terminal & System Settings", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        item {
            SectionCard("Terminal Runtime & Appearance") {
                OutlinedTextField(value = shellInput, onValueChange = { shellInput = it }, label = { Text("Default Shell") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = cwdInput, onValueChange = { cwdInput = it }, label = { Text("Default Working Directory") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TerminalThemeId.entries.forEach { t ->
                        FilterChip(
                            selected = settings.theme == t,
                            onClick = { vm.updateSettings { it.copy(theme = t) } },
                            label = { Text(t.displayName, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        vm.updateSettings { it.copy(defaultShell = shellInput, defaultWorkingDir = cwdInput) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeLabColors.NeonCyan, contentColor = ForgeLabColors.ObsidianBlack)
                ) {
                    Text("Save Terminal Settings")
                }
            }
        }

        item {
            SectionCard("Linux Distribution & Repositories") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinuxDistro.entries.forEach { distro ->
                        FilterChip(
                            selected = settings.selectedDistro == distro,
                            onClick = { vm.selectLinuxDistro(distro) },
                            label = { Text(distro.displayName, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = rootfsUrl, onValueChange = { rootfsUrl = it }, label = { Text("Rootfs Tarball URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = repoMirror, onValueChange = { repoMirror = it }, label = { Text("Ubuntu Ports APT Mirror") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        vm.updateSettings { it.copy(rootfsDownloadUrl = rootfsUrl, packageRepoMirror = repoMirror) }
                    }) {
                        Text("Save Repository Settings", color = ForgeLabColors.TextPrimary)
                    }
                    OutlinedButton(onClick = { vm.selectTab(NavTab.PACKAGES) }) {
                        Text("Open Packages", color = ForgeLabColors.NeonCyan)
                    }
                }
            }
        }

        item {
            SectionCard("Android Storage & Platform Restrictions (API ${diag.androidSdkInt})") {
                Text(
                    text = "Shared Storage SAF URI: ${settings.safStorageUri ?: "Not granted"}",
                    color = ForgeLabColors.TextSecondary,
                    fontSize = 12.sp
                )
                if (settings.safStorageUri != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (safAccessAvailable) {
                            "Persistent folder access is active."
                        } else {
                            "Saved folder access is unavailable or revoked. Select the folder again to restore access."
                        },
                        color = if (safAccessAvailable) ForgeLabColors.NeonCyan else ForgeLabColors.AmberWarn,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { safTreeLauncher.launch(null) }) {
                        Text("Grant Shared Folder (SAF)", color = ForgeLabColors.NeonCyan, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    }) {
                        Text("Android App Settings", color = ForgeLabColors.TextPrimary, fontSize = 11.sp)
                    }
                }
                safStatusMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = ForgeLabColors.AmberWarn, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Android runs ForgeLab without root access. Kernel namespaces, raw ICMP sockets, and unrestricted root storage access are restricted by Android SELinux.",
                    color = ForgeLabColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        item {
            SectionCard("Terminal Notifications") {
                Text(
                    text = if (notificationsGranted) {
                        "Notifications are allowed. ForgeLab uses them to show that a terminal session may continue while the app is in the background."
                    } else if (notificationDeniedPermanently) {
                        "Notifications were denied. Terminal use remains available; allow notifications in Android App Settings if you want session notices."
                    } else if (notificationPermissionRequested) {
                        "Notifications are denied. Terminal use remains available; you can choose to ask again or change this in Android App Settings."
                    } else {
                        "Optional: allow notifications to see when an interactive terminal session continues in the background."
                    },
                    color = ForgeLabColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(onClick = {
                            val shouldShowRationale = activity?.let {
                                ActivityCompat.shouldShowRequestPermissionRationale(
                                    it,
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            } == true
                            if (notificationDeniedPermanently ||
                                (notificationPermissionRequested && !shouldShowRationale)
                            ) {
                                showNotificationSettings = true
                            } else {
                                showNotificationRationale = true
                            }
                        }) {
                            Text("Enable Notifications", color = ForgeLabColors.NeonCyan, fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    }) {
                        Text("Notification Settings", color = ForgeLabColors.TextPrimary, fontSize = 11.sp)
                    }
                }
            }
        }

        item {
            SectionCard("About ${AppInfo.APP_NAME}") {
                Text("Version ${AppInfo.APP_VERSION} · ${AppInfo.TEAM_NAME} · ${AppInfo.DEVELOPER_HANDLE}", color = ForgeLabColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { vm.selectTab(NavTab.ABOUT) }) {
                    Text("Open About App & Contact Links", color = ForgeLabColors.NeonCyan)
                }
            }

            if (showNotificationRationale) {
                AlertDialog(
                    onDismissRequest = { showNotificationRationale = false },
                    title = { Text("Allow terminal notifications?") },
                    text = {
                        Text(
                            "ForgeLab can show an ongoing notification while an interactive Linux terminal session continues in the background. Notifications are optional; denying this permission does not disable terminal use."
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showNotificationRationale = false
                            notificationPrefs.edit()
                                .putBoolean("post_notifications_requested", true)
                                .apply()
                            notificationPermissionRequested = true
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) {
                            Text("Continue")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNotificationRationale = false }) {
                            Text("Not now")
                        }
                    }
                )
            }

            if (showNotificationSettings) {
                AlertDialog(
                    onDismissRequest = { showNotificationSettings = false },
                    title = { Text("Notifications are disabled") },
                    text = {
                        Text("Android has disabled the notification prompt for ForgeLab. You can enable notifications from Android App Settings. The terminal remains usable without them.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showNotificationSettings = false
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        }) {
                            Text("Open Settings")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNotificationSettings = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
            .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Text(title, color = ForgeLabColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
