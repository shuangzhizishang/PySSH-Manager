package com.lzlvlog.pyssh.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.data.HostStore
import com.lzlvlog.pyssh.model.Host

class HostEditorActivity : AppCompatActivity() {
    private val app get() = application as App
    private var editingId: String? = null
    private var keyUri: String = ""

    private lateinit var editLabel: EditText
    private lateinit var editHostname: EditText
    private lateinit var editPort: EditText
    private lateinit var editUsername: EditText
    private lateinit var editPassword: EditText
    private lateinit var editPassphrase: EditText
    private lateinit var authGroup: RadioGroup
    private lateinit var passwordLayout: com.google.android.material.textfield.TextInputLayout
    private lateinit var keyArea: LinearLayout
    private lateinit var keyPathLabel: TextView
    private lateinit var switchVerify: SwitchMaterial
    private lateinit var btnDelete: Button
    private lateinit var editTags: EditText
    private lateinit var jumpSpinner: Spinner
    private var jumpHosts = listOf<com.lzlvlog.pyssh.model.Host>()

    companion object {
        const val REQ_PICK_KEY = 2001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_host_editor)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        editLabel = findViewById(R.id.editLabel)
        editHostname = findViewById(R.id.editHostname)
        editPort = findViewById(R.id.editPort)
        editUsername = findViewById(R.id.editUsername)
        editPassword = findViewById(R.id.editPassword)
        editPassphrase = findViewById(R.id.editPassphrase)
        authGroup = findViewById(R.id.authGroup)
        passwordLayout = findViewById(R.id.passwordLayout)
        keyArea = findViewById(R.id.keyArea)
        keyPathLabel = findViewById(R.id.keyPathLabel)
        switchVerify = findViewById(R.id.switchVerify)
        btnDelete = findViewById(R.id.btnDelete)
        editTags = findViewById(R.id.editTags)
        jumpSpinner = findViewById(R.id.jumpSpinner)

        editingId = intent.getStringExtra(MainActivity.EXTRA_HOST_ID)

        // 跳板机候选：其他主机 + "无"
        jumpHosts = app.hosts.all().filter { it.id != editingId }
        val jumpNames = listOf(getString(R.string.none)) + jumpHosts.map { it.displayName }
        jumpSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, jumpNames)

        editingId?.let { load(it) }

        authGroup.setOnCheckedChangeListener { _, checkedId ->
            val isKey = checkedId == R.id.radioKey
            passwordLayout.visibility = if (isKey) android.view.View.GONE else android.view.View.VISIBLE
            keyArea.visibility = if (isKey) android.view.View.VISIBLE else android.view.View.GONE
        }

        findViewById<Button>(R.id.btnPickKey).setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PICK_KEY)
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }
        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        btnDelete.setOnClickListener { confirmDelete() }
    }

    private fun load(id: String) {
        val host = app.hosts.get(id) ?: return
        editLabel.setText(host.label)
        editHostname.setText(host.hostname)
        editPort.setText(host.port.toString())
        editUsername.setText(host.username)
        keyUri = host.keyUri
        if (keyUri.isNotBlank()) keyPathLabel.text = "私钥：$keyUri"
        switchVerify.isChecked = host.verifyHostKey
        editTags.setText(host.tags.joinToString(","))
        val jumpIdx = jumpHosts.indexOfFirst { it.id == host.jumpHostId }
        jumpSpinner.setSelection(if (jumpIdx >= 0) jumpIdx + 1 else 0)
        if (host.authType == "key") authGroup.check(R.id.radioKey) else authGroup.check(R.id.radioPassword)
        // 密码/口令不回显，留空表示不修改
    }

    private fun save() {
        val hostname = editHostname.text.toString().trim()
        if (hostname.isBlank()) {
            editHostname.error = "请填写主机地址"
            return
        }
        val port = editPort.text.toString().trim().toIntOrNull() ?: 22
        val username = editUsername.text.toString().trim().ifBlank { "root" }
        val isKey = authGroup.checkedRadioButtonId == R.id.radioKey
        val id = editingId ?: HostStore.makeId()
        val tags = editTags.text.toString().split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val jumpId = jumpSpinner.selectedItemPosition.let { pos ->
            if (pos > 0) jumpHosts.getOrNull(pos - 1)?.id ?: "" else ""
        }
        if (jumpId == id) {
            Toast.makeText(this, "主机不能把自己设为跳板机", Toast.LENGTH_SHORT).show()
            return
        }

        val host = Host(
            id = id,
            label = editLabel.text.toString().trim(),
            hostname = hostname,
            port = port,
            username = username,
            authType = if (isKey) "key" else "password",
            keyUri = keyUri,
            verifyHostKey = switchVerify.isChecked,
            lastConnectedAt = app.hosts.get(id)?.lastConnectedAt ?: 0L,
            tags = tags,
            jumpHostId = jumpId,
        )

        if (isKey) {
            if (keyUri.isBlank()) {
                Toast.makeText(this, "请选择私钥文件", Toast.LENGTH_SHORT).show()
                return
            }
            // 读取私钥内容加密保存
            try {
                val pem = contentResolver.openInputStream(Uri.parse(keyUri))?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IllegalStateException("读取私钥失败")
                app.credentials.setPrivateKey(id, pem)
                app.credentials.setPassphrase(id, editPassphrase.text.toString())
            } catch (e: Exception) {
                Toast.makeText(this, "私钥读取失败：${e.message}", Toast.LENGTH_LONG).show()
                return
            }
        } else {
            val password = editPassword.text.toString()
            if (password.isNotBlank() || editingId == null) {
                app.credentials.set(id, password)
            }
        }

        if (editingId == null) app.hosts.add(host) else app.hosts.update(host)
        setResult(Activity.RESULT_OK)
        finish()
    }

    private fun confirmDelete() {
        val host = app.hosts.get(editingId ?: return) ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.confirm_delete_host, host.displayName))
            .setPositiveButton(R.string.delete) { _, _ ->
                app.hosts.remove(host.id)
                app.credentials.delete(host.id)
                setResult(Activity.RESULT_OK)
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_KEY && resultCode == Activity.RESULT_OK) {
            data?.data?.let { uri ->
                // 授予持久读取权限，便于后续连接复用
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {
                }
                keyUri = uri.toString()
                keyPathLabel.text = "私钥：$keyUri"
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
