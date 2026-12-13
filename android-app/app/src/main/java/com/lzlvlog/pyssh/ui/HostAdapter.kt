package com.lzlvlog.pyssh.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.lzlvlog.pyssh.R
import com.lzlvlog.pyssh.model.Host

class HostAdapter(
    private val hosts: MutableList<Host>,
    private val onOpenTerminal: (Host) -> Unit,
    private val onOpenSftp: (Host) -> Unit,
    private val onEdit: (Host) -> Unit,
) : RecyclerView.Adapter<HostAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.hostCard)
        val label: TextView = view.findViewById(R.id.hostLabel)
        val target: TextView = view.findViewById(R.id.hostTarget)
        val btnTerminal: MaterialButton = view.findViewById(R.id.btnTerminal)
        val btnSftp: MaterialButton = view.findViewById(R.id.btnSftp)
        val btnEdit: MaterialButton = view.findViewById(R.id.btnEdit)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_host, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val host = hosts[position]
        holder.label.text = host.displayName
        holder.target.text = buildString {
            append(host.target)
            if (host.tags.isNotEmpty()) append("  [${host.tags.joinToString(",")}]")
            if (host.jumpHostId.isNotBlank()) append("  ⇢跳板")
        }
        holder.btnTerminal.setOnClickListener { onOpenTerminal(host) }
        holder.btnSftp.setOnClickListener { onOpenSftp(host) }
        holder.btnEdit.setOnClickListener { onEdit(host) }
    }

    override fun getItemCount(): Int = hosts.size

    fun submit(list: List<Host>) {
        hosts.clear()
        // 按第一个标签分组排序，组内按最近连接
        hosts.addAll(list.sortedWith(
            compareBy<Host> { it.tags.firstOrNull() ?: "\uffff" }.thenByDescending { it.lastConnectedAt }
        ))
        notifyDataSetChanged()
    }
}
