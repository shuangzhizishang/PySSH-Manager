package com.lzlvlog.pyssh.ui

import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.ssh.AnsiParser
import com.lzlvlog.pyssh.ssh.HostKeyUnknownException
import com.lzlvlog.pyssh.ssh.SshClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.OutputStream
import kotlin.coroutines.resume

class TerminalActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var hostId: String
    private var client: SshClient? = null
    private var outputStream: OutputStream? = null
    private val parser = AnsiParser()

    private lateinit var termOutput: TextView
    private lateinit var termInput: EditText
    private lateinit var scroll: ScrollView
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)

        hostId = intent.getStringExtra(MainActivity.EXTRA_HOST_ID) ?: run { finish(); return }
        val host = app.hosts.get(hostId) ?: run { finish(); return }
        title = host.displayName

        termOutput = findViewById(R.id.termOutput)
        termInput = findViewById(R.id.termInput)
        scroll = findViewById(R.id.termScroll)
        progress = findViewById(R.id.connectProgress)
        termOutput.movementMethod = ScrollingMovementMethod()

        appendLine("Connecting to ${host.target} ...")

        findViewById<Button>(R.id.btnSend).setOnClickListener { sendInput() }
        termInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                sendInput(); true
            } else false
        }

        findViewById<Button>(R.id.btnCtrlC).setOnClickListener { sendBytes(byteArrayOf(3)) }
        findViewById<Button>(R.id.btnTab).setOnClickListener { sendBytes(byteArrayOf(9)) }
        findViewById<Button>(R.id.btnEsc).setOnClickListener { sendBytes(byteArrayOf(27)) }
        findViewById<Button>(R.id.btnUp).setOnClickListener { sendBytes("\u001B[A".toByteArray()) }
        findViewById<Button>(R.id.btnDown).setOnClickListener { sendBytes("\u001B[B".toByteArray()) }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            parser.clear(); termOutput.text = ""
        }

        connect()
    }

    /** 在主线程弹窗询问是否信任指纹，挂起等待用户选择 */
    private suspend fun askTrust(fingerprint: String): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Boolean> { cont ->
            AlertDialog.Builder(this@TerminalActivity)
                .setTitle("主机指纹未确认")
                .setMessage(getString(R.string.host_key_unknown, fingerprint))
                .setPositiveButton(R.string.trust) { _, _ -> cont.resume(true) }
                .setNegativeButton(R.string.cancel) { _, _ -> cont.resume(false) }
                .setOnCancelListener { cont.resume(false) }
                .show()
        }
    }

    private fun connect() {
        progress.visibility = android.view.View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            val host = app.hosts.get(hostId) ?: return@launch
            val c = SshClient(host, app.credentials, app.hosts, filesDir)
            client = c
            var trusted = false

            while (true) {
                try {
                    c.connect()
                    break
                } catch (e: HostKeyUnknownException) {
                    if (!askTrust(e.fingerprint)) {
                        withContext(Dispatchers.Main) { finish() }
                        return@launch
                    }
                    c.trustHostKey()
                    trusted = true
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        progress.visibility = android.view.View.GONE
                        appendLine("连接失败：${e.message}")
                        Toast.makeText(this@TerminalActivity, "连接失败：${e.message}", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
            }

            try {
                val out = c.openShell { bytes ->
                    lifecycleScope.launch(Dispatchers.Main) {
                        termOutput.text = parser.append(bytes)
                        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                    }
                }
                outputStream = out
                withContext(Dispatchers.Main) {
                    progress.visibility = android.view.View.GONE
                    appendLine(if (trusted) "已信任主机并连接。" else "已连接。")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progress.visibility = android.view.View.GONE
                    appendLine("打开 Shell 失败：${e.message}")
                }
            }
        }
    }

    private fun sendInput() {
        val text = termInput.text.toString()
        if (text.isEmpty()) return
        sendBytes((text + "\n").toByteArray())
        termInput.setText("")
    }

    private fun sendBytes(bytes: ByteArray) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                outputStream?.write(bytes)
                outputStream?.flush()
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@TerminalActivity, "发送失败：${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun appendLine(line: String) {
        parser.append((line + "\n").toByteArray())
        termOutput.text = parser.snapshot()
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        super.onDestroy()
        client?.close()
    }
}
