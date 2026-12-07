package com.forgelab.aiterminal.ai

import com.forgelab.aiterminal.data.model.AiCompletionResult
import com.forgelab.aiterminal.data.repository.AiProviderRepository
import com.forgelab.aiterminal.files.LinuxFileManager
import java.io.File

/**
 * Provides terminal `ai <command>` handling and integrated AI coding workflows.
 * All suggested shell commands are returned for explicit user review and confirmation;
 * commands are never executed automatically.
 */
class AiCodingService(
    private val router: AiProviderRouter,
    private val providerRepository: AiProviderRepository,
    private val fileManager: LinuxFileManager
) {

    data class AiTerminalResponse(
        val explanationMarkdown: String,
        val suggestedCommand: String? = null,
        val isDestructive: Boolean = false
    )

    suspend fun handleTerminalAiCommand(rawInput: String): AiTerminalResponse {
        val trimmed = rawInput.trim()
        val parts = trimmed.split(Regex("\\s+"), limit = 3)
        val sub = parts.getOrNull(1)?.lowercase() ?: "help"
        val arg = parts.getOrNull(2).orEmpty()

        return when (sub) {
            "help" -> AiTerminalResponse(
                explanationMarkdown = """
                    ForgeLab AI Terminal Commands:
                    - ai explain <command>   : Explain command, flags, output, and side effects
                    - ai command <request>   : Generate a shell command (requires confirmation before running)
                    - ai debug <error/file>  : Diagnose errors or inspect a file
                    - ai fix <file/issue>    : Propose a fix for code or command issues
                    - ai code <prompt>       : Generate code for Python, C, C++, Java, JS, HTML, CSS, JSON, Bash
                    - ai analyze [dir]       : Analyze current workspace directory structure
                    - ai chat <prompt>       : General technical assistant chat
                    - ai models              : List configured providers & models
                    - ai model <modelId>     : Switch default model on active provider
                    - ai status              : Show active AI provider status
                """.trimIndent()
            )

            "status" -> {
                val active = providerRepository.getDefaultProvider()
                if (active == null) {
                    AiTerminalResponse("No enabled AI provider configured. Open AI Models tab to configure one.")
                } else {
                    val hasKey = providerRepository.getApiKey(active.id).isNotBlank()
                    AiTerminalResponse(
                        "Active Provider: ${active.name} (${active.type.displayName})\n" +
                            "Model: ${active.modelId}\n" +
                            "Endpoint: ${active.baseUrl}${active.endpoint}\n" +
                            "API Key Configured: $hasKey"
                    )
                }
            }

            "models" -> {
                val list = providerRepository.providers.value
                val lines = list.joinToString("\n") { p ->
                    val marker = if (p.isDefault) "*" else "-"
                    "$marker ${p.name} [${p.type.displayName}] -> ${p.modelId} (models: ${p.availableModels.joinToString(", ")})"
                }
                AiTerminalResponse(lines.ifBlank { "No providers configured." })
            }

            "model" -> {
                if (arg.isBlank()) {
                    AiTerminalResponse("Usage: ai model <model-id>")
                } else {
                    val active = providerRepository.getDefaultProvider()
                        ?: return AiTerminalResponse("No active provider found.")
                    val updatedModels = (active.availableModels + arg).distinct()
                    providerRepository.saveProvider(
                        active.copy(modelId = arg, availableModels = updatedModels),
                        null
                    )
                    AiTerminalResponse("Switched '${active.name}' default model to '$arg'.")
                }
            }

            "explain" -> {
                val system = "You are ForgeLab AI inside an Android PRoot Linux terminal. Explain the given shell command clearly with: 1) What it does, 2) What each argument means, 3) Expected output, 4) Potential side effects."
                queryActiveProvider(system, arg.ifBlank { "ls -la" })
            }

            "command" -> {
                val system = "You are a Linux shell assistant. Given the user's request, provide a concise explanation AND put a single recommended bash command inside a ```bash code block. Warn explicitly if the command modifies or deletes files."
                val resp = queryActiveProvider(system, arg)
                val cmd = extractFirstShellBlock(resp.explanationMarkdown)
                resp.copy(
                    suggestedCommand = cmd,
                    isDestructive = cmd != null && isPotentiallyDestructive(cmd)
                )
            }

            "analyze" -> {
                val targetPath = arg.ifBlank { "/workspace" }
                val summary = fileManager.summarizeDirectoryForAi(targetPath, maxFiles = 40)
                val system = "Analyze this Linux project directory structure, identify language/frameworks, potential setup gaps, and recommended next commands."
                queryActiveProvider(system, summary)
            }

            "debug", "fix", "code", "chat" -> {
                val maybeFile = arg.split(Regex("\\s+")).firstOrNull()?.let { token ->
                    val f = File(fileManager.resolveInUserspace(token))
                    if (f.exists() && f.isFile && f.length() < 64_000) {
                        "\n\n[File: ${f.name}]\n```\n${f.readText()}\n```"
                    } else ""
                }.orEmpty()

                val system = "You are ForgeLab AI Coding Assistant inside an Android PRoot Linux workspace supporting Python, C, C++, Java, JavaScript, HTML, CSS, JSON, and Bash. Provide accurate, runnable solutions."
                val resp = queryActiveProvider(system, "$sub: $arg$maybeFile")
                val cmd = extractFirstShellBlock(resp.explanationMarkdown)
                resp.copy(
                    suggestedCommand = cmd,
                    isDestructive = cmd != null && isPotentiallyDestructive(cmd)
                )
            }

            else -> {
                val system = "You are ForgeLab AI Terminal Assistant. Interpret this request, explain clearly, and if a shell command is appropriate, place it inside a ```bash block for user review."
                val resp = queryActiveProvider(system, trimmed.removePrefix("ai").trim())
                val cmd = extractFirstShellBlock(resp.explanationMarkdown)
                resp.copy(
                    suggestedCommand = cmd,
                    isDestructive = cmd != null && isPotentiallyDestructive(cmd)
                )
            }
        }
    }

    suspend fun runCodingTask(
        taskPrompt: String,
        language: String,
        selectedCode: String?,
        projectDirPath: String?,
        onStreamDelta: ((String) -> Unit)? = null
    ): Result<AiCompletionResult> {
        val active = providerRepository.getDefaultProvider()
            ?: return Result.failure(IllegalStateException("No enabled AI provider configured."))

        val contextParts = mutableListOf<String>()
        if (!selectedCode.isNullOrBlank()) {
            contextParts += "Active $language source:\n```$language\n$selectedCode\n```"
        }
        if (!projectDirPath.isNullOrBlank()) {
            contextParts += "Project tree:\n${fileManager.summarizeDirectoryForAi(projectDirPath, maxFiles = 30)}"
        }

        val userContent = buildString {
            append(taskPrompt)
            if (contextParts.isNotEmpty()) {
                append("\n\n")
                append(contextParts.joinToString("\n\n"))
            }
        }

        val system = "You are ForgeLab AI Coding Assistant. Produce clean, complete, production-ready $language code, tests, README.md, or requirements.txt as requested."
        return router.completeWithProvider(
            config = active,
            messages = listOf(ChatTurn("system", system), ChatTurn("user", userContent)),
            onStreamDelta = onStreamDelta
        )
    }

    private suspend fun queryActiveProvider(system: String, prompt: String): AiTerminalResponse {
        val active = providerRepository.getDefaultProvider()
            ?: return AiTerminalResponse("No active AI provider configured. Open AI Models tab to add your API key.")

        val result = router.completeWithProvider(
            config = active,
            messages = listOf(ChatTurn("system", system), ChatTurn("user", prompt))
        )

        return result.fold(
            onSuccess = { AiTerminalResponse(it.content) },
            onFailure = { AiTerminalResponse("[AI Error] ${it.message ?: "Request failed"}") }
        )
    }

    companion object {
        private val SHELL_BLOCK_REGEX = Regex("```(?:bash|sh|shell)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

        fun extractFirstShellBlock(markdown: String): String? {
            val match = SHELL_BLOCK_REGEX.find(markdown) ?: return null
            return match.groupValues[1].trim().takeIf { it.isNotBlank() }
        }

        fun isPotentiallyDestructive(command: String): Boolean {
            val lower = command.lowercase()
            val dangerousTokens = listOf(
                "rm ", "rm\t", "rmdir", "mkfs", "dd ", "chmod -r", "chown -r",
                ":(){", "mv /", "> /", "apt remove", "apt purge", "dpkg --purge"
            )
            return dangerousTokens.any { lower.contains(it) }
        }
    }
}
