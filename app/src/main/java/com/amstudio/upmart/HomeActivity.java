package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.DataCache;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class HomeActivity extends AppCompatActivity {

    private Fragment homeFragment;
    private Fragment categoryFragment;
    private Fragment ordersFragment;
    private Fragment profileFragment;
    private Fragment notificationFragment;
    private Fragment activeFragment;
    private Fragment previousTabFragment;
    private OnBackPressedCallback notificationBackCallback;
    private View statusBarBg;
    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );
        setContentView(R.layout.activity_home);

        statusBarBg = findViewById(R.id.status_bar_bg);
        setupSystemBarInsets();

        initFragments(savedInstanceState);
        setupBottomNavigation();
        setupNotificationBackHandler();
        updateStatusBarForFragment(activeFragment);
        refreshBottomCartBadge();

        if (savedInstanceState == null) {
            String navigateTo = getIntent().getStringExtra("navigate_to");
            if ("orders".equals(navigateTo)) {
                switchToOrders();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBottomCartBadge();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String navigateTo = intent != null ? intent.getStringExtra("navigate_to") : null;
        if ("orders".equals(navigateTo)) {
            switchToOrders();
        }
    }

    private void setupSystemBarInsets() {
        View root = findViewById(R.id.home_root);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                if (statusBarBg != null) {
                    ViewGroup.LayoutParams params = statusBarBg.getLayoutParams();
                    params.height = systemBars.top;
                    statusBarBg.setLayoutParams(params);
                }
                v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }

    private void updateStatusBarForFragment(Fragment fragment) {
        boolean isRedHeader = (fragment == homeFragment
                || fragment == categoryFragment
                || fragment == ordersFragment
                || fragment == profileFragment
                || fragment == notificationFragment);
        int barColor = isRedHeader
                ? ContextCompat.getColor(this, R.color.brand_red)
                : Color.WHITE;

        if (statusBarBg != null) {
            statusBarBg.setBackgroundColor(barColor);
        }
        if (getWindow() != null) {
            getWindow().setStatusBarColor(barColor);
            getWindow().setNavigationBarColor(Color.WHITE);
            WindowInsetsControllerCompat controller =
                    new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.setAppearanceLightStatusBars(!isRedHeader);
            controller.setAppearanceLightNavigationBars(true);
        }
    }

    private void initFragments(Bundle savedInstanceState) {
        FragmentManager fm = getSupportFragmentManager();

        if (savedInstanceState != null) {
            homeFragment = fm.findFragmentByTag("HOME");
            categoryFragment = fm.findFragmentByTag("CATEGORY");
            ordersFragment = fm.findFragmentByTag("ORDERS");
            profileFragment = fm.findFragmentByTag("PROFILE");
            notificationFragment = fm.findFragmentByTag("NOTIFICATION");

            if (homeFragment == null) homeFragment = new HomeFragment();
            if (categoryFragment == null) categoryFragment = new CategoryFragment();
            if (ordersFragment == null) ordersFragment = new MyOrdersFragment();
            if (profileFragment == null) profileFragment = new ProfileFragment();

            if (notificationFragment != null && !notificationFragment.isHidden()) {
                activeFragment = notificationFragment;
            } else if (!categoryFragment.isHidden()) {
                activeFragment = categoryFragment;
            } else if (!ordersFragment.isHidden()) {
                activeFragment = ordersFragment;
            } else if (!profileFragment.isHidden()) {
                activeFragment = profileFragment;
            } else {
                activeFragment = homeFragment;
            }
            previousTabFragment = homeFragment;
        } else {
            homeFragment = new HomeFragment();
            categoryFragment = new CategoryFragment();
            ordersFragment = new MyOrdersFragment();
            profileFragment = new ProfileFragment();

            activeFragment = homeFragment;
            previousTabFragment = homeFragment;

            fm.beginTransaction()
                    .add(R.id.fragment_container, profileFragment, "PROFILE").hide(profileFragment)
                    .add(R.id.fragment_container, ordersFragment, "ORDERS").hide(ordersFragment)
                    .add(R.id.fragment_container, categoryFragment, "CATEGORY").hide(categoryFragment)
                    .add(R.id.fragment_container, homeFragment, "HOME")
                    .commit();
        }
    }

    private void setupNotificationBackHandler() {
        notificationBackCallback = new OnBackPressedCallback(activeFragment == notificationFragment && notificationFragment != null) {
            @Override
            public void handleOnBackPressed() {
                closeNotifications();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, notificationBackCallback);
    }

    private void setupBottomNavigation() {
        bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.nav_cart) {
                startActivity(new Intent(this, CartActivity.class));
                return false;
            }

            Fragment targetFragment = null;

            if (itemId == R.id.nav_home) {
                targetFragment = homeFragment;
            } else if (itemId == R.id.nav_category) {
                targetFragment = categoryFragment;
            } else if (itemId == R.id.nav_orders) {
                targetFragment = ordersFragment;
            } else if (itemId == R.id.nav_profile) {
                targetFragment = profileFragment;
            }

            if (targetFragment != null && targetFragment != activeFragment) {
                switchFragment(targetFragment);
                return true;
            }
            return targetFragment != null;
        });
    }

    public void refreshBottomCartBadge() {
        if (bottomNav == null) bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav == null) return;
        int count = DataCache.getInstance().getCartProductIds().size();
        if (count > 0) {
            BadgeDrawable badge = bottomNav.getOrCreateBadge(R.id.nav_cart);
            badge.setVisible(true);
            badge.setNumber(count);
            badge.setBackgroundColor(ContextCompat.getColor(this, R.color.brand_red));
            badge.setBadgeTextColor(Color.WHITE);
        } else {
            bottomNav.removeBadge(R.id.nav_cart);
        }
    }

    private void switchFragment(Fragment target) {
        if (target == null || target == activeFragment) return;

        getSupportFragmentManager()
                .beginTransaction()
                .hide(activeFragment)
                .show(target)
                .commitAllowingStateLoss();

        activeFragment = target;
        if (notificationBackCallback != null) {
            notificationBackCallback.setEnabled(target == notificationFragment);
        }
        updateStatusBarForFragment(target);
    }

    public void openNotifications() {
        FragmentManager fm = getSupportFragmentManager();
        if (activeFragment != notificationFragment) {
            previousTabFragment = activeFragment != null ? activeFragment : homeFragment;
        }
        if (notificationFragment == null) {
            notificationFragment = fm.findFragmentByTag("NOTIFICATION");
        }
        if (notificationFragment == null) {
            notificationFragment = new NotificationFragment();
            fm.beginTransaction()
                    .hide(activeFragment)
                    .add(R.id.fragment_container, notificationFragment, "NOTIFICATION")
                    .commitAllowingStateLoss();
        } else if (activeFragment != notificationFragment) {
            fm.beginTransaction()
                    .hide(activeFragment)
                    .show(notificationFragment)
                    .commitAllowingStateLoss();
        }
        activeFragment = notificationFragment;
        if (notificationBackCallback != null) {
            notificationBackCallback.setEnabled(true);
        }
        updateStatusBarForFragment(notificationFragment);
    }

    public void closeNotifications() {
        Fragment target = previousTabFragment != null ? previousTabFragment : homeFragment;
        if (target != null && target != activeFragment) {
            switchFragment(target);
        }
        refreshHomeNotificationBadge();
    }

    public void refreshHomeNotificationBadge() {
        if (homeFragment instanceof HomeFragment && homeFragment.isAdded()) {
            ((HomeFragment) homeFragment).refreshNotificationBadge();
        }
    }

    public void openProductDetail(ProductModel product) {
        Intent intent = new Intent(this, ProductDetailActivity.class);
        intent.putExtra("product", product);
        startActivity(intent);
    }

    public void switchToHome() {
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(R.id.nav_home);
        }
    }

    public void switchToCategory() {
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(R.id.nav_category);
        }
    }

    public void switchToOrders() {
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(R.id.nav_orders);
        }
    }

    public void switchToProfile() {
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(R.id.nav_profile);
        }
    }

    public static class HomeCategory {
        public String name;
        public int iconRes;
        public int bgRes;

        public HomeCategory(String name, int iconRes, int bgRes) {
            this.name = name;
            this.iconRes = iconRes;
            this.bgRes = bgRes;
        }
    }
}
