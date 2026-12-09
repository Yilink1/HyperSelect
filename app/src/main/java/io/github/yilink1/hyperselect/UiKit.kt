package io.github.yilink1.hyperselect

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat

/** dp -> px（取整）。 */
internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

/** 自定义 View 里直接用 dp()。 */
internal fun View.dp(value: Int): Int = context.dp(value)

internal data class PopupMenuItem(
    val label: String,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val action: () -> Unit
)

/**
 * 统一的下拉菜单：圆角面板 + 若干文字项，右对齐锚点。
 * 首页与三个管理页共用，避免每个页面各维护一份 XML。
 */
internal fun Activity.showPopupMenu(anchor: View, items: List<Pair<String, () -> Unit>>) {
    showPopupMenuItems(anchor, items.map { PopupMenuItem(label = it.first, action = it.second) })
}

internal fun Activity.showPopupMenuItems(anchor: View, items: List<PopupMenuItem>) {
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_menu_popup)
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }
    val popup = PopupWindow(content, dp(196), ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
        elevation = dp(16).toFloat()
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        isOutsideTouchable = true
    }

    val textColor = ContextCompat.getColor(this, R.color.hyper_text_primary)
    val accentColor = ContextCompat.getColor(this, R.color.hyper_accent)
    val sidePadding = dp(14)
    for (item in items) {
        val checked = item.checked
        val row: View = if (checked == null) {
            TextView(this).apply {
                text = item.label
                textSize = 15f
                setTextColor(textColor)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(sidePadding, 0, sidePadding, 0)
            }
        } else {
            val labelView = TextView(this).apply {
                text = item.label
                textSize = 15f
                setTextColor(if (checked) accentColor else textColor)
                isSingleLine = true
            }
            val checkView = ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(accentColor)
                visibility = if (checked) View.VISIBLE else View.INVISIBLE
            }
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(sidePadding, 0, sidePadding, 0)
                addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    checkView,
                    LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(8) }
                )
            }
        }
        row.apply {
            isEnabled = item.enabled
            alpha = if (item.enabled) 1f else 0.38f
            if (item.enabled) {
                setBackgroundResource(R.drawable.bg_item_ripple)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    popup.dismiss()
                    item.action()
                }
            } else {
                isClickable = false
                isFocusable = false
            }
        }
        content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
    }

    popup.showAsDropDown(anchor, 0, dp(4), Gravity.END)
}

internal data class HelpFeatureItem(
    val iconRes: Int,
    val title: String,
    val subtitle: String
)

/** 底部圆角说明面板（图文卡片式）。 */
internal fun Activity.showFeatureHelpSheet(title: String, items: List<HelpFeatureItem>, footerHint: String? = null) {
    val dialogView = layoutInflater.inflate(R.layout.dialog_feature_help, null)
    val dialog = AlertDialog.Builder(this).setView(dialogView).create()

    dialogView.findViewById<TextView>(R.id.tvHelpTitle)?.text = title
    val container = dialogView.findViewById<LinearLayout>(R.id.llHelpItems)
    container?.removeAllViews()

    val rowTopMargin = if (items.size <= 3) dp(22) else dp(16)
    items.forEach { item ->
        val row = layoutInflater.inflate(R.layout.item_dialog_help_row, container, false)
        (row.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = rowTopMargin
        val accent = ContextCompat.getColor(this, R.color.hyper_accent)
        row.findViewById<ImageView>(R.id.ivHelpIcon).apply {
            setImageResource(item.iconRes)
            setColorFilter(accent)
        }
        row.findViewById<TextView>(R.id.tvHelpItemTitle).text = item.title
        row.findViewById<TextView>(R.id.tvHelpItemSub).text = item.subtitle
        container?.addView(row)
    }

    dialogView.findViewById<TextView>(R.id.tvHelpFooterHint)?.apply {
        if (footerHint != null) {
            text = footerHint
            visibility = View.VISIBLE
        } else {
            visibility = View.GONE
        }
    }

    dialogView.findViewById<View>(R.id.btnHelpConfirm).setOnClickListener { dialog.dismiss() }

    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setDimAmount(0.45f)
        window.setGravity(Gravity.BOTTOM)
        window.setWindowAnimations(android.R.style.Animation_InputMethod)
        val margin = dp(16)
        window.setLayout(
            resources.displayMetrics.widthPixels - margin * 2,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val lp = window.attributes
        lp.y = margin
        window.attributes = lp
    }
}
