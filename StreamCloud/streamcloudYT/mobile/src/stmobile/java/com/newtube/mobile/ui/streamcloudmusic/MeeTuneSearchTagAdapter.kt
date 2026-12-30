package com.newtube.mobile.ui.streamcloudmusic

import android.view.ViewGroup
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.RecyclerView
import com.liskovsoft.smartyoutubetv2.common.app.models.search.vineyard.Tag
import com.liskovsoft.smartyoutubetv2.tv.R
import com.liskovsoft.youtubeapi.search.v2.SearchServiceGates

class MeeTuneSearchTagAdapter(
    private val onTagClick: OnTagClickListener?,
    private val onTagLongClick: OnTagLongClickListener?,
    private val onTagInsert: OnTagInsertListener?,
) : RecyclerView.Adapter<MeeTuneSearchTagAdapter.TagViewHolder>() {
    fun interface OnTagClickListener {
        fun onTagClick(tag: Tag)
    }

    fun interface OnTagLongClickListener {
        fun onTagLongClick(tag: Tag): Boolean
    }

    fun interface OnTagInsertListener {
        fun onTagInsert(tag: Tag)
    }

    private val tags = ArrayList<Tag>()
    private var historyMode = false

    fun setHistoryMode(history: Boolean) {
        if (historyMode == history) return
        historyMode = history
        notifyDataSetChanged()
    }

    fun setTags(values: List<Tag>?) {
        tags.clear()
        if (values != null) tags.addAll(values)
        notifyDataSetChanged()
    }

    fun clearTags() {
        tags.clear()
        notifyDataSetChanged()
    }

    fun removeTag(tag: Tag) {
        val index = tags.indexOf(tag)
        if (index >= 0) {
            tags.removeAt(index)
            notifyItemRemoved(index)
        }
    }

    fun isEmpty(): Boolean = tags.isEmpty()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TagViewHolder {
        val composeView = ComposeView(parent.context).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
            )
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                parent.context.resources.displayMetrics.density.let { (52 * it).toInt() },
            )
        }
        return TagViewHolder(composeView)
    }

    override fun onBindViewHolder(holder: TagViewHolder, position: Int) {
        val tag = tags[position]
        holder.bind(
            tag = tag,
            history = historyMode || SearchServiceGates.isHistoryTag(tag.tag),
            onClick = { onTagClick?.onTagClick(tag) },
            onLongClick = { onTagLongClick?.onTagLongClick(tag) == true },
            onInsert = { onTagInsert?.onTagInsert(tag) },
        )
    }

    override fun getItemCount(): Int = tags.size

    class TagViewHolder(private val composeView: ComposeView) : RecyclerView.ViewHolder(composeView) {
        fun bind(
            tag: Tag,
            history: Boolean,
            onClick: () -> Unit,
            onLongClick: () -> Boolean,
            onInsert: () -> Unit,
        ) {
            composeView.setContent {
                SearchTagRow(tag.tag, history, onClick, onLongClick, onInsert)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchTagRow(
    tag: String,
    history: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Boolean,
    onInsert: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .combinedClickable(onClick = onClick, onLongClick = { onLongClick() })
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(if (history) R.drawable.ic_mobile_history else R.drawable.ic_mobile_search),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface_secondary),
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = tag,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onInsert, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_mobile_arrow_insert),
                contentDescription = stringResource(R.string.mobile_search_insert),
                tint = colorResource(R.color.mobile_color_on_surface_secondary),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
