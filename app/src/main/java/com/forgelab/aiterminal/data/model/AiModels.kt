package com.forgelab.aiterminal.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ProviderType(val displayName: String, val defaultBaseUrl: String, val defaultEndpoint: String) {
    OPENAI_COMPATIBLE("OpenAI-Compatible", "https://api.openai.com/v1", "/chat/completions"),
    GOOGLE_GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "/models/{model}:generateContent"),
    ANTHROPIC("Anthropic Claude", "https://api.anthropic.com/v1", "/messages"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "/chat/completions"),
    MONGODB_AI("MongoDB AI", "https://ai.mongodb.com/v1", "/chat/completions"),
    CUSTOM_HTTP("Custom HTTP API", "https://localhost:8080/v1", "/chat/completions")
}

@Serializable
data class AiProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: ProviderType,
    val baseUrl: String,
    val endpoint: String,
    val modelId: String,
    val availableModels: List<String> = listOf(modelId),
    val customHeaders: Map<String, String> = emptyMap(),
    val temperature: Double = 0.2,
    val maxOutputTokens: Int = 2048,
    val timeoutSeconds: Int = 60,
    val streamingSupported: Boolean = true,
    val isDefault: Boolean = false,
    val isEnabled: Boolean = true
)

@Serializable
data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0
)

@Serializable
data class AiRequestLog(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val providerName: String,
    val modelId: String,
    val httpStatus: Int,
    val latencyMs: Long,
    val success: Boolean,
    val tokenUsage: TokenUsage? = null,
    val errorSummary: String? = null
)

data class AiCompletionResult(
    val content: String,
    val httpStatus: Int,
    val latencyMs: Long,
    val tokenUsage: TokenUsage? = null,
    val modelUsed: String
)

@Serializable
enum class LinuxDistro(val id: String, val displayName: String, val pkgTool: String) {
    ALPINE("alpine", "Alpine Linux 3.25", "apk"),
    UBUNTU("ubuntu", "Ubuntu 24.04 Base", "apt")
}

@Serializable
enum class CursorStyle { BLOCK, UNDERLINE, BAR }

@Serializable
enum class TerminalThemeId(
    val displayName: String,
    val bgHex: Long,
    val fgHex: Long,
    val accentHex: Long,
    val secondaryHex: Long
) {
    FORGELAB_MIDNIGHT("Midnight Neon", 0xFF070B19, 0xFFE6EDF7, 0xFF00E5FF, 0xFF9D4EDD),
    OBSIDIAN_CYAN("Obsidian Cyan", 0xFF03050B, 0xFFE2E8F0, 0xFF22D3EE, 0xFF818CF8),
    DEEP_VIOLET("Deep Violet", 0xFF0B0816, 0xFFF3E8FF, 0xFFA855F7, 0xFF00E5FF)
}

@Serializable
data class TerminalSettings(
    val defaultShell: String = "/bin/sh",
    val fontSizeSp: Float = 13f,
    val cursorStyle: CursorStyle = CursorStyle.BLOCK,
    val theme: TerminalThemeId = TerminalThemeId.FORGELAB_MIDNIGHT,
    val defaultWorkingDir: String = "/home/forgelab",
    val environmentVariables: Map<String, String> = mapOf("EDITOR" to "nano"),
    val startupCommands: List<String> = emptyList(),
    val selectedDistro: LinuxDistro = LinuxDistro.ALPINE,
    val packageRepoMirror: String = "http://ports.ubuntu.com/ubuntu-ports",
    val rootfsDownloadUrl: String = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/alpine-minirootfs-3.25.0-aarch64.tar.gz",
    val aiRequestTimeoutSeconds: Int = 60,
    val safStorageUri: String? = null
)

@Serializable
data class SshProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val usePrivateKey: Boolean = false,
    val timeoutSeconds: Int = 15
)

data class VpsLatencyStats(
    val currentMs: Long?,
    val avgMs: Long?,
    val minMs: Long?,
    val maxMs: Long?,
    val packetLossPercent: Int,
    val probesSucceeded: Int,
    val probesTotal: Int,
    val lastCheckedMs: Long,
    val errorDetail: String? = null
)

data class VpsSystemStatus(
    val connected: Boolean,
    val connectionStateLabel: String,
    val serverHostname: String = "-",
    val serverOs: String = "-",
    val cpuInfo: String = "-",
    val ramInfo: String = "-",
    val diskUsage: String = "-",
    val uptime: String = "-",
    val networkStatus: String = "Unknown",
    val latency: VpsLatencyStats? = null,
    val errorMessage: String? = null
)

data class FileEntry(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val isExecutable: Boolean
)
