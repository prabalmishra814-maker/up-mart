package com.amstudio.upmart.utils;

import com.amstudio.upmart.models.ProductModel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ProductSearchHelper {

    public static class SearchResult {
        public final List<ProductModel> products;
        public final List<String> relatedTags;
        public final int directMatchCount;

        public SearchResult(List<ProductModel> products, List<String> relatedTags, int directMatchCount) {
            this.products = products;
            this.relatedTags = relatedTags;
            this.directMatchCount = directMatchCount;
        }
    }

    private static class ScoredProduct {
        final ProductModel product;
        final int score;
        final int originalIndex;

        ScoredProduct(ProductModel product, int score, int originalIndex) {
            this.product = product;
            this.score = score;
            this.originalIndex = originalIndex;
        }
    }

    public static SearchResult search(List<ProductModel> allProducts, String rawQuery) {
        if (allProducts == null || allProducts.isEmpty() || rawQuery == null) {
            return new SearchResult(new ArrayList<>(), new ArrayList<>(), 0);
        }

        String query = normalize(rawQuery);
        if (query.isEmpty()) {
            return new SearchResult(new ArrayList<>(), new ArrayList<>(), 0);
        }

        String[] tokens = query.split(" ");
        List<ScoredProduct> directMatches = new ArrayList<>();
        Set<String> matchedIds = new HashSet<>();

        for (int i = 0; i < allProducts.size(); i++) {
            ProductModel product = allProducts.get(i);
            if (product == null) continue;

            int score = computeDirectScore(product, query, tokens);
            if (score > 0) {
                directMatches.add(new ScoredProduct(product, score, i));
                matchedIds.add(buildProductKey(product, i));
            }
        }

        directMatches.sort((a, b) -> {
            int cmp = Integer.compare(b.score, a.score);
            if (cmp != 0) return cmp;
            String nameA = safeLower(a.product.getProductName());
            String nameB = safeLower(b.product.getProductName());
            int lenCmp = Integer.compare(nameA.length(), nameB.length());
            if (lenCmp != 0) return lenCmp;
            return Integer.compare(a.originalIndex, b.originalIndex);
        });

        List<ProductModel> resultProducts = new ArrayList<>();
        Set<String> relatedSubCategories = new LinkedHashSet<>();
        Set<String> relatedCategories = new LinkedHashSet<>();
        Set<String> relatedTags = new LinkedHashSet<>();

        int contextLimit = query.length() == 1 ? 2 : 5;
        for (int i = 0; i < directMatches.size(); i++) {
            ProductModel p = directMatches.get(i).product;
            resultProducts.add(p);

            String subCat = safeTrim(p.getSubCategory());
            String cat = safeTrim(p.getCategory());
            String brand = safeTrim(p.getBrand());

            if (i < contextLimit) {
                if (!subCat.isEmpty()) relatedSubCategories.add(subCat.toLowerCase(Locale.ROOT));
                if (query.length() >= 2 && !cat.isEmpty()) relatedCategories.add(cat.toLowerCase(Locale.ROOT));
            }
            if (relatedTags.size() < 8) {
                if (!subCat.isEmpty()) relatedTags.add(subCat);
                if (!cat.isEmpty() && relatedTags.size() < 8) relatedTags.add(cat);
                if (!brand.isEmpty() && relatedTags.size() < 8) relatedTags.add(brand);
            }
        }

        // Append related products sharing the same subCategory or category so all related items appear
        if (!directMatches.isEmpty()) {
            List<ScoredProduct> relatedMatches = new ArrayList<>();
            for (int i = 0; i < allProducts.size(); i++) {
                ProductModel product = allProducts.get(i);
                if (product == null) continue;
                String key = buildProductKey(product, i);
                if (matchedIds.contains(key)) continue;

                String subCat = safeLower(product.getSubCategory());
                String cat = safeLower(product.getCategory());

                int relScore = 0;
                if (!subCat.isEmpty() && relatedSubCategories.contains(subCat)) {
                    relScore = 140;
                } else if (query.length() >= 2 && !cat.isEmpty() && relatedCategories.contains(cat)) {
                    relScore = 80;
                }

                if (relScore > 0) {
                    relatedMatches.add(new ScoredProduct(product, relScore, i));
                }
            }

            relatedMatches.sort((a, b) -> {
                int cmp = Integer.compare(b.score, a.score);
                if (cmp != 0) return cmp;
                return Integer.compare(a.originalIndex, b.originalIndex);
            });

            for (ScoredProduct sp : relatedMatches) {
                resultProducts.add(sp.product);
            }
        }

        return new SearchResult(resultProducts, new ArrayList<>(relatedTags), directMatches.size());
    }

    private static int computeDirectScore(ProductModel p, String query, String[] tokens) {
        String name = safeLower(p.getProductName());
        String brand = safeLower(p.getBrand());
        String category = safeLower(p.getCategory());
        String subCategory = safeLower(p.getSubCategory());
        String shortDesc = safeLower(p.getShortDescription());
        String desc = safeLower(p.getDescription());
        String size = safeLower(p.getSize());

        int score = 0;

        // 1. Product Name matches (highest priority; prefix/first-letter comes first)
        if (!name.isEmpty()) {
            if (name.equals(query)) {
                score = 2000;
            } else if (name.startsWith(query)) {
                score = 1200;
            } else if (anyWordStartsWith(name, query)) {
                score = 900;
            } else if (name.contains(query)) {
                score = 650;
            }
        }

        // 2. Brand / SubCategory / Category matches
        if (!brand.isEmpty()) {
            if (brand.startsWith(query) || anyWordStartsWith(brand, query)) {
                score = Math.max(score, 560);
            } else if (brand.contains(query)) {
                score = Math.max(score, 390);
            }
        }
        if (!subCategory.isEmpty()) {
            if (subCategory.startsWith(query) || anyWordStartsWith(subCategory, query)) {
                score = Math.max(score, 530);
            } else if (subCategory.contains(query)) {
                score = Math.max(score, 370);
            }
        }
        if (!category.isEmpty()) {
            if (category.startsWith(query) || anyWordStartsWith(category, query)) {
                score = Math.max(score, 490);
            } else if (category.contains(query)) {
                score = Math.max(score, 340);
            }
        }

        // 3. Description / Variant size matches
        if (shortDesc.contains(query) || desc.contains(query) || size.contains(query)) {
            score = Math.max(score, 220);
        }

        // 4. Multi-word token matching
        if (score == 0 && tokens.length > 1) {
            String combined = name + " " + brand + " " + subCategory + " " + category + " " + shortDesc + " " + desc;
            boolean allMatched = true;
            int matchedCount = 0;
            for (String token : tokens) {
                if (token.isEmpty()) continue;
                if (combined.contains(token)) {
                    matchedCount++;
                } else {
                    allMatched = false;
                }
            }
            if (allMatched && matchedCount > 0) {
                score = 320;
            } else if (matchedCount > 0) {
                score = 120 * matchedCount;
            }
        }

        return score;
    }

    private static boolean anyWordStartsWith(String text, String prefix) {
        if (text.isEmpty() || prefix.isEmpty()) return false;
        String[] words = text.split("[\\s,._\\-/()&]+");
        for (String w : words) {
            if (!w.isEmpty() && w.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static String buildProductKey(ProductModel p, int index) {
        if (p.getProductId() != null && !p.getProductId().trim().isEmpty()) {
            return p.getProductId().trim();
        }
        return safeLower(p.getProductName()) + "_" + index;
    }

    private static String normalize(String s) {
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static final String[] NON_FOOD_KEYWORDS = {
            "electronic", "personal care", "cleaning", "household", "dishwash", "detergent",
            "scrubber", "soap", "bathing bar", "shampoo", "conditioner", "face wash",
            "hand wash", "handwash", "body lotion", "skin cream", "face cream", "hair oil",
            "body oil", "beauty", "cosmetic", "fashion", "clothing", "t-shirt", "shirt",
            "jeans", "trouser", "footwear", "shoes", "sneaker", "smartwatch", "earphone",
            "headphone", "mobile", "charger", "usb", "cable", "laptop", "appliance",
            "hardware", "stationery", "toys", "perfume", "deodorant", "toothpaste",
            "toothbrush", "sanitary", "diaper", "toilet", "floor cleaner", "phenyl",
            "glass cleaner", "mosquito", "battery", "bulb", "kitchenware", "utensil"
    };

    private static final String[] PRIORITY_TASTE_KEYWORDS = {
            "fast food", "fastfood", "taste you love", "taste"
    };

    private static final String[] FOOD_KEYWORDS = {
            "fast food", "fastfood", "taste you love", "taste", "food", "snack", "snacks",
            "drink", "drinks", "beverage", "beverages", "pizza", "burger", "burgers",
            "momo", "momos", "noodle", "noodles", "chowmein", "pasta", "biryani", "pulao",
            "roll", "rolls", "wrap", "sandwich", "fries", "paneer", "tikka", "thali",
            "tiffin", "combo meal", "chinese", "south indian", "north indian", "street food",
            "meal", "meals", "breakfast", "lunch", "dinner", "bakery", "cake", "pastry",
            "sweet", "sweets", "mithai", "dessert", "ice cream", "icecream", "juice",
            "shake", "shakes", "coffee", "tea", "chai", "lassi", "cold drink", "soda",
            "chips", "namkeen", "biscuit", "biscuits", "cookie", "cookies", "chocolate",
            "chocolates", "maggi", "soup", "dosa", "idli", "samosa", "kachori", "chaat",
            "paratha", "roti", "naan", "cafe", "restaurant", "khana", "eat", "eatable",
            "dairy", "milk", "curd", "cheese", "butter", "ghee", "bread", "egg", "eggs",
            "chicken", "mutton", "fish", "fruit", "fruits", "vegetable", "vegetables",
            "sabzi", "grocer", "kirana", "grain", "flour", "atta", "rice", "dal",
            "spice", "masala", "sugar", "salt", "oil", "honey", "jam", "sauce",
            "ketchup", "pickle", "dry fruit", "nuts"
    };

    public static boolean isNonFoodText(String rawText) {
        String text = safeLower(rawText);
        if (text.isEmpty()) return false;
        for (String bad : NON_FOOD_KEYWORDS) {
            if (text.contains(bad)) return true;
        }
        return false;
    }

    public static boolean isFoodCategory(String rawText) {
        String text = safeLower(rawText);
        if (text.isEmpty()) return false;
        if (isNonFoodText(text)) return false;
        for (String kw : FOOD_KEYWORDS) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    public static boolean isFoodProduct(ProductModel p) {
        if (p == null) return false;
        String cat = safeLower(p.getCategory());
        String sub = safeLower(p.getSubCategory());
        String name = safeLower(p.getProductName());
        String shortDesc = safeLower(p.getShortDescription());

        if (isNonFoodText(cat) || isNonFoodText(sub) || isNonFoodText(name)) {
            return false;
        }
        if (isFoodCategory(cat) || isFoodCategory(sub)) return true;
        for (String kw : FOOD_KEYWORDS) {
            if (name.contains(kw) || shortDesc.contains(kw)) return true;
        }
        return false;
    }

    public static int getFoodPriority(String rawText) {
        String text = safeLower(rawText);
        if (text.isEmpty()) return 0;
        for (String kw : PRIORITY_TASTE_KEYWORDS) {
            if (text.contains(kw)) return 3;
        }
        if (text.contains("snack") || text.contains("pizza") || text.contains("burger")
                || text.contains("momo") || text.contains("sweet") || text.contains("bakery")
                || text.contains("drink") || text.contains("food") || text.contains("chai")
                || text.contains("cafe") || text.contains("biryani") || text.contains("chaat")) {
            return 2;
        }
        return isFoodCategory(text) ? 1 : 0;
    }
}
