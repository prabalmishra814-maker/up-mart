package com.amstudio.upmart.utils;

import android.graphics.Color;
import android.view.View;
import android.view.Window;
import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import android.view.ViewGroup;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;

/**
 * Utility class to manage System Bar (Status & Navigation) appearance consistently across the app.
 */
public class StatusBarUtils {

    /**
     * Configures the activity to have a white status bar and navigation bar with dark icons.
     * This handles Edge-to-Edge display and ensures content doesn't overlap with system bars.
     *
     * @param activity The activity to apply the system bar styles to.
     */
    public static void applyWhiteStatusBar(ComponentActivity activity) {
        EdgeToEdge.enable(activity,
            SystemBarStyle.light(Color.WHITE, Color.WHITE),
            SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );

        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(Color.WHITE);
            window.setNavigationBarColor(Color.WHITE);

            WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(true);
            controller.setAppearanceLightNavigationBars(true);
        }

        View rootView = activity.findViewById(android.R.id.content);
        if (rootView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }

    /**
     * Configures the activity with UP Mart brand red status bar (white icons) and white navigation bar (dark icons).
     * Call after setContentView(...) when using a status_bar_bg view at the top of the layout.
     */
    public static void applyRedStatusBar(ComponentActivity activity, int rootId, int statusBarBgId) {
        int red = ContextCompat.getColor(activity, R.color.brand_red);
        applyColoredStatusBar(activity, rootId, statusBarBgId, red);
    }

    /**
     * Configures the activity with a custom dark-tinted status bar (white icons) and white navigation bar (dark icons).
     */
    public static void applyColoredStatusBar(ComponentActivity activity, int rootId, int statusBarBgId, int statusBarColor) {
        EdgeToEdge.enable(
            activity,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );

        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(statusBarColor);
            window.setNavigationBarColor(Color.WHITE);
            WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(true);
        }

        View root = rootId != 0 ? activity.findViewById(rootId) : activity.findViewById(android.R.id.content);
        View statusBarBg = statusBarBgId != 0 ? activity.findViewById(statusBarBgId) : null;
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                if (statusBarBg != null) {
                    statusBarBg.setBackgroundColor(statusBarColor);
                    ViewGroup.LayoutParams params = statusBarBg.getLayoutParams();
                    params.height = systemBars.top;
                    statusBarBg.setLayoutParams(params);
                }
                v.setPadding(systemBars.left, statusBarBg == null ? systemBars.top : 0, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }

    /**
     * Configures the activity with a dark immersive bar (e.g. full-screen image viewer).
     */
    public static void applyDarkStatusBar(ComponentActivity activity, int rootId) {
        int darkColor = Color.parseColor("#090D16");
        EdgeToEdge.enable(
            activity,
            SystemBarStyle.dark(darkColor),
            SystemBarStyle.dark(darkColor)
        );

        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(darkColor);
            window.setNavigationBarColor(darkColor);
            WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(false);
        }

        View root = rootId != 0 ? activity.findViewById(rootId) : activity.findViewById(android.R.id.content);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }

    /**
     * Configures full-bleed brand red status and navigation bars (e.g. Splash screen).
     */
    public static void applyFullRedSplashBar(ComponentActivity activity, int rootId) {
        int red = ContextCompat.getColor(activity, R.color.brand_red);
        EdgeToEdge.enable(
            activity,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        );

        Window window = activity.getWindow();
        if (window != null) {
            window.setStatusBarColor(red);
            window.setNavigationBarColor(red);
            WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(false);
        }

        View root = rootId != 0 ? activity.findViewById(rootId) : activity.findViewById(android.R.id.content);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }
}

