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
import androidx.compose.material3.FilterChip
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
import com.forgelab.aiterminal.data.model.AiProviderConfig
import com.forgelab.aiterminal.data.model.ProviderType
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun AiModelsScreen(vm: MainViewModel) {
    val providers by vm.providerRepository.providers.collectAsState()
    val testStatus by vm.providerTestStatus.collectAsState()
    val requestLogs by vm.providerRepository.requestLogs.collectAsState()

    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("AI Provider Manager", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Credentials stored via Android Keystore AES-256", color = ForgeLabColors.TextSecondary, fontSize = 11.sp)
            }
            Button(
                onClick = {
                    editingProvider = AiProviderConfig(
                        name = "Custom Provider",
                        type = ProviderType.OPENAI_COMPATIBLE,
                        baseUrl = ProviderType.OPENAI_COMPATIBLE.defaultBaseUrl,
                        endpoint = ProviderType.OPENAI_COMPATIBLE.defaultEndpoint,
                        modelId = "gpt-4o-mini"
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForgeLabColors.NeonCyan,
                    contentColor = ForgeLabColors.ObsidianBlack
                )
            ) {
                Text("Add Provider")
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(providers) { p ->
                val hasKey = vm.providerRepository.getApiKey(p.id).isNotBlank()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            if (p.isDefault) ForgeLabColors.NeonCyan else ForgeLabColors.HairlineBorder,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (p.isDefault) "${p.name} (Default)" else p.name,
                            color = ForgeLabColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Switch(
                            checked = p.isEnabled,
                            onCheckedChange = { enabled -> vm.saveProvider(p.copy(isEnabled = enabled), null) }
                        )
                    }
                    Text("${p.type.displayName} · Model: ${p.modelId}", color = ForgeLabColors.NeonCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Text("${p.baseUrl}${p.endpoint}", color = ForgeLabColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Text("Key configured: $hasKey · Stream: ${p.streamingSupported} · Timeout: ${p.timeoutSeconds}s", color = ForgeLabColors.TextSecondary, fontSize = 11.sp)

                    if (p.availableModels.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            p.availableModels.take(20).forEach { m ->
                                FilterChip(
                                    selected = p.modelId == m,
                                    onClick = { vm.saveProvider(p.copy(modelId = m), null) },
                                    label = { Text(m, fontSize = 10.sp) }
                                )
                            }
                        }
                    }

                    testStatus[p.id]?.let { status ->
                        Spacer(Modifier.height(4.dp))
                        Text(status, color = ForgeLabColors.ForgePurple, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(onClick = { vm.testProviderConnection(p) }) {
                            Text("Test", fontSize = 11.sp, color = ForgeLabColors.NeonCyan)
                        }
                        OutlinedButton(onClick = { vm.fetchModelsForProvider(p) }) {
                            Text("Fetch Models", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        if (!p.isDefault) {
                            OutlinedButton(onClick = { vm.providerRepository.setDefaultProvider(p.id) }) {
                                Text("Set Default", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                            }
                        }
                        OutlinedButton(onClick = { editingProvider = p }) {
                            Text("Edit", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                        }
                        OutlinedButton(onClick = { vm.providerRepository.deleteProvider(p.id) }) {
                            Text("Delete", fontSize = 11.sp, color = ForgeLabColors.CrimsonErr)
                        }
                    }
                }
            }

            if (requestLogs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Recent API Requests & Token Usage", color = ForgeLabColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                items(requestLogs.take(15)) { log ->
                    val usageText = log.tokenUsage?.let { " · ${it.totalTokens} tok" }.orEmpty()
                    Text(
                        text = "${if (log.success) "OK" else "ERR"} HTTP ${log.httpStatus} · ${log.providerName}/${log.modelId} · ${log.latencyMs}ms$usageText ${log.errorSummary.orEmpty()}",
                        color = if (log.success) ForgeLabColors.EmeraldOk else ForgeLabColors.CrimsonErr,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }

    editingProvider?.let { initial ->
        ProviderEditorDialog(
            initial = initial,
            existingApiKey = vm.providerRepository.getApiKey(initial.id),
            onDismiss = { editingProvider = null },
            onSave = { updated, apiKey ->
                vm.saveProvider(updated, apiKey)
                editingProvider = null
            }
        )
    }
}

@Composable
private fun ProviderEditorDialog(
    initial: AiProviderConfig,
    existingApiKey: String,
    onDismiss: () -> Unit,
    onSave: (AiProviderConfig, String?) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var endpoint by remember { mutableStateOf(initial.endpoint) }
    var modelId by remember { mutableStateOf(initial.modelId) }
    var apiKey by remember { mutableStateOf(existingApiKey) }
    var headersRaw by remember {
        mutableStateOf(initial.customHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    }
    var temperature by remember { mutableStateOf(initial.temperature.toString()) }
    var maxTokens by remember { mutableStateOf(initial.maxOutputTokens.toString()) }
    var timeout by remember { mutableStateOf(initial.timeoutSeconds.toString()) }
    var streaming by remember { mutableStateOf(initial.streamingSupported) }
    var isDefault by remember { mutableStateOf(initial.isDefault) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ForgeLabColors.SurfaceNavy,
        title = { Text("Configure AI Provider", color = ForgeLabColors.TextPrimary) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProviderType.entries.forEach { t ->
                            FilterChip(
                                selected = type == t,
                                onClick = {
                                    type = t
                                    baseUrl = t.defaultBaseUrl
                                    endpoint = t.defaultEndpoint
                                },
                                label = { Text(t.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                }
                item { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Provider Name") }, singleLine = true) }
                item { OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("API Base URL") }, singleLine = true) }
                item { OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("API Endpoint") }, singleLine = true) }
                item { OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model Identifier") }, singleLine = true) }
                item {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key (Keystore Encrypted)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
                item {
                    OutlinedTextField(
                        value = headersRaw,
                        onValueChange = { headersRaw = it },
                        label = { Text("Custom Headers (Key: Value per line)") },
                        maxLines = 3
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = temperature, onValueChange = { temperature = it }, label = { Text("Temp") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = maxTokens, onValueChange = { maxTokens = it }, label = { Text("MaxTok") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = timeout, onValueChange = { timeout = it }, label = { Text("Timeout(s)") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Streaming Support", color = ForgeLabColors.TextPrimary, fontSize = 12.sp)
                        Switch(checked = streaming, onCheckedChange = { streaming = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Set as Default Provider", color = ForgeLabColors.TextPrimary, fontSize = 12.sp)
                        Switch(checked = isDefault, onCheckedChange = { isDefault = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val headers = headersRaw.lines()
                    .mapNotNull { line ->
                        val idx = line.indexOf(':')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }.toMap()

                onSave(
                    initial.copy(
                        name = name.trim(),
                        type = type,
                        baseUrl = baseUrl.trim(),
                        endpoint = endpoint.trim(),
                        modelId = modelId.trim(),
                        availableModels = (initial.availableModels + modelId.trim()).distinct(),
                        customHeaders = headers,
                        temperature = temperature.toDoubleOrNull() ?: 0.2,
                        maxOutputTokens = maxTokens.toIntOrNull() ?: 2048,
                        timeoutSeconds = timeout.toIntOrNull() ?: 60,
                        streamingSupported = streaming,
                        isDefault = isDefault
                    ),
                    apiKey
                )
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
