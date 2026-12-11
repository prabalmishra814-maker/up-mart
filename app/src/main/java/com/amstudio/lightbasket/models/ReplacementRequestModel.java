package com.amstudio.lightbasket.models;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

public class ReplacementRequestModel implements Serializable {
    @SerializedName("id")
    private String id;

    @SerializedName("order_id")
    private String orderId;

    @SerializedName("order_number")
    private String orderNumber;

    @SerializedName("user_id")
    private String userId;

    @SerializedName("customer_name")
    private String customerName;

    @SerializedName("customer_email")
    private String customerEmail;

    @SerializedName("customer_phone")
    private String customerPhone;

    @SerializedName("full_address")
    private String fullAddress;

    @SerializedName("delivery_address")
    private Object deliveryAddress;

    @SerializedName("payment_method")
    private String paymentMethod;

    @SerializedName("payment_status")
    private String paymentStatus;

    @SerializedName("payment_type")
    private String paymentType;

    @SerializedName("total_mrp")
    private Object totalMrp;

    @SerializedName("total_discount")
    private Object totalDiscount;

    @SerializedName("delivery_fee")
    private Object deliveryFee;

    @SerializedName("final_amount")
    private Object finalAmount;

    @SerializedName("product_id")
    private String productId;

    @SerializedName("product_name")
    private String productName;

    @SerializedName("product_image")
    private String productImage;

    @SerializedName("price_per_unit")
    private Object pricePerUnit;

    @SerializedName("product_size")
    private String productSize;

    @SerializedName("quantity")
    private int quantity = 1;

    @SerializedName("reason")
    private String reason;

    @SerializedName("replacement_reason")
    private String replacementReason;

    @SerializedName("status")
    private String status = "Pending";

    @SerializedName("order_status")
    private String orderStatus;

    @SerializedName("created_at")
    private String createdAt;

    public ReplacementRequestModel() {}

    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }

    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }

    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }

    public String getFullAddress() { return fullAddress; }
    public void setFullAddress(String fullAddress) { this.fullAddress = fullAddress; }

    public Object getDeliveryAddress() { return deliveryAddress; }
    public void setDeliveryAddress(Object deliveryAddress) { this.deliveryAddress = deliveryAddress; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public String getPaymentType() { return paymentType; }
    public void setPaymentType(String paymentType) { this.paymentType = paymentType; }

    public Object getTotalMrp() { return totalMrp; }
    public void setTotalMrp(Object totalMrp) { this.totalMrp = totalMrp; }

    public Object getTotalDiscount() { return totalDiscount; }
    public void setTotalDiscount(Object totalDiscount) { this.totalDiscount = totalDiscount; }

    public Object getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(Object deliveryFee) { this.deliveryFee = deliveryFee; }

    public Object getFinalAmount() { return finalAmount; }
    public void setFinalAmount(Object finalAmount) { this.finalAmount = finalAmount; }

    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public String getProductImage() { return productImage; }
    public void setProductImage(String productImage) { this.productImage = productImage; }

    public Object getPricePerUnit() { return pricePerUnit; }
    public void setPricePerUnit(Object pricePerUnit) { this.pricePerUnit = pricePerUnit; }

    public String getProductSize() { return productSize; }
    public void setProductSize(String productSize) { this.productSize = productSize; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getReplacementReason() { return replacementReason; }
    public void setReplacementReason(String replacementReason) { this.replacementReason = replacementReason; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getOrderStatus() { return orderStatus; }
    public void setOrderStatus(String orderStatus) { this.orderStatus = orderStatus; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
