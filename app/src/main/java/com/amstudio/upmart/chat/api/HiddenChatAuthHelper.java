package com.amstudio.upmart.chat.api;

import android.content.Context;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class HiddenChatAuthHelper {

    public interface TokenCallback {
        void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt);
        void onAuthError(@NonNull String message);
    }

    public static void resolveAuth(@NonNull Context context, @NonNull TokenCallback callback) {
        SessionManager sessionManager = new SessionManager(context);
        String userId = sessionManager.getUserId();
        String sessionToken = sessionManager.getToken();

        if (!sessionManager.isLoggedIn() || TextUtils.isEmpty(userId)) {
            FirebaseUser fbUser = FirebaseAuth.getInstance().getCurrentUser();
            if (fbUser == null) {
                callback.onAuthError("Please sign in to UP Mart to access Hidden Space.");
                return;
            }
            fetchFirebaseJwt(fbUser, callback);
            return;
        }

        // If SessionManager holds a real user JWT (not the publishable anon key), use it directly.
        if (!TextUtils.isEmpty(sessionToken) && !sessionToken.equals(SupabaseClient.SUPABASE_ANON_KEY)) {
            callback.onTokenReady(userId, "Bearer " + sessionToken, sessionToken);
            return;
        }

        // Fallback when user signed in via Firebase Google Auth in AuthActivity.
        FirebaseUser fbUser = FirebaseAuth.getInstance().getCurrentUser();
        if (fbUser != null) {
            fetchFirebaseJwt(fbUser, callback);
        } else {
            callback.onAuthError("Session expired. Please sign in again.");
        }
    }

    private static void fetchFirebaseJwt(@NonNull FirebaseUser fbUser, @NonNull TokenCallback callback) {
        fbUser.getIdToken(false)
                .addOnSuccessListener(result -> {
                    String jwt = result != null ? result.getToken() : null;
                    if (TextUtils.isEmpty(jwt)) {
                        callback.onAuthError("Unable to verify user session. Please sign in again.");
                    } else {
                        callback.onTokenReady(fbUser.getUid(), "Bearer " + jwt, jwt);
                    }
                })
                .addOnFailureListener(e ->
                        callback.onAuthError("Session verification failed: " + e.getLocalizedMessage()));
    }
}
