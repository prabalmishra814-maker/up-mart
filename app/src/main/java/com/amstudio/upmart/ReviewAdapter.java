package com.amstudio.upmart;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RatingBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.models.ReviewModel;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ReviewAdapter extends RecyclerView.Adapter<ReviewAdapter.ReviewViewHolder> {

    private final List<ReviewModel> reviewList;

    public ReviewAdapter(List<ReviewModel> reviewList) {
        this.reviewList = reviewList;
    }

    @NonNull
    @Override
    public ReviewViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_review, parent, false);
        return new ReviewViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ReviewViewHolder holder, int position) {
        ReviewModel review = reviewList.get(position);
        int stars = Math.max(1, Math.min(5, review.getRating()));

        String rawName = review.getUserName() != null ? review.getUserName().trim() : "";
        String displayName = rawName.isEmpty() || "null".equalsIgnoreCase(rawName) ? "UP Mart Customer" : rawName;
        holder.tvUserName.setText(displayName);
        holder.tvAvatarInitial.setText(String.valueOf(Character.toUpperCase(displayName.charAt(0))));

        holder.ratingBar.setRating(stars);
        holder.tvRatingBadge.setText(stars + " ★");
        holder.tvRatingBadge.setBackgroundTintList(ColorStateList.valueOf(getRatingColor(stars)));

        String rawComment = review.getComment() != null ? review.getComment().trim() : "";
        if ("null".equalsIgnoreCase(rawComment)) {
            rawComment = "";
        }

        String headline = getHeadlineForRating(stars);
        String bodyComment = rawComment;
        int newlineIdx = rawComment.indexOf('\n');
        if (newlineIdx > 0) {
            String firstLine = rawComment.substring(0, newlineIdx).trim();
            String rest = rawComment.substring(newlineIdx + 1).trim();
            if (!firstLine.isEmpty() && firstLine.length() <= 65) {
                headline = firstLine;
                bodyComment = rest;
            }
        }

        holder.tvReviewHeadline.setText(headline);
        if (bodyComment.isEmpty() || bodyComment.equalsIgnoreCase(headline)) {
            holder.tvComment.setVisibility(View.GONE);
        } else {
            holder.tvComment.setVisibility(View.VISIBLE);
            holder.tvComment.setText(bodyComment);
        }

        holder.tvDate.setText(formatReviewDate(review.getCreatedAt()));
    }

    private int getRatingColor(int stars) {
        if (stars >= 5) return Color.parseColor("#059669");
        if (stars == 4) return Color.parseColor("#10B981");
        if (stars == 3) return Color.parseColor("#D97706");
        if (stars == 2) return Color.parseColor("#EA580C");
        return Color.parseColor("#DC2626");
    }

    private String getHeadlineForRating(int stars) {
        if (stars >= 5) return "Super! Terrific purchase";
        if (stars == 4) return "Very Good • Worth buying";
        if (stars == 3) return "Good • Fair quality";
        if (stars == 2) return "Could be better";
        return "Not satisfied";
    }

    private String formatReviewDate(String createdAt) {
        if (createdAt == null || createdAt.trim().isEmpty()) return "";
        String raw = createdAt.trim();
        if (raw.length() >= 10) {
            String datePart = raw.substring(0, 10);
            try {
                SimpleDateFormat inFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                SimpleDateFormat outFmt = new SimpleDateFormat("dd MMM yyyy", Locale.getDefault());
                Date parsed = inFmt.parse(datePart);
                if (parsed != null) {
                    return outFmt.format(parsed);
                }
            } catch (Exception ignored) {}
            return datePart;
        }
        return raw;
    }

    @Override
    public int getItemCount() {
        return reviewList != null ? reviewList.size() : 0;
    }

    public static class ReviewViewHolder extends RecyclerView.ViewHolder {
        TextView tvUserName, tvDate, tvComment, tvRatingBadge, tvReviewHeadline, tvAvatarInitial;
        RatingBar ratingBar;

        public ReviewViewHolder(@NonNull View itemView) {
            super(itemView);
            tvUserName = itemView.findViewById(R.id.tv_user_name);
            tvDate = itemView.findViewById(R.id.tv_review_date);
            tvComment = itemView.findViewById(R.id.tv_comment);
            tvRatingBadge = itemView.findViewById(R.id.tv_rating_badge);
            tvReviewHeadline = itemView.findViewById(R.id.tv_review_headline);
            tvAvatarInitial = itemView.findViewById(R.id.tv_avatar_initial);
            ratingBar = itemView.findViewById(R.id.rating_bar);
        }
    }
}
