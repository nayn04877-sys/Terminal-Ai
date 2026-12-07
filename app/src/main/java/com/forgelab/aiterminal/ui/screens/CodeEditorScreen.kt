package com.forgelab.aiterminal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.NavTab
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun CodeEditorScreen(vm: MainViewModel) {
    val tabs by vm.editorTabs.collectAsState()
    val activePath by vm.activeEditorPath.collectAsState()
    val activeTab = tabs.firstOrNull { it.filePath == activePath } ?: tabs.firstOrNull()

    var showFindReplace by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var showSaveAs by remember { mutableStateOf(false) }
    var saveAsPath by remember { mutableStateOf("/workspace/new_file.py") }

    val scrollVertical = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
    ) {
        // Editor Tabs & Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForgeLabColors.ObsidianBlack)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEach { tab ->
                    val selected = tab.filePath == activeTab?.filePath
                    Row(
                        modifier = Modifier
                            .background(
                                if (selected) ForgeLabColors.ElevatedNavy else ForgeLabColors.SurfaceNavy,
                                RoundedCornerShape(6.dp)
                            )
                            .border(
                                1.dp,
                                if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.HairlineBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { vm.selectEditorTab(tab.filePath) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (tab.isDirty) "${tab.title}*" else tab.title,
                            color = if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (tabs.size > 1) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close tab",
                                tint = ForgeLabColors.TextSecondary,
                                modifier = Modifier
                                    .height(14.dp)
                                    .clickable { vm.closeEditorTab(tab.filePath) }
                            )
                        }
                    }
                }
            }

            IconButton(onClick = { showFindReplace = !showFindReplace }) {
                Icon(Icons.Default.Search, contentDescription = "Find & Replace", tint = ForgeLabColors.TextSecondary)
            }
            IconButton(onClick = { vm.saveActiveEditorFile() }) {
                Icon(Icons.Default.Save, contentDescription = "Save", tint = ForgeLabColors.NeonCyan)
            }
            TextButton(onClick = { showSaveAs = true }) {
                Text("Save As", fontSize = 11.sp, color = ForgeLabColors.TextSecondary)
            }
            TextButton(onClick = { vm.selectTab(NavTab.AI_ASSISTANT) }) {
                Text("AI", fontSize = 11.sp, color = ForgeLabColors.ForgePurple)
            }
            IconButton(onClick = { vm.runActiveEditorFileInTerminal() }) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Run in terminal", tint = ForgeLabColors.EmeraldOk)
            }
        }

        if (showFindReplace && activeTab != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.SurfaceNavy)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = findText,
                    onValueChange = { findText = it },
                    placeholder = { Text("Find", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    placeholder = { Text("Replace", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (findText.isNotEmpty()) {
                            vm.updateActiveEditorContent(activeTab.content.replace(findText, replaceText))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForgeLabColors.NeonCyan,
                        contentColor = ForgeLabColors.ObsidianBlack
                    )
                ) {
                    Text("Replace All", fontSize = 11.sp)
                }
            }
        }

        if (activeTab == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Open a file from the Files tab to edit.", color = ForgeLabColors.TextSecondary)
            }
        } else {
            val lineCount = remember(activeTab.content) { activeTab.content.count { it == '\n' } + 1 }
            val lineNumbers = remember(lineCount) { (1..lineCount).joinToString("\n") }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollVertical)
                    .padding(8.dp)
            ) {
                Text(
                    text = lineNumbers,
                    color = ForgeLabColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .fillMaxHeight()
                )
                BasicTextField(
                    value = activeTab.content,
                    onValueChange = { updated ->
                        // Auto-indentation on newline
                        val prevLen = activeTab.content.length
                        if (updated.length == prevLen + 1 && updated.endsWith("\n")) {
                            val prevLine = activeTab.content.substringAfterLast('\n')
                            val indent = prevLine.takeWhile { it == ' ' || it == '\t' }
                            vm.updateActiveEditorContent(updated + indent)
                        } else {
                            vm.updateActiveEditorContent(updated)
                        }
                    },
                    textStyle = TextStyle(
                        color = ForgeLabColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    ),
                    visualTransformation = remember { SyntaxHighlightTransformation() },
                    cursorBrush = SolidColor(ForgeLabColors.NeonCyan),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }

    if (showSaveAs) {
        AlertDialog(
            onDismissRequest = { showSaveAs = false },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text("Save As (Linux Userspace Path)", color = ForgeLabColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = saveAsPath,
                    onValueChange = { saveAsPath = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveActiveEditorFile(saveAsPath)
                    showSaveAs = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAs = false }) { Text("Cancel") }
            }
        )
    }
}

private class SyntaxHighlightTransformation : VisualTransformation {
    private val keywordsRegex = Regex(
        "\\b(def|class|import|from|return|if|elif|else|for|while|try|except|fun|val|var|public|private|int|void|const|let|function|export|echo|fi|done)\\b"
    )
    private val stringRegex = Regex("(\"[^\"\\n]*\"|'[^'\\n]*')")
    private val commentRegex = Regex("(#.*|//.*)")

    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = buildAnnotatedString {
            append(text.text)
            keywordsRegex.findAll(text.text).forEach { m ->
                addStyle(SpanStyle(color = ForgeLabColors.ForgePurple), m.range.first, m.range.last + 1)
            }
            stringRegex.findAll(text.text).forEach { m ->
                addStyle(SpanStyle(color = ForgeLabColors.EmeraldOk), m.range.first, m.range.last + 1)
            }
            commentRegex.findAll(text.text).forEach { m ->
                addStyle(SpanStyle(color = ForgeLabColors.TextSecondary), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}
