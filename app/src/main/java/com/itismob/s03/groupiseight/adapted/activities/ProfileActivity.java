package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.adapters.MediaAdapter;
import com.itismob.s03.groupiseight.adapted.api.ApiMediaCache;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.WindowInsetsHelper;
import com.itismob.s03.groupiseight.adapted.models.MediaCategory;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Module J: User Profile.
 * Displays user profile details, live activity statistics, favorite adaptations list,
 * account settings options, and logout action.
 */
public class ProfileActivity extends AppCompatActivity {

    private String currentEmail;
    private String currentBio = "";

    private TextView emailText;
    private TextView bioText;
    private TextView memberSinceText;
    private TextView statTrackedText;
    private TextView statReviewsText;
    private TextView statComparisonsText;
    private TextView statFavoritesText;
    private RecyclerView favoritesRecyclerView;
    private TextView favoritesEmptyText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!new AuthManager(this).isLoggedIn()) {
            Toast.makeText(this, "Please log in or register to access this feature", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        WindowInsetsHelper.enableEdgeToEdge(this);
        setContentView(R.layout.activity_profile);
        WindowInsetsHelper.applySystemBarPadding(findViewById(R.id.profile_root), false);

        bindViews();
        setupUserInfo();
        setupAccountOptions();
        setupBottomNavigation();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadProfileFromBackend();
    }

    private void bindViews() {
        emailText = findViewById(R.id.profile_user_email);
        bioText = findViewById(R.id.profile_bio);
        memberSinceText = findViewById(R.id.profile_member_since);
        statTrackedText = findViewById(R.id.profile_stat_tracked_count);
        statReviewsText = findViewById(R.id.profile_stat_reviews_count);
        statComparisonsText = findViewById(R.id.profile_stat_comparisons_count);
        statFavoritesText = findViewById(R.id.profile_stat_favorites_count);
        favoritesRecyclerView = findViewById(R.id.profile_favorites_list);
        favoritesEmptyText = findViewById(R.id.profile_favorites_empty);

        favoritesRecyclerView.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
    }

    private void setupUserInfo() {
        AuthManager authManager = new AuthManager(this);
        String email = authManager.getLoggedInEmail();

        if (email != null && !email.isEmpty()) {
            currentEmail = email;
            emailText.setText(email);
        } else {
            currentEmail = getString(R.string.profile_default_email);
            emailText.setText(currentEmail);
        }
    }

    private void loadProfileFromBackend() {
        if (currentEmail == null || currentEmail.isEmpty()) return;

        BackendApiService.getUserProfile(currentEmail, new BackendApiService.ProfileCallback() {
            @Override
            public void onSuccess(BackendApiService.ProfileData data) {
                currentBio = data.bio != null ? data.bio : "";
                bioText.setText(currentBio.isEmpty() ? "No Bio" : currentBio);

                if (data.memberSince != null && !data.memberSince.isEmpty()) {
                    memberSinceText.setText("Member since " + data.memberSince);
                }

                statTrackedText.setText(String.valueOf(data.trackedCount));
                statReviewsText.setText(String.valueOf(data.reviewsCount));
                statComparisonsText.setText(String.valueOf(data.comparisonsCount));
                statFavoritesText.setText(String.valueOf(data.favoritesCount));

                updateFavoritesList(data.favorites);
            }

            @Override
            public void onError(String errorMessage) {
                Toast.makeText(ProfileActivity.this,
                        "Could not load profile: " + errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateFavoritesList(JSONArray favoritesJson) {
        List<MediaItem> favoriteMedia = new ArrayList<>();

        if (favoritesJson != null) {
            for (int i = 0; i < favoritesJson.length(); i++) {
                JSONObject obj = favoritesJson.optJSONObject(i);
                if (obj == null) continue;

                MediaItem item = createMediaItemFromLibraryJson(obj, i + 1);
                if (item != null) {
                    favoriteMedia.add(item);
                }
            }
        }

        if (favoriteMedia.isEmpty()) {
            favoritesRecyclerView.setVisibility(View.GONE);
            favoritesEmptyText.setVisibility(View.VISIBLE);
        } else {
            favoritesRecyclerView.setVisibility(View.VISIBLE);
            favoritesEmptyText.setVisibility(View.GONE);
            favoritesRecyclerView.setAdapter(new MediaAdapter(favoriteMedia, true));
        }
    }

    private MediaItem createMediaItemFromLibraryJson(JSONObject obj, int fallbackIndex) {
        if (obj == null) return null;

        String mediaKey = obj.optString("mediaKey", "");
        String title = obj.optString("title", "Untitled");
        String creator = obj.optString("creator", "");
        String categoryStr = obj.optString("category", "");
        String yearStr = obj.optString("year", "0");
        String coverUrl = obj.optString("coverUrl", "");
        int coverResId = obj.optInt("coverResId", 0);

        // Resolve sample items if mediaKey is a sample key (e.g. "SAMPLE:2")
        if (mediaKey.startsWith("SAMPLE:")) {
            try {
                int sampleId = Integer.parseInt(mediaKey.substring("SAMPLE:".length()));
                MediaItem sampleItem = SampleMediaData.getMediaById(sampleId);
                if (sampleItem != null) {
                    return sampleItem;
                }
            } catch (Exception ignored) {
            }
        }

        MediaCategory category = parseCategory(categoryStr);
        int year = parseYear(yearStr);

        String effectiveKey = mediaKey.isEmpty() ? ("FAVORITE:" + fallbackIndex) : mediaKey;
        int id = ApiMediaCache.idFor(effectiveKey);

        MediaItem item = new MediaItem(
                id,
                title,
                creator,
                category,
                year,
                0f,
                "",
                "",
                "",
                null,
                coverResId,
                coverUrl.isEmpty() ? null : coverUrl
        );

        // Register in ApiMediaCache so SampleMediaData.getMediaById(id) resolves this item
        ApiMediaCache.put(item);
        return item;
    }

    private MediaCategory parseCategory(String raw) {
        if (raw != null) {
            String normalized = raw.trim().replace(" ", "_");
            for (MediaCategory c : MediaCategory.values()) {
                if (c.name().equalsIgnoreCase(normalized) || c.toString().equalsIgnoreCase(raw.trim())) {
                    return c;
                }
            }
        }
        return MediaCategory.values()[0];
    }

    private int parseYear(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private void setupAccountOptions() {
        findViewById(R.id.option_edit_profile).setOnClickListener(v -> showEditBioDialog());

        findViewById(R.id.option_preferences).setOnClickListener(v ->
                Toast.makeText(this, R.string.profile_preferences, Toast.LENGTH_SHORT).show());

        findViewById(R.id.option_help_support).setOnClickListener(v ->
                Toast.makeText(this, R.string.profile_help_support, Toast.LENGTH_SHORT).show());

        findViewById(R.id.profile_logout_button).setOnClickListener(v -> logout());
    }

    private void showEditBioDialog() {
        EditText input = new EditText(this);
        input.setHint("Write a short bio...");
        input.setText(currentBio);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding, padding, padding);

        new AlertDialog.Builder(this)
                .setTitle("Edit Bio")
                .setView(input)
                .setPositiveButton("Save", (dialog, which) -> {
                    String newBio = input.getText().toString().trim();
                    BackendApiService.updateUserBio(currentEmail, newBio, new BackendApiService.SimpleCallback() {
                        @Override
                        public void onSuccess() {
                            currentBio = newBio;
                            bioText.setText(newBio.isEmpty() ? "No Bio" : newBio);
                            Toast.makeText(ProfileActivity.this, "Bio updated!", Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String errorMessage) {
                            Toast.makeText(ProfileActivity.this,
                                    "Failed to update bio: " + errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void logout() {
        new AuthManager(this).logout();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setupBottomNavigation() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);
        bottomNav.setSelectedItemId(R.id.nav_profile);
        bottomNav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_home) {
                Intent intent = new Intent(this, HomeActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                return false;
            } else if (item.getItemId() == R.id.nav_explore) {
                Intent intent = new Intent(this, ExploreActivity.class);
                startActivity(intent);
                return false;
            } else if (item.getItemId() == R.id.nav_my_library) {
                Intent intent = new Intent(this, MyLibraryActivity.class);
                startActivity(intent);
                return false;
            }
            return true;
        });
    }
}
