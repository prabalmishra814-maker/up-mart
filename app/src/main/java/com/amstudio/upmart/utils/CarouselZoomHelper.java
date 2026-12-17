package com.amstudio.upmart.utils;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Map;
import java.util.WeakHashMap;

public final class CarouselZoomHelper {

    private static final Map<RecyclerView, CarouselState> STATES = new WeakHashMap<>();

    private CarouselZoomHelper() {}

    private static final class CarouselState {
        final int totalItemWidthDp;
        final float maxScale;
        final float minScale;
        final float minAlpha;
        final boolean centerSnapMode;
        boolean initialScrolled = false;

        CarouselState(int totalItemWidthDp, float maxScale, float minScale, float minAlpha, boolean centerSnapMode) {
            this.totalItemWidthDp = totalItemWidthDp;
            this.maxScale = maxScale;
            this.minScale = minScale;
            this.minAlpha = minAlpha;
            this.centerSnapMode = centerSnapMode;
        }
    }

    public static void attach(
            @NonNull RecyclerView rv,
            int totalItemWidthDp,
            float maxScale,
            float minScale,
            float minAlpha,
            boolean centerSnapMode
    ) {
        if (STATES.containsKey(rv)) {
            return;
        }

        CarouselState state = new CarouselState(totalItemWidthDp, maxScale, minScale, minAlpha, centerSnapMode);
        STATES.put(rv, state);

        rv.setClipToPadding(false);
        rv.setClipChildren(false);
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);

        if (centerSnapMode && rv.getOnFlingListener() == null) {
            new LinearSnapHelper().attachToRecyclerView(rv);
        }

        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                applyTransform(recyclerView, state);
            }
        });

        rv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(@NonNull View view) {
                applyTransform(rv, state);
            }

            @Override
            public void onChildViewDetachedFromWindow(@NonNull View view) {}
        });

        rv.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width <= 0) return;

            if (state.centerSnapMode) {
                int sidePadding = Math.max(dpToPx(rv, 12), (width - dpToPx(rv, state.totalItemWidthDp)) / 2);
                if (rv.getPaddingLeft() != sidePadding || rv.getPaddingRight() != sidePadding) {
                    rv.setPadding(sidePadding, rv.getPaddingTop(), sidePadding, rv.getPaddingBottom());
                }
            }

            if (state.centerSnapMode
                    && !state.initialScrolled
                    && rv.getAdapter() != null
                    && rv.getAdapter().getItemCount() >= 3
                    && rv.getLayoutManager() instanceof LinearLayoutManager) {
                state.initialScrolled = true;
                LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                rv.post(() -> {
                    lm.scrollToPositionWithOffset(1, 0);
                    rv.post(() -> applyTransform(rv, state));
                });
            } else {
                rv.post(() -> applyTransform(rv, state));
            }
        });
    }

    public static void refresh(@NonNull RecyclerView rv, boolean resetCenterPosition) {
        CarouselState state = STATES.get(rv);
        if (state == null) return;

        if (resetCenterPosition) {
            state.initialScrolled = false;
        }

        rv.post(() -> {
            int width = rv.getWidth();
            if (state.centerSnapMode && width > 0) {
                int sidePadding = Math.max(dpToPx(rv, 12), (width - dpToPx(rv, state.totalItemWidthDp)) / 2);
                if (rv.getPaddingLeft() != sidePadding || rv.getPaddingRight() != sidePadding) {
                    rv.setPadding(sidePadding, rv.getPaddingTop(), sidePadding, rv.getPaddingBottom());
                }
            }

            if (state.centerSnapMode
                    && !state.initialScrolled
                    && rv.getAdapter() != null
                    && rv.getAdapter().getItemCount() >= 3
                    && rv.getLayoutManager() instanceof LinearLayoutManager) {
                state.initialScrolled = true;
                ((LinearLayoutManager) rv.getLayoutManager()).scrollToPositionWithOffset(1, 0);
            } else if (!state.centerSnapMode
                    && resetCenterPosition
                    && rv.getLayoutManager() instanceof LinearLayoutManager) {
                ((LinearLayoutManager) rv.getLayoutManager()).scrollToPositionWithOffset(0, 0);
            }

            rv.post(() -> applyTransform(rv, state));
        });
    }

    private static void applyTransform(@NonNull RecyclerView rv, @NonNull CarouselState state) {
        int width = rv.getWidth();
        if (width <= 0) return;

        float rvCenter = width / 2.0f;
        float maxDistance = width * 0.48f;

        for (int i = 0; i < rv.getChildCount(); i++) {
            View child = rv.getChildAt(i);
            float childCenter = (child.getLeft() + child.getRight()) / 2.0f;
            float dist = Math.min(maxDistance, Math.abs(rvCenter - childCenter));
            float fraction = maxDistance > 0 ? (dist / maxDistance) : 0f;

            float scale = state.maxScale - (state.maxScale - state.minScale) * fraction;
            float alpha = 1.0f - (1.0f - state.minAlpha) * fraction;

            child.setPivotX(child.getWidth() / 2.0f);
            child.setPivotY(child.getHeight() / 2.0f);
            child.setScaleX(scale);
            child.setScaleY(scale);
            child.setAlpha(alpha);
            child.setTranslationZ((1.0f - fraction) * 8.0f);
        }
    }

    private static int dpToPx(@NonNull View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }
}
