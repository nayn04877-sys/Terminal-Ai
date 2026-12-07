package com.forgelab.aiterminal.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.forgelab.aiterminal.terminal.TerminalImeView
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun TerminalScreen(vm: MainViewModel) {
    val sessions by vm.sessionManager.sessions.collectAsState()
    val activeSessionId by vm.sessionManager.activeSessionId.collectAsState()
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    val snapshot = activeSession?.snapshot?.collectAsState()?.value
    val settings by vm.settingsRepository.settings.collectAsState()
    val pendingAi by vm.pendingAiCommand.collectAsState()

    val clipboard = LocalClipboardManager.current
    var ctrlArmed by remember { mutableStateOf(false) }
    var altArmed by remember { mutableStateOf(false) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var imeViewRef by remember { mutableStateOf<TerminalImeView?>(null) }
    val listState = rememberLazyListState()

    val lines = snapshot?.lines.orEmpty()
    val matchingLineIndices = remember(lines, searchQuery) {
        if (searchQuery.isBlank()) emptySet()
        else activeSession?.searchOutput(searchQuery)?.toSet() ?: emptySet()
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty() && !searchVisible) {
            listState.scrollToItem((lines.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(ctrlArmed, altArmed, imeViewRef) {
        imeViewRef?.let { view ->
            view.ctrlModifierArmed = ctrlArmed
            view.altModifierArmed = altArmed
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(settings.theme.bgHex))
            .imePadding()
    ) {
        // Session bar + Terminal controls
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sessions.forEach { sess ->
                    val isSelected = sess.id == activeSession?.id
                    Row(
                        modifier = Modifier
                            .background(
                                if (isSelected) ForgeLabColors.ElevatedNavy else ForgeLabColors.SurfaceNavy,
                                RoundedCornerShape(6.dp)
                            )
                            .border(
                                1.dp,
                                if (isSelected) ForgeLabColors.NeonCyan else ForgeLabColors.HairlineBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { vm.sessionManager.selectSession(sess.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sess.title,
                            color = if (isSelected) ForgeLabColors.NeonCyan else ForgeLabColors.TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (sessions.size > 1) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close session",
                                tint = ForgeLabColors.TextSecondary,
                                modifier = Modifier
                                    .height(14.dp)
                                    .clickable { vm.sessionManager.closeSession(sess.id) }
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.sessionManager.createSession() }) {
                    Icon(Icons.Default.Add, contentDescription = "New session", tint = ForgeLabColors.NeonCyan)
                }
            }

            IconButton(onClick = { imeViewRef?.showKeyboard() }) {
                Icon(Icons.Default.Keyboard, contentDescription = "Open Keyboard", tint = ForgeLabColors.NeonCyan)
            }
            IconButton(onClick = { searchVisible = !searchVisible }) {
                Icon(Icons.Default.Search, contentDescription = "Search output", tint = ForgeLabColors.TextSecondary)
            }
            IconButton(onClick = {
                clipboard.setText(AnnotatedString(lines.joinToString("\n")))
            }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy transcript", tint = ForgeLabColors.TextSecondary)
            }
            IconButton(onClick = {
                clipboard.getText()?.text?.let { pasted ->
                    vm.sendDirectTerminalInput(pasted)
                }
            }) {
                Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = ForgeLabColors.TextSecondary)
            }
            IconButton(onClick = { activeSession?.clearScreen() }) {
                Icon(Icons.Default.ClearAll, contentDescription = "Clear screen", tint = ForgeLabColors.TextSecondary)
            }
            IconButton(onClick = { activeSession?.resetTerminal() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset terminal", tint = ForgeLabColors.ForgePurple)
            }
        }

        if (searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.SurfaceNavy)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search terminal output...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${matchingLineIndices.size} matches",
                    color = ForgeLabColors.NeonCyan,
                    fontSize = 12.sp
                )
            }
        }

        // Real PTY transcript — tapping opens Android Soft Keyboard via TerminalImeView;
        // long-pressing still selects/copies text via SelectionContainer.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { imeViewRef?.showKeyboard() }
                    )
                }
        ) {
            SelectionContainer(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(lines) { index, line ->
                        val highlighted = index in matchingLineIndices
                        Text(
                            text = line.ifEmpty { " " },
                            color = Color(settings.theme.fgHex),
                            fontFamily = FontFamily.Monospace,
                            fontSize = settings.fontSizeSp.sp,
                            lineHeight = (settings.fontSizeSp * 1.38f).sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (highlighted) ForgeLabColors.ForgePurple.copy(alpha = 0.35f)
                                    else Color.Transparent
                                )
                        )
                    }
                }
            }
        }

        // Interactive IME Target Strip (tapping anywhere here focuses InputConnection & opens soft keyboard)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForgeLabColors.SurfaceNavy)
                .border(1.dp, ForgeLabColors.HairlineBorder)
                .clickable { imeViewRef?.showKeyboard() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (snapshot?.isProotMode == true) "PRoot" else "sh",
                color = ForgeLabColors.NeonCyan,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = snapshot?.currentInputLine?.ifEmpty { "Tap here or terminal screen to type..." }
                    ?: "Tap here or terminal screen to type...",
                color = if (snapshot?.currentInputLine.isNullOrEmpty()) ForgeLabColors.TextSecondary else ForgeLabColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )

            // Live Android InputConnection / hardware keyboard anchor
            AndroidView(
                factory = { ctx ->
                    TerminalImeView(ctx).apply {
                        keySink = object : TerminalImeView.KeySink {
                            override fun onTextInput(text: String) {
                                vm.sendDirectTerminalInput(text)
                            }

                            override fun onBackspace() {
                                vm.sendTerminalBackspace()
                            }

                            override fun onEnter() {
                                vm.sendTerminalEnter()
                            }

                            override fun onControlSequence(sequence: String) {
                                vm.sendDirectTerminalInput(sequence)
                            }

                            override fun onSpecialKey(keyCode: Int, ctrl: Boolean, alt: Boolean) {
                                val seq = when (keyCode) {
                                    KeyEvent.KEYCODE_TAB -> "\t"
                                    KeyEvent.KEYCODE_ESCAPE -> "\u001b"
                                    KeyEvent.KEYCODE_DPAD_UP -> "\u001b[A"
                                    KeyEvent.KEYCODE_DPAD_DOWN -> "\u001b[B"
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> "\u001b[C"
                                    KeyEvent.KEYCODE_DPAD_LEFT -> "\u001b[D"
                                    KeyEvent.KEYCODE_MOVE_HOME -> "\u001b[H"
                                    KeyEvent.KEYCODE_MOVE_END -> "\u001b[F"
                                    KeyEvent.KEYCODE_PAGE_UP -> "\u001b[5~"
                                    KeyEvent.KEYCODE_PAGE_DOWN -> "\u001b[6~"
                                    KeyEvent.KEYCODE_FORWARD_DEL -> "\u001b[3~"
                                    else -> ""
                                }
                                if (seq.isNotEmpty()) {
                                    vm.sendDirectTerminalInput(if (alt && !seq.startsWith("\u001b")) "\u001b$seq" else seq)
                                }
                            }
                        }
                        onModifierConsumed = {
                            ctrlArmed = false
                            altArmed = false
                        }
                        imeViewRef = this
                    }
                },
                modifier = Modifier
                    .width(2.dp)
                    .height(24.dp)
            )
        }

        // Termux-style Extra Keys Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForgeLabColors.ObsidianBlack)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExtraKeyButton("ESC") { activeSession?.writeText("\u001b") }
            ExtraKeyButton("TAB") { activeSession?.writeText("\t") }
            ExtraKeyButton("CTRL", active = ctrlArmed) {
                ctrlArmed = !ctrlArmed
                imeViewRef?.showKeyboard()
            }
            ExtraKeyButton("ALT", active = altArmed) {
                altArmed = !altArmed
                imeViewRef?.showKeyboard()
            }
            ExtraKeyButton("^C") { activeSession?.sendCtrlC() }
            ExtraKeyButton("^D") { activeSession?.sendCtrlD() }
            ExtraKeyButton("^Z") { activeSession?.sendCtrlZ() }
            ExtraKeyButton("↑") { activeSession?.writeText("\u001b[A") }
            ExtraKeyButton("↓") { activeSession?.writeText("\u001b[B") }
            ExtraKeyButton("←") { activeSession?.writeText("\u001b[D") }
            ExtraKeyButton("→") { activeSession?.writeText("\u001b[C") }
            ExtraKeyButton("/") { vm.sendDirectTerminalInput("/") }
            ExtraKeyButton("-") { vm.sendDirectTerminalInput("-") }
            ExtraKeyButton("|") { vm.sendDirectTerminalInput("|") }
            ExtraKeyButton("~") { vm.sendDirectTerminalInput("~") }
            ExtraKeyButton("HOME") { activeSession?.writeText("\u001b[H") }
            ExtraKeyButton("END") { activeSession?.writeText("\u001b[F") }
            ExtraKeyButton("A-") {
                vm.updateSettings { it.copy(fontSizeSp = (it.fontSizeSp - 1f).coerceAtLeast(9f)) }
            }
            ExtraKeyButton("A+") {
                vm.updateSettings { it.copy(fontSizeSp = (it.fontSizeSp + 1f).coerceAtMost(24f)) }
            }
        }
    }

    // Explicit user confirmation dialog for AI-generated shell commands
    pendingAi?.let { pending ->
        AlertDialog(
            onDismissRequest = { vm.dismissPendingAiCommand() },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = {
                Text(
                    text = if (pending.isDestructive) "Confirm Destructive Command" else "Review AI Command",
                    color = if (pending.isDestructive) ForgeLabColors.CrimsonErr else ForgeLabColors.NeonCyan
                )
            },
            text = {
                Column {
                    Text(
                        text = if (pending.isDestructive) {
                            "Warning: This command may modify or delete files/packages. Review carefully before executing:"
                        } else {
                            "Review the AI-suggested command before running it in your Linux PTY:"
                        },
                        color = ForgeLabColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = pending.command,
                        color = ForgeLabColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ForgeLabColors.ObsidianBlack, RoundedCornerShape(6.dp))
                            .padding(10.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.confirmPendingAiCommand() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (pending.isDestructive) ForgeLabColors.CrimsonErr else ForgeLabColors.NeonCyan,
                        contentColor = ForgeLabColors.ObsidianBlack
                    )
                ) {
                    Text("Execute")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { vm.dismissPendingAiCommand() }) {
                    Text("Cancel", color = ForgeLabColors.TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun ExtraKeyButton(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) ForgeLabColors.ObsidianBlack else ForgeLabColors.TextPrimary,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .background(
                if (active) ForgeLabColors.NeonCyan else ForgeLabColors.SurfaceNavy,
                RoundedCornerShape(4.dp)
            )
            .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}
