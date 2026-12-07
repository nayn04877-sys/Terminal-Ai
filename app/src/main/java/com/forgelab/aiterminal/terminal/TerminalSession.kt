package com.forgelab.aiterminal.terminal

import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Represents a live PTY-backed shell session running inside PRoot (or Android /system/bin/sh fallback
 * before rootfs bootstrap). Never simulates command outputs; all stdout/stderr bytes come directly
 * from the OS pseudoterminal master file descriptor.
 */
class TerminalSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    private val userspaceManager: LinuxUserspaceManager,
    private val preferredShell: String = "/bin/bash",
    private val defaultWorkingDir: String = "/home/forgelab",
    private val extraEnv: Map<String, String> = emptyMap(),
    private val startupCommands: List<String> = emptyList()
) {
    data class SessionSnapshot(
        val id: String,
        val title: String,
        val isRunning: Boolean,
        val isProotMode: Boolean,
        val pid: Int,
        val exitCode: Int?,
        val lines: List<String>,
        val rows: Int,
        val cols: Int,
        val diagnosticNotice: String? = null,
        val currentInputLine: String = ""
    )

    private val inputLineBuffer = StringBuilder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val emulator = TerminalEmulator(initialRows = 28, initialCols = 80)

    private var processHandle: NativePtyBridge.PtyProcessHandle? = null
    private var outputStream: FileOutputStream? = null
    @Volatile
    private var inputWriteChannel: Channel<ByteArray>? = null
    private var writerJob: Job? = null
    private var readerJob: Job? = null
    private var waitJob: Job? = null

    private val commandHistory = mutableListOf<String>()
    private var historyCursor = -1

    private val _snapshot = MutableStateFlow(
        SessionSnapshot(
            id = id,
            title = title,
            isRunning = false,
            isProotMode = false,
            pid = -1,
            exitCode = null,
            lines = emptyList(),
            rows = 28,
            cols = 80
        )
    )
    val snapshot: StateFlow<SessionSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun start() {
        if (processHandle != null) return

        val launch = userspaceManager.buildShellLaunchCommand(
            preferredShell = preferredShell,
            defaultWorkingDir = defaultWorkingDir,
            extraEnv = extraEnv
        )

        if (launch.diagnosticNotice != null) {
            emulator.appendOutput("[ForgeLab] ${launch.diagnosticNotice}\r\n")
        }

        try {
            val handle = NativePtyBridge.spawnPtyProcess(
                command = launch.executable,
                cwd = launch.cwd,
                argv = launch.argv,
                envp = launch.envp,
                rows = emulator.rows,
                cols = emulator.cols
            )
            processHandle = handle
            val stream = FileOutputStream(handle.ptmDescriptor.fileDescriptor)
            outputStream = stream
            startWriterLoop(stream)

            _snapshot.value = _snapshot.value.copy(
                isRunning = true,
                isProotMode = launch.isProotMode,
                pid = handle.pid,
                exitCode = null,
                diagnosticNotice = launch.diagnosticNotice,
                lines = emulator.getTranscriptLines()
            )

            startReaderLoop(handle.ptmDescriptor)
            startExitWatcher(handle.pid)

            if (startupCommands.isNotEmpty()) {
                startupCommands.forEach { cmd ->
                    if (cmd.isNotBlank()) writeLine(cmd)
                }
            }
        } catch (t: Throwable) {
            emulator.appendOutput("[ForgeLab PTY Error] ${t.message ?: t::class.java.simpleName}\r\n")
            _snapshot.value = _snapshot.value.copy(
                isRunning = false,
                exitCode = 127,
                lines = emulator.getTranscriptLines()
            )
        }
    }

    private fun startReaderLoop(ptm: ParcelFileDescriptor) {
        readerJob?.cancel()
        readerJob = scope.launch {
            val input = FileInputStream(ptm.fileDescriptor)
            val buffer = ByteArray(8192)
            try {
                while (isActive) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val text = String(buffer, 0, read, StandardCharsets.UTF_8)
                    emulator.appendOutput(text)
                    _snapshot.value = _snapshot.value.copy(
                        lines = emulator.getTranscriptLines()
                    )
                }
            } catch (_: Throwable) {
                // Stream closed on process termination
            }
        }
    }

    private fun startExitWatcher(pid: Int) {
        waitJob?.cancel()
        waitJob = scope.launch {
            val exitCode = NativePtyBridge.waitFor(pid)
            emulator.appendOutput("\r\n[Process exited with code $exitCode]\r\n")
            _snapshot.value = _snapshot.value.copy(
                isRunning = false,
                exitCode = exitCode,
                lines = emulator.getTranscriptLines()
            )
            cleanupDescriptor()
        }
    }

    fun writeRaw(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val result = inputWriteChannel?.trySend(bytes.copyOf())
        if (result == null || result.isFailure) {
            Log.e(
                LOG_TAG,
                "Could not queue terminal input",
                result?.exceptionOrNull() ?: IllegalStateException("PTY input writer is unavailable")
            )
        }
    }

    private fun startWriterLoop(stream: FileOutputStream) {
        val channel = Channel<ByteArray>(Channel.UNLIMITED)
        inputWriteChannel = channel
        writerJob = scope.launch(Dispatchers.IO) {
            for (bytes in channel) {
                try {
                    stream.write(bytes)
                    stream.flush()
                } catch (e: IOException) {
                    Log.e(LOG_TAG, "Failed to write terminal input to the PTY", e)
                    channel.close(e)
                    break
                }
            }
        }
    }

    fun writeText(text: String) {
        for (ch in text) {
            if (ch == '\r' || ch == '\n') {
                inputLineBuffer.clear()
            } else if (ch == '\u0003' || ch == '\u0015') {
                inputLineBuffer.clear()
            } else if (ch >= ' ') {
                inputLineBuffer.append(ch)
            }
        }
        _snapshot.value = _snapshot.value.copy(currentInputLine = inputLineBuffer.toString())
        writeRaw(text.toByteArray(StandardCharsets.UTF_8))
    }

    fun sendBackspace() {
        if (inputLineBuffer.isNotEmpty()) {
            inputLineBuffer.deleteCharAt(inputLineBuffer.length - 1)
            _snapshot.value = _snapshot.value.copy(currentInputLine = inputLineBuffer.toString())
        }
        writeRaw(byteArrayOf(0x7F))
    }

    fun consumeBufferedInputLine(): String {
        val line = inputLineBuffer.toString()
        inputLineBuffer.clear()
        _snapshot.value = _snapshot.value.copy(currentInputLine = "")
        return line
    }

    fun writeLine(command: String) {
        if (command.isNotBlank()) {
            if (commandHistory.lastOrNull() != command) {
                commandHistory += command
            }
            historyCursor = commandHistory.size
        }
        inputLineBuffer.clear()
        _snapshot.value = _snapshot.value.copy(currentInputLine = "")
        writeRaw((command + "\n").toByteArray(StandardCharsets.UTF_8))
    }

    fun getPreviousHistoryCommand(): String? {
        if (commandHistory.isEmpty()) return null
        historyCursor = (historyCursor - 1).coerceAtLeast(0)
        return commandHistory.getOrNull(historyCursor)
    }

    fun getNextHistoryCommand(): String? {
        if (commandHistory.isEmpty()) return null
        historyCursor = (historyCursor + 1).coerceAtMost(commandHistory.size)
        return if (historyCursor == commandHistory.size) "" else commandHistory.getOrNull(historyCursor)
    }

    fun sendControlKey(char: Char) {
        val upper = char.uppercaseChar()
        if (upper in 'A'..'Z') {
            val code = (upper.code - 'A'.code + 1).toByte()
            writeRaw(byteArrayOf(code))
        }
    }

    fun sendCtrlC() {
        writeRaw(byteArrayOf(0x03))
        val pid = processHandle?.pid ?: -1
        if (pid > 0) {
            scope.launch { NativePtyBridge.sendSignal(pid, NativePtyBridge.SIGINT) }
        }
    }

    fun sendCtrlD() {
        writeRaw(byteArrayOf(0x04))
    }

    fun sendCtrlZ() {
        writeRaw(byteArrayOf(0x1A))
        val pid = processHandle?.pid ?: -1
        if (pid > 0) {
            scope.launch { NativePtyBridge.sendSignal(pid, NativePtyBridge.SIGTSTP) }
        }
    }

    fun resize(rows: Int, cols: Int) {
        emulator.resize(rows, cols)
        val fd = processHandle?.ptmDescriptor?.fd ?: -1
        if (fd >= 0) {
            NativePtyBridge.setPtyWindowSize(fd, emulator.rows, emulator.cols)
        }
        _snapshot.value = _snapshot.value.copy(
            rows = emulator.rows,
            cols = emulator.cols,
            lines = emulator.getTranscriptLines()
        )
    }

    fun clearScreen() {
        emulator.clearAll()
        writeText("clear\n")
        _snapshot.value = _snapshot.value.copy(lines = emulator.getTranscriptLines())
    }

    fun resetTerminal() {
        terminate()
        emulator.clearAll()
        start()
    }

    fun searchOutput(query: String): List<Int> = emulator.searchTranscript(query)

    fun appendLocalDiagnostic(message: String) {
        emulator.appendOutput(message + "\r\n")
        _snapshot.value = _snapshot.value.copy(lines = emulator.getTranscriptLines())
    }

    @Synchronized
    fun terminate() {
        val pid = processHandle?.pid ?: -1
        if (pid > 0) {
            NativePtyBridge.sendSignal(pid, NativePtyBridge.SIGTERM)
        }
        readerJob?.cancel()
        waitJob?.cancel()
        cleanupDescriptor()
        _snapshot.value = _snapshot.value.copy(isRunning = false)
    }

    fun dispose() {
        terminate()
        scope.cancel()
    }

    private fun cleanupDescriptor() {
        inputWriteChannel?.close()
        inputWriteChannel = null
        writerJob?.cancel()
        writerJob = null
        runCatching { outputStream?.close() }
        runCatching { processHandle?.ptmDescriptor?.close() }
        outputStream = null
        processHandle = null
    }

    companion object {
        private const val LOG_TAG = "ForgeLabTerminal"
    }
}
