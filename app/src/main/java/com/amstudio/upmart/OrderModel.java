package com.amstudio.upmart;

import java.util.ArrayList;
import java.util.List;

public class OrderModel {
    private String orderId;
    private String orderNumber;
    private String date;
    private String productName;
    private String price;
    private int quantity;
    private String status;
    private String imageUrl;
    private String customerName;
    private String customerPhone;
    private String fullAddress;
    private double latitude;
    private double longitude;
    private String paymentMethod;
    private String finalAmount;
    private String replacementReason;
    private String productSize;
    private String productId;
    private boolean isReplacement = false;
    private boolean isCancellation = false;
    private String cancellationReason;

    // Multi-item & tracking enrichments
    private List<String> itemImages = new ArrayList<>();
    private int totalItemsCount = 1;
    private int totalSavings = 0;
    private String placedTimeText = "";
    private String searchableProductNames = "";

    public OrderModel(String orderId, String orderNumber, String date, String productName, String price, int quantity, String status, String imageUrl, String customerName, String customerPhone, String fullAddress, double latitude, double longitude, String paymentMethod, String finalAmount, String replacementReason, String productSize, String productId) {
        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.date = date;
        this.productName = productName;
        this.price = price;
        this.quantity = quantity;
        this.status = status;
        this.imageUrl = imageUrl;
        this.customerName = customerName;
        this.customerPhone = customerPhone;
        this.fullAddress = fullAddress;
        this.latitude = latitude;
        this.longitude = longitude;
        this.paymentMethod = paymentMethod;
        this.finalAmount = finalAmount;
        this.replacementReason = replacementReason;
        this.productSize = productSize;
        this.productId = productId;
        this.isReplacement = false;
        this.isCancellation = false;
        this.totalItemsCount = Math.max(1, quantity);
        if (imageUrl != null && !imageUrl.trim().isEmpty() && !"null".equalsIgnoreCase(imageUrl.trim())) {
            this.itemImages.add(imageUrl);
        }
    }

    public OrderModel(String orderId, String orderNumber, String date, String productName, String price, int quantity, String status, String imageUrl, String customerName, String customerPhone, String fullAddress, double latitude, double longitude, String paymentMethod, String finalAmount, String replacementReason, String productSize, String productId, boolean isReplacement) {
        this(orderId, orderNumber, date, productName, price, quantity, status, imageUrl, customerName, customerPhone, fullAddress, latitude, longitude, paymentMethod, finalAmount, replacementReason, productSize, productId);
        this.isReplacement = isReplacement;
    }

    public OrderModel(String orderId, String orderNumber, String date, String productName, String price, int quantity, String status, String imageUrl, String customerName, String customerPhone, String fullAddress, double latitude, double longitude, String paymentMethod, String finalAmount, String replacementReason, String productSize) {
        this(orderId, orderNumber, date, productName, price, quantity, status, imageUrl, customerName, customerPhone, fullAddress, latitude, longitude, paymentMethod, finalAmount, replacementReason, productSize, "");
    }

    public String getOrderId() { return orderId; }
    public String getOrderNumber() { return orderNumber; }
    public String getDate() { return date; }
    public String getProductName() { return productName; }
    public String getPrice() { return price; }
    public int getQuantity() { return quantity; }
    public String getStatus() { return status; }
    public String getImageUrl() { return imageUrl; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public String getFullAddress() { return fullAddress; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getPaymentMethod() { return paymentMethod; }
    public String getFinalAmount() { return finalAmount; }
    public String getReplacementReason() { return replacementReason; }
    public String getProductSize() { return productSize; }
    public String getProductId() { return productId; }
    public boolean isReplacement() { return isReplacement; }
    public void setReplacement(boolean replacement) { isReplacement = replacement; }
    public boolean isCancellation() { return isCancellation; }
    public void setCancellation(boolean cancellation) { isCancellation = cancellation; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

    public List<String> getItemImages() { return itemImages; }
    public void setItemImages(List<String> itemImages) {
        this.itemImages = itemImages != null ? itemImages : new ArrayList<>();
    }

    public int getTotalItemsCount() { return totalItemsCount; }
    public void setTotalItemsCount(int totalItemsCount) { this.totalItemsCount = Math.max(1, totalItemsCount); }

    public int getTotalSavings() { return totalSavings; }
    public void setTotalSavings(int totalSavings) { this.totalSavings = Math.max(0, totalSavings); }

    public String getPlacedTimeText() { return placedTimeText; }
    public void setPlacedTimeText(String placedTimeText) { this.placedTimeText = placedTimeText != null ? placedTimeText : ""; }

    public String getSearchableProductNames() {
        return searchableProductNames != null && !searchableProductNames.isEmpty()
                ? searchableProductNames
                : (productName != null ? productName : "");
    }
    public void setSearchableProductNames(String searchableProductNames) {
        this.searchableProductNames = searchableProductNames != null ? searchableProductNames : "";
    }
}
