package com.amstudio.lightbasket;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.amstudio.lightbasket.models.ProductModel;
import com.amstudio.lightbasket.utils.StatusBarUtils;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class HomeActivity extends AppCompatActivity {

    private Fragment homeFragment;
    private Fragment categoryFragment;
    private Fragment ordersFragment;
    private Fragment profileFragment;
    private Fragment activeFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StatusBarUtils.applyWhiteStatusBar(this);
        setContentView(R.layout.activity_home);

        initFragments(savedInstanceState);
        setupBottomNavigation();

        if (savedInstanceState == null) {
            String navigateTo = getIntent().getStringExtra("navigate_to");
            if ("orders".equals(navigateTo)) {
                switchToOrders();
            }
        }
    }

    private void initFragments(Bundle savedInstanceState) {
        FragmentManager fm = getSupportFragmentManager();

        if (savedInstanceState != null) {
            homeFragment = fm.findFragmentByTag("HOME");
            categoryFragment = fm.findFragmentByTag("CATEGORY");
            ordersFragment = fm.findFragmentByTag("ORDERS");
            profileFragment = fm.findFragmentByTag("PROFILE");

            if (homeFragment == null) homeFragment = new HomeFragment();
            if (categoryFragment == null) categoryFragment = new CategoryFragment();
            if (ordersFragment == null) ordersFragment = new MyOrdersFragment();
            if (profileFragment == null) profileFragment = new ProfileFragment();

            activeFragment = homeFragment;
        } else {
            homeFragment = new HomeFragment();
            categoryFragment = new CategoryFragment();
            ordersFragment = new MyOrdersFragment();
            profileFragment = new ProfileFragment();

            activeFragment = homeFragment;

            fm.beginTransaction()
                    .add(R.id.fragment_container, profileFragment, "PROFILE").hide(profileFragment)
                    .add(R.id.fragment_container, ordersFragment, "ORDERS").hide(ordersFragment)
                    .add(R.id.fragment_container, categoryFragment, "CATEGORY").hide(categoryFragment)
                    .add(R.id.fragment_container, homeFragment, "HOME")
                    .commit();
        }
    }

    private void setupBottomNavigation() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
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

    private void switchFragment(Fragment target) {
        if (target == null || target == activeFragment) return;

        getSupportFragmentManager()
                .beginTransaction()
                .hide(activeFragment)
                .show(target)
                .commitAllowingStateLoss();

        activeFragment = target;
    }

    public void openProductDetail(ProductModel product) {
        Intent intent = new Intent(this, ProductDetailActivity.class);
        intent.putExtra("product", product);
        startActivity(intent);
    }

    public void switchToCategory() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setSelectedItemId(R.id.nav_category);
    }

    public void switchToOrders() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setSelectedItemId(R.id.nav_orders);
    }

    public void switchToProfile() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setSelectedItemId(R.id.nav_profile);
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
