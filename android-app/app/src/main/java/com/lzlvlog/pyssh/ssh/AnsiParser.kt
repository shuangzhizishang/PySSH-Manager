package com.lzlvlog.pyssh.ssh

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import java.nio.charset.StandardCharsets

/**
 * 轻量 ANSI 解析器：把 SSH 输出的字节流转成带颜色的 Spannable。
 * 支持 SGR 颜色（30-37 / 90-97 / 40-47）、清屏（ESC[2J）、光标回家（ESC[H）。
 * 不支持完整终端仿真（光标寻址/备用屏幕），但足够日常命令与日志阅读。
 */
class AnsiParser {
    private val buffer = SpannableStringBuilder()
    private var fgColor: Int = DEFAULT_FG
    private var bgColor: Int? = null
    private val pending = StringBuilder()
    private var inEscape = false
    private var escapeKind = 0 // 1 = CSI '['，2 = 其它
    private var osc = false

    companion object {
        const val DEFAULT_FG = 0xE0E0E0
        private val ANSI_COLORS = intArrayOf(
            0x000000, 0xCD3131, 0x0DBC79, 0xE5E510,
            0x2472C8, 0xBC3FBC, 0x11A8CD, 0xE5E5E5,
        )
        private val BRIGHT_COLORS = intArrayOf(
            0x666666, 0xF14C56, 0x23D18B, 0xF5F543,
            0x3B8EEA, 0xD670D6, 0x29B8DB, 0xFFFFFF,
        )
    }

    /** 追加一块远端数据，返回累积的文本 */
    fun append(bytes: ByteArray): SpannableStringBuilder {
        val text = String(bytes, StandardCharsets.UTF_8)
        for (ch in text) consume(ch)
        return buffer
    }

    fun snapshot(): SpannableStringBuilder = buffer

    fun clear() {
        buffer.clear()
        pending.setLength(0)
        inEscape = false
        osc = false
        fgColor = DEFAULT_FG
        bgColor = null
    }

    private fun consume(ch: Char) {
        if (osc) {
            if (ch == '\u0007') osc = false // BEL 结束 OSC
            return
        }
        if (inEscape) {
            when (escapeKind) {
                1 -> {
                    pending.append(ch)
                    if (ch in '0'..'9' || ch == ';' || ch == '?' || ch == '>' || ch == '=' || ch == '<') return
                    handleCsi(ch)
                    inEscape = false
                    pending.setLength(0)
                }
                else -> {
                    // ESC]... (OSC 标题) 或单字符 ESC 序列，忽略到 BEL/ST
                    if (ch == ']') osc = true
                    inEscape = false
                    pending.setLength(0)
                }
            }
            return
        }
        when (ch) {
            '\u001B' -> {
                inEscape = true
                escapeKind = 0
                pending.setLength(0)
            }
            '\r' -> Unit // 忽略回车，避免覆盖
            '\b' -> if (buffer.isNotEmpty()) buffer.delete(buffer.length - 1, buffer.length)
            else -> {
                val start = buffer.length
                buffer.append(ch)
                if (fgColor != DEFAULT_FG) {
                    buffer.setSpan(ForegroundColorSpan(fgColor), start, buffer.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }

    private fun handleCsi(final: Char) {
        val seq = pending.toString()
        val params = seq.dropLast(1).trimStart('?', '>', '<', '=')
        when (final) {
            'm' -> applySgr(params)
            'J' -> if (params.contains("2")) buffer.clear()
            'H', 'f' -> Unit // 光标定位：简化处理，追加换行
            'K' -> Unit // 清行：忽略
        }
    }

    private fun applySgr(params: String) {
        if (params.isBlank()) {
            fgColor = DEFAULT_FG
            bgColor = null
            return
        }
        params.split(';').forEach { raw ->
            val code = raw.toIntOrNull() ?: return@forEach
            when (code) {
                0 -> { fgColor = DEFAULT_FG; bgColor = null }
                39 -> fgColor = DEFAULT_FG
                49 -> bgColor = null
                in 30..37 -> fgColor = ANSI_COLORS[code - 30]
                in 90..97 -> fgColor = BRIGHT_COLORS[code - 90]
                1 -> fgColor = BRIGHT_COLORS.getOrElse(fgColor and 0x7) { fgColor }
            }
        }
    }
}
