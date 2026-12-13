package com.lzlvlog.pyssh.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.jcraft.jsch.ChannelSftp.LsEntry
import com.lzlvlog.pyssh.R

class FileAdapter(
    private val entries: MutableList<LsEntry>,
    private val onClick: (LsEntry) -> Unit,
    private val onLongClick: (LsEntry) -> Boolean,
) : RecyclerView.Adapter<FileAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val row: LinearLayout = view.findViewById(R.id.fileRow)
        val icon: TextView = view.findViewById(R.id.fileIcon)
        val name: TextView = view.findViewById(R.id.fileName)
        val size: TextView = view.findViewById(R.id.fileSize)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val entry = entries[position]
        val isDir = entry.attrs.isDir
        holder.icon.text = if (isDir) "📁" else "📄"
        holder.name.text = entry.filename
        holder.size.text = if (isDir) "<DIR>" else formatSize(entry.attrs.size)
        holder.row.setOnClickListener { onClick(entry) }
        holder.row.setOnLongClickListener { onLongClick(entry) }
    }

    override fun getItemCount(): Int = entries.size

    fun submit(list: List<LsEntry>) {
        entries.clear()
        entries.addAll(list.filter { it.filename != "." && it.filename != ".." })
        notifyDataSetChanged()
    }

    private fun formatSize(size: Long): String = when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> String.format("%.1f KB", size / 1024.0)
        else -> String.format("%.1f MB", size / 1024.0 / 1024.0)
    }
}
