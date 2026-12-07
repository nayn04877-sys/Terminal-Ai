package com.forgelab.aiterminal.terminal

import android.content.Context
import android.content.Intent
import android.os.Build
import com.forgelab.aiterminal.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates multiple interactive terminal sessions and manages foreground service lifecycle
 * on Android 8.0+ (API 26+) so long-running builds/scripts remain alive while the user switches tabs
 * or briefly backgrounds the app.
 */
class TerminalSessionManager(
    private val context: Context,
    private val userspaceManager: LinuxUserspaceManager,
    private val settingsRepository: SettingsRepository
) {
    private val _sessions = MutableStateFlow<List<TerminalSession>>(emptyList())
    val sessions: StateFlow<List<TerminalSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private var sessionCounter = 0

    fun ensureDefaultSession(): TerminalSession {
        val current = _sessions.value
        if (current.isNotEmpty()) {
            val active = current.firstOrNull { it.id == _activeSessionId.value } ?: current.first()
            _activeSessionId.value = active.id
            return active
        }
        return createSession()
    }

    fun createSession(customTitle: String? = null): TerminalSession {
        sessionCounter += 1
        val settings = settingsRepository.settings.value
        val session = TerminalSession(
            title = customTitle ?: "Session $sessionCounter",
            userspaceManager = userspaceManager,
            preferredShell = settings.defaultShell,
            defaultWorkingDir = settings.defaultWorkingDir,
            extraEnv = settings.environmentVariables,
            startupCommands = settings.startupCommands
        )
        _sessions.value = _sessions.value + session
        _activeSessionId.value = session.id
        session.start()
        syncForegroundService()
        return session
    }

    fun selectSession(sessionId: String) {
        if (_sessions.value.any { it.id == sessionId }) {
            _activeSessionId.value = sessionId
        }
    }

    fun closeSession(sessionId: String) {
        val target = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        target.dispose()
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = remaining
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = remaining.lastOrNull()?.id
        }
        if (remaining.isEmpty()) {
            stopForegroundService()
        }
    }

    fun activeSession(): TerminalSession? {
        val id = _activeSessionId.value
        return _sessions.value.firstOrNull { it.id == id } ?: _sessions.value.firstOrNull()
    }

    fun runInActiveTerminal(command: String) {
        val session = ensureDefaultSession()
        session.writeLine(command)
    }

    fun closeAllSessions() {
        _sessions.value.forEach { it.dispose() }
        _sessions.value = emptyList()
        _activeSessionId.value = null
        stopForegroundService()
    }

    private fun syncForegroundService() {
        runCatching {
            val intent = Intent(context, TerminalForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun stopForegroundService() {
        runCatching {
            context.stopService(Intent(context, TerminalForegroundService::class.java))
        }
    }
}
