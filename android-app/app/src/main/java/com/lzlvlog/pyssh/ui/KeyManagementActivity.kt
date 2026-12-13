package com.lzlvlog.pyssh.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.Host
import com.lzlvlog.pyssh.model.KeyPairInfo
import com.lzlvlog.pyssh.ssh.KeyManager
import com.lzlvlog.pyssh.ssh.SshClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 密钥管理：生成、复制公钥、部署到指定主机、删除。 */
class KeyManagementActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var adapter: Adapter
    private lateinit var emptyView: TextView
    private var keys = listOf<KeyPairInfo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_key_management)
        title = getString(R.string.key_management)

        emptyView = findViewById(R.id.emptyView)
        val recycler = findViewById<RecyclerView>(R.id.keyRecycler)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = Adapter()
        recycler.adapter = adapter
        findViewById<View>(R.id.btnGenerate).setOnClickListener { showGenerate() }
        refresh()
    }

    private fun refresh() {
        keys = app.keys.all()
        adapter.submit(keys)
        emptyView.visibility = if (keys.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showGenerate() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        val name = EditText(this).apply { hint = getString(R.string.key_name); setText("id_ed25519") }
        val pass = EditText(this).apply { hint = getString(R.string.key_passphrase) }
        val types = arrayOf("Ed25519", "RSA 4096")
        box.addView(name); box.addView(pass)
        AlertDialog.Builder(this).setTitle(R.string.generate_key).setView(box)
            .setPositiveButton(R.string.generate_key) { _, _ ->
                val type = if (types[0] == "Ed25519") "ed25519" else "rsa"
                generate(name.text.toString().ifBlank { "id_key" }, type, pass.text.toString())
            }
            .setNeutralButton("选择类型") { _, _ ->
                AlertDialog.Builder(this).setItems(types) { _, w ->
                    showGenerateTyped(name.text.toString(), pass.text.toString(), if (w == 0) "ed25519" else "rsa")
                }.show()
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun showGenerateTyped(name: String, pass: String, type: String) {
        generate(name, type, pass)
    }

    private fun generate(name: String, type: String, pass: String) {
        Toast.makeText(this, "正在生成密钥…", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val (privPem, pubLine) = KeyManager.generate(type, pass.ifBlank { null })
                val id = UUID.randomUUID().toString().replace("-", "").take(12)
                app.credentials.setKeyPem(id, privPem)
                app.keys.add(KeyPairInfo(id, name, type, pubLine, pass.isNotBlank(), System.currentTimeMillis()))
                withContext(Dispatchers.Main) { refresh(); Toast.makeText(this@KeyManagementActivity, "已生成：$name", Toast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { Toast.makeText(this@KeyManagementActivity, "生成失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun copyPubkey(key: KeyPairInfo) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("public key", key.publicKey))
        Toast.makeText(this, "公钥已复制", Toast.LENGTH_SHORT).show()
    }

    private fun deploy(key: KeyPairInfo) {
        val hosts = app.hosts.all()
        if (hosts.isEmpty()) { Toast.makeText(this, "请先添加主机", Toast.LENGTH_SHORT).show(); return }
        val names = hosts.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this).setTitle("部署公钥到服务器").setItems(names) { _, idx ->
            deployTo(hosts[idx], key)
        }.show()
    }

    private fun deployTo(host: Host, key: KeyPairInfo) {
        Toast.makeText(this, "正在部署到 ${host.displayName}…", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            var client: SshClient? = null
            try {
                client = SshClient(host, app.credentials, app.hosts, filesDir)
                client.connect()
                val cmd = KeyManager.deployCommand(key.publicKey)
                val out = client.exec(cmd, 30_000)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@KeyManagementActivity, "公钥已部署${if (out.isNotBlank()) "：$out" else ""}", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { Toast.makeText(this@KeyManagementActivity, "部署失败：${e.message}", Toast.LENGTH_LONG).show() }
            } finally {
                client?.close()
            }
        }
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(android.R.id.text1)
            val meta: TextView = v.findViewById(android.R.id.text2)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH =
            VH(LayoutInflater.from(p.context).inflate(android.R.layout.simple_list_item_2, p, false))
        override fun onBindViewHolder(h: VH, pos: Int) {
            val k = keys[pos]
            h.name.text = "${k.name} (${k.type.uppercase()})"
            h.meta.text = k.publicKey.take(60) + "…"
            h.itemView.setOnClickListener { showKeyMenu(k) }
        }
        override fun getItemCount() = keys.size
        fun submit(list: List<KeyPairInfo>) { keys = list; notifyDataSetChanged() }
    }

    private fun showKeyMenu(key: KeyPairInfo) {
        AlertDialog.Builder(this).setTitle(key.name).setItems(
            arrayOf(getString(R.string.copy_pubkey), getString(R.string.deploy_pubkey), getString(R.string.delete))
        ) { _, w ->
            when (w) {
                0 -> copyPubkey(key)
                1 -> deploy(key)
                2 -> { app.credentials.setKeyPem(key.id, ""); app.keys.remove(key.id); refresh() }
            }
        }.show()
    }
}
