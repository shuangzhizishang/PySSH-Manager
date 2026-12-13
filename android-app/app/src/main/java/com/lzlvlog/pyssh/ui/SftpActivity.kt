package com.lzlvlog.pyssh.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelSftp.LsEntry
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.ssh.HostKeyUnknownException
import com.lzlvlog.pyssh.ssh.SshClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class SftpActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var hostId: String
    private var client: SshClient? = null
    private var jumpClientRef: SshClient? = null
    private var sftp: ChannelSftp? = null

    private var currentPath = "."
    private val entries = mutableListOf<LsEntry>()
    private lateinit var adapter: FileAdapter
    private lateinit var pathText: TextView
    private lateinit var progress: ProgressBar

    companion object {
        const val REQ_PICK_UPLOAD = 3001
        const val REQ_PICK_DOWNLOAD_DIR = 3002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sftp)

        hostId = intent.getStringExtra(MainActivity.EXTRA_HOST_ID) ?: run { finish(); return }
        val host = app.hosts.get(hostId) ?: run { finish(); return }
        title = "${host.displayName} · 文件传输"

        pathText = findViewById(R.id.pathText)
        progress = findViewById(R.id.sftpProgress)

        val recycler = findViewById<RecyclerView>(R.id.fileRecycler)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = FileAdapter(
            entries,
            onClick = { entry ->
                if (entry.attrs.isDir) {
                    currentPath = joinPath(currentPath, entry.filename)
                    listDir()
                } else {
                    Toast.makeText(this, "长按文件可下载", Toast.LENGTH_SHORT).show()
                }
            },
            onLongClick = { entry -> showFileMenu(entry); true },
        )
        recycler.adapter = adapter

        findViewById<Button>(R.id.btnParent).setOnClickListener {
            currentPath = if (currentPath == "." || currentPath == "/") "/" else {
                val idx = currentPath.lastIndexOf('/')
                if (idx <= 0) "/" else currentPath.substring(0, idx)
            }
            listDir()
        }
        findViewById<Button>(R.id.btnHome).setOnClickListener { currentPath = "."; listDir() }
        findViewById<Button>(R.id.btnRefresh).setOnClickListener { listDir() }
        findViewById<Button>(R.id.btnMkdir).setOnClickListener { showMkdirDialog() }
        findViewById<Button>(R.id.btnUpload).setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PICK_UPLOAD)
        }

        connectAndList()
    }

    private fun connectAndList() {
        progress(true)
        lifecycleScope.launch(Dispatchers.IO) {
            val host = app.hosts.get(hostId) ?: return@launch
            var jump: SshClient? = null
            try {
                if (host.jumpHostId.isNotBlank()) {
                    app.hosts.get(host.jumpHostId)?.let { jh ->
                        jump = SshClient(jh, app.credentials, app.hosts, filesDir).also { it.connect() }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { fail(e) }; return@launch
            }
            val c = SshClient(host, app.credentials, app.hosts, filesDir, jumpClient = jump)
            client = c
            jumpClientRef = jump
            var trusted = false
            while (true) {
                try {
                    c.connect(); break
                } catch (e: HostKeyUnknownException) {
                    val ok = withContext(Dispatchers.Main) { askTrust(e.fingerprint) }
                    if (!ok) { withContext(Dispatchers.Main) { finish() }; return@launch }
                    c.trustHostKey(); trusted = true
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { fail(e) }; return@launch
                }
            }
            try {
                sftp = c.openSftp()
                withContext(Dispatchers.Main) {
                    progress(false)
                    if (trusted) Toast.makeText(this@SftpActivity, "已信任主机", Toast.LENGTH_SHORT).show()
                    listDir()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { fail(e) }
            }
        }
    }

    private suspend fun askTrust(fingerprint: String): Boolean = suspendCancellableCoroutine { cont ->
        AlertDialog.Builder(this)
            .setTitle("主机指纹未确认")
            .setMessage(getString(R.string.host_key_unknown, fingerprint))
            .setPositiveButton(R.string.trust) { _, _ -> cont.resume(true) }
            .setNegativeButton(R.string.cancel) { _, _ -> cont.resume(false) }
            .setOnCancelListener { if (cont.isActive) cont.resume(false) }
            .show()
    }

    private fun listDir() {
        progress(true)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val channel = sftp ?: error("未连接")
                val resolved = channel.pwd()
                val list = channel.ls(currentPath).filterIsInstance<LsEntry>().sortedWith { a, b ->
                    when {
                        a.attrs.isDir && !b.attrs.isDir -> -1
                        !a.attrs.isDir && b.attrs.isDir -> 1
                        else -> a.filename.compareTo(b.filename, ignoreCase = true)
                    }
                }
                withContext(Dispatchers.Main) {
                    currentPath = resolved
                    pathText.text = resolved
                    adapter.submit(list)
                    progress(false)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progress(false)
                    Toast.makeText(this@SftpActivity, "列目录失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showFileMenu(entry: LsEntry) {
        val items = if (entry.attrs.isDir) {
            arrayOf("进入目录", "重命名", "删除")
        } else {
            arrayOf("下载到本机", "重命名", "删除")
        }
        AlertDialog.Builder(this)
            .setTitle(entry.filename)
            .setItems(items) { _, which ->
                when (items[which]) {
                    "进入目录" -> { currentPath = joinPath(currentPath, entry.filename); listDir() }
                    "下载到本机" -> pickDownloadDir(entry.filename)
                    "重命名" -> showRenameDialog(entry.filename)
                    "删除" -> confirmDelete(entry.filename, entry.attrs.isDir)
                }
            }
            .show()
    }

    private fun showMkdirDialog() {
        val input = EditText(this).apply { hint = "目录名" }
        AlertDialog.Builder(this)
            .setTitle(R.string.mkdir)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) return@setPositiveButton
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        sftp?.mkdir(joinPath(currentPath, name))
                        withContext(Dispatchers.Main) { listDir() }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { Toast.makeText(this@SftpActivity, "创建失败：${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showRenameDialog(old: String) {
        val input = EditText(this).apply { setText(old) }
        AlertDialog.Builder(this)
            .setTitle(R.string.rename)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isBlank() || newName == old) return@setPositiveButton
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        sftp?.rename(joinPath(currentPath, old), joinPath(currentPath, newName))
                        withContext(Dispatchers.Main) { listDir() }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { Toast.makeText(this@SftpActivity, "重命名失败：${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(name: String, isDir: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage("确定删除「$name」？")
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val path = joinPath(currentPath, name)
                        if (isDir) sftp?.rmdir(path) else sftp?.rm(path)
                        withContext(Dispatchers.Main) { listDir() }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { Toast.makeText(this@SftpActivity, "删除失败：${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri = data.data ?: return
        when (requestCode) {
            REQ_PICK_UPLOAD -> upload(uri)
            REQ_PICK_DOWNLOAD_DIR -> download(pendingDownloadName, uri)
        }
    }

    private var pendingDownloadName = ""

    private fun pickDownloadDir(fileName: String) {
        pendingDownloadName = fileName
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_PICK_DOWNLOAD_DIR)
    }

    private fun upload(uri: Uri) {
        progress(true)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val name = getDisplayName(uri) ?: "upload.bin"
                val channel = sftp ?: error("未连接")
                contentResolver.openInputStream(uri).use { input ->
                    channel.put(input, joinPath(currentPath, name))
                }
                withContext(Dispatchers.Main) {
                    progress(false)
                    Toast.makeText(this@SftpActivity, "已上传：$name", Toast.LENGTH_SHORT).show()
                    listDir()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progress(false)
                    Toast.makeText(this@SftpActivity, "上传失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun download(remoteName: String, targetUri: Uri) {
        progress(true)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val channel = sftp ?: error("未连接")
                contentResolver.openOutputStream(targetUri).use { out ->
                    channel.get(joinPath(currentPath, remoteName), out)
                }
                withContext(Dispatchers.Main) {
                    progress(false)
                    Toast.makeText(this@SftpActivity, "已下载：$remoteName", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progress(false)
                    Toast.makeText(this@SftpActivity, "下载失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun getDisplayName(uri: Uri): String? {
        val cursor = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && it.moveToFirst()) return it.getString(idx)
        }
        return uri.lastPathSegment
    }

    private fun fail(e: Exception) {
        progress(false)
        Toast.makeText(this, "连接失败：${e.message}", Toast.LENGTH_LONG).show()
        pathText.text = getString(R.string.error_prefix, e.message ?: "")
    }

    private fun progress(show: Boolean) {
        progress.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun joinPath(base: String, name: String): String {
        if (name == "." || name == "..") return "$base/$name"
        return when {
            base == "." -> name
            base == "/" -> "/$name"
            else -> "$base/$name"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { sftp?.disconnect() }
        client?.close()
        jumpClientRef?.close()
    }
}
