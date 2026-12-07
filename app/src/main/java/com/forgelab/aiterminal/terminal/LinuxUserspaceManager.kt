package com.forgelab.aiterminal.terminal

import android.content.Context
import android.os.Build
import com.forgelab.aiterminal.data.model.LinuxDistro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Manages the persistent Linux userspace filesystem and PRoot runtime configuration.
 *
 * - Automatically detects Android CPU ABI (arm64-v8a / armeabi-v7a / x86_64)
 * - Supports Alpine Linux (`apk`) and Ubuntu 24.04 Base (`apt`/`dpkg`) without mixing databases
 * - Checks download length and gzip framing, computes a SHA-256 fingerprint, and validates extraction
 * - Validates repository HTTP availability before package operations
 */
class LinuxUserspaceManager(private val context: Context) {

    val rootfsDir: File = File(context.filesDir, "rootfs")
    val homeDir: File = File(rootfsDir, "home/forgelab")
    val workspaceDir: File = File(rootfsDir, "workspace")
    val pythonProjectsDir: File = File(workspaceDir, "python_projects")
    val tmpDir: File = File(rootfsDir, "tmp")
    val etcDir: File = File(rootfsDir, "etc")
    val storageMountDir: File = File(rootfsDir, "storage")
    val nativeLibDir: File = File(context.applicationInfo.nativeLibraryDir)
    private val distroMarkerFile: File = File(etcDir, "forgelab-distro")

    val prootBinary: File
        get() = File(nativeLibDir, "libproot.so")

    val prootLoaderBinary: File
        get() = File(nativeLibDir, "libproot-loader.so")

    data class UserspaceDiagnostics(
        val primaryAbi: String,
        val prootPresent: Boolean,
        val prootExecutable: Boolean,
        val prootLoaderPresent: Boolean,
        val rootfsInitialized: Boolean,
        val installedDistro: LinuxDistro?,
        val bashPresent: Boolean,
        val pythonPresent: Boolean,
        val pipPresent: Boolean,
        val gitPresent: Boolean,
        val pkgManagerPresent: Boolean,
        val androidSdkInt: Int,
        val missingComponents: List<String>
    )

    fun detectedAbi(): String = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

    fun recommendedRootfsUrl(distro: LinuxDistro, abi: String = detectedAbi()): String {
        return when (distro) {
            LinuxDistro.ALPINE -> when {
                abi.contains("arm64") || abi.contains("aarch64") ->
                    "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/alpine-minirootfs-3.25.0-aarch64.tar.gz"
                abi.contains("armeabi") || abi.contains("arm") ->
                    "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/armv7/alpine-minirootfs-3.25.0-armv7.tar.gz"
                else ->
                    "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/x86_64/alpine-minirootfs-3.25.0-x86_64.tar.gz"
            }
            LinuxDistro.UBUNTU -> when {
                abi.contains("arm64") || abi.contains("aarch64") ->
                    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz"
                abi.contains("armeabi") || abi.contains("arm") ->
                    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-armhf.tar.gz"
                else ->
                    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-amd64.tar.gz"
            }
        }
    }

    fun detectInstalledDistro(): LinuxDistro? {
        if (distroMarkerFile.exists()) {
            val id = distroMarkerFile.readText().trim()
            LinuxDistro.entries.firstOrNull { it.id == id }?.let { return it }
        }
        if (File(rootfsDir, "sbin/apk").exists()) return LinuxDistro.ALPINE
        if (File(rootfsDir, "usr/bin/apt-get").exists() || File(rootfsDir, "usr/bin/dpkg").exists()) {
            return LinuxDistro.UBUNTU
        }
        return null
    }

    fun ensureDirectoryLayout() {
        val dirs = listOf(
            rootfsDir,
            homeDir,
            File(rootfsDir, "root"),
            etcDir,
            File(rootfsDir, "usr/bin"),
            File(rootfsDir, "usr/local/bin"),
            File(rootfsDir, "var/lib/apt/lists"),
            File(rootfsDir, "var/cache/apt/archives"),
            tmpDir,
            File(rootfsDir, "opt"),
            workspaceDir,
            pythonProjectsDir,
            storageMountDir
        )
        dirs.forEach { dir ->
            if (!dir.exists()) dir.mkdirs()
        }

        val resolvConf = File(etcDir, "resolv.conf")
        if (!resolvConf.exists()) {
            resolvConf.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        }

        val hostsFile = File(etcDir, "hosts")
        if (!hostsFile.exists()) {
            hostsFile.writeText("127.0.0.1 localhost\n::1 localhost\n")
        }

        val profile = File(etcDir, "profile")
        if (!profile.exists()) {
            profile.writeText(
                """
                export HOME=/home/forgelab
                export USER=forgelab
                export TERM=xterm-256color
                export LANG=C.UTF-8
                export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                export PS1='ForgeLab@Android:\w$ '
                """.trimIndent() + "\n"
            )
        }

        val bashrc = File(homeDir, ".bashrc")
        if (!bashrc.exists()) {
            bashrc.writeText(
                """
                export HOME=/home/forgelab
                export USER=forgelab
                export TERM=xterm-256color
                export LANG=C.UTF-8
                export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                export PS1='ForgeLab@Android:\w$ '
                alias ll='ls -la'
                alias la='ls -A'
                alias l='ls -CF'
                cd /home/forgelab 2>/dev/null || true
                """.trimIndent() + "\n"
            )
        }
    }

    fun configureDistroRepositories(distro: LinuxDistro, ubuntuMirror: String) {
        ensureDirectoryLayout()
        when (distro) {
            LinuxDistro.ALPINE -> {
                val apkDir = File(etcDir, "apk")
                apkDir.mkdirs()
                File(apkDir, "repositories").writeText(
                    """
                    https://dl-cdn.alpinelinux.org/alpine/latest-stable/main
                    https://dl-cdn.alpinelinux.org/alpine/latest-stable/community
                    """.trimIndent() + "\n"
                )
            }
            LinuxDistro.UBUNTU -> {
                val aptDir = File(etcDir, "apt")
                aptDir.mkdirs()
                val effectiveMirror = effectiveUbuntuMirror(ubuntuMirror)
                File(aptDir, "sources.list").writeText(
                    """
                    deb $effectiveMirror noble main universe
                    deb $effectiveMirror noble-updates main universe
                    deb $effectiveMirror noble-security main universe
                    """.trimIndent() + "\n"
                )
            }
        }
    }

    suspend fun validateRepositoryAvailability(distro: LinuxDistro, ubuntuMirror: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val probeUrl = when (distro) {
                    LinuxDistro.ALPINE -> "https://dl-cdn.alpinelinux.org/alpine/latest-stable/main/${if (detectedAbi().contains("arm64")) "aarch64" else if (detectedAbi().contains("arm")) "armv7" else "x86_64"}/APKINDEX.tar.gz"
                    LinuxDistro.UBUNTU -> "${effectiveUbuntuMirror(ubuntuMirror)}/dists/noble/Release"
                }
                val client = OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(probeUrl).head().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Repository check failed (HTTP ${resp.code}) for $probeUrl")
                    }
                }
                "Repository reachable: $probeUrl"
            }
        }

    private fun effectiveUbuntuMirror(ubuntuMirror: String): String {
        val configured = ubuntuMirror.trim().trimEnd('/').ifBlank {
            "http://ports.ubuntu.com/ubuntu-ports"
        }
        return if (detectedAbi().contains("x86_64") && configured.contains("ports.ubuntu.com")) {
            "http://archive.ubuntu.com/ubuntu"
        } else {
            configured
        }
    }

    fun inspectEnvironment(): UserspaceDiagnostics {
        ensureDirectoryLayout()
        val abi = detectedAbi()
        val installedDistro = detectInstalledDistro()
        val shellFile = resolveShellInRootfs()
        val pythonFile = listOf("usr/bin/python3", "usr/bin/python", "bin/python3")
            .map { File(rootfsDir, it) }
            .firstOrNull { it.exists() }
        val pipFile = listOf("usr/bin/pip3", "usr/bin/pip", "usr/local/bin/pip3")
            .map { File(rootfsDir, it) }
            .firstOrNull { it.exists() }
        val gitFile = listOf("usr/bin/git", "bin/git")
            .map { File(rootfsDir, it) }
            .firstOrNull { it.exists() }
        val pkgMgr = listOf("usr/bin/apt-get", "sbin/apk")
            .map { File(rootfsDir, it) }
            .firstOrNull { it.exists() }

        val missing = mutableListOf<String>()
        if (!prootBinary.exists()) missing += "libproot.so (stage via scripts/fetch-native-assets.sh before APK build)"
        if (shellFile == null || installedDistro == null) {
            missing += "Linux rootfs not installed yet — choose Alpine or Ubuntu in Packages/Settings"
        } else {
            if (pythonFile == null) missing += "python3 (run Base Environment Setup)"
            if (pipFile == null) missing += "pip (run Base Environment Setup)"
            if (gitFile == null) missing += "git (run Base Environment Setup)"
        }

        return UserspaceDiagnostics(
            primaryAbi = abi,
            prootPresent = prootBinary.exists(),
            prootExecutable = prootBinary.canExecute(),
            prootLoaderPresent = prootLoaderBinary.exists(),
            rootfsInitialized = shellFile != null && installedDistro != null,
            installedDistro = installedDistro,
            bashPresent = File(rootfsDir, "bin/bash").exists() || File(rootfsDir, "usr/bin/bash").exists(),
            pythonPresent = pythonFile != null,
            pipPresent = pipFile != null,
            gitPresent = gitFile != null,
            pkgManagerPresent = pkgMgr != null,
            androidSdkInt = Build.VERSION.SDK_INT,
            missingComponents = missing
        )
    }

    fun resolveShellInRootfs(preferredShell: String = "/bin/bash"): File? {
        val candidates = listOf(
            preferredShell.removePrefix("/"),
            "bin/bash",
            "usr/bin/bash",
            "bin/sh",
            "usr/bin/sh"
        )
        return candidates.map { File(rootfsDir, it) }.firstOrNull { it.exists() }
    }

    data class LaunchCommand(
        val executable: String,
        val argv: Array<String>,
        val envp: Array<String>,
        val cwd: String,
        val isProotMode: Boolean,
        val diagnosticNotice: String? = null
    )

    fun buildShellLaunchCommand(
        preferredShell: String = "/bin/bash",
        defaultWorkingDir: String = "/home/forgelab",
        extraEnv: Map<String, String> = emptyMap(),
        commandToRun: String? = null
    ): LaunchCommand {
        ensureDirectoryLayout()
        val hasProot = prootBinary.exists() && prootBinary.canExecute()
        val rootfsShell = resolveShellInRootfs(preferredShell)

        val baseEnv = linkedMapOf(
            "HOME" to if (hasProot && rootfsShell != null) "/home/forgelab" else homeDir.absolutePath,
            "USER" to "forgelab",
            "TERM" to "xterm-256color",
            "COLORTERM" to "truecolor",
            "LANG" to "C.UTF-8",
            "TMPDIR" to tmpDir.absolutePath,
            "PROOT_TMP_DIR" to tmpDir.absolutePath,
            "PROOT_NO_SECCOMP" to "1",
            "LD_LIBRARY_PATH" to nativeLibDir.absolutePath,
            "PATH" to "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/system/bin:/system/xbin",
            "PS1" to "ForgeLab@Android:\\w\\$ "
        )
        if (prootLoaderBinary.exists()) {
            baseEnv["PROOT_LOADER"] = prootLoaderBinary.absolutePath
        }
        baseEnv.putAll(extraEnv)

        val envArray = baseEnv.entries.map { "${it.key}=${it.value}" }.toTypedArray()

        if (hasProot && rootfsShell != null) {
            val innerShell = "/${rootfsShell.relativeTo(rootfsDir).invariantSeparatorsPath}"
            val args = mutableListOf(
                prootBinary.absolutePath,
                "--link2symlink",
                "-0",
                "-r", rootfsDir.absolutePath,
                "-b", "/dev",
                "-b", "/proc",
                "-b", "/sys",
                "-b", "${tmpDir.absolutePath}:/tmp",
                "-b", "${homeDir.absolutePath}:/home/forgelab",
                "-b", "${workspaceDir.absolutePath}:/workspace",
                "-w", defaultWorkingDir,
                innerShell
            )
            if (commandToRun != null) {
                args += listOf("-c", commandToRun)
            } else if (innerShell.endsWith("bash")) {
                args += listOf("--login")
            } else {
                args += listOf("-l")
            }
            return LaunchCommand(
                executable = prootBinary.absolutePath,
                argv = args.toTypedArray(),
                envp = envArray,
                cwd = homeDir.absolutePath,
                isProotMode = true
            )
        }

        val systemSh = "/system/bin/sh"
        val args = if (commandToRun != null) {
            arrayOf(systemSh, "-c", commandToRun)
        } else {
            arrayOf(systemSh, "-i")
        }
        val missing = inspectEnvironment().missingComponents.joinToString("; ")
        return LaunchCommand(
            executable = systemSh,
            argv = args,
            envp = envArray,
            cwd = homeDir.absolutePath,
            isProotMode = false,
            diagnosticNotice = "PRoot Linux userspace is not active ($missing). Running Android /system/bin/sh in ${homeDir.absolutePath}."
        )
    }

    /**
     * Safely downloads, checks gzip framing and computes a SHA-256 fingerprint before extracting an
     * Alpine or Ubuntu rootfs tarball. Preserves user files in `/home/forgelab` and `/workspace`
     * while preventing mixed Alpine/Ubuntu package databases.
     */
    suspend fun downloadAndInstallRootfs(
        distro: LinuxDistro,
        tarGzUrl: String,
        ubuntuMirror: String,
        onProgress: (status: String, progressFraction: Float?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureDirectoryLayout()
            val previousDistro = detectInstalledDistro()
            if (previousDistro != null && previousDistro != distro) {
                onProgress("Switching from ${previousDistro.displayName} to ${distro.displayName} (cleaning old system dirs)...", null)
                cleanSystemDirsPreservingUserData()
            }

            val archiveFile = File(tmpDir, "rootfs-bootstrap.tar.gz")
            if (archiveFile.exists()) archiveFile.delete()

            onProgress("Connecting to $tarGzUrl...", null)

            val client = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()

            val request = Request.Builder().url(tarGzUrl).build()
            var computedSha256 = ""

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code} downloading rootfs from $tarGzUrl")
                }
                val body = response.body ?: throw IllegalStateException("Empty response body")
                val totalBytes = body.contentLength()
                var downloaded = 0L
                val digest = MessageDigest.getInstance("SHA-256")

                body.byteStream().use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val fraction = if (totalBytes > 0) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else null
                            onProgress("Downloading ${distro.displayName} (${downloaded / 1024} KB)...", fraction)
                        }
                    }
                }
                if (totalBytes > 0 && archiveFile.length() != totalBytes) {
                    archiveFile.delete()
                    throw IllegalStateException("Incomplete download (${archiveFile.length()} / $totalBytes bytes). Retry bootstrap.")
                }
                computedSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            }

            onProgress("Checking GZIP framing and computing SHA-256 fingerprint...", null)
            verifyGzipHeader(archiveFile)

            onProgress("Extracting ${distro.displayName} rootfs...", null)
            val extractedCount = extractTarGzSafely(archiveFile, rootfsDir)
            archiveFile.delete()

            if (extractedCount < 10) {
                throw IllegalStateException("Archive extraction yielded too few entries ($extractedCount). Bootstrap aborted.")
            }

            configureDistroRepositories(distro, ubuntuMirror)
            distroMarkerFile.writeText(distro.id)
            onProgress("Installed ${distro.displayName} ($extractedCount entries, SHA-256 ${computedSha256.take(12)}).", 1f)
            "Installed ${distro.displayName} (SHA-256: ${computedSha256.take(16)}...)"
        }.onFailure {
            File(tmpDir, "rootfs-bootstrap.tar.gz").delete()
        }
    }

    private fun cleanSystemDirsPreservingUserData() {
        listOf("bin", "etc", "lib", "lib64", "sbin", "usr", "var").forEach { name ->
            File(rootfsDir, name).deleteRecursively()
        }
        ensureDirectoryLayout()
    }

    private fun verifyGzipHeader(file: File) {
        if (!file.exists() || file.length() < 128) {
            throw IllegalStateException("Downloaded file is empty or corrupt.")
        }
        FileInputStream(file).use { fis ->
            val b0 = fis.read()
            val b1 = fis.read()
            if (b0 != 0x1F || b1 != 0x8B) {
                throw IllegalStateException("Invalid GZIP archive header (received non-gzip content, possibly HTML error page).")
            }
        }
    }

    private fun extractTarGzSafely(tarGz: File, destDir: File): Int {
        val canonicalDest = destDir.canonicalPath
        var entryCount = 0
        GZIPInputStream(BufferedInputStream(FileInputStream(tarGz))).use { gzIn ->
            val header = ByteArray(512)
            while (true) {
                val read = readFully(gzIn, header)
                if (read < 512 || header.all { it == 0.toByte() }) break

                val rawName = extractAsciiString(header, 0, 100)
                val prefix = extractAsciiString(header, 345, 155)
                val fullName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                val sizeStr = extractAsciiString(header, 124, 12).trim()
                val size = if (sizeStr.isNotEmpty()) sizeStr.toLongOrNull(8) ?: 0L else 0L
                val typeFlag = header[156].toInt().toChar()
                val modeStr = extractAsciiString(header, 100, 8).trim()
                val mode = modeStr.toIntOrNull(8) ?: 0b111101101

                val cleanRelative = fullName.removePrefix("./").trimStart('/')
                if (cleanRelative.isNotEmpty()) {
                    entryCount++
                    val outFile = File(destDir, cleanRelative)
                    val canonicalTarget = outFile.canonicalPath
                    if (canonicalTarget != canonicalDest &&
                        !canonicalTarget.startsWith("$canonicalDest${File.separator}")
                    ) {
                        throw SecurityException("Blocked tar path traversal: $fullName")
                    }

                    when (typeFlag) {
                        '5' -> outFile.mkdirs()
                        '2' -> {
                            val linkTarget = extractAsciiString(header, 157, 100)
                            outFile.parentFile?.mkdirs()
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                                throw IllegalStateException("Symbolic links require Android 8.0 or later.")
                            }
                            java.nio.file.Files.deleteIfExists(outFile.toPath())
                            java.nio.file.Files.createSymbolicLink(
                                outFile.toPath(),
                                java.nio.file.Paths.get(linkTarget)
                            )
                        }
                        '0', '\u0000' -> {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                var remaining = size
                                val buf = ByteArray(8192)
                                while (remaining > 0) {
                                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                    val r = gzIn.read(buf, 0, toRead)
                                    if (r <= 0) break
                                    fos.write(buf, 0, r)
                                    remaining -= r
                                }
                            }
                            if ((mode and 0b001001001) != 0) {
                                outFile.setExecutable(true, false)
                            }
                        }
                        else -> skipBytes(gzIn, size)
                    }
                } else {
                    skipBytes(gzIn, size)
                }

                val remainder = (512 - (size % 512)) % 512
                if (remainder > 0) {
                    skipBytes(gzIn, remainder)
                }
            }
        }
        return entryCount
    }

    private fun readFully(stream: java.io.InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val r = stream.read(buf, offset, buf.size - offset)
            if (r < 0) return offset
            offset += r
        }
        return offset
    }

    private fun skipBytes(stream: java.io.InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0) {
            val r = stream.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
            if (r <= 0) break
            remaining -= r
        }
    }

    private fun extractAsciiString(buf: ByteArray, offset: Int, len: Int): String {
        val sb = StringBuilder()
        for (i in offset until (offset + len)) {
            val b = buf[i].toInt() and 0xFF
            if (b == 0) break
            sb.append(b.toChar())
        }
        return sb.toString()
    }
}
