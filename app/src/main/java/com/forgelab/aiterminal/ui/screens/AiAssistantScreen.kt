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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun AiAssistantScreen(vm: MainViewModel) {
    val messages by vm.chatMessages.collectAsState()
    val busy by vm.assistantBusy.collectAsState()
    val providers by vm.providerRepository.providers.collectAsState()
    val activeProvider = providers.firstOrNull { it.isDefault && it.isEnabled } ?: providers.firstOrNull()

    var prompt by remember { mutableStateOf("") }
    var selectedLang by remember { mutableStateOf("Python") }
    var includeEditorCode by remember { mutableStateOf(true) }
    var includeWorkspace by remember { mutableStateOf(false) }

    val languages = listOf("Python", "C", "C++", "Java", "JavaScript", "HTML", "CSS", "JSON", "Bash")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp)
    ) {
        Text(
            text = "AI Coding Assistant",
            color = ForgeLabColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = activeProvider?.let { "${it.name} · ${it.modelId}" } ?: "No AI provider configured",
            color = ForgeLabColors.NeonCyan,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            languages.forEach { lang ->
                FilterChip(
                    selected = selectedLang == lang,
                    onClick = { selectedLang = lang },
                    label = { Text(lang, fontSize = 12.sp) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = includeEditorCode, onCheckedChange = { includeEditorCode = it })
            Text("Include active file", color = ForgeLabColors.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.width(12.dp))
            Checkbox(checked = includeWorkspace, onCheckedChange = { includeWorkspace = it })
            Text("Include /workspace tree", color = ForgeLabColors.TextSecondary, fontSize = 12.sp)
        }

        // Quick coding actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Explain Code" to "Explain this code step by step and identify edge cases.",
                "Fix Bugs" to "Find and fix syntax or logic errors in this code.",
                "Refactor" to "Refactor and optimize this code for clarity and performance.",
                "Generate Tests" to "Generate unit tests for this project.",
                "Generate README" to "Generate a complete README.md for this project.",
                "requirements.txt" to "Generate a requirements.txt based on project imports."
            ).forEach { (label, template) ->
                OutlinedButton(
                    onClick = {
                        vm.sendAssistantPrompt(template, selectedLang, includeEditorCode, includeWorkspace)
                    }
                ) {
                    Text(label, fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (msg.isUser) ForgeLabColors.ElevatedNavy else ForgeLabColors.SurfaceNavy,
                            RoundedCornerShape(8.dp)
                        )
                        .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = if (msg.isUser) "Developer" else "ForgeLab AI",
                        color = if (msg.isUser) ForgeLabColors.ForgePurple else ForgeLabColors.NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg.text,
                        color = ForgeLabColors.TextPrimary,
                        fontSize = 13.sp,
                        fontFamily = if (msg.isUser) FontFamily.SansSerif else FontFamily.Monospace
                    )
                    if (msg.suggestedCommand != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { vm.openCommandReview(msg.suggestedCommand) }) {
                            Text("Review & Run Command in Terminal", fontSize = 12.sp, color = ForgeLabColors.NeonCyan)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text("Ask AI to generate, debug, refactor, or explain...") },
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = !busy && prompt.isNotBlank(),
                onClick = {
                    val p = prompt
                    prompt = ""
                    vm.sendAssistantPrompt(p, selectedLang, includeEditorCode, includeWorkspace)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForgeLabColors.NeonCyan,
                    contentColor = ForgeLabColors.ObsidianBlack
                )
            ) {
                Text(if (busy) "..." else "Send")
            }
        }
    }
}
