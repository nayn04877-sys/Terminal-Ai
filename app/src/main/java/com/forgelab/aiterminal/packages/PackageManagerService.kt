package com.forgelab.aiterminal.packages

import com.forgelab.aiterminal.data.model.LinuxDistro
import com.forgelab.aiterminal.terminal.LinuxUserspaceManager
import com.forgelab.aiterminal.terminal.NativePtyBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader

/**
 * Executes real package manager commands (`apk` on Alpine, `apt-get`/`dpkg` on Ubuntu)
 * inside the PRoot Linux userspace. Never fakes installation results or mixes package databases.
 */
class PackageManagerService(
    private val userspaceManager: LinuxUserspaceManager
) {
    data class PackageResult(
        val exitCode: Int,
        val output: String,
        val commandExecuted: String
    )

    fun buildPkgCommand(action: String, packageName: String = ""): String {
        val sanitizedPkgs = packageName
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-zA-Z0-9.+_-]"), "") }
            .filter { it.isNotBlank() }
            .joinToString(" ")

        val distro = userspaceManager.detectInstalledDistro()

        return when (distro) {
            LinuxDistro.ALPINE -> when (action) {
                "update" -> "apk update"
                "upgrade" -> "apk upgrade"
                "install" -> "apk add --no-cache $sanitizedPkgs"
                "remove" -> "apk del $sanitizedPkgs"
                "search" -> "apk search $sanitizedPkgs"
                "list-installed" -> "apk info -v"
                "fix-broken" -> "apk fix"
                "setup-base" -> "apk update && apk add --no-cache bash python3 py3-pip py3-setuptools py3-wheel git curl wget nano vim zip unzip tar"
                else -> "apk info $sanitizedPkgs"
            }
            LinuxDistro.UBUNTU -> when (action) {
                "update" -> "apt-get update"
                "upgrade" -> "DEBIAN_FRONTEND=noninteractive apt-get upgrade -y"
                "install" -> "DEBIAN_FRONTEND=noninteractive apt-get install -y $sanitizedPkgs"
                "remove" -> "DEBIAN_FRONTEND=noninteractive apt-get remove -y $sanitizedPkgs"
                "search" -> "apt-cache search $sanitizedPkgs"
                "list-installed" -> "dpkg-query -W -f='\${Package} \${Version} [\${Status}]\n' | grep 'install ok installed'"
                "fix-broken" -> "DEBIAN_FRONTEND=noninteractive dpkg --configure -a && apt-get install -f -y"
                "setup-base" -> "apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y bash python3 python3-pip python3-venv python3-setuptools python3-wheel git curl wget nano vim zip unzip tar ca-certificates"
                else -> "apt-cache policy $sanitizedPkgs"
            }
            null -> "echo 'No Linux distribution installed yet. Bootstrap Alpine or Ubuntu rootfs first.' && exit 127"
        }
    }

    suspend fun runPackageCommand(
        shellCommand: String,
        onLogLine: (String) -> Unit
    ): PackageResult = withContext(Dispatchers.IO) {
        val diag = userspaceManager.inspectEnvironment()
        if (!diag.prootPresent || !diag.rootfsInitialized) {
            val err = "Cannot execute package manager: ${diag.missingComponents.joinToString("; ")}"
            onLogLine(err)
            return@withContext PackageResult(127, err, shellCommand)
        }

        val launch = userspaceManager.buildShellLaunchCommand(commandToRun = shellCommand)
        val handle = NativePtyBridge.spawnPtyProcess(
            command = launch.executable,
            cwd = launch.cwd,
            argv = launch.argv,
            envp = launch.envp,
            rows = 30,
            cols = 100
        )

        val sb = StringBuilder()
        BufferedReader(InputStreamReader(FileInputStream(handle.ptmDescriptor.fileDescriptor))).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line ?: continue
                sb.appendLine(l)
                onLogLine(l)
            }
        }
        val exit = NativePtyBridge.waitFor(handle.pid)
        runCatching { handle.ptmDescriptor.close() }
        PackageResult(exit, sb.toString(), shellCommand)
    }

    suspend fun runArbitraryUserspaceCommand(
        shellCommand: String,
        onLogLine: (String) -> Unit
    ): PackageResult = runPackageCommand(shellCommand, onLogLine)
}
