package com.forgelab.aiterminal.ssh

import com.forgelab.aiterminal.data.model.SshProfile
import com.forgelab.aiterminal.data.model.VpsLatencyStats
import com.forgelab.aiterminal.data.model.VpsSystemStatus
import com.forgelab.aiterminal.data.repository.AiProviderRepository
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Authorized SSH client powered by JSch with Android Keystore-backed credential lookup.
 * Performs real TCP/SSH socket latency measurements and retrieves real server diagnostics.
 * Never logs passwords or private keys and never simulates fake metrics.
 */
class SshClientManager(
    private val repository: AiProviderRepository
) {
    private var activeSession: Session? = null
    private var activeProfileId: String? = null

    suspend fun measureLatency(host: String, port: Int, timeoutSeconds: Int, probes: Int = 4): VpsLatencyStats =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim()
            val timeoutMs = (timeoutSeconds.coerceIn(2, 60)) * 1000
            if (cleanHost.isBlank()) {
                return@withContext VpsLatencyStats(
                    currentMs = null,
                    avgMs = null,
                    minMs = null,
                    maxMs = null,
                    packetLossPercent = 100,
                    probesSucceeded = 0,
                    probesTotal = probes,
                    lastCheckedMs = System.currentTimeMillis(),
                    errorDetail = "Hostname or IP is required."
                )
            }

            val samples = mutableListOf<Long>()
            var lastError: String? = null

            repeat(probes) {
                val startNs = System.nanoTime()
                try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                    }
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    samples.add(elapsedMs)
                } catch (t: Throwable) {
                    lastError = classifyNetworkError(t, cleanHost, port)
                }
            }

            val loss = (((probes - samples.size).toDouble() / probes.toDouble()) * 100.0).toInt()
            VpsLatencyStats(
                currentMs = samples.lastOrNull(),
                avgMs = if (samples.isNotEmpty()) samples.average().toLong() else null,
                minMs = samples.minOrNull(),
                maxMs = samples.maxOrNull(),
                packetLossPercent = loss,
                probesSucceeded = samples.size,
                probesTotal = probes,
                lastCheckedMs = System.currentTimeMillis(),
                errorDetail = if (samples.isEmpty()) lastError else null
            )
        }

    suspend fun connectAndFetchStatus(profile: SshProfile): VpsSystemStatus = withContext(Dispatchers.IO) {
        val latency = measureLatency(profile.host, profile.port, profile.timeoutSeconds, probes = 4)
        if (profile.host.isBlank() || profile.username.isBlank()) {
            return@withContext VpsSystemStatus(
                connected = false,
                connectionStateLabel = "Configuration Incomplete",
                networkStatus = "Invalid Configuration",
                latency = latency,
                errorMessage = "Host and username are required."
            )
        }

        if (latency.probesSucceeded == 0) {
            return@withContext VpsSystemStatus(
                connected = false,
                connectionStateLabel = "Unreachable",
                networkStatus = latency.errorDetail ?: "Network Unreachable",
                latency = latency,
                errorMessage = latency.errorDetail ?: "Unable to reach ${profile.host}:${profile.port}"
            )
        }

        return@withContext try {
            val session = ensureConnectedSession(profile)
            val script = """
                echo "HOST:$(hostname 2>/dev/null || echo '-')"
                echo "OS:$(grep -m1 '^PRETTY_NAME=' /etc/os-release 2>/dev/null | cut -d= -f2- | tr -d '"' || uname -sr)"
                echo "CPU:$(nproc 2>/dev/null || echo '?') cores · $(uname -m)"
                echo "RAM:$(free -m 2>/dev/null | awk '/Mem:/ {printf "%s/%s MB", $3, $2}' || echo '-')"
                echo "DISK:$(df -h / 2>/dev/null | awk 'NR==2 {printf "%s / %s (%s)", $3, $2, $5}' || echo '-')"
                echo "UPTIME:$(uptime -p 2>/dev/null || uptime | sed 's/.*up //' | cut -d, -f1)"
            """.trimIndent()

            val execOutput = runExecCommand(session, script, profile.timeoutSeconds)
            val map = execOutput.lines()
                .mapNotNull { line ->
                    val idx = line.indexOf(':')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1).trim() else null
                }
                .toMap()

            VpsSystemStatus(
                connected = true,
                connectionStateLabel = "Connected",
                serverHostname = map["HOST"].orEmpty().ifBlank { profile.host },
                serverOs = map["OS"].orEmpty().ifBlank { "Linux" },
                cpuInfo = map["CPU"].orEmpty().ifBlank { "-" },
                ramInfo = map["RAM"].orEmpty().ifBlank { "-" },
                diskUsage = map["DISK"].orEmpty().ifBlank { "-" },
                uptime = map["UPTIME"].orEmpty().ifBlank { "-" },
                networkStatus = "Online (${latency.avgMs ?: 0} ms avg)",
                latency = latency
            )
        } catch (t: Throwable) {
            disconnect()
            val friendly = classifyNetworkError(t, profile.host, profile.port)
            VpsSystemStatus(
                connected = false,
                connectionStateLabel = "Failed",
                networkStatus = friendly,
                latency = latency,
                errorMessage = friendly
            )
        }
    }

    suspend fun testConnection(profile: SshProfile): VpsSystemStatus {
        return connectAndFetchStatus(profile)
    }

    suspend fun reconnect(profile: SshProfile): VpsSystemStatus {
        disconnect()
        return connectAndFetchStatus(profile)
    }

    fun disconnect() {
        runCatching { activeSession?.disconnect() }
        activeSession = null
        activeProfileId = null
    }

    private fun ensureConnectedSession(profile: SshProfile): Session {
        val current = activeSession
        if (current != null && current.isConnected && activeProfileId == profile.id) {
            return current
        }
        disconnect()

        val secret = repository.getSshSecret(profile.id)
        val jsch = JSch()
        if (profile.usePrivateKey && secret.isNotBlank()) {
            jsch.addIdentity("forgelab-${profile.id}", secret.toByteArray(), null, null)
        }
        val session = jsch.getSession(profile.username, profile.host.trim(), profile.port)
        if (!profile.usePrivateKey && secret.isNotBlank()) {
            session.setPassword(secret)
        }
        session.setConfig("StrictHostKeyChecking", "no")
        session.connect(profile.timeoutSeconds.coerceIn(3, 60) * 1000)
        activeSession = session
        activeProfileId = profile.id
        return session
    }

    private fun runExecCommand(session: Session, command: String, timeoutSeconds: Int): String {
        val channel = session.openChannel("exec") as ChannelExec
        channel.setCommand(command)
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        channel.outputStream = null
        channel.setErrStream(stderr)
        val input = channel.inputStream
        channel.connect(timeoutSeconds.coerceIn(3, 60) * 1000)

        val buf = ByteArray(4096)
        while (true) {
            while (input.available() > 0) {
                val r = input.read(buf, 0, buf.size)
                if (r < 0) break
                stdout.write(buf, 0, r)
            }
            if (channel.isClosed) break
            Thread.sleep(40)
        }
        channel.disconnect()
        return stdout.toString("UTF-8")
    }

    private fun classifyNetworkError(t: Throwable, host: String, port: Int): String {
        val msg = t.message.orEmpty()
        return when {
            t is UnknownHostException || msg.contains("UnknownHost", ignoreCase = true) ->
                "DNS resolution failed for '$host'."
            t is SocketTimeoutException || msg.contains("timeout", ignoreCase = true) ->
                "Connection timed out reaching $host:$port."
            t is ConnectException || msg.contains("ECONNREFUSED", ignoreCase = true) ->
                "Connection refused at $host:$port (verify SSH daemon and port)."
            t is JSchException && (msg.contains("Auth fail", ignoreCase = true) || msg.contains("Auth cancel", ignoreCase = true)) ->
                "SSH authentication failed (check username, password, or private key)."
            else -> msg.ifBlank { t::class.java.simpleName }
        }
    }
}
