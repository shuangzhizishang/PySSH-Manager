package com.lzlvlog.pyssh.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.Host
import com.lzlvlog.pyssh.ssh.HostIo

class MainActivity : AppCompatActivity() {
    private lateinit var adapter: HostAdapter
    private lateinit var emptyView: TextView
    private val app get() = application as App

    companion object {
        const val REQ_EDITOR = 1001
        const val REQ_PICK_IMPORT = 1002
        const val REQ_PICK_EXPORT = 1003
        const val EXTRA_HOST_ID = "host_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        title = getString(R.string.hosts)

        emptyView = findViewById(R.id.emptyView)
        val recycler = findViewById<RecyclerView>(R.id.hostRecycler)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = HostAdapter(
            mutableListOf(),
            onOpenTerminal = { openTerminal(it) },
            onOpenSftp = { openSftp(it) },
            onEdit = { openEditor(it.id) },
        )
        recycler.adapter = adapter

        findViewById<FloatingActionButton>(R.id.addHostFab).setOnClickListener { openEditor(null) }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val list = app.hosts.all()
        adapter.submit(list)
        emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menuCommandLibrary -> startActivity(Intent(this, CommandLibraryActivity::class.java))
            R.id.menuKeyManagement -> startActivity(Intent(this, KeyManagementActivity::class.java))
            R.id.menuForwarding -> startActivity(Intent(this, ForwardingActivity::class.java))
            R.id.menuAiSettings -> startActivity(Intent(this, AiSettingsActivity::class.java))
            R.id.menuImportExport -> showImportExport()
            R.id.menuSync -> showSync()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun showImportExport() {
        AlertDialog.Builder(this).setTitle(R.string.import_export)
            .setItems(arrayOf(getString(R.string.import_config), "导出 OpenSSH config", getString(R.string.export_config))) { _, which ->
                when (which) {
                    0 -> pickImport()
                    1 -> exportConfig("openssh")
                    2 -> exportConfig("json")
                }
            }.show()
    }

    private fun showSync() {
        AlertDialog.Builder(this).setTitle(R.string.sync_config)
            .setMessage("把主机清单导出成 JSON 文件，可在网盘/共享盘共享；在另一台设备上用『导入配置』合并。\n密码不写入文件，需在每台设备单独填写。")
            .setPositiveButton(R.string.export_config) { _, _ -> exportConfig("json") }
            .setNeutralButton(R.string.import_config) { _, _ -> pickImport() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun pickImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_PICK_IMPORT)
    }

    /** ACTION_CREATE_DOCUMENT 让用户选择保存位置。 */
    private fun exportConfig(format: String) {
        val name = if (format == "json") "pyssh-hosts.json" else "pyssh-config"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (format == "json") "application/json" else "text/plain"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        pendingExportFormat = format
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_PICK_EXPORT)
    }

    private var pendingExportFormat = "json"

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri: Uri = data.data ?: return
        when (requestCode) {
            REQ_EDITOR -> { refresh(); Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show() }
            REQ_PICK_IMPORT -> importFrom(uri)
            REQ_PICK_EXPORT -> exportTo(uri, pendingExportFormat)
        }
    }

    private fun importFrom(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: Exception) {
            Toast.makeText(this, "读取失败：${e.message}", Toast.LENGTH_SHORT).show(); return
        } ?: return
        val result = if (text.trimStart().startsWith("{") && text.contains("\"hosts\"") ||
            text.trimStart().startsWith("[") && !text.contains("Host ")) {
            HostIo.importJson(text)
        } else {
            HostIo.parseOpenSshConfig(text)
        }
        if (result.hosts.isEmpty()) {
            Toast.makeText(this, result.messages.firstOrNull() ?: "未解析到主机", Toast.LENGTH_LONG).show()
            return
        }
        val (merged, added) = HostIo.merge(app.hosts.all(), result.hosts)
        app.hosts.replaceAll(merged)
        refresh()
        Toast.makeText(this, "导入 ${result.hosts.size} 台，新增 $added 台", Toast.LENGTH_LONG).show()
    }

    private fun exportTo(uri: Uri, format: String) {
        val hosts = app.hosts.all()
        val text = if (format == "json") HostIo.exportJson(hosts) else HostIo.exportOpenSshConfig(hosts)
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, "已导出 ${hosts.size} 台主机", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "导出失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openEditor(id: String?) {
        val intent = Intent(this, HostEditorActivity::class.java)
        if (id != null) intent.putExtra(EXTRA_HOST_ID, id)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_EDITOR)
    }

    private fun openTerminal(host: Host) {
        startActivity(Intent(this, TerminalActivity::class.java).putExtra(EXTRA_HOST_ID, host.id))
    }

    private fun openSftp(host: Host) {
        startActivity(Intent(this, SftpActivity::class.java).putExtra(EXTRA_HOST_ID, host.id))
    }
}
