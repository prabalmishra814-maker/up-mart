package com.amstudio.upmart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;

/**
 * Adapter for the hero banner carousel in CategoryFragment.
 */
public class CategoryHeroAdapter extends RecyclerView.Adapter<CategoryHeroAdapter.ViewHolder> {

    public static class HeroSlide {
        public final String kicker;
        public final String headline;
        public final String subtext;
        public final String ctaText;
        @DrawableRes
        public final int bgDrawableRes;
        @DrawableRes
        public final int artDrawableRes;
        public final boolean showSpark;
        public final boolean offersOnly;
        public final boolean foodOnly;

        public HeroSlide(
                String kicker,
                String headline,
                String subtext,
                String ctaText,
                @DrawableRes int bgDrawableRes,
                @DrawableRes int artDrawableRes,
                boolean showSpark,
                boolean offersOnly,
                boolean foodOnly
        ) {
            this.kicker = kicker;
            this.headline = headline;
            this.subtext = subtext;
            this.ctaText = ctaText;
            this.bgDrawableRes = bgDrawableRes;
            this.artDrawableRes = artDrawableRes;
            this.showSpark = showSpark;
            this.offersOnly = offersOnly;
            this.foodOnly = foodOnly;
        }
    }

    public interface OnSlideClickListener {
        void onSlideClick(HeroSlide slide);
    }

    private final List<HeroSlide> slides;
    private final OnSlideClickListener listener;

    public CategoryHeroAdapter(List<HeroSlide> slides, OnSlideClickListener listener) {
        this.slides = slides;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_cat_hero_slide, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        HeroSlide slide = slides.get(position);
        holder.bgContainer.setBackgroundResource(slide.bgDrawableRes);
        holder.kicker.setText(slide.kicker);
        holder.headline.setText(slide.headline);
        holder.subtext.setText(slide.subtext);
        holder.cta.setText(slide.ctaText);
        holder.spark.setVisibility(slide.showSpark ? View.VISIBLE : View.GONE);
        holder.art.setImageResource(slide.artDrawableRes);

        View.OnClickListener clickListener = v -> {
            if (listener != null) {
                listener.onSlideClick(slide);
            }
        };
        holder.card.setOnClickListener(clickListener);
        holder.cta.setOnClickListener(clickListener);
    }

    @Override
    public int getItemCount() {
        return slides.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final View card;
        final ConstraintLayout bgContainer;
        final TextView kicker;
        final TextView headline;
        final TextView subtext;
        final TextView cta;
        final ImageView spark;
        final ImageView art;

        ViewHolder(View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_hero_slide);
            bgContainer = itemView.findViewById(R.id.cl_hero_bg);
            kicker = itemView.findViewById(R.id.tv_banner_kicker);
            headline = itemView.findViewById(R.id.tv_banner_headline);
            subtext = itemView.findViewById(R.id.tv_banner_subtext);
            cta = itemView.findViewById(R.id.btn_banner_cta);
            spark = itemView.findViewById(R.id.iv_banner_spark);
            art = itemView.findViewById(R.id.iv_hero_art);
        }
    }
}
