package com.scriptlauncher.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class LinkAdapter(
    val all: MutableList<SavedLink>,
    private val generalLabel: String,
    private val onOpen: (SavedLink) -> Unit,
    private val onEdit: (SavedLink) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Row {
        data class Header(val title: String) : Row()
        data class Item(val link: SavedLink) : Row()
    }

    class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view as TextView
    }

    class ItemVH(view: View) : RecyclerView.ViewHolder(view) {
        val avatar: TextView = view.findViewById(R.id.tvAvatar)
        val name: TextView = view.findViewById(R.id.tvName)
        val url: TextView = view.findViewById(R.id.tvUrl)
    }

    private var rows: List<Row> = emptyList()

    var query: String = ""
        set(value) {
            field = value
            rebuild()
        }

    init {
        rebuild()
    }

    fun rebuild() {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            all.toList()
        } else {
            all.filter {
                it.name.lowercase().contains(q) ||
                    it.url.lowercase().contains(q) ||
                    it.group.lowercase().contains(q)
            }
        }
        val grouped = filtered.groupBy { it.group }
        val showHeaders = grouped.keys.any { it.isNotBlank() }
        val list = mutableListOf<Row>()
        val ordered = grouped.entries.sortedBy {
            (if (it.key.isBlank()) "0" else "1") + it.key.lowercase()
        }
        for ((group, links) in ordered) {
            if (showHeaders) {
                list.add(Row.Header(if (group.isBlank()) generalLabel else group))
            }
            links.forEach { list.add(Row.Item(it)) }
        }
        rows = list
        notifyDataSetChanged()
    }

    fun linkAt(position: Int): SavedLink? = (rows.getOrNull(position) as? Row.Item)?.link

    fun visibleCount(): Int = rows.count { it is Row.Item }

    fun groups(): List<String> = all.map { it.group }.filter { it.isNotBlank() }.distinct()

    fun add(link: SavedLink) {
        all.add(link)
        rebuild()
    }

    /** Mengembalikan indeks asli di daftar utama (untuk Urungkan). */
    fun remove(link: SavedLink): Int {
        val index = all.indexOf(link)
        if (index >= 0) all.removeAt(index)
        rebuild()
        return index
    }

    fun insertAt(index: Int, link: SavedLink) {
        all.add(index.coerceIn(0, all.size), link)
        rebuild()
    }

    fun replace(old: SavedLink, new: SavedLink) {
        val index = all.indexOf(old)
        if (index >= 0) all[index] = new
        rebuild()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is Row.Header) TYPE_HEADER else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(inflater.inflate(R.layout.item_header, parent, false))
        } else {
            ItemVH(inflater.inflate(R.layout.item_link, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (holder as HeaderVH).title.text = row.title
            is Row.Item -> bindItem(holder as ItemVH, row.link)
        }
    }

    private fun bindItem(holder: ItemVH, link: SavedLink) {
        val uri = Uri.parse(link.url)
        holder.name.text = link.name
        val extra = buildString {
            if (link.chrome) append(" · Chrome")
            if (link.account >= 0) append(" · Akun ${link.account + 1}")
        }
        holder.url.text = "${uri.host.orEmpty()} · …/${uri.lastPathSegment.orEmpty()}$extra"
        holder.avatar.text = link.emoji.ifBlank { link.name.trim().take(1).uppercase() }
        val color = if (link.color != 0) {
            link.color
        } else {
            PALETTE[(link.name.hashCode() and 0x7fffffff) % PALETTE.size]
        }
        (holder.avatar.background.mutate() as GradientDrawable).setColor(color)
        holder.itemView.setOnClickListener { onOpen(link) }
        holder.itemView.setOnLongClickListener {
            onEdit(link)
            true
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1

        val PALETTE = intArrayOf(
            Color.parseColor("#0F9D58"),
            Color.parseColor("#1A73E8"),
            Color.parseColor("#E8710A"),
            Color.parseColor("#9334E6"),
            Color.parseColor("#D93025"),
            Color.parseColor("#00897B")
        )
    }
}
