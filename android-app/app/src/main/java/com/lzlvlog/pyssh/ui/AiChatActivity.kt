package com.lzlvlog.pyssh.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.ai.AiClient
import com.lzlvlog.pyssh.ai.AiError
import com.lzlvlog.pyssh.ai.AiPrompts
import com.lzlvlog.pyssh.ai.CommandParser
import com.lzlvlog.pyssh.ai.MachineInfo
import com.lzlvlog.pyssh.ai.StreamEvent
import com.lzlvlog.pyssh.ai.Usage
import com.lzlvlog.pyssh.model.AiPricing
import com.lzlvlog.pyssh.ssh.SshClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** DeepSeek AI 助手：流式对话、命令卡片、危险确认、软件操作、用量统计。 */
class AiChatActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var chatContainer: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var questionInput: EditText
    private lateinit var usageText: TextView
    private lateinit var checkEnv: CheckBox
    private lateinit var checkTail: CheckBox

    private var hostId = ""
    private val messages = JSONArray()
    private var environment = ""
    private var busy = false
    private var sessionUsage: Usage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_chat)
        title = getString(R.string.ai_assistant)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        chatContainer = findViewById(R.id.chatContainer)
        chatScroll = findViewById(R.id.chatScroll)
        questionInput = findViewById(R.id.questionInput)
        usageText = findViewById(R.id.usageText)
        checkEnv = findViewById(R.id.checkEnv)
        checkTail = findViewById(R.id.checkTail)
        hostId = intent.getStringExtra(MainActivity.EXTRA_HOST_ID) ?: ""

        addBubble("AI 助手已就绪。提问前会先采集这台机器的发行版/包管理器信息，回复里的命令点一下即可发到终端。", false, isSystem = true)
        updateUsageLabel()
        collectEnvironment()

        findViewById<View>(R.id.btnAsk).setOnClickListener { ask() }
    }

    /** 连接当前主机采集机器信息（失败不影响提问）。 */
    private fun collectEnvironment() {
        val host = app.hosts.get(hostId) ?: return
        CoroutineScope(Dispatchers.IO).launch {
            var c: SshClient? = null
            try {
                c = SshClient(host, app.credentials, app.hosts, filesDir)
                c.connect()
                environment = MachineInfo.collect(c)
                withContext(Dispatchers.Main) {
                    if (environment.isNotBlank()) addBubble("已采集机器信息（${environment.lineSequence().count()} 行）", false, isSystem = true)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { addBubble("机器信息采集失败，仍可提问（但命令可能不贴合发行版）", false, isSystem = true) }
            } finally {
                c?.close()
            }
        }
    }

    private fun ask() {
        if (busy) { Toast.makeText(this, "正在回复中…", Toast.LENGTH_SHORT).show(); return }
        val question = questionInput.text.toString().trim()
        if (question.isBlank()) return
        questionInput.setText("")
        addBubble(question, true)

        val cfg = app.ai.config
        val env = if (checkEnv.isChecked) environment else ""
        val tail = if (checkTail.isChecked && TerminalBridge.tailHostId == hostId) TerminalBridge.tailText else ""
        val system = AiPrompts.build(env, tail, cfg)
        messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", question))

        val key = app.credentials.getAiKey() ?: ""
        if (key.isBlank()) { Toast.makeText(this, R.string.ai_hint_key, Toast.LENGTH_LONG).show(); return }

        busy = true
        val replyBox = addBubble("", false)
        val client = AiClient(key, cfg)
        CoroutineScope(Dispatchers.IO).launch {
            val reply = StringBuilder()
            try {
                client.chatStream(messages) { ev: StreamEvent ->
                    when (ev.kind) {
                        "reasoning" -> runOnUiThread { replyBox.appendByType(ev.text, reasoning = true) }
                        "text" -> {
                            reply.append(ev.text)
                            runOnUiThread { replyBox.appendByType(ev.text, reasoning = false) }
                        }
                        "usage" -> ev.usage?.let { sessionUsage = it }
                    }
                }
                val answer = reply.toString()
                messages.put(JSONObject().put("role", "assistant").put("content", answer))
                withContext(Dispatchers.Main) {
                    renderCards(answer)
                    updateUsageLabel()
                }
                // 记录用量与花费
                val u = sessionUsage
                if (u != null) {
                    val cost = AiPricing.cost(cfg.model, u.input, u.hit, u.output, cfg.peakPricing && AiPricing.isPeak())
                    app.ai.addUsage(cfg.model, u.input, u.hit, u.output, cost)
                }
            } catch (e: AiError) {
                withContext(Dispatchers.Main) { replyBox.setError(e.message ?: "请求失败") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { replyBox.setError(e.message ?: "请求失败") }
            } finally {
                busy = false
            }
        }
    }

    private fun updateUsageLabel() {
        val cfg = app.ai.config
        val cur = sessionUsage
        val curText = if (cur == null) "本次 -" else {
            val cost = AiPricing.cost(cfg.model, cur.input, cur.hit, cur.output, cfg.peakPricing && AiPricing.isPeak())
            "本次 ${(cur.input + cur.output) / 1000}k tok · ¥${"%.4f".format(cost)}"
        }
        // 累计
        var total = 0.0
        try {
            val root = JSONObject(app.ai.usageSnapshot())
            val it = root.keys()
            while (it.hasNext()) total += root.getJSONObject(it.next()).optDouble("cost", 0.0)
        } catch (_: Exception) {}
        usageText.text = "$curText ｜ 累计 ¥${"%.4f".format(total)}"
    }

    /** 在回复气泡下渲染命令卡片和操作卡片。 */
    private fun renderCards(answer: String) {
        val suggestions = CommandParser.extract(answer)
        val actions = CommandParser.extractActions(answer)
        if (suggestions.isEmpty() && actions.isEmpty()) return
        val wrap = TextView(this).apply {
            text = "—— 可执行项 ——"
            textSize = 12f; setTextColor(Color.GRAY)
            setPadding(8, 16, 8, 4)
        }
        chatContainer.addView(wrap)
        suggestions.forEach { sug ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#FFF5F5F5"))
                setPadding(16, 12, 16, 12)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ); lp.bottomMargin = 8; layoutParams = lp
            }
            val label = TextView(this).apply {
                text = "${sug.riskLabel}：${sug.code.take(80)}"
                textSize = 13f
                setTextColor(when (sug.risk) {
                    "danger" -> Color.parseColor("#FFC62828")
                    "careful" -> Color.parseColor("#FFEF6C00")
                    else -> Color.parseColor("#FF2E7D32")
                })
                setPadding(0, 0, 0, 8)
            }
            card.addView(label)
            val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val btnExec = Button(this).apply { text = getString(R.string.ai_execute); textSize = 12f; isAllCaps = false }
            val btnInsert = Button(this).apply { text = getString(R.string.ai_insert); textSize = 12f; isAllCaps = false }
            btnExec.setOnClickListener { confirmAndSend(sug.code, sug.risk) }
            btnInsert.setOnClickListener { TerminalBridge.enqueueCommand(sug.code); Toast.makeText(this, "已放入终端输入框", Toast.LENGTH_SHORT).show() }
            btnRow.addView(btnExec); btnRow.addView(btnInsert)
            card.addView(btnRow)
            chatContainer.addView(card)
        }
        actions.forEach { name ->
            val btn = Button(this).apply {
                text = "⚙ ${actionLabel(name)}"
                isAllCaps = false
                setOnClickListener { performAction(name) }
            }
            chatContainer.addView(btn)
        }
        scrollBottom()
    }

    private fun actionLabel(name: String) = when (name) {
        "open_sftp" -> "打开 SFTP"; "open_forwards" -> "端口转发"
        "new_session" -> "新会话"; "reconnect" -> "重新连接"
        "copy_output" -> "复制输出"; "save_output" -> "保存输出"
        else -> name
    }

    private fun confirmAndSend(code: String, risk: String) {
        if (risk == "danger") {
            AlertDialog.Builder(this).setTitle("危险操作")
                .setMessage(getString(R.string.danger_confirm, code))
                .setPositiveButton("确认执行") { _, _ -> doSend(code) }
                .setNegativeButton(R.string.cancel, null).show()
        } else {
            doSend(code)
        }
    }

    private fun doSend(code: String) {
        TerminalBridge.enqueueCommand(code)
        Toast.makeText(this, "命令已发送，切回终端查看输出", Toast.LENGTH_SHORT).show()
    }

    private fun performAction(name: String) {
        when (name) {
            "open_sftp" -> if (hostId.isNotBlank()) startActivity(Intent(this, SftpActivity::class.java).putExtra(MainActivity.EXTRA_HOST_ID, hostId))
            "open_forwards" -> startActivity(Intent(this, ForwardingActivity::class.java))
            "reconnect" -> { TerminalBridge.enqueueCommand("exit"); Toast.makeText(this, "请在终端重新连接", Toast.LENGTH_SHORT).show() }
            "new_session", "copy_output", "save_output" -> Toast.makeText(this, "该操作请在终端界面使用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addBubble(text: String, isUser: Boolean, isSystem: Boolean = false): Bubble {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(if (isSystem) Color.GRAY else Color.parseColor("#FF222222"))
            setPadding(16, 12, 16, 12)
            background = if (isUser) resources.getDrawable(R.drawable.bubble_user, theme)
                         else resources.getDrawable(R.drawable.bubble_ai, theme)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12; gravity = if (isUser) Gravity.END else Gravity.START }
        }
        chatContainer.addView(tv)
        scrollBottom()
        return Bubble(tv)
    }

    private fun scrollBottom() {
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    /** 可增量追加正文/推理的聊天气泡。 */
    inner class Bubble(private val tv: TextView) {
        private val content = StringBuilder()
        private var reasoningPart = StringBuilder()

        fun appendByType(text: String, reasoning: Boolean) {
            if (reasoning) {
                reasoningPart.append(text)
                render()
            } else {
                content.append(text)
                render()
            }
        }

        private fun render() {
            val shown = buildString {
                if (reasoningPart.isNotEmpty()) append("[思考] ${reasoningPart}\n\n")
                append(content)
            }
            tv.text = shown
            scrollBottom()
        }

        fun setError(msg: String) {
            content.append("\n\n⚠ $msg")
            render()
        }
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
