package com.amstudio.upmart.utils;

import android.content.Context;
import android.widget.ImageView;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.bumptech.glide.Glide;

public class CategoryIconHelper {

    public static int getFallbackIconRes(String categoryName) {
        if (categoryName == null || categoryName.trim().isEmpty()) {
            return R.drawable.ic_category;
        }
        String name = categoryName.trim().toLowerCase();

        if (name.contains("food") || name.contains("snack") || name.contains("burger")
                || name.contains("pizza") || name.contains("eat") || name.contains("cafe")
                || name.contains("sweet") || name.contains("bake") || name.contains("bakery")
                || name.contains("breakfast") || name.contains("meal")) {
            return R.drawable.ic_fastfood;
        } else if (name.contains("groc") || name.contains("staple") || name.contains("veg")
                || name.contains("fruit") || name.contains("dairy") || name.contains("milk")
                || name.contains("spice") || name.contains("oil") || name.contains("atta")
                || name.contains("rice") || name.contains("dal")) {
            return R.drawable.ic_grocery;
        } else if (name.contains("laptop") || name.contains("mobile") || name.contains("phone")
                || name.contains("electr") || name.contains("gadget") || name.contains("tv")
                || name.contains("computer") || name.contains("tablet")) {
            return R.drawable.ic_electronics;
        } else if (name.contains("headphone") || name.contains("earphone") || name.contains("audio")
                || name.contains("speaker") || name.contains("sound")) {
            return R.drawable.ic_headphones;
        } else if (name.contains("camera") || name.contains("photo") || name.contains("lens")) {
            return R.drawable.ic_camera;
        } else if (name.contains("men") || name.contains("man") || name.contains("male")
                || name.contains("shirt") || name.contains("pant") || name.contains("jeans")) {
            return R.drawable.ic_men;
        } else if (name.contains("women") || name.contains("woman") || name.contains("female")
                || name.contains("dress") || name.contains("saree") || name.contains("kurti")) {
            return R.drawable.ic_women;
        } else if (name.contains("beauty") || name.contains("cosmetic") || name.contains("makeup")
                || name.contains("skin") || name.contains("hair") || name.contains("personal")) {
            return R.drawable.ic_beauty;
        } else if (name.contains("kid") || name.contains("child") || name.contains("baby")
                || name.contains("toy")) {
            return R.drawable.ic_kids;
        } else if (name.contains("home") || name.contains("kitchen") || name.contains("decor")
                || name.contains("furnit") || name.contains("appliance") || name.contains("bed")) {
            return R.drawable.ic_home_cat;
        } else if (name.contains("watch") || name.contains("clock") || name.contains("time")) {
            return R.drawable.ic_watch;
        } else if (name.contains("shoe") || name.contains("footwear") || name.contains("sneaker")
                || name.contains("sandal") || name.contains("boot")) {
            return R.drawable.ic_shoes;
        } else if (name.contains("sport") || name.contains("gym") || name.contains("fit")
                || name.contains("game")) {
            return R.drawable.ic_sports;
        } else if (name.contains("water") || name.contains("beverage") || name.contains("drink")
                || name.contains("juice") || name.contains("soda") || name.contains("tea")
                || name.contains("coffee")) {
            return R.drawable.ic_water;
        } else if (name.contains("book") || name.contains("read") || name.contains("stationery")
                || name.contains("pen") || name.contains("paper")) {
            return R.drawable.ic_book;
        } else if (name.contains("bag") || name.contains("backpack") || name.contains("luggage")
                || name.contains("purse")) {
            return R.drawable.ic_backpack;
        } else if (name.contains("car") || name.contains("auto") || name.contains("vehicle")) {
            return R.drawable.ic_car;
        }

        return R.drawable.ic_category;
    }

    /**
     * Returns rich studio category artwork for CategoryFragment grid and trending cards.
     */
    public static int getShowcaseDrawableRes(String categoryName) {
        if (categoryName == null || categoryName.trim().isEmpty()) {
            return R.drawable.img_cat_groceries;
        }
        String name = categoryName.trim().toLowerCase();

        if (name.contains("fruit") || name.contains("veg")) {
            return R.drawable.img_cat_fruits_veg;
        } else if (name.contains("dairy") || name.contains("milk") || name.contains("bakery") || name.contains("cheese")) {
            return R.drawable.img_cat_dairy_bakery;
        } else if (name.contains("fast food") || name.contains("burger") || name.contains("pizza") || name.contains("meal")) {
            return R.drawable.img_cat_fast_food;
        } else if (name.contains("frozen") || name.contains("ice cream")) {
            return R.drawable.ic_trend_frozen;
        } else if (name.contains("beverage") || name.contains("drink") || name.contains("cola") || name.contains("juice")) {
            return R.drawable.img_trend_beverages;
        } else if (name.contains("snack") || name.contains("chips") || name.contains("munch")) {
            return name.contains("beverage") ? R.drawable.img_cat_snacks_bev : R.drawable.ic_trend_snacks;
        } else if (name.contains("personal") || name.contains("shampoo") || name.contains("bath")) {
            return R.drawable.img_cat_personal_care;
        } else if (name.contains("beauty") || name.contains("cosmetic") || name.contains("makeup")) {
            return R.drawable.img_trend_beauty;
        } else if (name.contains("clean") || name.contains("household") || name.contains("detergent")) {
            return R.drawable.img_cat_cleaning;
        } else if (name.contains("kitchen") || name.contains("home") || name.contains("cook")) {
            return R.drawable.img_cat_home_kitchen;
        } else if (name.contains("electr") || name.contains("tech") || name.contains("headphone") || name.contains("mobile")) {
            return R.drawable.img_cat_electronics;
        } else if (name.contains("fashion") || name.contains("cloth") || name.contains("apparel") || name.contains("lifestyle")) {
            return R.drawable.img_cat_fashion;
        } else if (name.contains("health") || name.contains("med") || name.contains("pharma") || name.contains("wellness")) {
            return R.drawable.ic_cat_health_med;
        } else if (name.contains("baby") || name.contains("kid") || name.contains("toy")) {
            return R.drawable.ic_cat_baby_care;
        } else if (name.contains("groc") || name.contains("staple") || name.contains("essential")) {
            return R.drawable.img_cat_groceries;
        }
        return R.drawable.img_cat_groceries;
    }

    public static void loadCategoryIcon(ImageView imageView, String imageUrl, String categoryName) {
        if (imageView == null) return;
        Context context = imageView.getContext();
        if (context == null) return;

        int fallbackIcon = getFallbackIconRes(categoryName);
        imageView.clearColorFilter();

        if (imageUrl != null && !imageUrl.trim().isEmpty()) {
            String trimmedUrl = imageUrl.trim();
            if (trimmedUrl.startsWith("res:")) {
                try {
                    int resId = Integer.parseInt(trimmedUrl.substring(4));
                    imageView.setImageResource(resId);
                } catch (Exception e) {
                    bindFallbackIcon(imageView, context, fallbackIcon);
                }
            } else {
                Glide.with(context)
                        .load(trimmedUrl)
                        .placeholder(fallbackIcon)
                        .error(fallbackIcon)
                        .centerCrop()
                        .into(imageView);
            }
        } else {
            bindFallbackIcon(imageView, context, fallbackIcon);
        }
    }

    private static void bindFallbackIcon(ImageView imageView, Context context, int iconRes) {
        imageView.setImageResource(iconRes);
        if (iconRes == R.drawable.ic_category) {
            imageView.setColorFilter(ContextCompat.getColor(context, R.color.secondary_gray));
        } else {
            imageView.clearColorFilter();
        }
    }
}
