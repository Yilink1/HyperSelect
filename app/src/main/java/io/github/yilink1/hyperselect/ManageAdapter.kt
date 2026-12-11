package io.github.yilink1.hyperselect

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

data class TextActionItem(
    val label: String,
    val packageName: String,
    val componentName: String,
    val icon: Drawable,
    var isEnabled: Boolean,
    val components: Set<String> = setOf(componentName),
    val appName: String = "",
    var isTileAdded: Boolean = false
)

sealed class ManageRow {
    data class Header(val title: String, val count: Int, val hint: String? = null) : ManageRow()
    data class Pinned(val item: TextActionItem) : ManageRow()
    data class Flowing(val item: TextActionItem) : ManageRow()
    data class Showing(val item: TextActionItem) : ManageRow()
    data class Hidden(val item: TextActionItem) : ManageRow()
    data class Search(val item: TextActionItem, val isPinned: Boolean) : ManageRow()
}

/**
 * 物理触感卡片 + 智能搜索交互列表适配器。
 * 配合顶部双导航分栏，清晰承载「置顶固定」、「常规流动」与「收纳隐藏」列表。
 */
class ManageAdapter(
    private val enablePinnedSection: Boolean = false,
    private val isTileMode: Boolean = false,
    private val supportsDragOrder: Boolean = true,
    private val onRestore: (item: TextActionItem) -> Unit,
    private val onPin: (item: TextActionItem) -> Unit,
    private val onUnpin: (item: TextActionItem) -> Unit,
    private val onStash: (item: TextActionItem) -> Unit,
    private val onStartDrag: (holder: RecyclerView.ViewHolder) -> Unit,
    private val onToggleTileQs: ((item: TextActionItem) -> Unit)? = null,
    private val onItemClick: ((item: TextActionItem) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val TYPE_HEADER = 0
        const val TYPE_PINNED = 1
        const val TYPE_FLOWING = 2
        const val TYPE_SHOWING = 3
        const val TYPE_HIDDEN = 4
        const val TYPE_SEARCH = 5
    }

    private val rows = mutableListOf<ManageRow>()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(newRows: List<ManageRow>) {
        rows.clear()
        rows.addAll(newRows)
        notifyDataSetChanged()
    }


    fun moveItem(fromPosition: Int, toPosition: Int) {
        val row = rows.removeAt(fromPosition)
        rows.add(toPosition, row)
        notifyItemMoved(fromPosition, toPosition)
    }

    private fun bindTileAction(holder: ItemViewHolder, item: TextActionItem) {
        if (!isTileMode || !item.isEnabled) {
            holder.btnTileAction.visibility = View.GONE
            holder.btnTileAction.setOnClickListener(null)
            return
        }
        holder.btnTileAction.visibility = View.VISIBLE
        val ctx = holder.itemView.context
        if (item.isTileAdded) {
            holder.btnTileAction.setBackgroundResource(R.drawable.bg_btn_pill_neutral)
            holder.btnTileAction.setTextColor(ContextCompat.getColor(ctx, R.color.hyper_pill_grey_text))
            holder.btnTileAction.setText(R.string.action_remove_tile_compact)
        } else {
            holder.btnTileAction.setBackgroundResource(R.drawable.bg_btn_pill_primary)
            holder.btnTileAction.setTextColor(ContextCompat.getColor(ctx, R.color.hyper_pill_blue_text))
            holder.btnTileAction.setText(R.string.action_add_tile)
        }
        holder.btnTileAction.setOnClickListener {
            onToggleTileQs?.invoke(item)
        }
    }

    fun getItem(position: Int): ManageRow? = rows.getOrNull(position)

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is ManageRow.Header -> TYPE_HEADER
        is ManageRow.Pinned -> TYPE_PINNED
        is ManageRow.Flowing -> TYPE_FLOWING
        is ManageRow.Showing -> TYPE_SHOWING
        is ManageRow.Hidden -> TYPE_HIDDEN
        is ManageRow.Search -> TYPE_SEARCH
    }

    class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvHeaderTitle: TextView = view.findViewById(R.id.tvHeaderTitle)
        val tvHeaderCount: TextView = view.findViewById(R.id.tvHeaderCount)
        val tvHeaderHint: TextView = view.findViewById(R.id.tvHeaderHint)
    }

    class ItemViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivAppIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val tvAppLabel: TextView = view.findViewById(R.id.tvAppLabel)
        val tvPackageName: TextView = view.findViewById(R.id.tvPackageName)
        val ivDragHandle: ImageView = view.findViewById(R.id.ivDragHandle)
        val btnUnpin: TextView = view.findViewById(R.id.btnUnpin)
        val btnPin: TextView = view.findViewById(R.id.btnPin)
        val btnRestore: ImageView = view.findViewById(R.id.btnRestore)
        val btnTileAction: TextView = view.findViewById(R.id.btnTileAction)
        val layoutSearchActions: View = view.findViewById(R.id.layoutSearchActions)
        val btnSearchPin: TextView = view.findViewById(R.id.btnSearchPin)
        val btnSearchHide: TextView = view.findViewById(R.id.btnSearchHide)
        val btnSearchRestore: TextView = view.findViewById(R.id.btnSearchRestore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderViewHolder(inflater.inflate(R.layout.item_manage_header, parent, false))
        } else {
            ItemViewHolder(inflater.inflate(R.layout.item_manage_row, parent, false))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is HeaderViewHolder) {
            val header = rows[position] as? ManageRow.Header ?: return
            holder.tvHeaderTitle.text = header.title
            holder.tvHeaderCount.text = "${header.count}"
            if (!header.hint.isNullOrBlank()) {
                holder.tvHeaderHint.text = header.hint
                holder.tvHeaderHint.visibility = View.VISIBLE
            } else {
                holder.tvHeaderHint.visibility = View.GONE
            }
            return
        }

        val itemHolder = holder as? ItemViewHolder ?: return

        // 重置动画位移、缩放及层级，防止复用残留
        itemHolder.itemView.animate().cancel()
        itemHolder.itemView.translationX = 0f
        itemHolder.itemView.translationZ = 0f
        itemHolder.itemView.scaleX = 1f
        itemHolder.itemView.scaleY = 1f

        itemHolder.ivAppIcon.background = null
        if (isTileMode) {
            val pad = (6 * itemHolder.itemView.resources.displayMetrics.density).toInt()
            itemHolder.ivAppIcon.setPadding(pad, pad, pad, pad)
        } else {
            itemHolder.ivAppIcon.setPadding(0, 0, 0, 0)
        }

        when (val row = rows[position]) {
            is ManageRow.Header -> {}

            is ManageRow.Pinned -> {
                val item = row.item
                itemHolder.itemView.alpha = 1.0f
                itemHolder.ivAppIcon.setImageDrawable(item.icon)
                itemHolder.tvAppLabel.text = item.label
                itemHolder.tvPackageName.text = if (isTileMode && item.appName.isNotBlank()) item.appName else item.packageName

                itemHolder.ivDragHandle.visibility =
                    if (isTileMode || !supportsDragOrder) View.GONE else View.VISIBLE
                itemHolder.btnUnpin.visibility = View.VISIBLE
                itemHolder.btnPin.visibility = View.GONE
                itemHolder.btnRestore.visibility = View.GONE
                itemHolder.layoutSearchActions.visibility = View.GONE
                bindTileAction(itemHolder, item)

                itemHolder.btnUnpin.setOnClickListener { onUnpin(item) }
                itemHolder.ivDragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onStartDrag(itemHolder)
                    }
                    false
                }
                itemHolder.itemView.setOnClickListener(null)
            }

            is ManageRow.Flowing -> {
                val item = row.item
                itemHolder.itemView.alpha = 1.0f
                itemHolder.ivAppIcon.setImageDrawable(item.icon)
                itemHolder.tvAppLabel.text = item.label
                itemHolder.tvPackageName.text = if (isTileMode && item.appName.isNotBlank()) item.appName else item.packageName

                itemHolder.ivDragHandle.visibility = View.GONE
                itemHolder.btnUnpin.visibility = View.GONE
                itemHolder.btnPin.visibility = View.VISIBLE
                itemHolder.btnRestore.visibility = View.GONE
                itemHolder.layoutSearchActions.visibility = View.GONE

                itemHolder.btnPin.setOnClickListener { onPin(item) }
                bindTileAction(itemHolder, item)
                if (isTileMode && onItemClick != null) {
                    itemHolder.itemView.setOnClickListener { onItemClick.invoke(item) }
                } else {
                    itemHolder.itemView.setOnClickListener(null)
                }
            }

            is ManageRow.Showing -> {
                val item = row.item
                itemHolder.itemView.alpha = 1.0f
                itemHolder.ivAppIcon.setImageDrawable(item.icon)
                itemHolder.tvAppLabel.text = item.label
                itemHolder.tvPackageName.text = if (isTileMode && item.appName.isNotBlank()) item.appName else item.packageName

                itemHolder.ivDragHandle.visibility =
                    if (isTileMode || !supportsDragOrder) View.GONE else View.VISIBLE
                itemHolder.btnUnpin.visibility = View.GONE
                itemHolder.btnPin.visibility = View.GONE
                itemHolder.btnRestore.visibility = View.GONE
                itemHolder.layoutSearchActions.visibility = View.GONE
                bindTileAction(itemHolder, item)
                if (isTileMode && onItemClick != null) {
                    itemHolder.itemView.setOnClickListener { onItemClick.invoke(item) }
                } else {
                    itemHolder.itemView.setOnClickListener(null)
                }

                itemHolder.ivDragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onStartDrag(itemHolder)
                    }
                    false
                }
            }

            is ManageRow.Hidden -> {
                val item = row.item
                itemHolder.itemView.alpha = 0.75f
                itemHolder.ivAppIcon.setImageDrawable(item.icon)
                itemHolder.tvAppLabel.text = item.label
                itemHolder.tvPackageName.text = if (isTileMode && item.appName.isNotBlank()) item.appName else item.packageName

                itemHolder.ivDragHandle.visibility = View.GONE
                itemHolder.btnUnpin.visibility = View.GONE
                itemHolder.btnPin.visibility = View.GONE
                itemHolder.btnRestore.visibility = View.VISIBLE
                itemHolder.layoutSearchActions.visibility = View.GONE
                bindTileAction(itemHolder, item)

                val restoreAction = View.OnClickListener { onRestore(item) }
                itemHolder.btnRestore.setOnClickListener(restoreAction)
                itemHolder.itemView.setOnClickListener(restoreAction)
            }

            is ManageRow.Search -> {
                val item = row.item
                itemHolder.ivAppIcon.setImageDrawable(item.icon)
                itemHolder.tvAppLabel.text = item.label
                itemHolder.tvPackageName.text = if (isTileMode && item.appName.isNotBlank()) item.appName else item.packageName

                itemHolder.ivDragHandle.visibility = View.GONE
                itemHolder.btnUnpin.visibility = View.GONE
                itemHolder.btnPin.visibility = View.GONE
                itemHolder.btnRestore.visibility = View.GONE
                if (isTileMode) {
                    itemHolder.layoutSearchActions.visibility = View.GONE
                    bindTileAction(itemHolder, item)
                } else {
                    itemHolder.layoutSearchActions.visibility = View.VISIBLE
                    bindTileAction(itemHolder, item)
                }

                if (item.isEnabled) {
                    itemHolder.itemView.alpha = 1.0f
                    itemHolder.btnSearchHide.visibility = View.VISIBLE
                    itemHolder.btnSearchRestore.visibility = View.GONE

                    if (enablePinnedSection) {
                        itemHolder.btnSearchPin.visibility = View.VISIBLE
                        if (row.isPinned) {
                            itemHolder.btnSearchPin.setText(R.string.action_unpin)
                            itemHolder.btnSearchPin.setOnClickListener { onUnpin(item) }
                        } else {
                            itemHolder.btnSearchPin.setText(R.string.action_pin)
                            itemHolder.btnSearchPin.setOnClickListener { onPin(item) }
                        }
                    } else {
                        itemHolder.btnSearchPin.visibility = View.GONE
                    }

                    itemHolder.btnSearchHide.setOnClickListener { onStash(item) }
                    if (isTileMode && onItemClick != null) {
                        itemHolder.itemView.setOnClickListener { onItemClick.invoke(item) }
                    } else {
                        itemHolder.itemView.setOnClickListener(null)
                    }
                } else {
                    itemHolder.itemView.alpha = 0.75f
                    itemHolder.btnSearchPin.visibility = View.GONE
                    itemHolder.btnSearchHide.visibility = View.GONE
                    itemHolder.btnSearchRestore.visibility = if (isTileMode) View.GONE else View.VISIBLE

                    val restoreAction = View.OnClickListener { onRestore(item) }
                    if (isTileMode) {
                        itemHolder.btnRestore.visibility = View.VISIBLE
                        itemHolder.btnRestore.setOnClickListener(restoreAction)
                    } else {
                        itemHolder.btnSearchRestore.setOnClickListener(restoreAction)
                    }
                    itemHolder.itemView.setOnClickListener(restoreAction)
                }
            }
        }
    }
}
