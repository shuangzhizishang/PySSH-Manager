package com.lzlvlog.pyssh.ssh

import com.lzlvlog.pyssh.model.Host
import org.json.JSONArray
import org.json.JSONObject

/** 主机导入导出：OpenSSH config 与 JSON。 */
object HostIo {
    data class ImportResult(val hosts: List<Host>, val skipped: Int, val messages: List<String>)

    /** 解析 OpenSSH ~/.ssh/config。支持 Host / HostName / Port / User / IdentityFile / ProxyJump / tags。 */
    fun parseOpenSshConfig(text: String): ImportResult {
        val result = mutableListOf<Host>()
        val msgs = mutableListOf<String>()
        var cur = mutableMapOf<String, String>()
        var aliases = listOf<String>()

        fun flush() {
            if (aliases.isEmpty()) return
            val hostname = cur["hostname"] ?: return
            // '-' 前缀别名作为标签
            val tags = aliases.flatMap { it.split("-") }.filter { it.isNotBlank() }
            val alias = aliases.first { !it.startsWith("-") }
            result.add(Host(
                id = "", label = alias, hostname = hostname,
                port = cur["port"]?.toIntOrNull() ?: 22,
                username = cur["user"] ?: "root",
                authType = if (cur.containsKey("identityfile")) "key" else "password",
                keyUri = cur["identityfile"] ?: "",
                tags = tags.map { it.lowercase() },
            ))
            cur = mutableMapOf(); aliases = emptyList()
        }

        text.lines().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) return@forEach
            when (parts[0].lowercase()) {
                "host" -> { flush(); aliases = parts[1].trim().split(Regex("\\s+")) }
                "hostname" -> cur["hostname"] = parts[1].trim()
                "port" -> cur["port"] = parts[1].trim()
                "user" -> cur["user"] = parts[1].trim()
                "identityfile" -> cur["identityfile"] = parts[1].trim().trim('"')
                "proxyjump" -> cur["proxyjump"] = parts[1].trim()
            }
        }
        flush()
        if (result.isEmpty()) msgs += "未解析到任何主机（检查 Host / HostName 行）"
        return ImportResult(result, 0, msgs)
    }

    /** 导出为 OpenSSH config 文本。 */
    fun exportOpenSshConfig(hosts: List<Host>): String = buildString {
        append("# PySSH Manager Android 导出\n")
        hosts.forEach { h ->
            append("Host ${h.label.ifBlank { h.id }}\n")
            append("    HostName ${h.hostname}\n")
            append("    User ${h.username}\n")
            append("    Port ${h.port}\n")
            if (h.authType == "key" && h.keyUri.isNotBlank()) append("    IdentityFile ${h.keyUri}\n")
            if (h.jumpHostId.isNotBlank()) {
                val jump = hosts.firstOrNull { it.id == h.jumpHostId }
                if (jump != null) append("    ProxyJump ${jump.username}@${jump.hostname}:${jump.port}\n")
            }
            append("\n")
        }
    }

    /** 导出 JSON（不含密码）。 */
    fun exportJson(hosts: List<Host>): String {
        val arr = JSONArray()
        hosts.forEach { arr.put(it.toJson()) }
        return JSONObject().put("version", 1).put("hosts", arr).toString()
    }

    /** 从 JSON 导入（兼容纯数组或 {hosts:[...]}）。 */
    fun importJson(text: String): ImportResult {
        return try {
            val root = JSONObject(text)
            val arr = root.optJSONArray("hosts") ?: JSONArray(text)
            val list = (0 until arr.length()).mapNotNull { i ->
                runCatching { Host.fromJson(arr.getJSONObject(i)) }.getOrNull()
            }.filter { it.hostname.isNotBlank() }
            ImportResult(list, 0, emptyList())
        } catch (e: Exception) {
            ImportResult(emptyList(), 0, listOf("JSON 解析失败：${e.message}"))
        }
    }

    /**
     * 合并主机（按 id；同 id 取 lastConnectedAt 较新者，保留本地 id）。
     */
    fun merge(local: List<Host>, incoming: List<Host>): Pair<List<Host>, Int> {
        val map = local.associateBy { it.id }.toMutableMap()
        var added = 0
        incoming.forEach { h ->
            val old = map[h.id]
            if (old == null) { map[h.id] = h; added++ }
            else if (h.lastConnectedAt > old.lastConnectedAt) map[h.id] = h
        }
        return map.values.sortedByDescending { it.lastConnectedAt } to added
    }
}
