package com.amstudio.lightbasket.utils;

import com.amstudio.lightbasket.OrderModel;
import com.amstudio.lightbasket.models.CategoryModel;
import com.amstudio.lightbasket.models.ProductModel;
import com.amstudio.lightbasket.models.SubCategoryModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DataCache {

    private static DataCache instance;

    private List<ProductModel> cachedProducts = new ArrayList<>();
    private List<CategoryModel> cachedCategories = new ArrayList<>();
    private final Map<Integer, List<SubCategoryModel>> cachedSubCategories = new HashMap<>();
    private List<Map<String, Object>> cachedBanners = new ArrayList<>();
    private final Set<String> cartProductIds = new HashSet<>();
    private final Set<String> wishlistProductIds = new HashSet<>();
    private List<OrderModel> cachedOrders = new ArrayList<>();

    private DataCache() {}

    public static synchronized DataCache getInstance() {
        if (instance == null) {
            instance = new DataCache();
        }
        return instance;
    }

    // Products
    public synchronized boolean hasProducts() {
        return !cachedProducts.isEmpty();
    }

    public synchronized List<ProductModel> getProducts() {
        return new ArrayList<>(cachedProducts);
    }

    public synchronized void setProducts(List<ProductModel> products) {
        this.cachedProducts = products != null ? new ArrayList<>(products) : new ArrayList<>();
    }

    // Categories
    public synchronized boolean hasCategories() {
        return !cachedCategories.isEmpty();
    }

    public synchronized List<CategoryModel> getCategories() {
        return new ArrayList<>(cachedCategories);
    }

    public synchronized void setCategories(List<CategoryModel> categories) {
        this.cachedCategories = categories != null ? new ArrayList<>(categories) : new ArrayList<>();
    }

    // SubCategories
    public synchronized boolean hasSubCategories(int categoryId) {
        List<SubCategoryModel> list = cachedSubCategories.get(categoryId);
        return list != null && !list.isEmpty();
    }

    public synchronized List<SubCategoryModel> getSubCategories(int categoryId) {
        List<SubCategoryModel> list = cachedSubCategories.get(categoryId);
        return list != null ? new ArrayList<>(list) : new ArrayList<>();
    }

    public synchronized void setSubCategories(int categoryId, List<SubCategoryModel> subCategories) {
        if (subCategories != null) {
            cachedSubCategories.put(categoryId, new ArrayList<>(subCategories));
        } else {
            cachedSubCategories.remove(categoryId);
        }
    }

    // Banners
    public synchronized boolean hasBanners() {
        return !cachedBanners.isEmpty();
    }

    public synchronized List<Map<String, Object>> getBanners() {
        return new ArrayList<>(cachedBanners);
    }

    public synchronized void setBanners(List<Map<String, Object>> banners) {
        this.cachedBanners = banners != null ? new ArrayList<>(banners) : new ArrayList<>();
    }

    // Cart Product IDs
    public synchronized Set<String> getCartProductIds() {
        return cartProductIds;
    }

    public synchronized void setCartProductIds(Set<String> ids) {
        cartProductIds.clear();
        if (ids != null) cartProductIds.addAll(ids);
    }

    public synchronized void addCartProductId(String id) {
        if (id != null) cartProductIds.add(id);
    }

    public synchronized void removeCartProductId(String id) {
        if (id != null) cartProductIds.remove(id);
    }

    public synchronized boolean isCartProduct(String id) {
        return id != null && cartProductIds.contains(id);
    }

    // Wishlist Product IDs
    public synchronized Set<String> getWishlistProductIds() {
        return wishlistProductIds;
    }

    public synchronized void setWishlistProductIds(Set<String> ids) {
        wishlistProductIds.clear();
        if (ids != null) wishlistProductIds.addAll(ids);
    }

    public synchronized void addWishlistProductId(String id) {
        if (id != null) wishlistProductIds.add(id);
    }

    public synchronized void removeWishlistProductId(String id) {
        if (id != null) wishlistProductIds.remove(id);
    }

    public synchronized boolean isWishlistProduct(String id) {
        return id != null && wishlistProductIds.contains(id);
    }

    // Orders
    public synchronized boolean hasOrders() {
        return !cachedOrders.isEmpty();
    }

    public synchronized List<OrderModel> getOrders() {
        return new ArrayList<>(cachedOrders);
    }

    public synchronized void setOrders(List<OrderModel> orders) {
        this.cachedOrders = orders != null ? new ArrayList<>(orders) : new ArrayList<>();
    }

    // Clear Cache
    public synchronized void clearAll() {
        cachedProducts.clear();
        cachedCategories.clear();
        cachedSubCategories.clear();
        cachedBanners.clear();
        cartProductIds.clear();
        wishlistProductIds.clear();
        cachedOrders.clear();
    }
}
