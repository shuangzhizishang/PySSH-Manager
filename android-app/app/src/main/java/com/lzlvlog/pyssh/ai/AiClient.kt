package com.lzlvlog.pyssh.ai

import com.lzlvlog.pyssh.model.AiConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/** 流式事件：正文增量 / 推理增量 / 用量 / 完成。 */
data class StreamEvent(val kind: String, val text: String = "", val usage: Usage? = null)
data class Usage(val input: Long, val hit: Long, val output: Long)

class AiError(message: String) : Exception(message)

/** DeepSeek（OpenAI 兼容）最小客户端，纯标准库实现 SSE。 */
class AiClient(private val apiKey: String, private val config: AiConfig) {

    private fun errorMessage(status: Int, body: String): String {
        val brief = body.trim().replace('\n', ' ').take(300)
        val reason = when (status) {
            400 -> "请求格式有误（模型名或参数不对？）"
            401 -> "API Key 无效或已过期，请重新填写"
            402 -> "账户余额不足，请充值后再试"
            403 -> "没有权限访问该模型"
            404 -> "接口地址不对（检查 Base URL）"
            429 -> "请求太频繁或额度用尽，稍后再试"
            500, 503 -> "DeepSeek 服务端错误，稍后重试"
            else -> "HTTP $status"
        }
        return if (brief.isNotEmpty()) "$reason：$brief" else reason
    }

    private fun payload(messages: JSONArray, stream: Boolean): JSONObject {
        val thinking = config.effort != "off"
        return JSONObject().apply {
            put("model", config.model)
            put("messages", messages)
            put("stream", stream)
            put("max_tokens", config.maxTokens)
            if (thinking) {
                put("reasoning_effort", config.effort)
                put("thinking", JSONObject().put("type", "enabled"))
            } else {
                put("temperature", config.temperature.toDouble())
            }
        }
    }

    private fun openConnection(urlStr: String, body: String? = null, method: String = "POST"): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = config.timeoutSec * 1000
        conn.readTimeout = config.timeoutSec * 1000
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.setRequestProperty("Accept", "application/json")
        if (body != null) {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        return conn
    }

    /** 测试连接（非流式，一次简单问答）。返回回复文本，失败抛 AiError。 */
    fun testConnection(): String {
        if (apiKey.isBlank()) throw AiError("还没有配置 API Key")
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "只回复两个字：正常"))
        val conn = openConnection(config.endpoint(), payload(messages, false).toString())
        try {
            val code = conn.responseCode
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw AiError(errorMessage(code, text))
            val root = JSONObject(text)
            val choices = root.optJSONArray("choices")
            val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "") ?: ""
            return content.ifBlank { "连接成功（返回为空）" }
        } catch (e: AiError) {
            throw e
        } catch (e: Exception) {
            throw AiError(e.message ?: "连接失败")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 流式聊天。onEvent 逐块回调；当前请求取消由调用方关闭连接实现。
     */
    fun chatStream(messages: JSONArray, onEvent: (StreamEvent) -> Unit) {
        if (apiKey.isBlank()) throw AiError("还没有配置 API Key：请先在 AI 设置里填写")
        val conn = openConnection(config.endpoint(), payload(messages, true).toString())
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                throw AiError(errorMessage(code, err))
            }
            val reader = BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8))
            var line: String?
            var lastUsage: Usage? = null
            while (reader.readLine().also { line = it } != null) {
                val raw = line ?: continue
                if (!raw.startsWith("data:")) continue
                val data = raw.removePrefix("data:").trim()
                if (data.isEmpty() || data == "[DONE]") {
                    if (data == "[DONE]") break
                    continue
                }
                try {
                    val obj = JSONObject(data)
                    // 最后一块：choices 为空，只有 usage
                    val usageObj = obj.optJSONObject("usage")
                    if (usageObj != null) {
                        val prompt = usageObj.optLong("prompt_tokens", 0)
                        val details = usageObj.optJSONObject("prompt_tokens_details")
                        val hit = details?.optLong("cached_tokens", 0) ?: 0
                        val completion = usageObj.optLong("completion_tokens", 0)
                        lastUsage = Usage(prompt, hit, completion)
                        onEvent(StreamEvent("usage", usage = lastUsage))
                    }
                    val choices = obj.optJSONArray("choices") ?: continue
                    if (choices.length() == 0) continue
                    val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
                    val reasoning = delta.optString("reasoning_content", "")
                    if (reasoning.isNotEmpty()) onEvent(StreamEvent("reasoning", reasoning))
                    val content = delta.optString("content", "")
                    if (content.isNotEmpty()) onEvent(StreamEvent("text", content))
                } catch (_: Exception) {
                    // 忽略不完整 JSON 分片
                }
            }
            onEvent(StreamEvent("done", usage = lastUsage))
        } catch (e: AiError) {
            throw e
        } catch (e: Exception) {
            throw AiError(e.message ?: "请求失败")
        } finally {
            conn.disconnect()
        }
    }

    /** 拉取官方模型列表。返回 id 列表。 */
    fun listModels(): List<String> {
        val conn = openConnection(config.apiRoot() + "/models", method = "GET")
        try {
            val code = conn.responseCode
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw AiError(errorMessage(code, text))
            val arr = JSONObject(text).optJSONArray("data") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id", null) }
        } finally {
            conn.disconnect()
        }
    }
}
