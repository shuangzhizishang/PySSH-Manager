package com.lzlvlog.pyssh.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lzlvlog.pyssh.App
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.CommandEntry

/** 命令库：收藏 + 历史，可搜索、再次发送、编辑收藏。 */
class CommandLibraryActivity : AppCompatActivity() {
    private val app get() = application as App
    private lateinit var adapter: Adapter
    private lateinit var emptyView: TextView
    private var items = listOf<CommandEntry>()
    private var showFavorites = true
    private var query = ""

    companion object {
        const val EXTRA_COMMAND = "result_command"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_command_library)
        title = getString(R.string.command_library)

        emptyView = findViewById(R.id.emptyView)
        val recycler = findViewById<RecyclerView>(R.id.commandRecycler)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = Adapter { entry -> returnCommand(entry.command) }
        recycler.adapter = adapter

        findViewById<RadioGroup>(R.id.kindGroup).setOnCheckedChangeListener { _, id ->
            showFavorites = id == R.id.radioFavorites
            refresh()
        }
        findViewById<EditText>(R.id.searchBox).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s?.toString()?.trim() ?: ""
                refresh()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<View>(R.id.btnAddFavorite).setOnClickListener { showAddFavorite() }
        findViewById<View>(R.id.btnClearHistory).setOnClickListener {
            AlertDialog.Builder(this).setTitle(R.string.clear_history)
                .setMessage("确定清空所有历史？收藏不受影响。")
                .setPositiveButton(R.string.delete) { _, _ -> app.commands.clearHistory(); refresh() }
                .setNegativeButton(R.string.cancel, null).show()
        }
        refresh()
    }

    private fun refresh() {
        val all = if (showFavorites) app.commands.favorites() else app.commands.history()
        items = if (query.isBlank()) all else all.filter {
            it.command.contains(query, true) || it.note.contains(query, true) || it.group.contains(query, true)
        }
        adapter.submit(items)
        emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAddFavorite() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        val cmd = EditText(this).apply { hint = getString(R.string.command_hint) }
        val grp = EditText(this).apply { hint = getString(R.string.group) }
        val note = EditText(this).apply { hint = getString(R.string.note) }
        box.addView(cmd); box.addView(grp); box.addView(note)
        AlertDialog.Builder(this).setTitle(R.string.add_favorite).setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                if (cmd.text.isBlank()) { Toast.makeText(this, "请输入命令", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                app.commands.addFavorite(cmd.text.toString(), grp.text.toString(), note.text.toString())
                refresh()
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun returnCommand(command: String) {
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_COMMAND, command))
        finish()
    }

    inner class Adapter(private val onClick: (CommandEntry) -> Unit) : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val text: TextView = v.findViewById(R.id.cmdText)
            val meta: TextView = v.findViewById(R.id.cmdMeta)
            val row: View = v.findViewById(R.id.cmdRow)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_command, p, false))
        override fun onBindViewHolder(h: VH, pos: Int) {
            val e = items[pos]
            h.text.text = e.command
            h.meta.text = buildString {
                if (e.group.isNotBlank()) append("分组: ${e.group}  ")
                if (e.note.isNotBlank()) append("${e.note}  ")
                if (e.useCount > 0) append("用过 ${e.useCount} 次")
            }
            h.row.setOnClickListener { onClick(e) }
            h.row.setOnLongClickListener {
                if (e.kind == "favorite") {
                    AlertDialog.Builder(this@CommandLibraryActivity).setTitle(e.command)
                        .setItems(arrayOf("编辑备注/分组", "删除收藏")) { _, w ->
                            if (w == 1) { app.commands.remove(e.id); refresh() }
                        }.show()
                }
                true
            }
        }
        override fun getItemCount() = items.size
        fun submit(list: List<CommandEntry>) { items = list; notifyDataSetChanged() }
    }
}
