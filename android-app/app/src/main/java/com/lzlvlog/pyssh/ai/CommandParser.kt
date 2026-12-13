package com.lzlvlog.pyssh.ai

/** 从 AI 回复里抽取建议命令并做风险分级。 */
object CommandParser {
    data class Suggestion(val code: String, val risk: String) {
        val riskLabel: String get() = when (risk) {
            "danger" -> "危险操作"; "careful" -> "需谨慎"; else -> "可直接执行"
        }
    }

    private val dangerPatterns = listOf(
        Regex("""rm\s+(-[a-zA-Z]*\s+)*-[a-zA-Z]*[rf][a-zA-Z]*\s+/(\s|$)"""),
        Regex("""\bmkfs(\.\w+)?\b"""), Regex("""\bdd\b[^\n]*\bof=/dev/"""),
        Regex(""">\s*/dev/(sd|nvme|hd|vd|xvd)"""),
        Regex("""\b(shutdown|reboot|halt|poweroff)\b"""), Regex("""\binit\s+[06]\b"""),
        Regex(""":\s*\(\s*\)\s*\{[^}]*:\s*\|\s*:"""),
        Regex("""\bchmod\s+-R\s+777\s+/"""), Regex("""\b(shred|wipefs)\b"""),
        Regex("""\b(iptables|nft)\s+-F\b"""), Regex("""\bhistory\s+-c\b"""),
    )
    private val carefulPatterns = listOf(
        Regex("""\brm\s+-[a-zA-Z]*[rf][a-zA-Z]*\b"""),
        Regex("""\b(yum|dnf|apt|apt-get|zypper)\s+(remove|erase|autoremove|purge)\b"""),
        Regex("""\bsystemctl\s+(stop|disable|mask)\b"""), Regex("""\bkill\s+-9\b"""),
        Regex("""\b(chmod|chown|passwd)\b"""), Regex("""\b(userdel|groupdel)\b"""),
        Regex(""">\s*/etc/"""), Regex("""\btruncate\b"""),
    )
    private val skipLangs = setOf(
        "python", "python3", "py", "json", "yaml", "yml", "toml", "ini", "conf",
        "nginx", "text", "diff", "sql", "html", "javascript", "js", "powershell", "ps1", "pyssh-action"
    )

    fun riskOf(code: String): String {
        if (dangerPatterns.any { it.containsMatchIn(code) }) return "danger"
        if (carefulPatterns.any { it.containsMatchIn(code) }) return "careful"
        return "safe"
    }

    /** 抽取 ```bash 代码块（一条命令一个块）。 */
    fun extract(text: String): List<Suggestion> {
        val regex = Regex("```([A-Za-z0-9_+\\-]*)[ \t]*\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
        val result = mutableListOf<Suggestion>()
        for (m in regex.findAll(text)) {
            val lang = m.groupValues[1].lowercase()
            if (lang.isNotEmpty() && lang !in setOf("bash", "sh", "shell", "console", "zsh")) continue
            if (lang in skipLangs) continue
            val code = clean(m.groupValues[2])
            if (code.isNotBlank()) result.add(Suggestion(code, riskOf(code)))
        }
        return result.distinctBy { it.code }
    }

    private fun clean(code: String): String {
        val prompt = Regex("""^\s*(?:\[[^\]]*\][#$>]?|[$>])\s+""")
        return code.replace("\r\n", "\n").lines()
            .map { prompt.replace(it, "").trimEnd() }
            .dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
            .joinToString("\n")
    }

    /** 抽取软件操作指令。 */
    fun extractActions(text: String): List<String> {
        val regex = Regex("```pyssh-action[ \t]*\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
        val allowed = setOf(
            "open_sftp", "open_forwards", "new_session", "reconnect", "copy_output", "save_output"
        )
        val result = mutableListOf<String>()
        for (m in regex.findAll(text)) {
            try {
                val o = org.json.JSONObject(m.groupValues[1].trim())
                val name = o.optString("action", o.optString("name", "")).lowercase()
                if (name in allowed && name !in result) result.add(name)
            } catch (_: Exception) {}
        }
        return result
    }

    fun stripBlocks(text: String): String {
        return text.replace(Regex("```pyssh-action[ \t]*\n.*?```", RegexOption.DOT_MATCHES_ALL), "\n（下方有可执行的软件操作）\n")
    }
}

/** 采集远端机器信息（发行版、包管理器、root、容器/虚拟机）。 */
object MachineInfo {
    private val SCRIPT = listOf(
        "echo \"==OS==\"; (cat /etc/os-release 2>/dev/null | grep -E '^(ID|PRETTY_NAME)=') || uname -a;",
        "echo \"==KERNEL==\"; uname -r 2>/dev/null;",
        "echo \"==ARCH==\"; uname -m 2>/dev/null;",
        "echo \"==USER==\"; id -un 2>/dev/null; id -u 2>/dev/null;",
        "echo \"==PKG==\"; for c in apt-get yum dnf apk zypper pacman emerge; do command -v \$c >/dev/null 2>&1 && echo \$c; done;",
        "echo \"==CONTAINER==\"; [ -f /.dockerenv ] && echo docker; grep -qa 'container=' /proc/1/environ 2>/dev/null && echo container;",
        "echo \"==VM==\"; command -v systemd-detect-virt >/dev/null 2>&1 && systemd-detect-virt 2>/dev/null;",
        "echo \"==SHELL==\"; echo \$SHELL",
    ).joinToString(" ")

    fun collect(client: com.lzlvlog.pyssh.ssh.SshClient): String {
        return try { client.exec(SCRIPT, 15_000).take(3000) } catch (_: Exception) { "" }
    }
}
