package com.lzlvlog.pyssh.model

import org.json.JSONObject

/** 命令库条目：收藏或历史。 */
data class CommandEntry(
    val id: String = "",
    val command: String = "",
    /** "favorite" 收藏 / "history" 历史 */
    val kind: String = "history",
    val group: String = "",
    val note: String = "",
    val hostId: String = "",
    val useCount: Int = 0,
    val createdAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("command", command); put("kind", kind)
        put("group", group); put("note", note); put("hostId", hostId)
        put("useCount", useCount); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = CommandEntry(
            o.optString("id", ""), o.optString("command", ""), o.optString("kind", "history"),
            o.optString("group", ""), o.optString("note", ""), o.optString("hostId", ""),
            o.optInt("useCount", 0), o.optLong("createdAt", 0L),
        )
    }
}

/** 端口转发规则：type = local(-L) / remote(-R) / dynamic(-D)。 */
data class ForwardRule(
    val id: String = "",
    val hostId: String = "",
    val type: String = "local",
    val listenPort: Int = 0,
    val targetHost: String = "",
    val targetPort: Int = 0,
    var enabled: Boolean = false,
) {
    val title: String get() = when (type) {
        "local" -> "本地 $listenPort → $targetHost:$targetPort"
        "remote" -> "远端 $listenPort → $targetHost:$targetPort"
        "dynamic" -> "SOCKS5 $listenPort"
        else -> "$type $listenPort"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("hostId", hostId); put("type", type)
        put("listenPort", listenPort); put("targetHost", targetHost)
        put("targetPort", targetPort); put("enabled", enabled)
    }

    companion object {
        fun fromJson(o: JSONObject) = ForwardRule(
            o.optString("id", ""), o.optString("hostId", ""), o.optString("type", "local"),
            o.optInt("listenPort", 0), o.optString("targetHost", ""), o.optInt("targetPort", 0),
            o.optBoolean("enabled", false),
        )
    }
}

/** 本机密钥对（私钥 PEM 加密存在 CredentialStore，这里只存元信息）。 */
data class KeyPairInfo(
    val id: String = "",
    val name: String = "",
    val type: String = "ed25519",
    val publicKey: String = "",
    val encrypted: Boolean = false,
    val createdAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("type", type)
        put("publicKey", publicKey); put("encrypted", encrypted); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = KeyPairInfo(
            o.optString("id", ""), o.optString("name", ""), o.optString("type", "ed25519"),
            o.optString("publicKey", ""), o.optBoolean("encrypted", false), o.optLong("createdAt", 0L),
        )
    }
}

/** AI 用量账本中的一次调用统计。 */
data class UsageRecord(
    val model: String = "",
    val count: Int = 0,
    val inputTokens: Long = 0L,
    val cacheHitTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val cost: Double = 0.0,
)
