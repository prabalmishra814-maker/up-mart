package com.amstudio.lightbasket.models;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class  ProductModel implements Serializable {
    @SerializedName(value = "product_id", alternate = {"id", "PRODUCT_ID"})
    private String productId;

    @SerializedName(value = "product_name", alternate = {"name"})
    private String productName;

    @SerializedName(value = "product_image", alternate = {"image"})
    private String productImage;

    @SerializedName("product_short_description")
    private String shortDescription;

    @SerializedName("product_category")
    private String category;

    @SerializedName(value = "product_price", alternate = {"price"})
    private String price;

    @SerializedName(value = "product_main_price", alternate = {"main_price"})
    private String mainPrice;

    @SerializedName("product_size")
    private String size;

    @SerializedName("product_description")
    private String description;

    @SerializedName("product_sub_category")
    private String subCategory;

    @SerializedName("product_stock")
    private String stock;

    @SerializedName("product_brand")
    private String brand;

    @SerializedName(value = "product_mrp", alternate = {"mrp", "main_mrp", "PRODUCT_MRP"})
    private String mrp;

    @SerializedName(value = "product_selling_price", alternate = {"selling_price", "main_sale_price", "sale_price", "PRODUCT_SELLING_PRICE"})
    private String sellingPrice;

    @SerializedName("product_image2")
    private String productImage2;

    @SerializedName("product_image3")
    private String productImage3;

    @SerializedName("product_image4")
    private String productImage4;

    @SerializedName("product_image5")
    private String productImage5;

    @SerializedName("product_rating")
    private String rating;

    @SerializedName("product_reviews_count")
    private String reviewsCount;

    @SerializedName("product_sold_count")
    private String soldCount;

    @SerializedName("manufacture_date")
    private String manufactureDate;

    @SerializedName("expiry_date")
    private String expiryDate;

    @SerializedName(value = "is_delivery_charge_applicable", alternate = {"delivery_charge_applicable", "IS_DELIVERY_CHARGE_APPLICABLE"})
    private Boolean isDeliveryChargeApplicable = true;

    public ProductModel() {
    }

    // Getters and Setters
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public String getProductImage() { return productImage; }
    public void setProductImage(String productImage) { this.productImage = productImage; }

    public String getShortDescription() { return shortDescription; }
    public void setShortDescription(String shortDescription) { this.shortDescription = shortDescription; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getPrice() { return price; }
    public void setPrice(String price) { this.price = price; }

    public String getMainPrice() { return mainPrice; }
    public void setMainPrice(String mainPrice) { this.mainPrice = mainPrice; }

    public String getSize() { return size; }
    public void setSize(String size) { this.size = size; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getSubCategory() { return subCategory; }
    public void setSubCategory(String subCategory) { this.subCategory = subCategory; }

    public String getStock() { return stock; }
    public void setStock(String stock) { this.stock = stock; }

    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }

    public String getMrp() { return mrp; }
    public void setMrp(String mrp) { this.mrp = mrp; }

    public String getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(String sellingPrice) { this.sellingPrice = sellingPrice; }

    public String getProductImage2() { return productImage2; }
    public void setProductImage2(String productImage2) { this.productImage2 = productImage2; }

    public String getProductImage3() { return productImage3; }
    public void setProductImage3(String productImage3) { this.productImage3 = productImage3; }

    public String getProductImage4() { return productImage4; }
    public void setProductImage4(String productImage4) { this.productImage4 = productImage4; }

    public String getProductImage5() { return productImage5; }
    public void setProductImage5(String productImage5) { this.productImage5 = productImage5; }

    public String getRating() { return rating; }
    public void setRating(String rating) { this.rating = rating; }

    public String getReviewsCount() { return reviewsCount; }
    public void setReviewsCount(String reviewsCount) { this.reviewsCount = reviewsCount; }

    public String getSoldCount() { return soldCount; }
    public void setSoldCount(String soldCount) { this.soldCount = soldCount; }

    public String getManufactureDate() { return manufactureDate; }
    public void setManufactureDate(String manufactureDate) { this.manufactureDate = manufactureDate; }

    public String getExpiryDate() { return expiryDate; }
    public void setExpiryDate(String expiryDate) { this.expiryDate = expiryDate; }

    public boolean isDeliveryChargeApplicable() {
        return isDeliveryChargeApplicable == null || isDeliveryChargeApplicable;
    }

    public void setDeliveryChargeApplicable(Boolean deliveryChargeApplicable) {
        this.isDeliveryChargeApplicable = deliveryChargeApplicable;
    }

    /**
     * Returns the effective selling (discounted/sale) price.
     * Checks sellingPrice first, then fallback to price.
     */
    public String getEffectiveSellingPrice() {
        if (sellingPrice != null && !sellingPrice.trim().isEmpty()) {
            return sellingPrice;
        }
        if (price != null && !price.trim().isEmpty()) {
            return price;
        }
        return "0";
    }

    /**
     * Returns the effective MRP (original list price).
     * Checks mrp first, then mainPrice, then falls back to getEffectiveSellingPrice().
     */
    public String getEffectiveMrp() {
        if (mrp != null && !mrp.trim().isEmpty()) {
            return mrp;
        }
        if (mainPrice != null && !mainPrice.trim().isEmpty()) {
            return mainPrice;
        }
        return getEffectiveSellingPrice();
    }

    // Variants parsing logic
    public List<SizeVariant> getVariants() {
        if (size == null || size.trim().isEmpty() || size.equalsIgnoreCase("null")) {
            return null;
        }
        return parseVariants(size);
    }

    public static List<SizeVariant> parseVariants(String rawSize) {
        if (rawSize == null || rawSize.trim().isEmpty() || rawSize.equalsIgnoreCase("null") || rawSize.equals("0")) {
            return null;
        }

        String jsonStr = unescapeAndClean(rawSize);
        if (jsonStr.isEmpty()) return null;

        List<SizeVariant> variants = new ArrayList<>();

        try {
            if (jsonStr.startsWith("[")) {
                JSONArray array = new JSONArray(jsonStr);
                SizeVariant lastVariant = null;

                for (int i = 0; i < array.length(); i++) {
                    Object elem = array.get(i);
                    JSONObject obj = null;

                    if (elem instanceof JSONObject) {
                        obj = (JSONObject) elem;
                    } else if (elem instanceof String) {
                        String strElem = unescapeAndClean((String) elem);
                        if (strElem.startsWith("{")) {
                            try {
                                obj = new JSONObject(strElem);
                            } catch (Exception ignored) {}
                        } else if (!strElem.isEmpty() && !strElem.startsWith("[")) {
                            lastVariant = new SizeVariant();
                            lastVariant.sizeName = strElem;
                            variants.add(lastVariant);
                            continue;
                        }
                    }

                    if (obj != null) {
                        String sName = getStringFromJsonObject(obj, "size", "sizeName", "size_name", "variant", "variant_name", "name", "title", "value", "type");
                        String price = getStringFromJsonObject(obj, "sale_price", "variant_sale_price", "price", "selling_price", "sellingPrice", "variant_price", "variantPrice", "main_sale_price");
                        String mrp = getStringFromJsonObject(obj, "mrp", "variant_mrp", "main_mrp", "main_price", "mainPrice", "variantMrp", "product_mrp");
                        String stock = getStringFromJsonObject(obj, "stock", "variant_stock", "variantStock", "quantity", "qty");

                        if (sName != null) sName = unescapeAndClean(sName);

                        if (sName != null && !sName.isEmpty()) {
                            SizeVariant v = new SizeVariant();
                            v.sizeName = sName;
                            v.variantPrice = price;
                            v.variantMrp = mrp;
                            v.variantStock = stock;
                            v.variantSellingPrice = price;
                            variants.add(v);
                            lastVariant = v;
                        } else if (lastVariant != null) {
                            if (price != null && !price.isEmpty()) lastVariant.variantPrice = price;
                            if (mrp != null && !mrp.isEmpty()) lastVariant.variantMrp = mrp;
                            if (stock != null && !stock.isEmpty()) lastVariant.variantStock = stock;
                        }
                    }
                }
            } else if (jsonStr.startsWith("{")) {
                JSONObject obj = new JSONObject(jsonStr);
                String sName = getStringFromJsonObject(obj, "size", "sizeName", "size_name", "variant", "variant_name", "name", "title", "value", "type");
                String price = getStringFromJsonObject(obj, "sale_price", "variant_sale_price", "price", "selling_price", "sellingPrice", "variant_price", "variantPrice", "main_sale_price");
                String mrp = getStringFromJsonObject(obj, "mrp", "variant_mrp", "main_mrp", "main_price", "mainPrice", "variantMrp", "product_mrp");
                String stock = getStringFromJsonObject(obj, "stock", "variant_stock", "variantStock", "quantity", "qty");

                if (sName != null) sName = unescapeAndClean(sName);
                if (sName != null && !sName.isEmpty()) {
                    SizeVariant v = new SizeVariant();
                    v.sizeName = sName;
                    v.variantPrice = price;
                    v.variantMrp = mrp;
                    v.variantStock = stock;
                    v.variantSellingPrice = price;
                    variants.add(v);
                }
            }
        } catch (Exception ignored) {
            // Fallthrough to simple string splitting
        }

        if (variants.isEmpty()) {
            if (!jsonStr.startsWith("{") && !jsonStr.startsWith("[")) {
                String[] parts = jsonStr.split(",");
                for (String part : parts) {
                    String trimmed = unescapeAndClean(part);
                    if (!trimmed.isEmpty() && !trimmed.equalsIgnoreCase("null") && !trimmed.equals("0")) {
                        SizeVariant v = new SizeVariant();
                        v.sizeName = trimmed;
                        variants.add(v);
                    }
                }
            }
        }

        return variants.isEmpty() ? null : variants;
    }

    public static String getCleanSize(String rawSize) {
        if (rawSize == null || rawSize.trim().isEmpty() || rawSize.equalsIgnoreCase("null") || rawSize.equals("0")) {
            return "";
        }
        try {
            List<SizeVariant> variants = parseVariants(rawSize);
            if (variants != null && !variants.isEmpty() && variants.get(0).sizeName != null) {
                String name = variants.get(0).sizeName.trim();
                if (isInvalidSizeName(name)) {
                    return "";
                }
                return name;
            }
            String cleaned = unescapeAndClean(rawSize);
            if (isInvalidSizeName(cleaned)) {
                return "";
            }
            return cleaned;
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isInvalidSizeName(String str) {
        if (str == null) return true;
        String s = str.trim().toUpperCase();
        return s.isEmpty() || s.equalsIgnoreCase("NULL") || s.equals("0") 
                || s.startsWith("VARIANTS") || s.startsWith("{") || s.startsWith("[") 
                || s.startsWith("{\"") || s.startsWith("[\"");
    }

    private static String unescapeAndClean(String str) {
        if (str == null) return "";
        str = str.trim();
        if (str.startsWith("VARIANTS:")) {
            str = str.substring(9).trim();
        }
        if (str.length() >= 2 && str.startsWith("\"") && str.endsWith("\"")) {
            try {
                str = new Gson().fromJson(str, String.class);
            } catch (Exception ignored) {
                str = str.substring(1, str.length() - 1);
            }
            if (str != null) str = str.trim();
        }
        if (str != null && str.startsWith("VARIANTS:")) {
            str = str.substring(9).trim();
        }
        return str != null ? str : "";
    }

    private static String getStringFromJsonObject(JSONObject obj, String... keys) {
        for (String key : keys) {
            if (obj.has(key)) {
                try {
                    String val = obj.getString(key);
                    if (val != null && !val.trim().isEmpty() && !val.equalsIgnoreCase("null")) {
                        return val.trim();
                    }
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    public static class SizeVariant implements Serializable {
        @SerializedName(value = "size", alternate = {"sizeName", "size_name", "variant", "variant_name", "name", "title", "value", "type"})
        public String sizeName;

        @SerializedName(value = "price", alternate = {"sale_price", "variant_sale_price", "selling_price", "sellingPrice", "variant_price", "variantPrice", "main_sale_price"})
        public String variantPrice;

        @SerializedName("stock")
        public String variantStock;

        @SerializedName(value = "mrp", alternate = {"main_mrp", "variant_mrp", "main_price", "mainPrice", "product_mrp", "variant_main_price"})
        public String variantMrp; // Optional MRP for variant

        @SerializedName("variant_selling_price")
        public String variantSellingPrice;

        public String getEffectiveVariantSellingPrice(String fallbackBaseSellingPrice) {
            if (variantSellingPrice != null && !variantSellingPrice.trim().isEmpty() && !variantSellingPrice.equalsIgnoreCase("null")) {
                return variantSellingPrice;
            }
            if (variantPrice != null && !variantPrice.trim().isEmpty() && !variantPrice.equalsIgnoreCase("null")) {
                return variantPrice;
            }
            return fallbackBaseSellingPrice != null ? fallbackBaseSellingPrice : "0";
        }

        public String getEffectiveVariantMrp(String fallbackBaseMrp, String effectiveSellingPrice) {
            if (variantMrp != null && !variantMrp.trim().isEmpty() && !variantMrp.equalsIgnoreCase("null")) {
                return variantMrp;
            }
            if (fallbackBaseMrp != null && !fallbackBaseMrp.trim().isEmpty() && !fallbackBaseMrp.equalsIgnoreCase("null")) {
                return fallbackBaseMrp;
            }
            return effectiveSellingPrice;
        }

        public String getEffectiveVariantStock(String fallbackBaseStock) {
            if (variantStock != null && !variantStock.trim().isEmpty() && !variantStock.equalsIgnoreCase("null")) {
                return variantStock;
            }
            return fallbackBaseStock != null ? fallbackBaseStock : "0";
        }
    }
}

