package com.amstudio.upmart.chat.utils;

import android.content.res.Configuration;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;

public class HiddenChatThemeHelper {

    public static void applyLocalTheme(@NonNull AppCompatActivity activity) {
        String mode = new HiddenChatLockManager(activity).getChatThemeMode();
        int nightMode;
        if ("dark".equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else if ("light".equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        activity.getDelegate().setLocalNightMode(nightMode);
    }

    public static boolean isDarkActive(@NonNull AppCompatActivity activity) {
        int uiMode = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static void applyChatSystemBars(@NonNull AppCompatActivity activity, int rootId, int statusBarBgId) {
        boolean isDark = isDarkActive(activity);
        int headerColor = ContextCompat.getColor(activity, R.color.chat_header_bg);
        int navColor = ContextCompat.getColor(activity, R.color.chat_surface);

        EdgeToEdge.enable(
                activity,
                isDark ? SystemBarStyle.dark(Color.TRANSPARENT) : SystemBarStyle.dark(Color.TRANSPARENT),
                isDark ? SystemBarStyle.dark(navColor) : SystemBarStyle.light(navColor, navColor)
        );

        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(headerColor);
            window.setNavigationBarColor(navColor);
            WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(!isDark);
        }

        View root = rootId != 0 ? activity.findViewById(rootId) : activity.findViewById(android.R.id.content);
        View statusBarBg = statusBarBgId != 0 ? activity.findViewById(statusBarBgId) : null;
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                if (statusBarBg != null) {
                    statusBarBg.setBackgroundColor(headerColor);
                    ViewGroup.LayoutParams params = statusBarBg.getLayoutParams();
                    params.height = systemBars.top;
                    statusBarBg.setLayoutParams(params);
                }
                int bottomInset = Math.max(systemBars.bottom, ime.bottom);
                v.setPadding(systemBars.left, statusBarBg == null ? systemBars.top : 0, systemBars.right, bottomInset);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }
}
