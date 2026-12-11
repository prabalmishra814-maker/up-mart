package com.amstudio.lightbasket.utils;

import com.amstudio.lightbasket.models.CartItem;
import com.amstudio.lightbasket.models.ProductModel;
import java.util.ArrayList;
import java.util.List;

public class CartManager {
    private static CartManager instance;
    private List<CartItem> cartItems;

    private CartManager() {
        cartItems = new ArrayList<>();
    }

    public static synchronized CartManager getInstance() {
        if (instance == null) {
            instance = new CartManager();
        }
        return instance;
    }

    public void setCartItems(List<CartItem> items) {
        this.cartItems = items;
    }

    public List<CartItem> getCartItems() {
        return cartItems;
    }

    public void addItem(ProductModel product, int quantity) {
        for (CartItem item : cartItems) {
            boolean sameProduct = item.getProduct().getProductId().equals(product.getProductId());
            
            String size1 = ProductModel.getCleanSize(item.getProduct().getSize());
            String size2 = ProductModel.getCleanSize(product.getSize());
            boolean sameSize = size1.equalsIgnoreCase(size2);

            if (sameProduct && sameSize) {
                item.setQuantity(item.getQuantity() + quantity);
                return;
            }
        }
        cartItems.add(new CartItem(product, quantity));
    }

    public void updateQuantity(int position, int delta) {
        if (position >= 0 && position < cartItems.size()) {
            CartItem item = cartItems.get(position);
            int newQty = item.getQuantity() + delta;
            if (newQty > 0) {
                item.setQuantity(newQty);
            }
        }
    }

    public void updateQuantityByProductId(String productId, String size, int newQty) {
        for (CartItem item : cartItems) {
            String itemSize = ProductModel.getCleanSize(item.getProduct().getSize());
            String targetSize = ProductModel.getCleanSize(size);
            
            if (item.getProduct().getProductId().equals(productId) && itemSize.equalsIgnoreCase(targetSize)) {
                item.setQuantity(newQty);
                return;
            }
        }
    }

    public void removeItem(int position) {
        if (position >= 0 && position < cartItems.size()) {
            cartItems.remove(position);
        }
    }

    public void clear() {
        cartItems.clear();
    }

    public int getTotalMrp() {
        double total = 0;
        for (CartItem item : cartItems) {
            double mrp = PriceUtils.parsePrice(item.getProduct().getEffectiveMrp());
            if (mrp <= 0) {
                mrp = PriceUtils.parsePrice(item.getProduct().getEffectiveSellingPrice());
            }
            total += mrp * item.getQuantity();
        }
        return (int) Math.round(total);
    }

    public int getTotalSellingPrice() {
        double total = 0;
        for (CartItem item : cartItems) {
            total += PriceUtils.parsePrice(item.getProduct().getEffectiveSellingPrice()) * item.getQuantity();
        }
        return (int) Math.round(total);
    }

    public int getTotalDiscount() {
        return Math.max(0, getTotalMrp() - getTotalSellingPrice());
    }

    public int getTotalItemCount() {
        int total = 0;
        if (cartItems != null) {
            for (CartItem item : cartItems) {
                total += item.getQuantity();
            }
        }
        return total;
    }

    public boolean hasDeliveryChargeableItem() {
        if (cartItems == null || cartItems.isEmpty()) {
            return false;
        }
        for (CartItem item : cartItems) {
            if (item.getProduct() != null && item.getProduct().isDeliveryChargeApplicable()) {
                return true;
            }
        }
        return false;
    }
}

