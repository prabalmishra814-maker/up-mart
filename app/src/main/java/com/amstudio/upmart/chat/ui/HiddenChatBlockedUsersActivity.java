package com.amstudio.upmart.chat.ui;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.List;

public class HiddenChatBlockedUsersActivity extends AppCompatActivity {

    private TextView tvSubtitle;
    private View layoutEmpty;
    private ProgressBar pbLoading;
    private SwipeRefreshLayout swipeRefresh;
    private BlockedUsersAdapter adapter;
    private final List<BlockedUserItem> blockedList = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_blocked_users);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_blocked_root, R.id.status_bar_bg);

        findViewById(R.id.btn_blocked_back).setOnClickListener(v -> finish());
        tvSubtitle = findViewById(R.id.tv_blocked_header_subtitle);
        layoutEmpty = findViewById(R.id.layout_blocked_empty);
        pbLoading = findViewById(R.id.pb_blocked_loading);
        swipeRefresh = findViewById(R.id.swipe_refresh_blocked);

        RecyclerView rv = findViewById(R.id.rv_blocked_users);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new BlockedUsersAdapter(this::confirmUnblock);
        rv.setAdapter(adapter);

        swipeRefresh.setColorSchemeResources(R.color.chat_accent);
        swipeRefresh.setOnRefreshListener(this::loadBlockedUsers);

        pbLoading.setVisibility(View.VISIBLE);
        loadBlockedUsers();
    }

    private void loadBlockedUsers() {
        HiddenChatRepository.getInstance(this).listBlockedUsers(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<BlockedUserItem> data) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                blockedList.clear();
                if (data != null) {
                    blockedList.addAll(data);
                }
                adapter.notifyDataSetChanged();
                updateUiState();
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                Toast.makeText(HiddenChatBlockedUsersActivity.this, message, Toast.LENGTH_SHORT).show();
                updateUiState();
            }
        });
    }

    private void updateUiState() {
        int count = blockedList.size();
        tvSubtitle.setText(count == 0 ? "None" : count + " blocked");
        layoutEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
    }

    private void confirmUnblock(@NonNull BlockedUserItem item, int position) {
        String handle = !TextUtils.isEmpty(item.username) ? "@" + item.username : "this user";
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_hidden_chat_confirm, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        android.widget.FrameLayout iconBox = dialogView.findViewById(R.id.container_confirm_icon);
        ImageView ivIcon = dialogView.findViewById(R.id.iv_confirm_icon);
        TextView tvTitle = dialogView.findViewById(R.id.tv_confirm_title);
        TextView tvMessage = dialogView.findViewById(R.id.tv_confirm_message);
        MaterialButton btnCancel = dialogView.findViewById(R.id.btn_confirm_cancel);
        MaterialButton btnPositive = dialogView.findViewById(R.id.btn_confirm_positive);

        if (iconBox != null) {
            iconBox.setBackgroundTintList(androidx.core.content.ContextCompat.getColorStateList(this, R.color.chat_accent_soft));
        }
        if (ivIcon != null) {
            ivIcon.setImageResource(R.drawable.ic_person_24);
            ivIcon.setColorFilter(androidx.core.content.ContextCompat.getColor(this, R.color.chat_accent));
        }
        tvTitle.setText("Unblock " + handle + "?");
        tvMessage.setText("They will be able to find you and send you messages again.");
        btnPositive.setText("Unblock");
        btnPositive.setBackgroundTintList(androidx.core.content.ContextCompat.getColorStateList(this, R.color.chat_accent));

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnPositive.setOnClickListener(v -> {
            dialog.dismiss();
            unblockUser(item, position);
        });

        dialog.show();
    }

    private void unblockUser(@NonNull BlockedUserItem item, int position) {
        HiddenChatRepository.getInstance(this).unblockUser(this, item.blockedId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(Void data) {
                        if (isFinishing() || isDestroyed()) return;
                        int idx = blockedList.indexOf(item);
                        if (idx < 0 && position >= 0 && position < blockedList.size()) {
                            idx = position;
                        }
                        if (idx >= 0) {
                            blockedList.remove(idx);
                            adapter.notifyItemRemoved(idx);
                        } else {
                            loadBlockedUsers();
                        }
                        updateUiState();
                        String handle = !TextUtils.isEmpty(item.username) ? "@" + item.username : "User";
                        Toast.makeText(HiddenChatBlockedUsersActivity.this,
                                "Unblocked " + handle, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(HiddenChatBlockedUsersActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private interface OnUnblockClickListener {
        void onUnblock(@NonNull BlockedUserItem item, int position);
    }

    private class BlockedUsersAdapter extends RecyclerView.Adapter<BlockedUsersAdapter.ViewHolder> {

        private final OnUnblockClickListener listener;

        BlockedUsersAdapter(@NonNull OnUnblockClickListener listener) {
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_hidden_chat_blocked_user, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            BlockedUserItem item = blockedList.get(position);
            String handle = !TextUtils.isEmpty(item.username) ? "@" + item.username : "Unknown user";
            holder.tvUsername.setText(handle);

            String dateStr = HiddenChatTimeUtils.formatChatListTime(item.createdAt);
            if (!TextUtils.isEmpty(item.displayName)) {
                holder.tvMeta.setText(TextUtils.isEmpty(dateStr) ? item.displayName : item.displayName + " • " + dateStr);
            } else {
                holder.tvMeta.setText(TextUtils.isEmpty(dateStr) ? "Blocked" : "Blocked • " + dateStr);
            }

            HiddenChatAvatarHelper.bindAvatar(
                    holder.itemView.getContext(),
                    holder.ivAvatar,
                    item.avatarUrl,
                    item.displayName,
                    item.username
            );

            holder.btnUnblock.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    listener.onUnblock(item, pos);
                }
            });
        }

        @Override
        public int getItemCount() {
            return blockedList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivAvatar;
            final TextView tvUsername;
            final TextView tvMeta;
            final MaterialButton btnUnblock;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivAvatar = itemView.findViewById(R.id.iv_blocked_avatar);
                tvUsername = itemView.findViewById(R.id.tv_blocked_username);
                tvMeta = itemView.findViewById(R.id.tv_blocked_meta);
                btnUnblock = itemView.findViewById(R.id.btn_unblock_user);
            }
        }
    }
}
