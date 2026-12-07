package com.forgelab.aiterminal

import android.app.Application
import com.forgelab.aiterminal.ai.AiCodingService
import com.forgelab.aiterminal.ai.AiProviderRouter
import com.forgelab.aiterminal.data.repository.AiProviderRepository
import com.forgelab.aiterminal.data.repository.SettingsRepository
import com.forgelab.aiterminal.files.LinuxFileManager
import com.forgelab.aiterminal.packages.PackageManagerService
import com.forgelab.aiterminal.security.EncryptedSecretStore
import com.forgelab.aiterminal.ssh.SshClientManager
import com.forgelab.aiterminal.terminal.LinuxUserspaceManager
import com.forgelab.aiterminal.terminal.TerminalSessionManager

class ForgeLabApp : Application() {
    lateinit var secretStore: EncryptedSecretStore
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var providerRepository: AiProviderRepository
        private set
    lateinit var userspaceManager: LinuxUserspaceManager
        private set
    lateinit var fileManager: LinuxFileManager
        private set
    lateinit var sessionManager: TerminalSessionManager
        private set
    lateinit var aiRouter: AiProviderRouter
        private set
    lateinit var aiCodingService: AiCodingService
        private set
    lateinit var packageManagerService: PackageManagerService
        private set
    lateinit var sshClientManager: SshClientManager
        private set

    override fun onCreate() {
        super.onCreate()
        secretStore = EncryptedSecretStore(this)
        settingsRepository = SettingsRepository(this)
        providerRepository = AiProviderRepository(this, secretStore)
        userspaceManager = LinuxUserspaceManager(this)
        userspaceManager.ensureDirectoryLayout()
        fileManager = LinuxFileManager(this, userspaceManager)
        sessionManager = TerminalSessionManager(this, userspaceManager, settingsRepository)
        aiRouter = AiProviderRouter(providerRepository)
        aiCodingService = AiCodingService(aiRouter, providerRepository, fileManager)
        packageManagerService = PackageManagerService(userspaceManager)
        sshClientManager = SshClientManager(providerRepository)
    }
}
