package tk.therealsuji.vtopchennai.activities;

import android.Manifest;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks;

import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.analytics.FirebaseAnalytics;

import java.io.Serializable;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.annotations.NonNull;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Observer;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.fragments.ExtrasFragment;
import tk.therealsuji.vtopchennai.fragments.HomeFragment;
import tk.therealsuji.vtopchennai.fragments.PerformanceFragment;
import tk.therealsuji.vtopchennai.fragments.ProfileFragment;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.EventHubSync;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.helpers.VTOPHelper;

public class MainActivity extends AppCompatActivity {
    BottomNavigationView bottomNavigationView;
    View bottomNavigationHost;
    LinearLayout customNavigationView;
    VTOPHelper vtopHelper;

    static final String HOME_FRAGMENT_TAG = "HOME_FRAGMENT_TAG";
    static final String PERFORMANCE_FRAGMENT_TAG = "PERFORMANCE_FRAGMENT_TAG";
    static final String EXTRAS_FRAGMENT_TAG = "EXTRAS_FRAGMENT_TAG";
    static final String PROFILE_FRAGMENT_TAG = "PROFILE_FRAGMENT_TAG";

    ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    Toast.makeText(this, R.string.permission_granted, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_SHORT).show();
                }
            });

    ActivityResultLauncher<String> requestNotificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    Toast.makeText(this, R.string.notification_permission_granted, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_SHORT).show();
                }
            });

    public ActivityResultLauncher<String> getRequestPermissionLauncher() {
        return this.requestPermissionLauncher;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void syncData() {
        vtopHelper.bind();
        vtopHelper.start();
    }

    private void hideBottomNavigationView() {
        this.bottomNavigationHost.clearAnimation();
        this.bottomNavigationHost.post(() -> this.bottomNavigationHost.animate().translationY(bottomNavigationHost.getMeasuredHeight()));

        if (Build.VERSION.SDK_INT >= 29) {
            this.getWindow().getDecorView().post(() -> {
                int gestureLeft = this.getWindow().getDecorView().getRootWindowInsets().getSystemGestureInsets().left;

                if (gestureLeft == 0) {
                    this.getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
                }
            });
        }
    }

    private void showBottomNavigationView() {
        this.bottomNavigationHost.clearAnimation();
        this.bottomNavigationHost.post(() -> this.bottomNavigationHost.animate().translationY(0));

        this.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
    }

    private void restartActivity() {
        Intent intent = new Intent(this, this.getClass());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void signOut() {
        SettingsRepository.signOut(this);
        this.startActivity(new Intent(this, LoginActivity.class));
        this.finish();
    }

    private void getUnreadCount() {
        AppDatabase appDatabase = AppDatabase.getInstance(this.getApplicationContext());
        Bundle unreadCount = new Bundle();

        // Spotlight announcements are no longer scraped or shown anywhere,
        // so the Home badge is always clear; only marks unread counts remain.
        Observable.fromSingle(appDatabase.marksDao().getMarksUnreadCount())
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new Observer<Integer>() {
                    @Override
                    public void onSubscribe(@NonNull Disposable d) {
                    }

                    @Override
                    public void onNext(@NonNull Integer count) {
                        unreadCount.putInt("spotlight", 0);
                        unreadCount.putInt("marks", count);
                    }

                    @Override
                    public void onError(@NonNull Throwable e) {
                    }

                    @Override
                    public void onComplete() {
                        int homeCount = unreadCount.getInt("spotlight");
                        int performanceCount = unreadCount.getInt("marks");

                        BadgeDrawable homeBadge = bottomNavigationView.getOrCreateBadge(R.id.item_home);
                        BadgeDrawable performanceBadge = bottomNavigationView.getOrCreateBadge(R.id.item_performance);

                        homeBadge.setNumber(homeCount);
                        homeBadge.setVisible(homeCount != 0);
                        LiquidGlassAppearance.updateNavigationBadge(customNavigationView, R.id.item_home, homeCount);

                        performanceBadge.setNumber(performanceCount);
                        performanceBadge.setVisible(performanceCount != 0);
                        LiquidGlassAppearance.updateNavigationBadge(customNavigationView, R.id.item_performance, performanceCount);

                        getSupportFragmentManager().setFragmentResult("unreadCount", unreadCount);
                    }
                });
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SettingsRepository.applyDynamicColors(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // Firebase Analytics Logging
        Bundle bundle = new Bundle();
        bundle.putBoolean("recently_synced", !SettingsRepository.isRefreshRequired(this));
        FirebaseAnalytics.getInstance(this).logEvent("app_data", bundle);

        // EventHub changes daily: refresh its cache silently on the first
        // app open of the day (no-op when today's cache is already current).
        EventHubSync.maybeSync(this);

        this.bottomNavigationView = findViewById(R.id.bottom_navigation);
        this.bottomNavigationHost = findViewById(R.id.bottom_navigation_host);
        this.customNavigationView = findViewById(R.id.bottom_navigation_custom);
        LiquidGlassAppearance.applyToActivity(this);
        LiquidGlassAppearance.applyNavigation(this, this.bottomNavigationView, this.customNavigationView);

        getSupportFragmentManager().registerFragmentLifecycleCallbacks(new FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentViewCreated(@androidx.annotation.NonNull FragmentManager fragmentManager, @androidx.annotation.NonNull Fragment fragment, @androidx.annotation.NonNull View view, Bundle savedInstanceState) {
                LiquidGlassAppearance.applyToViewTree(MainActivity.this, view, false);
            }
        }, true);

        Bundle customInsets = new Bundle();
        customInsets.putInt("systemWindowInsetLeft", 0);
        customInsets.putInt("systemWindowInsetTop", 0);
        customInsets.putInt("systemWindowInsetRight", 0);
        customInsets.putInt("systemWindowInsetBottom", 0);
        customInsets.putInt("bottomNavigationHeight", 0);

        findViewById(R.id.frame_layout_fragment_container)
                .setOnApplyWindowInsetsListener((view, windowInsets) -> {
                    int systemWindowInsetLeft = windowInsets.getSystemWindowInsetLeft();
                    int systemWindowInsetTop = windowInsets.getSystemWindowInsetTop();
                    int systemWindowInsetRight = windowInsets.getSystemWindowInsetRight();
                    int systemWindowInsetBottom = windowInsets.getSystemWindowInsetBottom();

                    customInsets.putInt("systemWindowInsetLeft", systemWindowInsetLeft);
                    customInsets.putInt("systemWindowInsetTop", systemWindowInsetTop);
                    customInsets.putInt("systemWindowInsetRight", systemWindowInsetRight);
                    customInsets.putInt("systemWindowInsetBottom", systemWindowInsetBottom);

                    ViewGroup.MarginLayoutParams navigationParams =
                            (ViewGroup.MarginLayoutParams) bottomNavigationHost.getLayoutParams();
                    navigationParams.bottomMargin = systemWindowInsetBottom + dp(8);
                    bottomNavigationHost.setLayoutParams(navigationParams);

                    getSupportFragmentManager().setFragmentResult("customInsets", customInsets);

                    // Send the bottom navigation height to all fragments when ready
                    bottomNavigationHost.post(() -> {
                        customInsets.putInt(
                                "bottomNavigationHeight",
                                bottomNavigationHost.getMeasuredHeight() + systemWindowInsetBottom + dp(8)
                        );
                        getSupportFragmentManager().setFragmentResult("customInsets", customInsets);
                    });

                    return windowInsets;
                });

        getSupportFragmentManager().setFragmentResultListener("bottomNavigationVisibility", this, (requestKey, result) -> {
            if (result.getBoolean("isVisible")) {
                this.showBottomNavigationView();
            } else {
                this.hideBottomNavigationView();
            }
        });

        Bundle syncDataState = new Bundle();
        syncDataState.putBoolean("isLoading", false);
        getSupportFragmentManager().setFragmentResultListener("syncData", this, (requestKey, result) -> this.syncData());
        getSupportFragmentManager().setFragmentResultListener("getUnreadCount", this, (requestKey, result) -> this.getUnreadCount());
        this.getUnreadCount();

        this.bottomNavigationView.setOnItemSelectedListener(item -> {
            LiquidGlassAppearance.updateNavigationSelection(this, customNavigationView, item.getItemId());
            Fragment selectedFragment;
            String selectedFragmentTag;

            if (item.getItemId() == R.id.item_performance) {
                selectedFragmentTag = PERFORMANCE_FRAGMENT_TAG;
                selectedFragment = getSupportFragmentManager().findFragmentByTag(selectedFragmentTag);

                if (selectedFragment == null) {
                    selectedFragment = new PerformanceFragment();
                }
            } else if (item.getItemId() == R.id.item_extras) {
                selectedFragmentTag = EXTRAS_FRAGMENT_TAG;
                selectedFragment = getSupportFragmentManager().findFragmentByTag(selectedFragmentTag);

                if (selectedFragment == null) {
                    selectedFragment = new ExtrasFragment();
                }
            } else if (item.getItemId() == R.id.item_profile) {
                getSupportFragmentManager().setFragmentResult("syncDataState", syncDataState);

                selectedFragmentTag = PROFILE_FRAGMENT_TAG;
                selectedFragment = getSupportFragmentManager().findFragmentByTag(selectedFragmentTag);

                if (selectedFragment == null) {
                    selectedFragment = new ProfileFragment();
                }
            } else {
                selectedFragmentTag = HOME_FRAGMENT_TAG;
                selectedFragment = getSupportFragmentManager().findFragmentByTag(selectedFragmentTag);

                if (selectedFragment == null) {
                    selectedFragment = new HomeFragment();
                }
            }

            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.frame_layout_fragment_container, selectedFragment, selectedFragmentTag)
                    .commit();

            return true;
        });

        int selectedItem = R.id.item_home;
        Serializable launchFragment = this.getIntent().getSerializableExtra("launchFragment");
        String launchSubFragment = this.getIntent().getStringExtra("launchSubFragment");

        if (savedInstanceState != null) {
            selectedItem = savedInstanceState.getInt("selectedItem");
        } else if (launchFragment != null) {
            // If the application is launched from notifications
            if (launchFragment.equals(ProfileFragment.class)) {
                selectedItem = R.id.item_profile;
            }

            if (launchSubFragment != null) {
                Bundle launchSubFragmentBundle = new Bundle();
                launchSubFragmentBundle.putString("subFragment", launchSubFragment);
                getSupportFragmentManager().setFragmentResult("launchSubFragment", launchSubFragmentBundle);
            }
        }

        if (this.bottomNavigationView.getMenu().findItem(selectedItem) == null) {
            selectedItem = R.id.item_home;
        }
        this.bottomNavigationView.setSelectedItemId(selectedItem);
        this.vtopHelper = new VTOPHelper(this, new VTOPHelper.Initiator() {
            @Override
            public void onLoading(boolean isLoading) {
                syncDataState.putBoolean("isLoading", isLoading);
                getSupportFragmentManager().setFragmentResult("syncDataState", syncDataState);
            }

            @Override
            public void onForceSignOut() {
                signOut();
            }

            @Override
            public void onSemestersUpdated() {
                getSupportFragmentManager().setFragmentResult("semesterOptionsUpdated", new Bundle());
            }

            @Override
            public void onComplete() {
                restartActivity();
            }
        });

        // Request for notification permissions on android 33 and above
        if (!SettingsRepository.hasNotificationPermission(this)) {
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }

        if (SettingsRepository.isRefreshRequired(this)) {
            androidx.appcompat.app.AlertDialog syncDialog = new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.sync_message)
                    .setNegativeButton(R.string.cancel, (dialogInterface, i) -> dialogInterface.dismiss())
                    .setPositiveButton(R.string.sync, (dialogInterface, i) -> syncData())
                    .setTitle(R.string.sync_title)
                    .create();
            syncDialog.show();
            LiquidGlassAppearance.applyToDialog(this, syncDialog);
        }
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("selectedItem", this.bottomNavigationView.getSelectedItemId());
    }

    @Override
    public void onConfigurationChanged(@androidx.annotation.NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (this.bottomNavigationHost.getTranslationY() != 0) {
            this.hideBottomNavigationView();
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        this.vtopHelper.bind();
    }

    @Override
    protected void onStop() {
        super.onStop();
        this.vtopHelper.unbind();
    }
}
