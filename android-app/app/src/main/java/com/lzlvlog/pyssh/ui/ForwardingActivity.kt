package com.lzlvlog.pyssh.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.ForwardRule
import com.lzlvlog.pyssh.model.Host
import com.lzlvlog.pyssh.ssh.ForwardManager
import com.lzlvlog.pyssh.ssh.SshClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 端口转发管理：本地 -L / 远端 -R（JSch 不支持动态 SOCKS5）。 */
class ForwardingActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var spinner: Spinner
    private lateinit var adapter: Adapter
    private lateinit var emptyView: TextView
    private var hosts = listOf<Host>()
    private var rules = listOf<ForwardRule>()
    private val sessions = mutableMapOf<String, SshClient>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forwarding)
        title = getString(R.string.forwarding)

        spinner = findViewById(R.id.hostSpinner)
        emptyView = findViewById(R.id.emptyView)
        val recycler = findViewById<RecyclerView>(R.id.forwardRecycler)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = Adapter()
        recycler.adapter = adapter
        findViewById<View>(R.id.btnAddForward).setOnClickListener { showAdd() }

        hosts = app.hosts.all()
        val names = hosts.map { it.displayName }
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        spinner.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { refresh() }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        })
        if (hosts.isEmpty()) Toast.makeText(this, "请先添加主机", Toast.LENGTH_SHORT).show()
        refresh()
    }

    private fun currentHost(): Host? = hosts.getOrNull(spinner.selectedItemPosition)

    private fun refresh() {
        val h = currentHost()
        rules = if (h == null) emptyList() else app.forwards.forHost(h.id)
        adapter.submit(rules)
        emptyView.visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAdd() {
        val h = currentHost() ?: return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        val types = arrayOf(getString(R.string.forward_local), getString(R.string.forward_remote))
        val typeSpin = Spinner(this).apply { adapter = ArrayAdapter(this@ForwardingActivity, android.R.layout.simple_spinner_dropdown_item, types) }
        val port = EditText(this).apply { hint = getString(R.string.listen_port); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val target = EditText(this).apply { hint = getString(R.string.target_address) + "（如 127.0.0.1:80）" }
        box.addView(typeSpin); box.addView(port); box.addView(target)
        AlertDialog.Builder(this).setTitle(R.string.add_forward).setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val lp = port.text.toString().toIntOrNull()
                if (lp == null || lp !in 1..65535) { Toast.makeText(this, "监听端口无效", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                val parts = target.text.toString().split(":")
                val th = parts.getOrNull(0)?.ifBlank { "127.0.0.1" } ?: "127.0.0.1"
                val tp = parts.getOrNull(1)?.toIntOrNull() ?: 80
                val type = if (typeSpin.selectedItemPosition == 0) "local" else "remote"
                app.forwards.upsert(ForwardRule(
                    UUID.randomUUID().toString().replace("-", "").take(12), h.id, type, lp, th, tp
                ))
                refresh()
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun toggle(rule: ForwardRule) {
        val h = currentHost() ?: return
        if (ForwardManager.isActive(rule.id)) {
            ForwardManager.stop(rule)
            sessions.remove(rule.id)?.close()
            app.forwards.upsert(rule.copy(enabled = false))
            refresh()
            Toast.makeText(this, "已停止：${rule.title}", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "正在启动 ${rule.title}…", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val c = SshClient(h, app.credentials, app.hosts, filesDir)
                c.connect()
                val session = c.currentSession ?: error("无会话")
                ForwardManager.start(session, rule)
                sessions[rule.id] = c
                withContext(Dispatchers.Main) {
                    app.forwards.upsert(rule.copy(enabled = true))
                    refresh()
                    Toast.makeText(this@ForwardingActivity, "已启动：${rule.title}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { Toast.makeText(this@ForwardingActivity, "启动失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(android.R.id.text1)
            val status: TextView = v.findViewById(android.R.id.text2)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH =
            VH(LayoutInflater.from(p.context).inflate(android.R.layout.simple_list_item_2, p, false))
        override fun onBindViewHolder(h: VH, pos: Int) {
            val r = rules[pos]
            h.title.text = r.title
            h.status.text = if (ForwardManager.isActive(r.id)) getString(R.string.forward_running) else getString(R.string.forward_stopped)
            h.itemView.setOnClickListener { toggle(r) }
            h.itemView.setOnLongClickListener {
                AlertDialog.Builder(this@ForwardingActivity).setTitle(r.title)
                    .setItems(arrayOf(getString(R.string.delete))) { _, _ ->
                        ForwardManager.stop(r); sessions.remove(r.id)?.close()
                        app.forwards.remove(r.id); refresh()
                    }.show()
                true
            }
        }
        override fun getItemCount() = rules.size
        fun submit(list: List<ForwardRule>) { rules = list; notifyDataSetChanged() }
    }

    override fun onDestroy() {
        super.onDestroy()
        sessions.values.forEach { it.close() }
    }
}
