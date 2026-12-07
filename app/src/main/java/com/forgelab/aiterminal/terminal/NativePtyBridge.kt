package com.forgelab.aiterminal.terminal

import android.os.ParcelFileDescriptor

/**
 * JNI bridge to libforgelab_pty.so for real POSIX PTY allocation, process spawning,
 * window resizing (TIOCSWINSZ), waitpid exit codes, and signal delivery (SIGINT/SIGTERM/SIGTSTP).
 */
object NativePtyBridge {
    init {
        System.loadLibrary("forgelab_pty")
    }

    data class PtyProcessHandle(
        val pid: Int,
        val ptmDescriptor: ParcelFileDescriptor
    )

    @Throws(java.io.IOException::class)
    fun spawnPtyProcess(
        command: String,
        cwd: String,
        argv: Array<String>,
        envp: Array<String>,
        rows: Int,
        cols: Int
    ): PtyProcessHandle {
        val pair = createSubprocess(command, cwd, argv, envp, rows, cols)
            ?: throw java.io.IOException("Native PTY subprocess allocation returned null")
        val pid = pair[0]
        val fd = pair[1]
        return PtyProcessHandle(
            pid = pid,
            ptmDescriptor = ParcelFileDescriptor.adoptFd(fd)
        )
    }

    external fun createSubprocess(
        cmd: String,
        cwd: String,
        argv: Array<String>,
        envp: Array<String>,
        rows: Int,
        cols: Int
    ): IntArray?

    external fun setPtyWindowSize(fd: Int, rows: Int, cols: Int): Int

    external fun waitFor(pid: Int): Int

    external fun sendSignal(pid: Int, signalNumber: Int): Int

    const val SIGINT = 2
    const val SIGKILL = 9
    const val SIGTERM = 15
    const val SIGCONT = 18
    const val SIGTSTP = 20
}
