package com.lzlvlog.pyssh.ui

/**
 * 终端与 AI 面板之间的轻量桥：
 * - 终端持续更新 [tailText]（最近输出）供 AI 采集上下文
 * - AI 命令卡片把命令写入 [pendingCommands]，终端在回到前台时发送
 */
object TerminalBridge {
    @Volatile
    var tailText: String = ""
    var tailHostId: String = ""

    private val pending = java.util.concurrent.ConcurrentLinkedQueue<String>()

    fun enqueueCommand(command: String) { pending.add(command) }

    fun drainCommands(): List<String> {
        val out = mutableListOf<String>()
        while (true) out.add(pending.poll() ?: break)
        return out
    }

    fun setTail(hostId: String, text: String) {
        tailHostId = hostId
        tailText = text.takeLast(8000)
    }
}
