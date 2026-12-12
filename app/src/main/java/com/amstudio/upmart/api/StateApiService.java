package com.amstudio.upmart.api;

import com.amstudio.upmart.models.StateResponse;
import retrofit2.Call;
import retrofit2.http.GET;

public interface StateApiService {
    @GET("api/v2/admin/location/states")
    Call<StateResponse> getStates();
}

