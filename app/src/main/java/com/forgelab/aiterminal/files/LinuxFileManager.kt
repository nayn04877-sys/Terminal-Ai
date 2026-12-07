package com.forgelab.aiterminal.files

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.forgelab.aiterminal.data.model.FileEntry
import com.forgelab.aiterminal.terminal.LinuxUserspaceManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sandboxed Linux-style file manager scoped strictly to the ForgeLab PRoot userspace
 * (`/home/forgelab`, `/workspace`, etc.) plus user-granted Android Storage Access Framework (SAF) URIs.
 * Blocks path traversal outside allowed userspace roots.
 */
class LinuxFileManager(
    private val context: Context,
    private val userspaceManager: LinuxUserspaceManager
) {
    private val allowedRootCanonical: String
        get() = userspaceManager.rootfsDir.canonicalPath

    fun resolveInUserspace(virtualOrRelativePath: String): String {
        val cleaned = virtualOrRelativePath.trim()
        val candidate = when {
            cleaned.startsWith(allowedRootCanonical) -> File(cleaned)
            cleaned.startsWith("/") -> File(userspaceManager.rootfsDir, cleaned.trimStart('/'))
            else -> File(userspaceManager.homeDir, cleaned)
        }
        val canonical = candidate.canonicalPath
        if (!canonical.startsWith(allowedRootCanonical)) {
            throw SecurityException("Access denied outside Linux userspace: $virtualOrRelativePath")
        }
        return canonical
    }

    fun listDirectory(virtualPath: String): List<FileEntry> {
        userspaceManager.ensureDirectoryLayout()
        val dir = File(resolveInUserspace(virtualPath))
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map { f ->
                FileEntry(
                    name = f.name,
                    absolutePath = f.canonicalPath,
                    isDirectory = f.isDirectory,
                    sizeBytes = if (f.isFile) f.length() else 0L,
                    lastModifiedMs = f.lastModified(),
                    isReadable = f.canRead(),
                    isWritable = f.canWrite(),
                    isExecutable = f.canExecute()
                )
            } ?: emptyList()
    }

    fun readTextFile(path: String): String {
        val file = File(resolveInUserspace(path))
        if (!file.exists() || !file.isFile) throw IllegalArgumentException("File not found: $path")
        return file.readText()
    }

    fun writeTextFile(path: String, content: String) {
        val file = File(resolveInUserspace(path))
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    fun createDirectory(parentPath: String, folderName: String): File {
        val safeName = sanitizeName(folderName)
        val target = File(resolveInUserspace(parentPath), safeName)
        target.mkdirs()
        return target
    }

    fun createFile(parentPath: String, fileName: String): File {
        val safeName = sanitizeName(fileName)
        val target = File(resolveInUserspace(parentPath), safeName)
        target.parentFile?.mkdirs()
        if (!target.exists()) target.createNewFile()
        return target
    }

    fun rename(path: String, newName: String): File {
        val src = File(resolveInUserspace(path))
        val dst = File(src.parentFile, sanitizeName(newName))
        if (!dst.canonicalPath.startsWith(allowedRootCanonical)) {
            throw SecurityException("Invalid rename destination")
        }
        if (!src.renameTo(dst)) throw IllegalStateException("Failed to rename ${src.name}")
        return dst
    }

    fun copy(sourcePath: String, destDirPath: String): File {
        val src = File(resolveInUserspace(sourcePath))
        val dst = File(resolveInUserspace(destDirPath), src.name)
        if (src.isDirectory) {
            src.copyRecursively(dst, overwrite = true)
        } else {
            src.copyTo(dst, overwrite = true)
        }
        return dst
    }

    fun move(sourcePath: String, destDirPath: String): File {
        val copied = copy(sourcePath, destDirPath)
        delete(sourcePath)
        return copied
    }

    fun delete(path: String): Boolean {
        val target = File(resolveInUserspace(path))
        if (target.canonicalPath == allowedRootCanonical) {
            throw SecurityException("Cannot delete rootfs base directory")
        }
        return target.deleteRecursively()
    }

    fun zipPath(sourcePath: String, outputZipPath: String): File {
        val src = File(resolveInUserspace(sourcePath))
        val outZip = File(resolveInUserspace(outputZipPath))
        outZip.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
            val base = src.parentFile ?: src
            src.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val rel = file.relativeTo(base).invariantSeparatorsPath
                    zos.putNextEntry(ZipEntry(rel))
                    FileInputStream(file).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
        return outZip
    }

    fun unzipFile(zipPath: String, destDirPath: String) {
        val zipFile = File(resolveInUserspace(zipPath))
        val destDir = File(resolveInUserspace(destDirPath))
        val canonicalDest = destDir.canonicalPath
        destDir.mkdirs()

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val current = entry ?: continue
                val target = File(destDir, current.name)
                if (!target.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked Zip Slip entry: ${current.name}")
                }
                if (current.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos -> zis.copyTo(fos) }
                }
                zis.closeEntry()
            }
        }
    }

    fun importFromUri(uri: Uri, destDirPath: String, fileName: String): File {
        val dest = File(resolveInUserspace(destDirPath), sanitizeName(fileName))
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read selected SAF document URI")
        return dest
    }

    fun exportToUri(sourcePath: String, destUri: Uri) {
        val src = File(resolveInUserspace(sourcePath))
        context.contentResolver.openOutputStream(destUri)?.use { output ->
            FileInputStream(src).use { input -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to write to SAF destination URI")
    }

    fun listSafTree(treeUri: Uri): List<String> {
        val doc = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return doc.listFiles().mapNotNull { it.name }
    }

    fun summarizeDirectoryForAi(virtualPath: String, maxFiles: Int = 40): String {
        val dir = File(resolveInUserspace(virtualPath))
        if (!dir.exists()) return "Directory does not exist: $virtualPath"
        val items = dir.walkTopDown().take(maxFiles).map { f ->
            val rel = f.relativeTo(dir).invariantSeparatorsPath.ifEmpty { "." }
            if (f.isDirectory) "$rel/" else "$rel (${f.length()} bytes)"
        }.toList()
        return items.joinToString("\n")
    }

    private fun sanitizeName(name: String): String {
        val clean = name.trim().replace("/", "_").replace("..", "_")
        require(clean.isNotEmpty()) { "Filename cannot be empty" }
        return clean
    }
}
