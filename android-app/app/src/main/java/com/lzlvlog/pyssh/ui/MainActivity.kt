package com.lzlvlog.pyssh.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.Host

class MainActivity : AppCompatActivity() {
    private lateinit var adapter: HostAdapter
    private lateinit var emptyView: TextView
    private val app get() = application as App

    companion object {
        const val REQ_EDITOR = 1001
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

    private fun openEditor(id: String?) {
        val intent = Intent(this, HostEditorActivity::class.java)
        if (id != null) intent.putExtra(EXTRA_HOST_ID, id)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_EDITOR)
    }

    private fun openTerminal(host: Host) {
        val intent = Intent(this, TerminalActivity::class.java)
        intent.putExtra(EXTRA_HOST_ID, host.id)
        startActivity(intent)
    }

    private fun openSftp(host: Host) {
        val intent = Intent(this, SftpActivity::class.java)
        intent.putExtra(EXTRA_HOST_ID, host.id)
        startActivity(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EDITOR && resultCode == Activity.RESULT_OK) {
            refresh()
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
        }
    }
}
