package com.lzlvlog.pyssh.model

import android.content.SharedPreferences
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/** DeepSeek 配置（API Key 另存 Keystore，不在这里）。 */
data class AiConfig(
    var baseUrl: String = "https://api.deepseek.com",
    var model: String = "deepseek-flash",
    var temperature: Float = 0.3f,
    var maxTokens: Int = 2048,
    var timeoutSec: Int = 90,
    /** off / low / high / max */
    var effort: String = "high",
    var includeTerminalTail: Int = 60,
    var autoAnalyzeResult: Boolean = true,
    var peakPricing: Boolean = true,
) {
    /** 归一化接口地址：补 /v1/chat/completions。 */
    fun endpoint(): String {
        var base = baseUrl.trim().trimEnd('/')
        if (base.endsWith("/chat/completions")) return base
        if (base.endsWith("/v1")) return "$base/chat/completions"
        if (base.contains("deepseek.com")) return "$base/chat/completions"
        return "$base/v1/chat/completions"
    }

    fun apiRoot(): String {
        val ep = endpoint()
        return if (ep.endsWith("/chat/completions")) ep.removeSuffix("/chat/completions") else ep
    }

    fun save(prefs: SharedPreferences) {
        prefs.edit().putString("ai_config", JSONObject().apply {
            put("baseUrl", baseUrl); put("model", model); put("temperature", temperature.toDouble())
            put("maxTokens", maxTokens); put("timeoutSec", timeoutSec); put("effort", effort)
            put("includeTerminalTail", includeTerminalTail); put("autoAnalyzeResult", autoAnalyzeResult)
            put("peakPricing", peakPricing)
        }.toString()).apply()
    }

    companion object {
        val MODEL_CHOICES = listOf("deepseek-flash", "deepseek-v4-pro")
        val EFFORTS = listOf("off", "low", "high", "max")
        val EFFORT_LABELS = mapOf(
            "off" to "关闭（最快）", "low" to "低", "high" to "高（默认）", "max" to "极高（最慢最准）"
        )

        fun load(prefs: SharedPreferences): AiConfig {
            val raw = prefs.getString("ai_config", null) ?: return AiConfig()
            return try {
                val o = JSONObject(raw)
                AiConfig(
                    o.optString("baseUrl", "https://api.deepseek.com"),
                    o.optString("model", "deepseek-flash"),
                    o.optDouble("temperature", 0.3).toFloat(),
                    o.optInt("maxTokens", 2048),
                    o.optInt("timeoutSec", 90),
                    o.optString("effort", "high"),
                    o.optInt("includeTerminalTail", 60),
                    o.optBoolean("autoAnalyzeResult", true),
                    o.optBoolean("peakPricing", true),
                )
            } catch (_: Exception) { AiConfig() }
        }
    }
}

/**
 * DeepSeek 价格估算（元 / 百万 tokens）。按官方峰谷价，空闲时段半价。
 * 价格随官方调整，这里取 2026 年的默认值。
 */
object AiPricing {
    // 每百万 token 价格：命中缓存输入 / 未命中输入 / 输出
    private val FLASH_PEAK = triple(0.2, 2.0, 8.0)
    private val PRO_PEAK = triple(0.2, 8.0, 24.0)

    private data class Price(val hit: Double, val miss: Double, val output: Double)
    private fun triple(hit: Double, miss: Double, output: Double) = Price(hit, miss, output)

    private fun priceFor(model: String, peak: Boolean): Price {
        val base = if (model.contains("pro", true)) PRO_PEAK else FLASH_PEAK
        if (!peak) return Price(base.hit / 2, base.miss / 2, base.output / 2)
        return base
    }

    /** 北京时间工作日 9-12 / 14-18 为高峰。 */
    fun isPeak(): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return false
        val h = cal.get(Calendar.HOUR_OF_DAY)
        return h in 9..11 || h in 14..17
    }

    fun cost(model: String, input: Long, cacheHit: Long, output: Long, peak: Boolean): Double {
        val p = priceFor(model, peak)
        val miss = (input - cacheHit).coerceAtLeast(0)
        return (cacheHit * p.hit + miss * p.miss + output * p.output) / 1_000_000.0
    }

    fun fmt(amount: Double): String = if (amount < 0.01) "¥%.4f".format(amount) else "¥%.4f".format(amount)
}
