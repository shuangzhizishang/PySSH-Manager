package com.lzlvlog.pyssh.ssh

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import com.jcraft.jsch.UserInfo
import com.lzlvlog.pyssh.data.CredentialStore
import com.lzlvlog.pyssh.data.HostStore
import com.lzlvlog.pyssh.model.Host
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 单个 SSH 连接：管理 Session、交互 Shell、SFTP。
 * 所有阻塞方法都应放在后台线程调用。
 *
 * 主机指纹策略：应用自带 known_hosts 文件。host.verifyHostKey=true 时用 "yes"
 * （JSch 会比对 known_hosts，未知主机会拒绝）；false 时用 "no"。
 * 首次信任由 [trustHostKey] 在用户确认后把指纹写入 known_hosts。
 */
class SshClient(
    private val host: Host,
    private val credentials: CredentialStore,
    private val hostStore: HostStore,
    filesDir: File,
    /** 跳板机会话（可选）：所有 TCP 连接经它的 direct-tcpip 隧道转发 */
    private val jumpClient: SshClient? = null,
) {
    private val jsch = JSch()
    private var session: Session? = null
    private var shellChannel: ChannelShell? = null
    private val closed = AtomicBoolean(false)
    private val knownHosts = File(filesDir, "known_hosts").also {
        if (!it.exists()) it.createNewFile()
    }

    init {
        runCatching { jsch.setKnownHosts(knownHosts.absolutePath) }
    }

    /** 建立 Session 并认证。未知主机指纹时抛 [HostKeyUnknownException]。 */
    @Throws(Exception::class)
    fun connect() {
        val hostId = host.id // 提取到局部变量：apply 块内 this 是 Session，直接写 host.id 会被解析成 Session.host
        if (host.authType == "key") {
            val pem = credentials.getPrivateKey(host.id)
                ?: throw IllegalStateException("没有保存私钥，请先编辑主机")
            val passphrase = credentials.getPassphrase(host.id)
            jsch.addIdentity(
                host.id,
                pem.toByteArray(StandardCharsets.UTF_8),
                null,
                passphrase?.toByteArray(StandardCharsets.UTF_8),
            )
        }

        val password = credentials.get(host.id) ?: ""
        val config = Properties().apply {
            put("StrictHostKeyChecking", if (host.verifyHostKey) "yes" else "no")
            put("ServerAliveInterval", "30")
            put("ServerAliveCountMax", "3")
        }

        val s = jsch.getSession(host.username, host.hostname, host.port).apply {
            setConfig(config)
            // 跳板机：把目标 TCP 连接走 direct-tcpip 隧道
            jumpClient?.let { jump ->
                val js = jump.session ?: error("跳板机尚未连接")
                setSocketFactory(object : SocketFactory {
                    override fun createSocket(host: String?, port: Int): Socket {
                        val ch = js.openChannel("direct-tcpip") as ChannelDirectTCPIP
                        ch.setHost(host)
                        ch.setPort(port)
                        ch.setOrgIPAddress("127.0.0.1")
                        ch.setOrgPort(0)
                        ch.connect(15_000)
                        return TunnelSocket(ch)
                    }
                    override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()
                    override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
                })
            }
            setUserInfo(object : UserInfo {
                override fun getPassword(): String = password
                override fun getPassphrase(): String? = credentials.getPassphrase(hostId)
                override fun promptPassword(message: String?): Boolean = true
                override fun promptPassphrase(message: String?): Boolean = true
                override fun promptYesNo(message: String?): Boolean = false
                override fun showMessage(message: String?) {}
            })
        }

        try {
            s.connect(15_000)
        } catch (e: com.jcraft.jsch.JSchException) {
            val msg = e.message.orEmpty()
            if (msg.contains("UnknownHostKey", true) || msg.contains("not in known_hosts", true)) {
                // 连一次拿指纹（不校验）供用户确认
                val fp = fetchFingerprint()
                throw HostKeyUnknownException(fp)
            }
            throw e
        }

        session = s
        hostStore.markConnected(host.id)
    }

    /** 不校验地取一次服务器指纹，返回 SHA256 冒号分隔形式 */
    private fun fetchFingerprint(): String {
        return try {
            val probe = jsch.getSession(host.username, host.hostname, host.port)
            probe.setConfig(Properties().apply { put("StrictHostKeyChecking", "no") })
            probe.connect(10_000)
            val key = probe.hostKey
            val fp = key.getFingerPrint(jsch)
            fp.also { probe.disconnect() }
        } catch (_: Exception) {
            "(无法获取指纹)"
        }
    }

    /** 用户确认信任后，把当前服务器公钥写入本应用 known_hosts */
    fun trustHostKey() {
        try {
            val probe = jsch.getSession(host.username, host.hostname, host.port)
            probe.setConfig(Properties().apply { put("StrictHostKeyChecking", "no") })
            probe.connect(10_000)
            val key = probe.hostKey
            val type = key.getType() // "ssh-ed25519" / "ssh-rsa" 等
            val base64 = key.getKey() // JSch 已返回 Base64 字符串
            val alias = if (host.port == 22) host.hostname else "[${host.hostname}]:${host.port}"
            val line = "$alias $type $base64\n"
            if (!knownHosts.readText().contains(line.trim())) knownHosts.appendText(line)
            probe.disconnect()
        } catch (_: Exception) {
        }
    }

    /** 打开交互 Shell，返回写入通道的输出流 */
    @Throws(Exception::class)
    fun openShell(onData: (ByteArray) -> Unit): OutputStream {
        val s = session ?: error("尚未连接")
        val channel = s.openChannel("shell") as ChannelShell
        channel.setPtyType("xterm-256color", 120, 32, 0, 0)
        channel.inputStream // 触发初始化
        channel.connect(10_000)

        Thread {
            val buffer = ByteArray(8192)
            try {
                while (!closed.get()) {
                    val n = channel.inputStream.read(buffer)
                    if (n < 0) break
                    if (n > 0) onData(buffer.copyOf(n))
                }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; name = "ssh-reader"; start() }

        shellChannel = channel
        return channel.outputStream
    }

    /** 执行一次性命令，返回 stdout（用于探测等） */
    @Throws(Exception::class)
    fun exec(command: String, timeoutMs: Int = 15_000): String {
        val s = session ?: error("尚未连接")
        val ch = s.openChannel("exec").apply {
            (this as com.jcraft.jsch.ChannelExec).setCommand(command)
        }
        ch.connect(timeoutMs)
        val out = ch.inputStream.readBytes()
        (ch as com.jcraft.jsch.ChannelExec).disconnect()
        return String(out, StandardCharsets.UTF_8)
    }

    fun openSftp(): com.jcraft.jsch.ChannelSftp {
        val s = session ?: error("尚未连接")
        return (s.openChannel("sftp") as com.jcraft.jsch.ChannelSftp).apply { connect(10_000) }
    }

    val isConnected: Boolean get() = session?.isConnected == true && !closed.get()
    /** 供端口转发在已连接会话上申请隧道。 */
    val currentSession: Session? get() = session

    fun close() {
        closed.set(true)
        runCatching { shellChannel?.disconnect() }
        runCatching { session?.disconnect() }
        shellChannel = null
        session = null
    }
}

/** 把 direct-tcpip channel 伪装成 Socket 供 JSch 连接复用。 */
private class TunnelSocket(private val channel: ChannelDirectTCPIP) : Socket() {
    private val chIn: InputStream = channel.inputStream
    private val chOut: OutputStream = channel.outputStream
    override fun getInputStream(): InputStream = chIn
    override fun getOutputStream(): OutputStream = chOut
    override fun isConnected(): Boolean = channel.isConnected
    override fun close() {
        runCatching { channel.disconnect() }
        super.close()
    }
}

class HostKeyUnknownException(val fingerprint: String) : Exception("未知主机指纹")
