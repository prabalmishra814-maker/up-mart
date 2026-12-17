package com.amstudio.upmart.models;

import com.amstudio.upmart.utils.LocationAddressHelper;
import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

public class StoreDeliveryConfig implements Serializable {
    @SerializedName("id")
    private int id;

    @SerializedName("latitude")
    private double latitude;

    @SerializedName("longitude")
    private double longitude;

    @SerializedName("per_km_charge")
    private Double perKmCharge;

    @SerializedName("step_km")
    private Double stepKm;

    @SerializedName("free_first_order")
    private Boolean freeFirstOrder;

    public StoreDeliveryConfig() {}

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public boolean hasPerKmCharge() {
        return perKmCharge != null && perKmCharge >= 0.0;
    }

    public double getPerKmCharge() {
        return perKmCharge != null ? perKmCharge : LocationAddressHelper.DELIVERY_CHARGE_PER_STEP_RS;
    }

    public void setPerKmCharge(double perKmCharge) {
        this.perKmCharge = perKmCharge;
    }

    public boolean hasStepKm() {
        return stepKm != null && stepKm > 0.0;
    }

    public double getStepKm() {
        return (stepKm != null && stepKm > 0.0) ? stepKm : LocationAddressHelper.DELIVERY_STEP_KM;
    }

    public void setStepKm(double stepKm) {
        this.stepKm = stepKm;
    }

    public boolean hasFreeFirstOrder() {
        return freeFirstOrder != null;
    }

    public boolean isFreeFirstOrder() {
        return Boolean.TRUE.equals(freeFirstOrder);
    }

    public void setFreeFirstOrder(boolean freeFirstOrder) {
        this.freeFirstOrder = freeFirstOrder;
    }
}
