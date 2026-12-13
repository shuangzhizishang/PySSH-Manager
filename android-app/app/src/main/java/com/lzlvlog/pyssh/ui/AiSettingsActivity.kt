package com.lzlvlog.pyssh.ui

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.ai.AiClient
import com.lzlvlog.pyssh.ai.AiError
import com.lzlvlog.pyssh.model.AiConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** AI 设置：Key（加密）、地址、模型、思考强度、测试连接、用量。 */
class AiSettingsActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var editKey: EditText
    private lateinit var editBase: EditText
    private lateinit var modelSpin: Spinner
    private lateinit var effortSpin: Spinner
    private lateinit var checkTail: CheckBox
    private lateinit var checkAuto: CheckBox
    private var models = AiConfig.MODEL_CHOICES.toMutableList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_settings)
        title = getString(R.string.ai_settings)

        editKey = findViewById(R.id.editKey)
        editBase = findViewById(R.id.editBaseUrl)
        modelSpin = findViewById(R.id.modelSpinner)
        effortSpin = findViewById(R.id.effortSpinner)
        checkTail = findViewById(R.id.checkTail)
        checkAuto = findViewById(R.id.checkAutoAnalyze)

        val cfg = app.ai.config
        editKey.setText(app.credentials.getAiKey() ?: "")
        editBase.setText(cfg.baseUrl)
        setupModelSpinner(cfg.model)
        effortSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            AiConfig.EFFORTS.map { AiConfig.EFFORT_LABELS[it] ?: it })
        effortSpin.setSelection(AiConfig.EFFORTS.indexOf(cfg.effort).coerceAtLeast(0))
        checkTail.isChecked = cfg.includeTerminalTail > 0
        checkAuto.isChecked = cfg.autoAnalyzeResult

        findViewById<View>(R.id.btnTest).setOnClickListener { testConnection() }
        findViewById<View>(R.id.btnUsage).setOnClickListener { showUsage() }
        findViewById<View>(R.id.btnClearUsage).setOnClickListener {
            app.ai.clearUsage(); Toast.makeText(this, "已清零", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.btnSave).setOnClickListener { save() }
    }

    private fun setupModelSpinner(selected: String) {
        if (selected !in models) models.add(0, selected)
        modelSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, models)
        modelSpin.setSelection(models.indexOf(selected).coerceAtLeast(0))
    }

    private fun currentConfig(): AiConfig {
        val cfg = app.ai.config
        cfg.baseUrl = editBase.text.toString().ifBlank { "https://api.deepseek.com" }
        cfg.model = models.getOrNull(modelSpin.selectedItemPosition) ?: "deepseek-flash"
        cfg.effort = AiConfig.EFFORTS.getOrNull(effortSpin.selectedItemPosition) ?: "high"
        cfg.includeTerminalTail = if (checkTail.isChecked) 60 else 0
        cfg.autoAnalyzeResult = checkAuto.isChecked
        return cfg
    }

    private fun save() {
        val key = editKey.text.toString().trim()
        if (key.isNotBlank()) app.credentials.setAiKey(key)
        app.ai.config = currentConfig()
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun testConnection() {
        val key = editKey.text.toString().trim().ifBlank { app.credentials.getAiKey() ?: "" }
        if (key.isBlank()) { Toast.makeText(this, R.string.ai_hint_key, Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "正在测试…", Toast.LENGTH_SHORT).show()
        val cfg = currentConfig()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reply = AiClient(key, cfg).testConnection()
                withContext(Dispatchers.Main) { Toast.makeText(this@AiSettingsActivity, "连接成功：$reply", Toast.LENGTH_LONG).show() }
            } catch (e: AiError) {
                withContext(Dispatchers.Main) { Toast.makeText(this@AiSettingsActivity, "失败：${e.message}", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { Toast.makeText(this@AiSettingsActivity, "失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun showUsage() {
        val root = try { JSONObject(app.ai.usageSnapshot()) } catch (_: Exception) { JSONObject() }
        val sb = StringBuilder()
        var total = 0.0
        val keys = root.keys()
        while (keys.hasNext()) {
            val m = keys.next()
            val o = root.getJSONObject(m)
            val cost = o.optDouble("cost", 0.0)
            total += cost
            sb.append("$m：${o.optInt("count", 0)} 次 · 输入 ${o.optLong("input", 0)} · 命中 ${o.optLong("hit", 0)} · 输出 ${o.optLong("output", 0)} · ¥${"%.4f".format(cost)}\n")
        }
        if (sb.isEmpty()) sb.append("暂无用量记录")
        sb.append("\n合计：¥${"%.4f".format(total)}")
        AlertDialog.Builder(this).setTitle(R.string.ai_usage).setMessage(sb.toString())
            .setPositiveButton(R.string.cancel, null).show()
    }
}
