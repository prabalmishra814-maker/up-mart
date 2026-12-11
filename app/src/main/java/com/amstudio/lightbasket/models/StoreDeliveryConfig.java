package com.amstudio.lightbasket.models;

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
    private double perKmCharge;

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

    public double getPerKmCharge() {
        return perKmCharge;
    }

    public void setPerKmCharge(double perKmCharge) {
        this.perKmCharge = perKmCharge;
    }
}
