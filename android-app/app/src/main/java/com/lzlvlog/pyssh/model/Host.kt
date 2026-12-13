package com.lzlvlog.pyssh.model

import org.json.JSONObject

/**
 * 一条 SSH 连接配置。
 *
 * 与桌面版一致：**不保存明文密码**。密码/口令放在 CredentialStore（Android Keystore 加密）。
 */
data class Host(
    val id: String = "",
    val label: String = "",
    val hostname: String = "",
    val port: Int = 22,
    val username: String = "root",
    /** "password" 或 "key" */
    val authType: String = "password",
    /** 私钥文件内容（已由 Keystore 加密后存 credential store；此处只放 URI 文本便于迁移） */
    val keyUri: String = "",
    val verifyHostKey: Boolean = true,
    val lastConnectedAt: Long = 0L,
    /** 标签（第一个标签用于分组显示） */
    val tags: List<String> = emptyList(),
    /** 跳板机主机 id（为空表示直连） */
    val jumpHostId: String = "",
) {
    val displayName: String get() = label.ifBlank { hostname.ifBlank { "未命名主机" } }
    val target: String get() = "$username@$hostname:$port"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("hostname", hostname)
        put("port", port)
        put("username", username)
        put("authType", authType)
        put("keyUri", keyUri)
        put("verifyHostKey", verifyHostKey)
        put("lastConnectedAt", lastConnectedAt)
        put("tags", org.json.JSONArray(tags))
        put("jumpHostId", jumpHostId)
    }

    companion object {
        fun fromJson(obj: JSONObject): Host = Host(
            id = obj.optString("id", ""),
            label = obj.optString("label", ""),
            hostname = obj.optString("hostname", ""),
            port = obj.optInt("port", 22),
            username = obj.optString("username", "root"),
            authType = obj.optString("authType", "password"),
            keyUri = obj.optString("keyUri", ""),
            verifyHostKey = obj.optBoolean("verifyHostKey", true),
            lastConnectedAt = obj.optLong("lastConnectedAt", 0L),
            tags = obj.optJSONArray("tags")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it, null) }
            } ?: emptyList(),
            jumpHostId = obj.optString("jumpHostId", ""),
        )
    }
}
