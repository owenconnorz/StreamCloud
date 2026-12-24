package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.DynamicDrawableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The messages of {@link LiveChatSheet}, as YouTube's: a message is a line (avatar, name, text), a
 * Super Chat, sticker or new member is a card in its own colours. New messages are added at the end
 * via {@link #addItem(ChatItem)} so the sheet can auto-scroll to the newest.
 */
public class LiveChatAdapter extends RecyclerView.Adapter<LiveChatAdapter.VH> {
    private static final int MAX_ROWS = 500;
    private static final int TRIM_ROWS = 100;
    private static final int RANK_COLOR = 0xFFFF0033;
    private static final int MEMBER_HEADER_COLOR = 0xFF0A8043;
    private static final int MEMBER_BODY_COLOR = 0xFF0F9D58;

    private final List<ChatItem> mItems = new ArrayList<>();

    public void setItems(List<ChatItem> items) {
        mItems.clear();
        if (items != null) {
            mItems.addAll(items);
        }
        notifyDataSetChanged();
    }

    /** Append a message; returns the new item count (so the caller can scroll to the last row). */
    public int addItem(ChatItem item, boolean trim) {
        if (item == null) {
            return mItems.size();
        }
        mItems.add(item);
        notifyItemInserted(mItems.size() - 1);
        // #576: scrolled up, rows are kept, so the ones being read don't go; at the bottom again, they do
        if (mItems.size() > (trim ? MAX_ROWS : MAX_ROWS * 6)) { // a busy chat left open for hours
            mItems.subList(0, TRIM_ROWS).clear();
            notifyItemRangeRemoved(0, TRIM_ROWS);
        }
        return mItems.size();
    }

    /** The row of the message with this id, -1 when it isn't here. */
    int indexOf(@Nullable String id) {
        for (int i = mItems.size() - 1; i >= 0 && id != null; i--) {
            if (id.equals(mItems.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @Override
    public int getItemViewType(int position) {
        int type = mItems.get(position).getType();
        boolean card = type == ChatItem.TYPE_PAID || type == ChatItem.TYPE_STICKER || type == ChatItem.TYPE_MEMBER;
        return card ? R.layout.item_mobile_chat_card : R.layout.item_mobile_chat;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(viewType, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(mItems.get(position));
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        super.onViewRecycled(holder);
        holder.recycle();
    }

    static class VH extends RecyclerView.ViewHolder {
        private final ImageView mAvatar;
        private final TextView mMessage;
        @Nullable private final View mHeader; // this and the rest: cards only
        private final TextView mAuthor;
        private final TextView mAmount;
        private final ImageView mImage;

        VH(@NonNull View itemView) {
            super(itemView);
            mAvatar = itemView.findViewById(R.id.chat_avatar);
            mMessage = itemView.findViewById(R.id.chat_message);
            mHeader = itemView.findViewById(R.id.chat_card_header);
            mAuthor = itemView.findViewById(R.id.chat_author);
            mAmount = itemView.findViewById(R.id.chat_amount);
            mImage = itemView.findViewById(R.id.chat_image);
            if (mHeader != null) {
                ((View) mHeader.getParent()).setClipToOutline(true);
            }
        }

        void bind(ChatItem item) {
            loadAvatar(mAvatar, item.getAuthorPhoto());
            String name = item.getType() == ChatItem.TYPE_NOTICE ? null : item.getAuthorName();
            itemView.setOnClickListener(TextUtils.isEmpty(name) ? null : v -> copyName(v.getContext(), name));
            itemView.setClickable(!TextUtils.isEmpty(name));
            if (mHeader != null) {
                bindCard(item);
                return;
            }
            boolean notice = item.getType() == ChatItem.TYPE_NOTICE;
            mAvatar.setVisibility(notice ? View.GONE : View.VISIBLE);
            mMessage.setGravity(notice ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            mMessage.setTextColor(ContextCompat.getColor(itemView.getContext(),
                    notice ? R.color.mobile_color_on_surface_secondary : R.color.mobile_color_on_surface));
            itemView.setBackgroundResource(item.getType() == ChatItem.TYPE_GIFT ? R.color.mobile_color_card : 0);
            bindRow(mMessage, item);
        }

        private void bindCard(ChatItem item) {
            boolean member = item.getType() == ChatItem.TYPE_MEMBER;
            int header = item.getHeaderColor() != 0 ? item.getHeaderColor() : MEMBER_HEADER_COLOR;
            int body = item.getBodyColor() != 0 ? item.getBodyColor() : member ? MEMBER_BODY_COLOR : header;
            int text = item.getTextColor() != 0 ? item.getTextColor() : Color.WHITE;

            mHeader.setBackgroundColor(header);
            mAuthor.setTextColor(text);
            mAuthor.setText(item.getAuthorName());
            mAmount.setTextColor(text);
            setTextOrHide(mAmount, item.getAmount() != null ? item.getAmount() : item.getHeader());
            mMessage.setBackgroundColor(body);
            mMessage.setTextColor(text);
            setTextOrHide(mMessage, message(mMessage, item));

            mImage.setVisibility(TextUtils.isEmpty(item.getImage()) ? View.GONE : View.VISIBLE);
            if (!TextUtils.isEmpty(item.getImage())) {
                Glide.with(itemView.getContext()).load(item.getImage()).into(mImage);
            }
        }

        void recycle() {
            Context context = itemView.getContext().getApplicationContext();
            Glide.with(context).clear(mAvatar);
            if (mImage != null) {
                Glide.with(context).clear(mImage);
            }
        }
    }

    /** #576: a tap on a message copies who wrote it, to answer them. */
    private static void copyName(Context context, String name) {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(name, name));
        if (Build.VERSION.SDK_INT < 33) { // Android 13+ confirms a copy itself
            com.newtube.mobile.ui.common.MobileSnackbar.show(context,
                    context.getString(R.string.mobile_live_chat_name_copied, name));
        }
    }

    static void loadAvatar(ImageView view, @Nullable String url) {
        if (TextUtils.isEmpty(url)) {
            view.setImageResource(R.drawable.ic_watch_channel_placeholder);
            return;
        }
        Glide.with(view.getContext())
                .load(url)
                .circleCrop()
                .placeholder(R.drawable.ic_watch_channel_placeholder)
                .error(R.drawable.ic_watch_channel_placeholder)
                .into(view);
    }

    private static void setTextOrHide(TextView view, @Nullable CharSequence text) {
        view.setText(text);
        view.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
    }

    /** "name  message": the name in its role's colour with its badges, the message with its pictures. */
    static void bindRow(TextView view, ChatItem item) {
        Context context = view.getContext();
        SpannableStringBuilder sb = new SpannableStringBuilder();
        // An Arabic or Hebrew name is set apart (a bidi isolate): it reads right to left on its
        // own instead of turning the row over, which put the name at the far end of the line.
        String author = item.getAuthorName() != null
                ? androidx.core.text.BidiFormatter.getInstance().unicodeWrap(item.getAuthorName()) : "";
        if (!author.isEmpty()) {
            if (item.getRank() != null) {
                append(sb, "👑 " + item.getRank(),
                        new CommentsAdapter.CreatorPillSpan(context, RANK_COLOR, Color.WHITE));
                sb.append(' ');
            }
            int role = item.getAuthorRole();
            append(sb, item.isAuthorVerified() ? author + " ✓" : author, role == ChatItem.ROLE_OWNER
                    ? new CommentsAdapter.CreatorPillSpan(context,
                            ContextCompat.getColor(context, R.color.mobile_color_inverse_surface),
                            ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface))
                    // MEETUBE(live chat, issue #32): YouTube's rows - the name in grey, the message white.
                    : new ForegroundColorSpan(ContextCompat.getColor(context,
                            role == ChatItem.ROLE_MODERATOR ? R.color.mobile_chat_moderator
                                    : role == ChatItem.ROLE_MEMBER ? R.color.mobile_chat_member
                                    : R.color.mobile_color_on_surface_secondary)));
            if (role == ChatItem.ROLE_MODERATOR) {
                Drawable shield = ContextCompat.getDrawable(context, R.drawable.ic_chat_moderator);
                int size = dp(view, 14);
                shield.setBounds(0, 0, size, size);
                sb.append(' ');
                append(sb, "￼", new ImageSpan(shield, imageAlign()));
            }
            if (!TextUtils.isEmpty(item.getBadgeUrl())) {
                sb.append(' ');
                append(sb, "￼", image(view, item.getBadgeUrl(), 16));
            }
            sb.append("  ");
        }
        int start = sb.length();
        sb.append(message(view, item));
        if (item.getType() == ChatItem.TYPE_GIFT) {
            sb.setSpan(new StyleSpan(Typeface.ITALIC), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!TextUtils.isEmpty(item.getImage())) {
                sb.append(' ');
                append(sb, "￼", image(view, item.getImage(), 24));
            }
        }
        view.setText(sb);
    }

    /** The message with its custom emoji as pictures. */
    private static CharSequence message(TextView view, ChatItem item) {
        String text = item.getMessage() != null ? item.getMessage() : "";
        SpannableStringBuilder sb = new SpannableStringBuilder(text);
        for (Map.Entry<String, String> emoji : item.getEmojis().entrySet()) {
            String token = emoji.getKey();
            int at = token.isEmpty() ? -1 : text.indexOf(token);
            while (at >= 0) {
                int end = at + token.length();
                sb.setSpan(image(view, emoji.getValue(), 20), at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                at = text.indexOf(token, end);
            }
        }
        return sb;
    }

    private static void append(SpannableStringBuilder sb, String text, Object span) {
        sb.append(text);
        sb.setSpan(span, sb.length() - text.length(), sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** A picture inside the text: its room is kept from the start, the picture comes when loaded. */
    private static ImageSpan image(TextView view, String url, int sizeDp) {
        int size = dp(view, sizeDp);
        InsetDrawable holder = new InsetDrawable(new ColorDrawable(Color.TRANSPARENT), 0);
        holder.setBounds(0, 0, size, size);
        Glide.with(view.getContext()).load(url).into(new CustomTarget<Drawable>(size, size) {
            @Override
            public void onResourceReady(@NonNull Drawable picture, @Nullable Transition<? super Drawable> transition) {
                holder.setDrawable(picture);
                view.invalidate();
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                holder.setDrawable(new ColorDrawable(Color.TRANSPARENT)); // the bitmap goes back to the pool
            }
        });
        return new ImageSpan(holder, imageAlign());
    }

    private static int imageAlign() {
        return Build.VERSION.SDK_INT >= 29 ? DynamicDrawableSpan.ALIGN_CENTER : DynamicDrawableSpan.ALIGN_BOTTOM;
    }

    private static int dp(View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }
}
