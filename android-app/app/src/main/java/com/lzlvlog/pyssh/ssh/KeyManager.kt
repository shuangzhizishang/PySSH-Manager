package com.lzlvlog.pyssh.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import java.io.ByteArrayOutputStream
import java.util.Base64

/** SSH 密钥生成与公钥格式转换（JSch）。 */
object KeyManager {
    /** 生成密钥对，返回 (私钥 PEM, OpenSSH 格式公钥字符串)。 */
    fun generate(type: String, passphrase: String?): Pair<String, String> {
        val jsch = JSch()
        val keyType = if (type.equals("rsa", true)) KeyPair.RSA else KeyPair.ED25519
        val kp = if (keyType == KeyPair.RSA) KeyPair.genKeyPair(jsch, KeyPair.RSA, 4096)
                 else KeyPair.genKeyPair(jsch, keyType)
        val priv = ByteArrayOutputStream().use { bos ->
            if (passphrase.isNullOrEmpty()) kp.writePrivateKey(bos)
            else kp.writePrivateKey(bos, passphrase.toByteArray())
            String(bos.toByteArray(), Charsets.US_ASCII)
        }
        val pub = toOpenSshPublicKey(kp)
        kp.dispose()
        return priv to pub
    }

    /** JSch 公钥 blob → "ssh-ed25519 AAAA..." 一行。 */
    private fun toOpenSshPublicKey(kp: KeyPair): String {
        val blob = kp.publicKeyBlob
        val b64 = Base64.getEncoder().encodeToString(blob)
        val name = when (kp.keyType) {
            KeyPair.RSA -> "ssh-rsa"
            KeyPair.DSA -> "ssh-dss"
            KeyPair.ECDSA -> "ecdsa-sha2-nistp256"
            else -> "ssh-ed25519"
        }
        return "$name $b64 pyssh-android"
    }

    /**
     * 生成把公钥追加到远端 authorized_keys 的命令（幂等）。
     * 用 python3 做去重追加，避免 shell 转义问题。
     */
    fun deployCommand(publicKeyLine: String): String {
        val b64 = Base64.getEncoder().encodeToString(publicKeyLine.toByteArray())
        return "mkdir -p ~/.ssh && chmod 700 ~/.ssh && " +
            "python3 -c \"import base64,os; p=os.path.expanduser('~/.ssh/authorized_keys'); " +
            "k=base64.b64decode('$b64').decode(); lines=open(p).read().splitlines() if os.path.exists(p) else []; " +
            "open(p,'a').write('' if any(k==x.strip() for x in lines) else k.rstrip()+'\\n')\" && " +
            "chmod 600 ~/.ssh/authorized_keys"
    }
}
