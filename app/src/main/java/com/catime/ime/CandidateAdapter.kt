package com.catime.ime

import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.catime.pinyin.Candidate

class CandidateAdapter(
    private val isGridMode: Boolean = false,
    private val onCandidateClick: (Candidate) -> Unit,
    private val onCandidateLongClick: ((Candidate) -> Boolean)? = null
) : RecyclerView.Adapter<CandidateAdapter.VH>() {

    private var items: List<Candidate> = emptyList()
    private var colors: CatKeyboardColors = CatKeyboardThemes.LIGHT

    fun submitList(newItems: List<Candidate>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun setTheme(newColors: CatKeyboardColors) {
        colors = newColors
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val density = parent.resources.displayMetrics.density
        val tv = TextView(parent.context).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (isGridMode) {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                setPadding((6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt())
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (44 * density).toInt()
                ).apply {
                    val m = (3 * density).toInt()
                    setMargins(m, m, m, m)
                }
            } else {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding((9 * density).toInt(), (1.5f * density).toInt(), (9 * density).toInt(), (1.5f * density).toInt())
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (6 * density).toInt()
                    topMargin = (2 * density).toInt()
                    bottomMargin = (2 * density).toInt()
                }
            }
        }
        return VH(tv)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val tv = holder.textView
        val density = tv.resources.displayMetrics.density
        tv.text = item.text
        if (position == 0 && !isGridMode) {
            val c = colors
            tv.setTextColor(c.firstCandidateText)
            tv.background = GradientDrawable().apply {
                setColor(c.firstCandidateBg)
                cornerRadius = 7f * density
            }
        } else if (isGridMode) {
            val c = colors
            val isFirst = position == 0
            tv.setTextColor(if (isFirst) c.firstCandidateText else c.keyText)
            tv.background = GradientDrawable().apply {
                setColor(if (isFirst) c.firstCandidateBg else c.keyBg)
                cornerRadius = 8f * density
                if (!isFirst) {
                    setStroke((1f * density).toInt().coerceAtLeast(1), c.keyShadow)
                }
            }
        } else {
            tv.setTextColor(colors.candidateText)
            tv.background = null
        }
        tv.setOnClickListener { onCandidateClick(item) }
        tv.setOnLongClickListener {
            onCandidateLongClick?.invoke(item) ?: false
        }
    }

    class VH(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
