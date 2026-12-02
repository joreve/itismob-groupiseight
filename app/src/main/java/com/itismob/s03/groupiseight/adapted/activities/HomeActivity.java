package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.adapters.MediaAdapter;
import com.itismob.s03.groupiseight.adapted.api.MediaApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.WindowInsetsHelper;
import com.itismob.s03.groupiseight.adapted.models.MediaCategory;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import java.util.ArrayList;
import java.util.List;

public class HomeActivity extends AppCompatActivity {

    private AuthManager authManager;
    private final List<MediaAdapter> sectionAdapters = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowInsetsHelper.enableEdgeToEdge(this);
        setContentView(R.layout.activity_home);
        WindowInsetsHelper.applySystemBarPadding(findViewById(R.id.home_root), false);

        authManager = new AuthManager(this);

        updateHeaderAuthButton();
        findViewById(R.id.home_search_bar).setOnClickListener(v -> openExplore(null, true));

        setupCategoryTile(R.id.tile_books, R.drawable.ic_category_book,
                R.string.category_books_plural, MediaCategory.BOOK);
        setupCategoryTile(R.id.tile_movies, R.drawable.ic_category_movie,
                R.string.category_movies_plural, MediaCategory.MOVIE);
        setupCategoryTile(R.id.tile_tv_series, R.drawable.ic_category_tv,
                R.string.category_tv_series, MediaCategory.TV_SERIES);
        setupCategoryTile(R.id.tile_music, R.drawable.ic_category_music,
                R.string.category_music, MediaCategory.MUSIC);

        // Popular media from the APIs, one section per category (hidden until loaded).
        setupPopularSection(R.id.section_popular_books, R.id.list_popular_books,
                R.string.home_section_popular_books, MediaCategory.BOOK);
        setupPopularSection(R.id.section_popular_movies, R.id.list_popular_movies,
                R.string.home_section_popular_movies, MediaCategory.MOVIE);
        setupPopularSection(R.id.section_popular_tv, R.id.list_popular_tv,
                R.string.home_section_popular_tv, MediaCategory.TV_SERIES);
        setupPopularSection(R.id.section_popular_music, R.id.list_popular_music,
                R.string.home_section_popular_music, MediaCategory.MUSIC);

        setupTrendingAdaptationsSection();
        setupRecentlyAddedSection();

        setupBottomNavigation();
    }

    /** One of the four category shortcuts: opens Explore already filtered to that category. */
    private void setupCategoryTile(@IdRes int tileId, @DrawableRes int iconRes,
                                   @StringRes int labelRes, MediaCategory category) {
        View tile = findViewById(tileId);
        ((ImageView) tile.findViewById(R.id.tile_icon)).setImageResource(iconRes);
        ((TextView) tile.findViewById(R.id.tile_label)).setText(labelRes);
        tile.setOnClickListener(v -> openExplore(category, false));
    }

    /**
     * Trending adaptations: movies and TV shows verified as adaptations of a book (TMDB keyword + Novel credit,
     * confirmed against Google Books). The header is always shown; below it is a short status message while
     * verifying, then either the cards or an empty message. No sample data.
     */
    private void setupTrendingAdaptationsSection() {
        View header = findViewById(R.id.section_trending_adaptations);
        ((TextView) header.findViewById(R.id.section_title)).setText(R.string.home_section_trending_adaptations);
        header.findViewById(R.id.section_see_all).setOnClickListener(v -> openExplore(null, false));

        RecyclerView list = findViewById(R.id.list_trending_adaptations);
        TextView status = findViewById(R.id.text_trending_adaptations_empty);
        list.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        MediaAdapter adapter = new MediaAdapter(new ArrayList<>(), true);
        sectionAdapters.add(adapter);
        list.setAdapter(adapter);

        MediaApiService.getTrendingAdaptations(getString(R.string.adaptation_based_on_format),
                new MediaApiService.Callback() {
                    @Override
                    public void onSuccess(List<MediaItem> items) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (items.isEmpty()) {
                            showTrendingEmpty(list, status);
                            return;
                        }
                        adapter.submitList(items);
                        status.setVisibility(View.GONE);
                        list.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void onError(Exception error) {
                        // Offline / missing key / providers down: nothing verified, so show the empty state.
                        if (!isFinishing() && !isDestroyed()) {
                            showTrendingEmpty(list, status);
                        }
                    }
                });
    }

    private void showTrendingEmpty(RecyclerView list, TextView status) {
        list.setVisibility(View.GONE);
        status.setText(R.string.home_trending_adaptations_empty);
        status.setVisibility(View.VISIBLE);
    }

    /** A popular-media row for one category. Stays hidden if the API fails or returns nothing. */
    private void setupPopularSection(@IdRes int headerId, @IdRes int listId, @StringRes int titleRes,
                                     MediaCategory category) {
        View header = findViewById(headerId);
        ((TextView) header.findViewById(R.id.section_title)).setText(titleRes);
        header.findViewById(R.id.section_see_all).setOnClickListener(v -> openExplore(category, false));

        RecyclerView list = findViewById(listId);
        list.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        MediaAdapter adapter = new MediaAdapter(new ArrayList<>(), true);
        sectionAdapters.add(adapter);
        list.setAdapter(adapter);

        MediaApiService.getPopular(category, new MediaApiService.Callback() {
            @Override
            public void onSuccess(List<MediaItem> items) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (items.isEmpty()) {
                    showMusicFallback(category, adapter, header, list);
                    return;
                }
                adapter.submitList(items.subList(0, Math.min(items.size(), 10)));
                header.setVisibility(View.VISIBLE);
                list.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(Exception error) {
                // Offline / missing key: leave this section hidden (music falls back to sample data).
                if (!isFinishing() && !isDestroyed()) {
                    showMusicFallback(category, adapter, header, list);
                }
            }
        });
    }

    /**
     * Recently added: the newest releases across books, movies, TV and music (max 3 each, newest first).
     * API only: the row stays hidden if every request fails or nothing was released in the windows.
     */
    private void setupRecentlyAddedSection() {
        View header = findViewById(R.id.section_recently_added);
        ((TextView) header.findViewById(R.id.section_title)).setText(R.string.home_section_recently_added);
        header.findViewById(R.id.section_see_all).setOnClickListener(v -> openExplore(null, false));

        RecyclerView list = findViewById(R.id.list_recently_added);
        list.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        MediaAdapter adapter = new MediaAdapter(new ArrayList<>(), true);
        sectionAdapters.add(adapter);
        list.setAdapter(adapter);

        MediaApiService.getRecentlyAdded(new MediaApiService.Callback() {
            @Override
            public void onSuccess(List<MediaItem> items) {
                if (isFinishing() || isDestroyed() || items.isEmpty()) {
                    return; // empty success: nothing recent, no sample fallback
                }
                adapter.submitList(items);
                header.setVisibility(View.VISIBLE);
                list.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(Exception error) {
                // Every provider failed: leave the row hidden (no sample fallback).
            }
        });
    }

    /** Popular Music only: when the Apple chart fails or is unusable, show the sample music instead. */
    private void showMusicFallback(MediaCategory category, MediaAdapter adapter, View header, RecyclerView list) {
        if (category != MediaCategory.MUSIC) {
            return;
        }
        List<MediaItem> samples = new ArrayList<>();
        for (MediaItem item : SampleMediaData.getAllMedia()) {
            if (item.getCategory() == MediaCategory.MUSIC) {
                samples.add(item);
            }
        }
        if (samples.isEmpty()) {
            return;
        }
        adapter.submitList(samples.subList(0, Math.min(samples.size(), 10)));
        header.setVisibility(View.VISIBLE);
        list.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateHeaderAuthButton();
        for (MediaAdapter adapter : sectionAdapters) {
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
        }
    }

    private void updateHeaderAuthButton() {
        ImageButton authButton = findViewById(R.id.home_logout_button);
        if (authButton != null) {
            if (authManager.isLoggedIn()) {
                authButton.setImageResource(R.drawable.ic_logout);
                authButton.setContentDescription(getString(R.string.home_logout));
                authButton.setOnClickListener(v -> logout());
            } else {
                authButton.setImageResource(R.drawable.ic_nav_profile);
                authButton.setContentDescription(getString(R.string.login_button));
                authButton.setOnClickListener(v -> {
                    Intent intent = new Intent(this, LoginActivity.class);
                    startActivity(intent);
                });
            }
        }
    }

    private boolean requireAuth() {
        if (!authManager.isLoggedIn()) {
            Toast.makeText(this, "Please log in or register to access this feature", Toast.LENGTH_SHORT).show();
            Intent intent = new Intent(this, LoginActivity.class);
            startActivity(intent);
            return false;
        }
        return true;
    }

    private void setupBottomNavigation() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);
        bottomNav.setSelectedItemId(R.id.nav_home);
        bottomNav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_explore) {
                openExplore(null, false);
                return false; // keep Home highlighted; Explore opens as its own screen
            } else if (item.getItemId() == R.id.nav_my_library) {
                openMyLibrary();
                return false;
            } else if (item.getItemId() == R.id.nav_profile) {
                openProfile();
                return false;
            }

            return true;
        });
    }

    /**
     * Opens Explore.
     *
     * @param category    category to pre-select, or null for All
     * @param focusSearch true to put the cursor in the search field straight away
     */
    private void openExplore(MediaCategory category, boolean focusSearch) {
        if (!requireAuth()) {
            return;
        }
        Intent intent = new Intent(this, ExploreActivity.class);
        if (category != null) {
            intent.putExtra(ExploreActivity.EXTRA_CATEGORY, category.name());
        }
        intent.putExtra(ExploreActivity.EXTRA_FOCUS_SEARCH, focusSearch);
        startActivity(intent);
    }

    private void openMyLibrary() {
        if (!requireAuth()) {
            return;
        }
        Intent intent = new Intent(this, MyLibraryActivity.class);
        startActivity(intent);
    }

    private void openProfile() {
        if (!requireAuth()) {
            return;
        }
        Intent intent = new Intent(this, ProfileActivity.class);
        startActivity(intent);
    }

    private void logout() {
        new AuthManager(this).logout();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
