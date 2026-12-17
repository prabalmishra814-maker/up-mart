package com.amstudio.upmart.chat.ui;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.models.ChatConversationItem;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.List;

public class HiddenChatConversationListAdapter extends RecyclerView.Adapter<HiddenChatConversationListAdapter.ViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(@NonNull ChatConversationItem item);
    }

    private final List<ChatConversationItem> items = new ArrayList<>();
    private final OnConversationClickListener listener;

    public HiddenChatConversationListAdapter(@NonNull OnConversationClickListener listener) {
        this.listener = listener;
    }

    public void submitList(@NonNull List<ChatConversationItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_hidden_chat_conversation, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ChatConversationItem item = items.get(position);

        String handle = item.getPeerHandle();
        holder.tvUsername.setText(handle);

        if ("pending".equalsIgnoreCase(item.requestStatus)) {
            holder.tvPreview.setText("Message request • Waiting for acceptance");
        } else if ("image".equalsIgnoreCase(item.lastMessageType)) {
            holder.tvPreview.setText("Photo");
        } else if (!TextUtils.isEmpty(item.lastMessagePreview)) {
            holder.tvPreview.setText(item.lastMessagePreview);
        } else if (!TextUtils.isEmpty(item.lastMessageAt)) {
            holder.tvPreview.setText("New message");
        } else {
            holder.tvPreview.setText("Tap to chat");
        }

        holder.tvTime.setText(HiddenChatTimeUtils.formatChatListTime(item.lastMessageAt));
        holder.viewOnlineDot.setVisibility(item.peerIsOnline ? View.VISIBLE : View.GONE);

        if (item.unreadCount > 0) {
            holder.tvUnread.setText(item.unreadCount > 99 ? "99+" : String.valueOf(item.unreadCount));
            holder.tvUnread.setVisibility(View.VISIBLE);
        } else {
            holder.tvUnread.setVisibility(View.GONE);
        }

        com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper.bindAvatar(
                holder.itemView.getContext(),
                holder.ivAvatar,
                item.peerAvatarUrl,
                item.peerDisplayName,
                item.peerUsername
        );

        holder.itemView.setOnClickListener(v -> listener.onConversationClick(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivAvatar;
        final View viewOnlineDot;
        final TextView tvUsername;
        final TextView tvTime;
        final TextView tvPreview;
        final TextView tvUnread;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivAvatar = itemView.findViewById(R.id.iv_peer_avatar);
            viewOnlineDot = itemView.findViewById(R.id.view_online_dot);
            tvUsername = itemView.findViewById(R.id.tv_peer_username);
            tvTime = itemView.findViewById(R.id.tv_last_msg_time);
            tvPreview = itemView.findViewById(R.id.tv_last_msg_preview);
            tvUnread = itemView.findViewById(R.id.tv_unread_badge);
        }
    }
}
