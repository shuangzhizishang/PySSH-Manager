package com.lzlvlog.pyssh.ssh

import com.jcraft.jsch.Session
import com.lzlvlog.pyssh.model.ForwardRule

/**
 * 端口转发启停管理（本地 -L / 远端 -R / 动态 SOCKS5 -D）。
 * 规则本身由 ForwardStore 持久化；这里只负责在 Session 上申请/取消监听。
 */
object ForwardManager {
    private val active = mutableMapOf<String, Session>()

    fun isActive(ruleId: String): Boolean = active.containsKey(ruleId)

    /** JSch 不支持动态 SOCKS5 转发，返回 false 让 UI 提示。 */
    fun isSupported(rule: ForwardRule): Boolean = rule.type != "dynamic"

    @Throws(Exception::class)
    fun start(session: Session, rule: ForwardRule) {
        when (rule.type) {
            "local" -> session.setPortForwardingL(rule.listenPort, rule.targetHost, rule.targetPort)
            "remote" -> session.setPortForwardingR(rule.listenPort, rule.targetHost, rule.targetPort)
            else -> error("JSch 不支持动态 SOCKS5 转发")
        }
        active[rule.id] = session
    }

    fun stop(rule: ForwardRule) {
        val session = active.remove(rule.id) ?: return
        runCatching {
            when (rule.type) {
                "local" -> session.delPortForwardingL(rule.listenPort)
                "remote" -> session.delPortForwardingR(rule.listenPort)
            }
        }
    }

    /** 会话断开时清理其名下所有转发。 */
    fun stopAllFor(session: Session) {
        val ids = active.filter { it.value === session }.keys.toList()
        ids.forEach { active.remove(it) }
    }
}
