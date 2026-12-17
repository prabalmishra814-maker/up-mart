package com.amstudio.upmart.chat.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class HiddenChatMessageAdapter extends RecyclerView.Adapter<HiddenChatMessageAdapter.MessageVH> {

    private static final int TYPE_OUTGOING = 1;
    private static final int TYPE_INCOMING = 2;

    public interface OnMessageActionListener {
        void onMessageLongClick(@NonNull ChatMessage message);
        void onImageClick(@NonNull byte[] decryptedBytes);
    }

    private final String currentUserId;
    private final List<ChatMessage> messages = new ArrayList<>();
    private final OnMessageActionListener listener;

    public HiddenChatMessageAdapter(@NonNull String currentUserId, @NonNull OnMessageActionListener listener) {
        this.currentUserId = currentUserId;
        this.listener = listener;
    }

    public void setMessages(@NonNull List<ChatMessage> list) {
        wipeAllFromMemory();
        messages.addAll(list);
        notifyDataSetChanged();
    }

    public void addOrUpdateMessage(@NonNull ChatMessage msg) {
        if (msg.deletedFor != null && msg.deletedFor.contains(currentUserId)) {
            removeMessageById(msg.id);
            return;
        }
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage existing = messages.get(i);
            if (msg.id != null && msg.id.equals(existing.id)) {
                if (TextUtils.isEmpty(msg.content) && !TextUtils.isEmpty(existing.content)) {
                    msg.content = existing.content;
                    msg.decryptionFailed = false;
                }
                if (msg.decryptedImageBytes == null) {
                    msg.decryptedImageBytes = existing.decryptedImageBytes;
                }
                messages.set(i, msg);
                notifyItemChanged(i);
                return;
            }
        }
        messages.add(msg);
        notifyItemInserted(messages.size() - 1);
    }

    public void removeMessageById(@NonNull String messageId) {
        for (int i = 0; i < messages.size(); i++) {
            if (messageId.equals(messages.get(i).id)) {
                clearMessageMemory(messages.get(i));
                messages.remove(i);
                notifyItemRemoved(i);
                return;
            }
        }
    }

    public void wipeAllFromMemory() {
        for (ChatMessage msg : messages) {
            clearMessageMemory(msg);
        }
        messages.clear();
        notifyDataSetChanged();
    }

    @NonNull
    public List<ChatMessage> getMessagesSnapshot() {
        return new ArrayList<>(messages);
    }

    public void markAllOutgoingAsRead() {
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage msg = messages.get(i);
            if (currentUserId.equals(msg.senderId) && !"read".equalsIgnoreCase(msg.status)) {
                msg.status = "read";
                notifyItemChanged(i);
            }
        }
    }

    private void clearMessageMemory(@NonNull ChatMessage msg) {
        msg.content = null;
        if (msg.decryptedImageBytes != null) {
            Arrays.fill(msg.decryptedImageBytes, (byte) 0);
            msg.decryptedImageBytes = null;
        }
    }

    @Override
    public int getItemViewType(int position) {
        ChatMessage msg = messages.get(position);
        return currentUserId.equals(msg.senderId) ? TYPE_OUTGOING : TYPE_INCOMING;
    }

    @NonNull
    @Override
    public MessageVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layoutRes = viewType == TYPE_OUTGOING
                ? R.layout.item_chat_message_outgoing
                : R.layout.item_chat_message_incoming;
        View view = LayoutInflater.from(parent.getContext()).inflate(layoutRes, parent, false);
        return new MessageVH(view, viewType == TYPE_OUTGOING);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageVH holder, int position) {
        ChatMessage msg = messages.get(position);
        Context context = holder.itemView.getContext();

        holder.tvTime.setText(HiddenChatTimeUtils.formatMessageTime(msg.createdAt));

        if (msg.deletedForEveryone) {
            applyTextBubbleStyle(context, holder);
            holder.ivImage.setVisibility(View.GONE);
            holder.tvText.setVisibility(View.VISIBLE);
            holder.tvText.setText("This message was deleted");
            holder.tvText.setTypeface(null, Typeface.ITALIC);
            holder.tvText.setAlpha(0.75f);
        } else if (msg.decryptionFailed) {
            applyTextBubbleStyle(context, holder);
            holder.ivImage.setVisibility(View.GONE);
            holder.tvText.setVisibility(View.VISIBLE);
            holder.tvText.setText("Message unavailable (key reset on device)");
            holder.tvText.setTypeface(null, Typeface.ITALIC);
            holder.tvText.setAlpha(0.75f);
        } else {
            holder.tvText.setTypeface(null, Typeface.NORMAL);
            holder.tvText.setAlpha(1.0f);

            if ("image".equalsIgnoreCase(msg.messageType) && !TextUtils.isEmpty(msg.mediaPath)) {
                holder.bubble.setBackground(null);
                holder.bubble.setPadding(0, 0, 0, 0);
                holder.ivImage.setVisibility(View.VISIBLE);
                holder.tvText.setVisibility(View.GONE);
                bindEncryptedImage(context, holder.ivImage, msg);
            } else {
                applyTextBubbleStyle(context, holder);
                holder.ivImage.setVisibility(View.GONE);
                holder.tvText.setVisibility(View.VISIBLE);
                if (TextUtils.isEmpty(msg.content)
                        && msg.mediaPath != null
                        && msg.mediaPath.startsWith("zim_long_text://")
                        && msg.zimMessage != null) {
                    holder.tvText.setText("Decrypting message...");
                    HiddenChatRepository.getInstance(context).downloadAndDecryptImage(context, msg,
                            new HiddenChatRepository.ResultCallback<>() {
                                @Override
                                public void onSuccess(byte[] plainBytes) {
                                    msg.content = new String(plainBytes, java.nio.charset.StandardCharsets.UTF_8);
                                    msg.decryptedImageBytes = null;
                                    int idx = messages.indexOf(msg);
                                    if (idx >= 0) notifyItemChanged(idx);
                                    else notifyDataSetChanged();
                                }

                                @Override
                                public void onError(@NonNull String message) {
                                    msg.decryptionFailed = true;
                                    int idx = messages.indexOf(msg);
                                    if (idx >= 0) notifyItemChanged(idx);
                                }
                            });
                } else {
                    holder.tvText.setText(msg.content != null ? msg.content : "");
                }
            }
        }

        if (holder.isOutgoing && holder.ivStatus != null) {
            if (msg.deletedForEveryone) {
                holder.ivStatus.setVisibility(View.GONE);
            } else {
                holder.ivStatus.setVisibility(View.VISIBLE);
                String status = msg.status != null ? msg.status : "sent";
                boolean isSeen = "read".equalsIgnoreCase(status) || !TextUtils.isEmpty(msg.readAt);
                if (isSeen) {
                    holder.ivStatus.setImageResource(R.drawable.ic_chat_ticks_double);
                    holder.ivStatus.setColorFilter(ContextCompat.getColor(context, R.color.chat_tick_read));
                } else {
                    holder.ivStatus.setImageResource(R.drawable.ic_chat_ticks_single);
                    holder.ivStatus.setColorFilter(ContextCompat.getColor(context, R.color.chat_tick_default));
                }
            }
        }

        holder.bubble.setOnLongClickListener(v -> {
            listener.onMessageLongClick(msg);
            return true;
        });
        holder.ivImage.setOnLongClickListener(v -> {
            listener.onMessageLongClick(msg);
            return true;
        });
    }

    private void applyTextBubbleStyle(@NonNull Context context, @NonNull MessageVH holder) {
        holder.bubble.setBackgroundResource(holder.isOutgoing
                ? R.drawable.bg_chat_bubble_outgoing
                : R.drawable.bg_chat_bubble_incoming);
        float density = context.getResources().getDisplayMetrics().density;
        int hPad = (int) (10 * density);
        int vPad = (int) (5 * density);
        holder.bubble.setPadding(hPad, vPad, hPad, vPad);
    }

    private void bindEncryptedImage(@NonNull Context context, @NonNull ImageView iv, @NonNull ChatMessage msg) {
        if (msg.decryptedImageBytes != null && msg.decryptedImageBytes.length > 0) {
            Glide.with(context)
                    .load(msg.decryptedImageBytes)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
                    .placeholder(R.color.chat_surface_elevated)
                    .centerCrop()
                    .into(iv);
            iv.setOnClickListener(v -> listener.onImageClick(msg.decryptedImageBytes));
            return;
        }

        iv.setImageResource(R.color.chat_surface_elevated);
        iv.setOnClickListener(null);
        HiddenChatRepository.getInstance(context).downloadAndDecryptImage(context, msg,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(byte[] plainBytes) {
                        msg.decryptedImageBytes = plainBytes;
                        int idx = messages.indexOf(msg);
                        if (idx >= 0) {
                            notifyItemChanged(idx);
                        } else {
                            notifyDataSetChanged();
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        int idx = messages.indexOf(msg);
                        if (idx >= 0) notifyItemChanged(idx);
                    }
                });
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class MessageVH extends RecyclerView.ViewHolder {
        final View bubble;
        final ImageView ivImage;
        final TextView tvText;
        final TextView tvTime;
        final ImageView ivStatus;
        final boolean isOutgoing;

        MessageVH(@NonNull View itemView, boolean isOutgoing) {
            super(itemView);
            this.isOutgoing = isOutgoing;
            bubble = itemView.findViewById(R.id.layout_bubble);
            ivImage = itemView.findViewById(R.id.iv_msg_image);
            tvText = itemView.findViewById(R.id.tv_msg_text);
            tvTime = itemView.findViewById(R.id.tv_msg_time);
            ivStatus = isOutgoing ? itemView.findViewById(R.id.iv_msg_status) : null;
        }
    }
}
