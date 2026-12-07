package com.forgelab.aiterminal.data.repository

import android.content.Context
import com.forgelab.aiterminal.data.model.AiProviderConfig
import com.forgelab.aiterminal.data.model.AiRequestLog
import com.forgelab.aiterminal.data.model.ProviderType
import com.forgelab.aiterminal.data.model.SshProfile
import com.forgelab.aiterminal.data.model.TerminalSettings
import com.forgelab.aiterminal.security.EncryptedSecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("forgelab_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<TerminalSettings> = _settings.asStateFlow()

    private fun loadSettings(): TerminalSettings {
        val raw = prefs.getString("terminal_settings_json", null) ?: return TerminalSettings()
        val parsed = runCatching { json.decodeFromString<TerminalSettings>(raw) }.getOrDefault(TerminalSettings())
        return if (parsed.rootfsDownloadUrl.contains("ubuntu-base-24.04.1-base-")) {
            parsed.copy(rootfsDownloadUrl = "auto:ubuntu-24.04")
        } else {
            parsed
        }
    }

    fun update(transform: (TerminalSettings) -> TerminalSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit().putString("terminal_settings_json", json.encodeToString(updated)).apply()
    }
}

class AiProviderRepository(
    context: Context,
    private val secretStore: EncryptedSecretStore
) {
    private val prefs = context.getSharedPreferences("forgelab_ai_providers", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _providers = MutableStateFlow(loadProviders())
    val providers: StateFlow<List<AiProviderConfig>> = _providers.asStateFlow()

    private val _requestLogs = MutableStateFlow(loadLogs())
    val requestLogs: StateFlow<List<AiRequestLog>> = _requestLogs.asStateFlow()

    private val _sshProfiles = MutableStateFlow(loadSshProfiles())
    val sshProfiles: StateFlow<List<SshProfile>> = _sshProfiles.asStateFlow()

    private fun loadProviders(): List<AiProviderConfig> {
        val raw = prefs.getString("providers_json", null)
        if (raw != null) {
            runCatching { json.decodeFromString<List<AiProviderConfig>>(raw) }
                .getOrNull()
                ?.let { return it }
        }
        // Provide unauthenticated starter templates (no hardcoded keys; user supplies API key)
        return listOf(
            AiProviderConfig(
                id = "template-gemini",
                name = "Google Gemini",
                type = ProviderType.GOOGLE_GEMINI,
                baseUrl = ProviderType.GOOGLE_GEMINI.defaultBaseUrl,
                endpoint = ProviderType.GOOGLE_GEMINI.defaultEndpoint,
                modelId = "gemini-2.5-flash",
                availableModels = listOf("gemini-2.5-flash", "gemini-2.5-pro"),
                isDefault = true,
                isEnabled = true
            ),
            AiProviderConfig(
                id = "template-openai",
                name = "OpenAI",
                type = ProviderType.OPENAI_COMPATIBLE,
                baseUrl = ProviderType.OPENAI_COMPATIBLE.defaultBaseUrl,
                endpoint = ProviderType.OPENAI_COMPATIBLE.defaultEndpoint,
                modelId = "gpt-4o-mini",
                availableModels = listOf("gpt-4o-mini", "gpt-4o", "o3-mini"),
                isDefault = false,
                isEnabled = true
            )
        )
    }

    fun saveProvider(config: AiProviderConfig, apiKey: String?) {
        val existing = _providers.value.toMutableList()
        val normalized = if (config.isDefault) {
            existing.replaceAll { it.copy(isDefault = false) }
            config
        } else {
            config
        }
        val index = existing.indexOfFirst { it.id == normalized.id }
        if (index >= 0) {
            existing[index] = normalized
        } else {
            existing.add(normalized)
        }
        if (existing.none { it.isDefault } && existing.isNotEmpty()) {
            existing[0] = existing[0].copy(isDefault = true)
        }
        if (apiKey != null) {
            secretStore.putApiKey(normalized.id, apiKey.trim())
        }
        persistProviders(existing)
    }

    fun deleteProvider(providerId: String) {
        secretStore.deleteApiKey(providerId)
        val remaining = _providers.value.filterNot { it.id == providerId }.toMutableList()
        if (remaining.none { it.isDefault } && remaining.isNotEmpty()) {
            remaining[0] = remaining[0].copy(isDefault = true)
        }
        persistProviders(remaining)
    }

    fun setDefaultProvider(providerId: String, modelId: String? = null) {
        val updated = _providers.value.map { p ->
            if (p.id == providerId) {
                p.copy(isDefault = true, modelId = modelId ?: p.modelId, isEnabled = true)
            } else {
                p.copy(isDefault = false)
            }
        }
        persistProviders(updated)
    }

    fun getDefaultProvider(): AiProviderConfig? {
        return _providers.value.firstOrNull { it.isDefault && it.isEnabled }
            ?: _providers.value.firstOrNull { it.isEnabled }
    }

    fun getApiKey(providerId: String): String = secretStore.getApiKey(providerId)

    fun appendLog(entry: AiRequestLog) {
        val updated = (listOf(entry) + _requestLogs.value).take(100)
        _requestLogs.value = updated
        prefs.edit().putString("request_logs_json", json.encodeToString(updated)).apply()
    }

    fun saveSshProfile(profile: SshProfile, secret: String?) {
        val list = _sshProfiles.value.toMutableList()
        val idx = list.indexOfFirst { it.id == profile.id }
        if (idx >= 0) list[idx] = profile else list.add(profile)
        if (secret != null) secretStore.putSshSecret(profile.id, secret)
        _sshProfiles.value = list
        prefs.edit().putString("ssh_profiles_json", json.encodeToString(list)).apply()
    }

    fun deleteSshProfile(profileId: String) {
        secretStore.deleteSshSecret(profileId)
        val list = _sshProfiles.value.filterNot { it.id == profileId }
        _sshProfiles.value = list
        prefs.edit().putString("ssh_profiles_json", json.encodeToString(list)).apply()
    }

    fun getSshSecret(profileId: String): String = secretStore.getSshSecret(profileId)

    private fun persistProviders(list: List<AiProviderConfig>) {
        _providers.value = list
        prefs.edit().putString("providers_json", json.encodeToString(list)).apply()
    }

    private fun loadLogs(): List<AiRequestLog> {
        val raw = prefs.getString("request_logs_json", null) ?: return emptyList()
        return runCatching { json.decodeToStringIfValid<List<AiRequestLog>>(raw) }.getOrDefault(emptyList())
    }

    private fun loadSshProfiles(): List<SshProfile> {
        val raw = prefs.getString("ssh_profiles_json", null) ?: return emptyList()
        return runCatching { json.decodeToStringIfValid<List<SshProfile>>(raw) }.getOrDefault(emptyList())
    }

    private inline fun <reified T> Json.decodeToStringIfValid(raw: String): T = decodeFromString(raw)
}
