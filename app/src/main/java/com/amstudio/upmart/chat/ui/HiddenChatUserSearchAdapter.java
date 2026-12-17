package com.amstudio.upmart.chat.ui;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.List;

public class HiddenChatUserSearchAdapter extends RecyclerView.Adapter<HiddenChatUserSearchAdapter.ViewHolder> {

    public interface OnUserActionListener {
        void onMessageClick(@NonNull ChatProfile profile);
        default void onMoreClick(@NonNull ChatProfile profile, @NonNull View anchor) {}
    }

    private final List<ChatProfile> items = new ArrayList<>();
    private final OnUserActionListener listener;
    private final boolean showMoreMenu;

    public HiddenChatUserSearchAdapter(@NonNull OnUserActionListener listener) {
        this(listener, true);
    }

    public HiddenChatUserSearchAdapter(@NonNull OnUserActionListener listener, boolean showMoreMenu) {
        this.listener = listener;
        this.showMoreMenu = showMoreMenu;
    }

    public void submitList(@NonNull List<ChatProfile> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_hidden_chat_user_search, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ChatProfile profile = items.get(position);
        holder.tvUsername.setText(profile.getHandle());

        if (!TextUtils.isEmpty(profile.displayName)) {
            holder.tvDisplayName.setText(profile.displayName);
            holder.tvDisplayName.setVisibility(View.VISIBLE);
        } else {
            holder.tvDisplayName.setVisibility(View.GONE);
        }

        HiddenChatAvatarHelper.bindAvatar(
                holder.itemView.getContext(),
                holder.ivAvatar,
                profile.avatarUrl,
                profile.displayName,
                profile.username
        );

        holder.btnMessage.setEnabled(!profile.isBlockedByMe);
        holder.btnMessage.setText(profile.isBlockedByMe ? "Blocked" : "Chat");
        holder.btnMessage.setOnClickListener(v -> listener.onMessageClick(profile));
        holder.itemView.setOnClickListener(v -> {
            if (!profile.isBlockedByMe) listener.onMessageClick(profile);
        });
        holder.btnMore.setVisibility(showMoreMenu ? View.VISIBLE : View.GONE);
        holder.btnMore.setOnClickListener(v -> listener.onMoreClick(profile, holder.btnMore));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivAvatar;
        final TextView tvUsername;
        final TextView tvDisplayName;
        final MaterialButton btnMessage;
        final ImageButton btnMore;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivAvatar = itemView.findViewById(R.id.iv_user_avatar);
            tvUsername = itemView.findViewById(R.id.tv_user_username);
            tvDisplayName = itemView.findViewById(R.id.tv_user_display_name);
            btnMessage = itemView.findViewById(R.id.btn_message_user);
            btnMore = itemView.findViewById(R.id.btn_user_more);
        }
    }
}
