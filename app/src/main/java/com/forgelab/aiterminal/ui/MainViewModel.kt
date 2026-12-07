package com.forgelab.aiterminal.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.forgelab.aiterminal.ForgeLabApp
import com.forgelab.aiterminal.ai.AiCodingService
import com.forgelab.aiterminal.data.model.AiCompletionResult
import com.forgelab.aiterminal.data.model.AiProviderConfig
import com.forgelab.aiterminal.data.model.FileEntry
import com.forgelab.aiterminal.data.model.LinuxDistro
import com.forgelab.aiterminal.data.model.SshProfile
import com.forgelab.aiterminal.data.model.TerminalSettings
import com.forgelab.aiterminal.data.model.VpsSystemStatus
import com.forgelab.aiterminal.terminal.LinuxUserspaceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

enum class NavTab(val label: String) {
    TERMINAL("Terminal"),
    PYTHON("Python"),
    AI_ASSISTANT("AI Assistant"),
    CODE_EDITOR("Code Editor"),
    FILES("Files"),
    PACKAGES("Packages"),
    VPS_MANAGER("VPS Manager"),
    AI_MODELS("AI Models"),
    SETTINGS("Settings"),
    ABOUT("About")
}

data class EditorTabState(
    val filePath: String,
    val title: String,
    val content: String,
    val isDirty: Boolean = false
)

data class PendingAiCommand(
    val command: String,
    val explanation: String,
    val isDestructive: Boolean
)

data class AssistantChatMessage(
    val isUser: Boolean,
    val text: String,
    val suggestedCommand: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ForgeLabApp

    val settingsRepository = app.settingsRepository
    val providerRepository = app.providerRepository
    val sessionManager = app.sessionManager
    val userspaceManager = app.userspaceManager
    val fileManager = app.fileManager

    private val _selectedTab = MutableStateFlow(NavTab.TERMINAL)
    val selectedTab: StateFlow<NavTab> = _selectedTab.asStateFlow()

    private val _diagnostics = MutableStateFlow(userspaceManager.inspectEnvironment())
    val diagnostics: StateFlow<LinuxUserspaceManager.UserspaceDiagnostics> = _diagnostics.asStateFlow()

    private val _pendingAiCommand = MutableStateFlow<PendingAiCommand?>(null)
    val pendingAiCommand: StateFlow<PendingAiCommand?> = _pendingAiCommand.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<AssistantChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<AssistantChatMessage>> = _chatMessages.asStateFlow()

    private val _assistantBusy = MutableStateFlow(false)
    val assistantBusy: StateFlow<Boolean> = _assistantBusy.asStateFlow()

    private val _editorTabs = MutableStateFlow<List<EditorTabState>>(emptyList())
    val editorTabs: StateFlow<List<EditorTabState>> = _editorTabs.asStateFlow()

    private val _activeEditorPath = MutableStateFlow<String?>(null)
    val activeEditorPath: StateFlow<String?> = _activeEditorPath.asStateFlow()

    private val _currentBrowserDir = MutableStateFlow("/home/forgelab")
    val currentBrowserDir: StateFlow<String> = _currentBrowserDir.asStateFlow()

    private val _browserEntries = MutableStateFlow<List<FileEntry>>(emptyList())
    val browserEntries: StateFlow<List<FileEntry>> = _browserEntries.asStateFlow()

    private val _packageLogs = MutableStateFlow<List<String>>(emptyList())
    val packageLogs: StateFlow<List<String>> = _packageLogs.asStateFlow()

    private val _packageBusy = MutableStateFlow(false)
    val packageBusy: StateFlow<Boolean> = _packageBusy.asStateFlow()

    private val _bootstrapProgressText = MutableStateFlow<String?>(null)
    val bootstrapProgressText: StateFlow<String?> = _bootstrapProgressText.asStateFlow()

    private val _bootstrapProgressFraction = MutableStateFlow<Float?>(null)
    val bootstrapProgressFraction: StateFlow<Float?> = _bootstrapProgressFraction.asStateFlow()

    private val _repoValidationStatus = MutableStateFlow<String?>(null)
    val repoValidationStatus: StateFlow<String?> = _repoValidationStatus.asStateFlow()

    private val _providerTestStatus = MutableStateFlow<Map<String, String>>(emptyMap())
    val providerTestStatus: StateFlow<Map<String, String>> = _providerTestStatus.asStateFlow()

    // Python IDE State
    private val _pythonProjects = MutableStateFlow<List<String>>(emptyList())
    val pythonProjects: StateFlow<List<String>> = _pythonProjects.asStateFlow()

    private val _activePythonProject = MutableStateFlow("hello_forgelab")
    val activePythonProject: StateFlow<String> = _activePythonProject.asStateFlow()

    private val _pythonProjectFiles = MutableStateFlow<List<String>>(emptyList())
    val pythonProjectFiles: StateFlow<List<String>> = _pythonProjectFiles.asStateFlow()

    private val _activePythonFileName = MutableStateFlow("main.py")
    val activePythonFileName: StateFlow<String> = _activePythonFileName.asStateFlow()

    private val _pythonCodeContent = MutableStateFlow("")
    val pythonCodeContent: StateFlow<String> = _pythonCodeContent.asStateFlow()

    private val _pythonOutputLines = MutableStateFlow<List<String>>(emptyList())
    val pythonOutputLines: StateFlow<List<String>> = _pythonOutputLines.asStateFlow()

    private val _pythonExitCode = MutableStateFlow<Int?>(null)
    val pythonExitCode: StateFlow<Int?> = _pythonExitCode.asStateFlow()

    private val _pythonBusy = MutableStateFlow(false)
    val pythonBusy: StateFlow<Boolean> = _pythonBusy.asStateFlow()

    private val _usePythonVenv = MutableStateFlow(false)
    val usePythonVenv: StateFlow<Boolean> = _usePythonVenv.asStateFlow()

    private val _activePythonHasVenv = MutableStateFlow(false)
    val activePythonHasVenv: StateFlow<Boolean> = _activePythonHasVenv.asStateFlow()

    private val _missingPythonModule = MutableStateFlow<String?>(null)
    val missingPythonModule: StateFlow<String?> = _missingPythonModule.asStateFlow()

    // VPS Manager State
    private val _selectedVpsProfileId = MutableStateFlow<String?>(null)
    val selectedVpsProfileId: StateFlow<String?> = _selectedVpsProfileId.asStateFlow()

    private val _vpsStatus = MutableStateFlow<VpsSystemStatus?>(null)
    val vpsStatus: StateFlow<VpsSystemStatus?> = _vpsStatus.asStateFlow()

    private val _vpsBusy = MutableStateFlow(false)
    val vpsBusy: StateFlow<Boolean> = _vpsBusy.asStateFlow()

    init {
        sessionManager.ensureDefaultSession()
        refreshFiles("/home/forgelab")
        ensureInitialEditorTab()
        ensureDefaultPythonProject()
    }

    fun selectTab(tab: NavTab) {
        _selectedTab.value = tab
    }

    fun refreshDiagnostics() {
        _diagnostics.value = userspaceManager.inspectEnvironment()
    }

    // --- Direct IME / Keyboard PTY Input ---
    fun sendDirectTerminalInput(text: String) {
        sessionManager.ensureDefaultSession().writeText(text)
    }

    fun sendTerminalBackspace() {
        sessionManager.ensureDefaultSession().sendBackspace()
    }

    fun sendTerminalEnter() {
        val session = sessionManager.ensureDefaultSession()
        val buffered = session.consumeBufferedInputLine().trim()
        if (buffered == "ai" || buffered.startsWith("ai ")) {
            // Clear typed `ai ...` from shell readline without executing in bash, then dispatch to AI service
            session.writeRaw(byteArrayOf(0x15))
            session.appendLocalDiagnostic("\r\nForgeLab@Android:~$ $buffered")
            dispatchAiCli(buffered)
        } else {
            session.writeRaw(byteArrayOf('\r'.code.toByte()))
        }
    }

    fun submitTerminalLine(rawInput: String) {
        val trimmed = rawInput.trim()
        val session = sessionManager.ensureDefaultSession()
        if (trimmed == "ai" || trimmed.startsWith("ai ")) {
            session.appendLocalDiagnostic("ForgeLab@Android:~$ $trimmed")
            dispatchAiCli(trimmed)
        } else {
            session.writeLine(rawInput)
        }
    }

    private fun dispatchAiCli(trimmed: String) {
        val session = sessionManager.ensureDefaultSession()
        viewModelScope.launch {
            val resp = app.aiCodingService.handleTerminalAiCommand(trimmed)
            session.appendLocalDiagnostic(resp.explanationMarkdown)
            if (resp.suggestedCommand != null) {
                _pendingAiCommand.value = PendingAiCommand(
                    command = resp.suggestedCommand,
                    explanation = resp.explanationMarkdown,
                    isDestructive = resp.isDestructive
                )
            }
        }
    }

    fun confirmPendingAiCommand() {
        val pending = _pendingAiCommand.value ?: return
        _pendingAiCommand.value = null
        sessionManager.ensureDefaultSession().writeLine(pending.command)
    }

    fun dismissPendingAiCommand() {
        _pendingAiCommand.value = null
    }

    // --- AI Assistant ---
    fun sendAssistantPrompt(prompt: String, language: String, includeEditorCode: Boolean, includeWorkspaceTree: Boolean) {
        if (prompt.isBlank() || _assistantBusy.value) return
        val activeTab = _editorTabs.value.firstOrNull { it.filePath == _activeEditorPath.value }
        _chatMessages.value = _chatMessages.value + AssistantChatMessage(isUser = true, text = prompt)
        _assistantBusy.value = true

        viewModelScope.launch {
            val result = app.aiCodingService.runCodingTask(
                taskPrompt = prompt,
                language = language,
                selectedCode = if (includeEditorCode) activeTab?.content else null,
                projectDirPath = if (includeWorkspaceTree) "/workspace" else null
            )
            result.fold(
                onSuccess = { res: AiCompletionResult ->
                    val cmd = AiCodingService.extractFirstShellBlock(res.content)
                    _chatMessages.value = _chatMessages.value + AssistantChatMessage(
                        isUser = false,
                        text = res.content,
                        suggestedCommand = cmd
                    )
                },
                onFailure = { err ->
                    _chatMessages.value = _chatMessages.value + AssistantChatMessage(
                        isUser = false,
                        text = "Error: ${err.message ?: "Request failed"}"
                    )
                }
            )
            _assistantBusy.value = false
        }
    }

    fun openCommandReview(command: String) {
        _pendingAiCommand.value = PendingAiCommand(
            command = command,
            explanation = "AI-suggested command ready for review before terminal execution.",
            isDestructive = AiCodingService.isPotentiallyDestructive(command)
        )
        _selectedTab.value = NavTab.TERMINAL
    }

    // --- Code Editor ---
    private fun ensureInitialEditorTab() {
        val sampleFile = File(userspaceManager.workspaceDir, "main.py")
        if (!sampleFile.exists()) {
            sampleFile.parentFile?.mkdirs()
            sampleFile.writeText(
                """
                # ForgeLab AI Terminal Workspace
                import sys

                def main():
                    print("ForgeLab Linux Userspace Python:", sys.version.split()[0])

                if __name__ == "__main__":
                    main()
                """.trimIndent() + "\n"
            )
        }
        openFileInEditor(sampleFile.absolutePath)
    }

    fun openFileInEditor(path: String) {
        val resolved = fileManager.resolveInUserspace(path)
        val existing = _editorTabs.value.firstOrNull { it.filePath == resolved }
        if (existing != null) {
            _activeEditorPath.value = resolved
            return
        }
        val content = runCatching { fileManager.readTextFile(resolved) }.getOrDefault("")
        val tab = EditorTabState(
            filePath = resolved,
            title = File(resolved).name,
            content = content,
            isDirty = false
        )
        _editorTabs.value = _editorTabs.value + tab
        _activeEditorPath.value = resolved
    }

    fun selectEditorTab(path: String) {
        _activeEditorPath.value = path
    }

    fun closeEditorTab(path: String) {
        val remaining = _editorTabs.value.filterNot { it.filePath == path }
        _editorTabs.value = remaining
        if (_activeEditorPath.value == path) {
            _activeEditorPath.value = remaining.lastOrNull()?.filePath
        }
    }

    fun updateActiveEditorContent(newContent: String) {
        val active = _activeEditorPath.value ?: return
        _editorTabs.value = _editorTabs.value.map { tab ->
            if (tab.filePath == active) tab.copy(content = newContent, isDirty = true) else tab
        }
    }

    fun saveActiveEditorFile(saveAsPath: String? = null) {
        val activePath = _activeEditorPath.value ?: return
        val tab = _editorTabs.value.firstOrNull { it.filePath == activePath } ?: return
        val targetPath = saveAsPath?.let { fileManager.resolveInUserspace(it) } ?: tab.filePath
        fileManager.writeTextFile(targetPath, tab.content)
        _editorTabs.value = _editorTabs.value.map {
            if (it.filePath == activePath) it.copy(filePath = targetPath, title = File(targetPath).name, isDirty = false)
            else it
        }
        _activeEditorPath.value = targetPath
        refreshFiles(_currentBrowserDir.value)
    }

    fun runActiveEditorFileInTerminal() {
        saveActiveEditorFile()
        val activePath = _activeEditorPath.value ?: return
        val file = File(activePath)
        val relInRootfs = "/" + file.relativeTo(userspaceManager.rootfsDir).invariantSeparatorsPath
        val command = when (file.extension.lowercase()) {
            "py" -> "python3 '$relInRootfs'"
            "sh" -> "bash '$relInRootfs'"
            "js" -> "node '$relInRootfs'"
            "c" -> "gcc '$relInRootfs' -o /tmp/forgelab_out && /tmp/forgelab_out"
            "cpp", "cc" -> "g++ '$relInRootfs' -o /tmp/forgelab_out && /tmp/forgelab_out"
            "java" -> "javac '$relInRootfs' && java -cp '${file.parent}' '${file.nameWithoutExtension}'"
            else -> "echo 'Unsupported runner extension: .${file.extension}'"
        }
        sessionManager.runInActiveTerminal(command)
        _selectedTab.value = NavTab.TERMINAL
    }

    // --- Python IDE Workspace ---
    private fun ensureDefaultPythonProject() {
        userspaceManager.ensureDirectoryLayout()
        val defaultProj = File(userspaceManager.pythonProjectsDir, "hello_forgelab")
        if (!defaultProj.exists()) {
            defaultProj.mkdirs()
            File(defaultProj, "main.py").writeText(
                """
                import sys
                import platform

                def main():
                    print("Python:", sys.version.split()[0])
                    print("Arch:", platform.machine())

                if __name__ == "__main__":
                    main()
                """.trimIndent() + "\n"
            )
            File(defaultProj, "requirements.txt").writeText("# Add PyPI packages below, one per line\n")
        }
        refreshPythonProjects()
    }

    private fun refreshPythonProjects() {
        val dirs = userspaceManager.pythonProjectsDir.listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
        _pythonProjects.value = dirs
        val active = _activePythonProject.value.takeIf { it in dirs } ?: dirs.firstOrNull() ?: "hello_forgelab"
        selectPythonProject(active)
    }

    fun createPythonProject(name: String) {
        val clean = name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "py_project" }
        val dir = File(userspaceManager.pythonProjectsDir, clean)
        dir.mkdirs()
        if (!File(dir, "main.py").exists()) {
            File(dir, "main.py").writeText("print('Hello from $clean')\n")
        }
        if (!File(dir, "requirements.txt").exists()) {
            File(dir, "requirements.txt").writeText("")
        }
        _activePythonProject.value = clean
        refreshPythonProjects()
    }

    fun selectPythonProject(projectName: String) {
        _activePythonProject.value = projectName
        val projDir = File(userspaceManager.pythonProjectsDir, projectName)
        val files = projDir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
        _pythonProjectFiles.value = files
        _activePythonHasVenv.value = File(projDir, ".venv/bin/python").exists()
        val chosen = if ("main.py" in files) "main.py" else files.firstOrNull() ?: "main.py"
        openPythonProjectFile(chosen)
    }

    fun openPythonProjectFile(fileName: String) {
        _activePythonFileName.value = fileName
        val f = File(File(userspaceManager.pythonProjectsDir, _activePythonProject.value), fileName)
        _pythonCodeContent.value = if (f.exists()) f.readText() else ""
    }

    fun createPythonProjectFile(fileName: String) {
        val clean = fileName.replace("/", "_").replace("..", "_")
        val f = File(File(userspaceManager.pythonProjectsDir, _activePythonProject.value), clean)
        if (!f.exists()) f.createNewFile()
        selectPythonProject(_activePythonProject.value)
        openPythonProjectFile(clean)
    }

    fun updatePythonCodeContent(newContent: String) {
        _pythonCodeContent.value = newContent
    }

    fun saveActivePythonFile() {
        val f = File(File(userspaceManager.pythonProjectsDir, _activePythonProject.value), _activePythonFileName.value)
        f.parentFile?.mkdirs()
        f.writeText(_pythonCodeContent.value)
    }

    fun setUsePythonVenv(enabled: Boolean) {
        _usePythonVenv.value = enabled
    }

    fun createPythonVenv() {
        runPythonUserspaceCmd("cd '/workspace/python_projects/${_activePythonProject.value}' && python3 -m venv .venv") {
            _activePythonHasVenv.value = File(File(userspaceManager.pythonProjectsDir, _activePythonProject.value), ".venv/bin/python").exists()
        }
    }

    fun installPythonRequirements() {
        saveActivePythonFile()
        val pipBin = if (_usePythonVenv.value && _activePythonHasVenv.value) ".venv/bin/pip" else "pip3"
        runPythonUserspaceCmd("cd '/workspace/python_projects/${_activePythonProject.value}' && $pipBin install -r requirements.txt")
    }

    fun installPipPackage(pkg: String) {
        val sanitized = pkg.replace(Regex("[^a-zA-Z0-9._=<>!~-]"), "")
        if (sanitized.isBlank()) return
        _missingPythonModule.value = null
        val pipBin = if (_usePythonVenv.value && _activePythonHasVenv.value) ".venv/bin/pip" else "pip3"
        runPythonUserspaceCmd("cd '/workspace/python_projects/${_activePythonProject.value}' && $pipBin install $sanitized")
    }

    fun runActivePythonFile() {
        saveActivePythonFile()
        _missingPythonModule.value = null
        val pyBin = if (_usePythonVenv.value && _activePythonHasVenv.value) ".venv/bin/python" else "python3"
        val target = _activePythonFileName.value
        runPythonUserspaceCmd("cd '/workspace/python_projects/${_activePythonProject.value}' && $pyBin '$target'")
    }

    private fun runPythonUserspaceCmd(cmd: String, onComplete: (() -> Unit)? = null) {
        if (_pythonBusy.value) return
        _pythonBusy.value = true
        _pythonExitCode.value = null
        _pythonOutputLines.value = listOf("$ $cmd")
        viewModelScope.launch {
            val res = app.packageManagerService.runArbitraryUserspaceCommand(cmd) { line ->
                _pythonOutputLines.value = (_pythonOutputLines.value + line).takeLast(300)
            }
            _pythonExitCode.value = res.exitCode
            val missingMatch = Regex("ModuleNotFoundError: No module named '([^']+)'").find(res.output)
            if (missingMatch != null) {
                _missingPythonModule.value = missingMatch.groupValues[1]
            }
            _pythonBusy.value = false
            onComplete?.invoke()
            refreshDiagnostics()
        }
    }

    // --- File Manager ---
    fun refreshFiles(virtualPath: String = _currentBrowserDir.value) {
        runCatching {
            val resolved = fileManager.resolveInUserspace(virtualPath)
            _currentBrowserDir.value = virtualPath
            _browserEntries.value = fileManager.listDirectory(resolved)
        }
    }

    fun createFileOrDir(name: String, isDir: Boolean) {
        runCatching {
            if (isDir) fileManager.createDirectory(_currentBrowserDir.value, name)
            else fileManager.createFile(_currentBrowserDir.value, name)
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun deleteEntry(path: String) {
        runCatching {
            fileManager.delete(path)
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun renameEntry(path: String, newName: String) {
        runCatching {
            fileManager.rename(path, newName)
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun zipEntry(path: String) {
        runCatching {
            val f = File(path)
            fileManager.zipPath(path, "${f.absolutePath}.zip")
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun unzipEntry(zipPath: String) {
        runCatching {
            fileManager.unzipFile(zipPath, _currentBrowserDir.value)
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun importDocumentUri(uri: Uri, filename: String) {
        runCatching {
            fileManager.importFromUri(uri, _currentBrowserDir.value, filename)
            refreshFiles(_currentBrowserDir.value)
        }
    }

    fun exportFileToUri(sourcePath: String, destUri: Uri) {
        runCatching {
            fileManager.exportToUri(sourcePath, destUri)
        }
    }

    // --- Linux Distribution & Package Manager ---
    fun selectLinuxDistro(distro: LinuxDistro) {
        val recommendedUrl = userspaceManager.recommendedRootfsUrl(distro)
        val preferredShell = if (distro == LinuxDistro.ALPINE) "/bin/sh" else "/bin/bash"
        settingsRepository.update {
            it.copy(
                selectedDistro = distro,
                rootfsDownloadUrl = recommendedUrl,
                defaultShell = preferredShell
            )
        }
        _repoValidationStatus.value = null
    }

    fun validateSelectedRepo() {
        val s = settingsRepository.settings.value
        _repoValidationStatus.value = "Checking ${s.selectedDistro.displayName} repository..."
        viewModelScope.launch {
            val res = userspaceManager.validateRepositoryAvailability(s.selectedDistro, s.packageRepoMirror)
            _repoValidationStatus.value = res.fold(
                onSuccess = { it },
                onFailure = { "Repository unavailable: ${it.message}" }
            )
        }
    }

    fun runBaseEnvironmentSetup() {
        runPackageAction("setup-base")
    }

    fun runPackageAction(action: String, packageName: String = "") {
        if (_packageBusy.value || _bootstrapProgressText.value != null) return
        _packageBusy.value = true
        val cmd = app.packageManagerService.buildPkgCommand(action, packageName)
        _packageLogs.value = listOf("$ $cmd")
        viewModelScope.launch {
            val res = app.packageManagerService.runPackageCommand(cmd) { line ->
                _packageLogs.value = (_packageLogs.value + line).takeLast(400)
            }
            _packageLogs.value = (_packageLogs.value + "[exit ${res.exitCode}]").takeLast(400)
            _packageBusy.value = false
            refreshDiagnostics()
        }
    }

    fun bootstrapRootfsFromSettings() {
        if (_bootstrapProgressText.value != null || _packageBusy.value) return
        val s = settingsRepository.settings.value
        viewModelScope.launch {
            val res = userspaceManager.downloadAndInstallRootfs(
                distro = s.selectedDistro,
                tarGzUrl = s.rootfsDownloadUrl,
                ubuntuMirror = s.packageRepoMirror
            ) { msg, frac ->
                _bootstrapProgressText.value = msg
                _bootstrapProgressFraction.value = frac
            }
            _packageLogs.value = _packageLogs.value + res.fold(
                onSuccess = { it },
                onFailure = { "Rootfs bootstrap failed: ${it.message}" }
            )
            _bootstrapProgressText.value = null
            _bootstrapProgressFraction.value = null
            refreshDiagnostics()
        }
    }

    // --- AI Models ---
    fun saveProvider(config: AiProviderConfig, apiKey: String?) {
        providerRepository.saveProvider(config, apiKey)
    }

    fun testProviderConnection(config: AiProviderConfig) {
        _providerTestStatus.value = _providerTestStatus.value + (config.id to "Testing...")
        viewModelScope.launch {
            val res = app.aiRouter.testConnection(config)
            val msg = res.fold(
                onSuccess = { "Connected (HTTP ${it.httpStatus}, ${it.latencyMs}ms): ${it.content.take(80)}" },
                onFailure = { "Failed: ${it.message ?: "Unknown error"}" }
            )
            _providerTestStatus.value = _providerTestStatus.value + (config.id to msg)
        }
    }

    fun fetchModelsForProvider(config: AiProviderConfig) {
        _providerTestStatus.value = _providerTestStatus.value + (config.id to "Fetching models...")
        viewModelScope.launch {
            val res = app.aiRouter.fetchAvailableModels(config)
            res.fold(
                onSuccess = { models ->
                    if (models.isNotEmpty()) {
                        val merged = (listOf(config.modelId) + models).distinct()
                        providerRepository.saveProvider(config.copy(availableModels = merged), null)
                        _providerTestStatus.value = _providerTestStatus.value + (config.id to "Fetched ${models.size} models.")
                    } else {
                        _providerTestStatus.value = _providerTestStatus.value + (config.id to "Endpoint returned 0 models.")
                    }
                },
                onFailure = { err ->
                    _providerTestStatus.value = _providerTestStatus.value + (config.id to "Fetch failed: ${err.message}")
                }
            )
        }
    }

    // --- VPS Manager ---
    fun connectVps(profile: SshProfile) {
        if (_vpsBusy.value) return
        _selectedVpsProfileId.value = profile.id
        _vpsBusy.value = true
        viewModelScope.launch {
            _vpsStatus.value = app.sshClientManager.connectAndFetchStatus(profile)
            _vpsBusy.value = false
        }
    }

    fun testVpsConnection(profile: SshProfile) = connectVps(profile)

    fun refreshVpsStatus(profile: SshProfile) = connectVps(profile)

    fun reconnectVps(profile: SshProfile) {
        if (_vpsBusy.value) return
        _selectedVpsProfileId.value = profile.id
        _vpsBusy.value = true
        viewModelScope.launch {
            _vpsStatus.value = app.sshClientManager.reconnect(profile)
            _vpsBusy.value = false
        }
    }

    fun disconnectVps() {
        app.sshClientManager.disconnect()
        _vpsStatus.value = VpsSystemStatus(
            connected = false,
            connectionStateLabel = "Disconnected",
            networkStatus = "Disconnected"
        )
    }

    fun deleteVpsProfile(profileId: String) {
        if (_selectedVpsProfileId.value == profileId) {
            disconnectVps()
            _selectedVpsProfileId.value = null
        }
        providerRepository.deleteSshProfile(profileId)
    }

    fun updateSettings(transform: (TerminalSettings) -> TerminalSettings) {
        settingsRepository.update(transform)
    }

    override fun onCleared() {
        super.onCleared()
        app.sshClientManager.disconnect()
        sessionManager.closeAllSessions()
    }
}
