package com.forgelab.aiterminal.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgelab.aiterminal.ui.MainViewModel
import com.forgelab.aiterminal.ui.theme.ForgeLabColors

@Composable
fun PythonScreen(vm: MainViewModel) {
    val projects by vm.pythonProjects.collectAsState()
    val activeProject by vm.activePythonProject.collectAsState()
    val projectFiles by vm.pythonProjectFiles.collectAsState()
    val activeFileName by vm.activePythonFileName.collectAsState()
    val codeContent by vm.pythonCodeContent.collectAsState()
    val outputLines by vm.pythonOutputLines.collectAsState()
    val exitCode by vm.pythonExitCode.collectAsState()
    val pythonBusy by vm.pythonBusy.collectAsState()
    val useVenv by vm.usePythonVenv.collectAsState()
    val hasVenv by vm.activePythonHasVenv.collectAsState()
    val missingModule by vm.missingPythonModule.collectAsState()

    var showNewProject by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var showNewFile by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("utils.py") }
    var pipPackageInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeLabColors.MidnightBlue)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Python Workspace", color = ForgeLabColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Project: $activeProject · venv: ${if (hasVenv) "ready" else "none"}",
                    color = ForgeLabColors.NeonCyan,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { showNewProject = true }) {
                    Text("New Project", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
                }
                Button(
                    enabled = !pythonBusy,
                    onClick = { vm.runActivePythonFile() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForgeLabColors.NeonCyan,
                        contentColor = ForgeLabColors.ObsidianBlack
                    )
                ) {
                    Text(if (pythonBusy) "Running..." else "Run", fontSize = 12.sp)
                }
            }
        }

        // Project switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            projects.forEach { proj ->
                FilterChip(
                    selected = proj == activeProject,
                    onClick = { vm.selectPythonProject(proj) },
                    label = { Text(proj, fontSize = 11.sp) }
                )
            }
        }

        // File tabs inside project + New File button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            projectFiles.forEach { fileName ->
                val selected = fileName == activeFileName
                Text(
                    text = fileName,
                    color = if (selected) ForgeLabColors.ObsidianBlack else ForgeLabColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .background(
                            if (selected) ForgeLabColors.NeonCyan else ForgeLabColors.SurfaceNavy,
                            RoundedCornerShape(6.dp)
                        )
                        .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(6.dp))
                        .clickable { vm.openPythonProjectFile(fileName) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            OutlinedButton(onClick = { showNewFile = true }) {
                Text("+ File", fontSize = 11.sp, color = ForgeLabColors.NeonCyan)
            }
        }

        // Code Editor Box
        Column(
            modifier = Modifier
                .weight(0.55f)
                .fillMaxWidth()
                .background(ForgeLabColors.ObsidianBlack, RoundedCornerShape(8.dp))
                .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(8.dp))
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(activeFileName, color = ForgeLabColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                TextButton(onClick = { vm.saveActivePythonFile() }) {
                    Text("Save File", color = ForgeLabColors.NeonCyan, fontSize = 11.sp)
                }
            }
            BasicTextField(
                value = codeContent,
                onValueChange = { vm.updatePythonCodeContent(it) },
                textStyle = TextStyle(
                    color = ForgeLabColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                ),
                cursorBrush = SolidColor(ForgeLabColors.NeonCyan),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
            )
        }

        // Virtualenv & pip toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = useVenv, onCheckedChange = { vm.setUsePythonVenv(it) })
                Spacer(Modifier.width(4.dp))
                Text("Use .venv", color = ForgeLabColors.TextPrimary, fontSize = 11.sp)
            }
            OutlinedButton(enabled = !pythonBusy, onClick = { vm.createPythonVenv() }) {
                Text("Create .venv", fontSize = 11.sp, color = ForgeLabColors.NeonCyan)
            }
            OutlinedButton(enabled = !pythonBusy, onClick = { vm.installPythonRequirements() }) {
                Text("pip install -r requirements.txt", fontSize = 11.sp, color = ForgeLabColors.TextPrimary)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = pipPackageInput,
                onValueChange = { pipPackageInput = it },
                placeholder = { Text("pip package (e.g. requests, flask)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = !pythonBusy && pipPackageInput.isNotBlank(),
                onClick = {
                    val pkg = pipPackageInput.trim()
                    pipPackageInput = ""
                    vm.installPipPackage(pkg)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForgeLabColors.ForgePurple)
            ) {
                Text("pip install", fontSize = 11.sp)
            }
        }

        // Missing module confirmation action (never silent auto-install)
        missingModule?.let { mod ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForgeLabColors.SurfaceNavy, RoundedCornerShape(8.dp))
                    .border(1.dp, ForgeLabColors.AmberWarn, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Missing Python module: '$mod'", color = ForgeLabColors.AmberWarn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Command: pip install $mod", color = ForgeLabColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                Button(
                    enabled = !pythonBusy,
                    onClick = { vm.installPipPackage(mod) },
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeLabColors.NeonCyan, contentColor = ForgeLabColors.ObsidianBlack)
                ) {
                    Text("Install", fontSize = 11.sp)
                }
            }
        }

        // Execution output & exit code
        Column(
            modifier = Modifier
                .weight(0.45f)
                .fillMaxWidth()
                .background(ForgeLabColors.ObsidianBlack, RoundedCornerShape(8.dp))
                .border(1.dp, ForgeLabColors.HairlineBorder, RoundedCornerShape(8.dp))
                .padding(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Python Output", color = ForgeLabColors.TextSecondary, fontSize = 11.sp)
                exitCode?.let { code ->
                    Text(
                        text = "Exit Code: $code",
                        color = if (code == 0) ForgeLabColors.EmeraldOk else ForgeLabColors.CrimsonErr,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(outputLines) { line ->
                    Text(line, color = ForgeLabColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }
    }

    if (showNewProject) {
        AlertDialog(
            onDismissRequest = { showNewProject = false },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text("Create Python Project", color = ForgeLabColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    placeholder = { Text("project_name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newProjectName.isNotBlank()) vm.createPythonProject(newProjectName.trim())
                    newProjectName = ""
                    showNewProject = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProject = false }) { Text("Cancel") }
            }
        )
    }

    if (showNewFile) {
        AlertDialog(
            onDismissRequest = { showNewFile = false },
            containerColor = ForgeLabColors.SurfaceNavy,
            title = { Text("New File in $activeProject", color = ForgeLabColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newFileName.isNotBlank()) vm.createPythonProjectFile(newFileName.trim())
                    showNewFile = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFile = false }) { Text("Cancel") }
            }
        )
    }
}
