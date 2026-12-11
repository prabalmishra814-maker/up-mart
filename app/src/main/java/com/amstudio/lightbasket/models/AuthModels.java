package com.amstudio.lightbasket.models;

import com.google.gson.annotations.SerializedName;

public class AuthModels {

    public static class SignUpRequest {
        public String email;
        public String password;
        public Data data;

        public SignUpRequest(String email, String password, String fullName) {
            this.email = email;
            this.password = password;
            this.data = new Data(fullName);
        }

        public static class Data {
            @SerializedName("full_name")
            public String fullName;

            public Data(String fullName) {
                this.fullName = fullName;
            }
        }
    }

    public static class LoginRequest {
        public String email;
        public String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class RecoverRequest {
        public String email;
        @SerializedName("redirect_to")
        public String redirectTo;

        public RecoverRequest(String email) {
            this.email = email;
            this.redirectTo = "com.amstudio.lightbasket://reset-password";
        }

        public RecoverRequest(String email, String redirectTo) {
            this.email = email;
            this.redirectTo = redirectTo;
        }
    }

    public static class VerifyTokenHashRequest {
        public String type = "recovery";
        @SerializedName("token_hash")
        public String tokenHash;

        public VerifyTokenHashRequest(String tokenHash) {
            this.type = "recovery";
            this.tokenHash = tokenHash;
        }
    }

    public static class VerifyRequest {
        public String type = "recovery";
        public String email;
        public String token;

        public VerifyRequest(String email, String token) {
            this.type = "recovery";
            this.email = email;
            this.token = token;
        }
    }

    public static class UpdateUserRequest {
        public String password;

        public UpdateUserRequest(String password) {
            this.password = password;
        }
    }

    public static class IdTokenRequest {
        public String provider = "google";
        @SerializedName("id_token")
        public String idToken;

        public IdTokenRequest(String idToken) {
            this.idToken = idToken;
        }
    }

    public static class AuthResponse {
        @SerializedName("access_token")
        public String accessToken;
        @SerializedName("refresh_token")
        public String refreshToken;
        @SerializedName("token_type")
        public String tokenType;
        @SerializedName("user")
        public User user;
        @SerializedName("error")
        public String error;
        @SerializedName("error_description")
        public String errorDescription;
        @SerializedName("msg")
        public String msg;
        @SerializedName("message")
        public String message;
    }

    public static class User {
        public String id;
        public String email;
        @SerializedName("user_metadata")
        public UserMetadata userMetadata;
    }

    public static class UserMetadata {
        @SerializedName("full_name")
        public String fullName;
        @SerializedName("name")
        public String name;
        @SerializedName("avatar_url")
        public String avatarUrl;
        @SerializedName("picture")
        public String picture;

        public String getDisplayName() {
            if (fullName != null && !fullName.trim().isEmpty()) return fullName.trim();
            if (name != null && !name.trim().isEmpty()) return name.trim();
            return "User";
        }

        public String getDisplayAvatar() {
            if (avatarUrl != null && !avatarUrl.trim().isEmpty()) return avatarUrl.trim();
            if (picture != null && !picture.trim().isEmpty()) return picture.trim();
            return "";
        }
    }
}

