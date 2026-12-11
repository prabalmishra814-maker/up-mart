package com.amstudio.lightbasket.api;

import com.amstudio.lightbasket.models.AuthModels;

import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Query;

public interface SupabaseAuthService {

    @POST("/auth/v1/signup")
    Call<AuthModels.AuthResponse> signUp(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.SignUpRequest request
    );

    @POST("/auth/v1/token?grant_type=password")
    Call<AuthModels.AuthResponse> login(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.LoginRequest request
    );

    @POST("/auth/v1/token?grant_type=id_token")
    Call<AuthModels.AuthResponse> loginWithIdToken(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.IdTokenRequest request
    );

    @POST("/auth/v1/recover")
    Call<ResponseBody> recover(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Query("redirect_to") String redirectTo,
        @Body AuthModels.RecoverRequest request
    );

    @POST("/auth/v1/verify")
    Call<AuthModels.AuthResponse> verifyOtp(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.VerifyRequest request
    );

    @POST("/auth/v1/verify")
    Call<AuthModels.AuthResponse> verifyTokenHash(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.VerifyTokenHashRequest request
    );

    @PUT("/auth/v1/user")
    Call<AuthModels.AuthResponse> updateUser(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body AuthModels.UpdateUserRequest request
    );

    @POST("/auth/v1/token?grant_type=refresh_token")
    Call<AuthModels.AuthResponse> refreshToken(
        @Header("apikey") String apiKey,
        @Header("Authorization") String authHeader,
        @Body Map<String, String> body
    );
}

