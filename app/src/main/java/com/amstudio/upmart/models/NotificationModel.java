package com.amstudio.upmart.models;

import com.google.gson.annotations.SerializedName;

public class NotificationModel {
    @SerializedName("id")
    private long id;

    @SerializedName("user_id")
    private String userId;

    @SerializedName("title")
    private String title;

    @SerializedName("message")
    private String message;

    @SerializedName("order_id")
    private String orderId;

    @SerializedName("is_read")
    private boolean isRead;

    @SerializedName("created_at")
    private String createdAt;

    // Transient UI fields populated by enriching from Orders / Products
    private transient String resolvedOrderId;
    private transient String orderNumber;
    private transient String orderStatus;
    private transient String finalAmount;
    private transient String deliveryOtp;
    private transient String productId;
    private transient String productName;
    private transient String productImageUrl;
    private transient String productPrice;
    private transient int productQuantity = 1;
    private transient String productSize;
    private transient String productDetailsSummary;
    private transient String customerName;
    private transient String customerPhone;
    private transient String fullAddress;
    private transient String paymentMethod;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getTitle() {
        return title != null ? title : "";
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message != null ? message : "";
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getOrderId() {
        return orderId != null ? orderId : "";
    }

    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean read) {
        isRead = read;
    }

    public String getCreatedAt() {
        return createdAt != null ? createdAt : "";
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isBroadcast() {
        return userId == null || userId.trim().isEmpty()
                || "all".equalsIgnoreCase(userId.trim())
                || "null".equalsIgnoreCase(userId.trim());
    }

    public String getResolvedOrderId() {
        if (resolvedOrderId != null && !resolvedOrderId.isEmpty()) return resolvedOrderId;
        return getOrderId();
    }

    public void setResolvedOrderId(String resolvedOrderId) {
        this.resolvedOrderId = resolvedOrderId;
    }

    public String getOrderNumber() {
        return orderNumber != null ? orderNumber : "";
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
    }

    public String getOrderStatus() {
        return orderStatus != null ? orderStatus : "";
    }

    public void setOrderStatus(String orderStatus) {
        this.orderStatus = orderStatus;
    }

    public String getFinalAmount() {
        return finalAmount != null ? finalAmount : "";
    }

    public void setFinalAmount(String finalAmount) {
        this.finalAmount = finalAmount;
    }

    public String getDeliveryOtp() {
        return deliveryOtp != null ? deliveryOtp : "";
    }

    public void setDeliveryOtp(String deliveryOtp) {
        this.deliveryOtp = deliveryOtp;
    }

    public String getProductId() {
        return productId != null ? productId : "";
    }

    public void setProductId(String productId) {
        this.productId = productId;
    }

    public String getProductName() {
        return productName != null ? productName : "";
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public String getProductImageUrl() {
        return productImageUrl != null ? productImageUrl : "";
    }

    public void setProductImageUrl(String productImageUrl) {
        this.productImageUrl = productImageUrl;
    }

    public String getProductPrice() {
        return productPrice != null ? productPrice : "";
    }

    public void setProductPrice(String productPrice) {
        this.productPrice = productPrice;
    }

    public int getProductQuantity() {
        return productQuantity;
    }

    public void setProductQuantity(int productQuantity) {
        this.productQuantity = Math.max(1, productQuantity);
    }

    public String getProductSize() {
        return productSize != null ? productSize : "";
    }

    public void setProductSize(String productSize) {
        this.productSize = productSize;
    }

    public String getProductDetailsSummary() {
        return productDetailsSummary != null ? productDetailsSummary : "";
    }

    public void setProductDetailsSummary(String productDetailsSummary) {
        this.productDetailsSummary = productDetailsSummary;
    }

    public String getCustomerName() {
        return customerName != null ? customerName : "";
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCustomerPhone() {
        return customerPhone != null ? customerPhone : "";
    }

    public void setCustomerPhone(String customerPhone) {
        this.customerPhone = customerPhone;
    }

    public String getFullAddress() {
        return fullAddress != null ? fullAddress : "";
    }

    public void setFullAddress(String fullAddress) {
        this.fullAddress = fullAddress;
    }

    public String getPaymentMethod() {
        return paymentMethod != null ? paymentMethod : "";
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }
}
