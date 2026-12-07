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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.data.model.SshProfile
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VpsManagerScreen(vm: MainViewModel) {
    val profiles by vm.providerRepository.sshProfiles.collectAsState()
    val vpsStatus by vm.vpsStatus.collectAsState()
    val vpsBusy by vm.vpsBusy.collectAsState()
    val selectedId by vm.selectedVpsProfileId.collectAsState()

    var editingProfile by remember { mutableStateOf<SshProfile?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("VPS Manager & SSH Diagnostics", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Keystore-encrypted credentials · Real TCP/SSH measurements", color = ForgeLabColors.TextSecondary, fontSize = 11.sp)
            }
            Button(
                onClick = {
                    editingProfile = SshProfile(
                        label = "Production VPS",
                        host = "",
                        port = 22,
                        username = "root",
                        usePrivateKey = false,
                        timeoutSeconds = 15
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForgeLabColors.NeonCyan, contentColor = ForgeLabColors.ObsidianBlack)
            ) {
                Text("Add VPS")
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live VPS Status & Latency Card
            vpsStatus?.let { status ->
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
                            .border(
                                1.dp,
                                if (status.connected) ForgeLabColors.EmeraldOk else ForgeLabColors.HairlineBorder,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Status: ${status.connectionStateLabel}",
                            color = if (status.connected) ForgeLabColors.EmeraldOk else ForgeLabColors.AmberWarn,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        status.errorMessage?.let { err ->
                            Text(err, color = ForgeLabColors.CrimsonErr, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        VpsMetricRow("Server Hostname", status.serverHostname)
                        VpsMetricRow("Server OS", status.serverOs)
                        VpsMetricRow("CPU", status.cpuInfo)
                        VpsMetricRow("RAM", status.ramInfo)
                        VpsMetricRow("Disk Usage", status.diskUsage)
                        VpsMetricRow("Uptime", status.uptime)
                        VpsMetricRow("Network Status", status.networkStatus)

                        status.latency?.let { lat ->
                            Spacer(Modifier.height(4.dp))
                            Text("Real Latency Probes (${lat.probesSucceeded}/${lat.probesTotal})", color = ForgeLabColors.NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            VpsMetricRow("Current Latency", lat.currentMs?.let { "$it ms" } ?: "-")
                            VpsMetricRow("Average / Min / Max", "${lat.avgMs ?: "-"} / ${lat.minMs ?: "-"} / ${lat.maxMs ?: "-"} ms")
                            VpsMetricRow("Probe Loss", "${lat.packetLossPercent}%")
                            val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(lat.lastCheckedMs))
                            VpsMetricRow("Last Checked", ts)
                        }
                    }
                }
            }

            if (profiles.isEmpty()) {
                item {
                    Text(
                        text = "No VPS profiles saved yet. Tap 'Add VPS' to configure an authorized server.",
                        color = ForgeLabColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            items(profiles) { profile ->
                val isSelected = profile.id == selectedId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            if (isSelected) ForgeLabColors.NeonCyan else ForgeLabColors.HairlineBorder,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(profile.label, color = ForgeLabColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        text = "${profile.username}@${profile.host}:${profile.port} · ${if (profile.usePrivateKey) "Private Key" else "Password"} · ${profile.timeoutSeconds}s timeout",
                        color = ForgeLabColors.NeonCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            enabled = !vpsBusy,
                            onClick = { vm.connectVps(profile) },
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeLabColors.NeonCyan, contentColor = ForgeLabColors.ObsidianBlack)
                        ) { Text("Connect", fontSize = 11.sp) }

                        OutlinedButton(enabled = !vpsBusy, onClick = { vm.testVpsConnection(profile) }) {
                            Text("Test", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        OutlinedButton(enabled = !vpsBusy, onClick = { vm.refreshVpsStatus(profile) }) {
                            Text("Refresh", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        OutlinedButton(enabled = !vpsBusy, onClick = { vm.reconnectVps(profile) }) {
                            Text("Reconnect", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        OutlinedButton(onClick = { vm.disconnectVps() }) {
                            Text("Disconnect", fontSize = 11.sp, color = ForgeLabColors.AmberWarn)
                        }
                        OutlinedButton(onClick = { editingProfile = profile }) {
                            Text("Edit", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        OutlinedButton(onClick = { vm.deleteVpsProfile(profile.id) }) {
                            Text("Remove", fontSize = 11.sp, color = ForgeLabColors.CrimsonErr)
                        }
                    }
                }
            }
        }
    }

    editingProfile?.let { initial ->
        VpsProfileDialog(
            initial = initial,
            existingSecret = vm.providerRepository.getSshSecret(initial.id),
            onDismiss = { editingProfile = null },
            onSave = { updated, secret ->
                vm.providerRepository.saveSshProfile(updated, secret)
                editingProfile = null
            }
        )
    }
}

@Composable
private fun VpsMetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = ForgeLabColors.TextSecondary, fontSize = 12.sp)
        Text(value, color = ForgeLabColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun VpsProfileDialog(
    initial: SshProfile,
    existingSecret: String,
    onDismiss: () -> Unit,
    onSave: (SshProfile, String?) -> Unit
) {
    var label by remember { mutableStateOf(initial.label) }
    var host by remember { mutableStateOf(initial.host) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var username by remember { mutableStateOf(initial.username) }
    var usePrivateKey by remember { mutableStateOf(initial.usePrivateKey) }
    var secret by remember { mutableStateOf(existingSecret) }
    var timeout by remember { mutableStateOf(initial.timeoutSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ForgeLabColors.SurfaceNavy,
        title = { Text("VPS SSH Profile", color = ForgeLabColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Profile Name") }, singleLine = true)
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Hostname / IP") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, modifier = Modifier.weight(0.5f), singleLine = true)
                    OutlinedTextField(value = timeout, onValueChange = { timeout = it }, label = { Text("Timeout(s)") }, modifier = Modifier.weight(0.6f), singleLine = true)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Use SSH Private Key", color = ForgeLabColors.TextPrimary, fontSize = 12.sp)
                    Switch(checked = usePrivateKey, onCheckedChange = { usePrivateKey = it })
                }
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text(if (usePrivateKey) "Private Key (PEM)" else "Password (Keystore Encrypted)") },
                    visualTransformation = PasswordVisualTransformation(),
                    maxLines = if (usePrivateKey) 4 else 1
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    initial.copy(
                        label = label.trim().ifBlank { "$username@$host" },
                        host = host.trim(),
                        port = port.toIntOrNull() ?: 22,
                        username = username.trim(),
                        usePrivateKey = usePrivateKey,
                        timeoutSeconds = timeout.toIntOrNull() ?: 15
                    ),
                    secret
                )
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
