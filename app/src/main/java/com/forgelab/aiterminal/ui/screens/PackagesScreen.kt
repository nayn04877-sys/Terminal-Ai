package com.forgelab.aiterminal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.data.model.LinuxDistro
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun PackagesScreen(vm: MainViewModel) {
    val diag by vm.diagnostics.collectAsState()
    val settings by vm.settingsRepository.settings.collectAsState()
    val logs by vm.packageLogs.collectAsState()
    val busy by vm.packageBusy.collectAsState()
    val bootstrapText by vm.bootstrapProgressText.collectAsState()
    val bootstrapFrac by vm.bootstrapProgressFraction.collectAsState()
    val repoCheckMsg by vm.repoValidationStatus.collectAsState()

    var packageInput by remember { mutableStateOf("python3 git curl") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Linux Distribution & Packages", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "ABI: ${diag.primaryAbi} · PRoot: ${diag.prootPresent} · Distro: ${diag.installedDistro?.displayName ?: "Not Installed"}",
            color = ForgeLabColors.NeonCyan,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )

        // Distribution Selector (prevents mixing apk & apt databases)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinuxDistro.entries.forEach { distro ->
                FilterChip(
                    selected = settings.selectedDistro == distro,
                    onClick = { vm.selectLinuxDistro(distro) },
                    label = { Text("${distro.displayName} (${distro.pkgTool})", fontSize = 11.sp) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                enabled = bootstrapText == null && !busy,
                onClick = { vm.bootstrapRootfsFromSettings() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForgeLabColors.NeonCyan,
                    contentColor = ForgeLabColors.ObsidianBlack
                )
            ) {
                Text(if (diag.rootfsInitialized) "Reinstall ${settings.selectedDistro.displayName}" else "Install ${settings.selectedDistro.displayName}", fontSize = 12.sp)
            }

            OutlinedButton(enabled = !busy, onClick = { vm.validateSelectedRepo() }) {
                Text("Check Repository", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
            }

            OutlinedButton(
                enabled = !busy && diag.rootfsInitialized && bootstrapText == null,
                onClick = { vm.runBaseEnvironmentSetup() }
            ) {
                Text("Setup Python & Base Tools", fontSize = 11.sp, color = ForgeLabColors.ForgePurple)
            }
        }

        repoCheckMsg?.let { msg ->
            Text(msg, color = ForgeLabColors.NeonCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }

        if (diag.missingComponents.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
                    .border(1.dp, ForgeLabColors.AmberWarn, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text("Environment Status", color = ForgeLabColors.AmberWarn, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                diag.missingComponents.forEach { item ->
                    Text("- $item", color = ForgeLabColors.TextSecondary, fontSize = 11.sp)
                }
            }
        }

        if (bootstrapText != null) {
            Text(bootstrapText.orEmpty(), color = ForgeLabColors.NeonCyan, fontSize = 12.sp)
            if (bootstrapFrac != null) {
                LinearProgressIndicator(progress = { bootstrapFrac ?: 0f }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = packageInput,
                onValueChange = { packageInput = it },
                label = { Text("Package(s)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = !busy && packageInput.isNotBlank(),
                onClick = { vm.runPackageAction("install", packageInput) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForgeLabColors.NeonCyan,
                    contentColor = ForgeLabColors.ObsidianBlack
                )
            ) {
                Text("Install")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("update") }) { Text("update") }
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("upgrade") }) { Text("upgrade") }
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("search", packageInput) }) { Text("search") }
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("list-installed") }) { Text("list-installed") }
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("remove", packageInput) }) { Text("remove") }
            OutlinedButton(enabled = !busy, onClick = { vm.runPackageAction("fix-broken") }) { Text("recover") }
        }

        Text("Execution Logs", color = ForgeLabColors.TextSecondary, fontSize = 12.sp)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ForgeLabColors.ObsidianBlack, RoundedCornerShape(8.dp))
                .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(8.dp))
                .padding(10.dp)
        ) {
            items(logs) { line ->
                Text(
                    text = line,
                    color = ForgeLabColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }
    }
}
