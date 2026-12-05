package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.CoverLoader;
import com.itismob.s03.groupiseight.adapted.helpers.RatingManager;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import org.json.JSONObject;

import java.util.Locale;

public class MediaDetailsActivity extends AppCompatActivity {

    private MediaItem item;
    private String userEmail;

    private TextView currentStatusText;
    private ChipGroup statusChipGroup;
    private MaterialButton toggleFavoriteBtn;
    private MaterialButton removeLibraryBtn;

    private String currentStatus = null;
    private boolean isFavorite = false;
    private boolean isUpdatingUi = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AuthManager authManager = new AuthManager(this);
        if (!authManager.isLoggedIn()) {
            Toast.makeText(this, "Please log in or register to access this feature", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        userEmail = authManager.getLoggedInEmail();

        setContentView(R.layout.activity_media_details);

        MaterialToolbar toolbar = findViewById(R.id.details_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        int mediaId = getIntent().getIntExtra("extra_media_id", -1);
        item = SampleMediaData.getMediaById(mediaId);

        if (item == null) {
            Toast.makeText(this, "Media not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        CoverLoader.load((ImageView) findViewById(R.id.details_cover), item);
        ((TextView) findViewById(R.id.details_title)).setText(item.getTitle());
        ((TextView) findViewById(R.id.details_creator)).setText(item.getCreator());
        updateMetadataText();

        bindLibraryViews();

        findViewById(R.id.btn_rate_media).setOnClickListener(v -> {
            Intent intent = new Intent(this, RatingActivity.class);
            intent.putExtra("extra_media_id", item.getId());
            startActivity(intent);
        });

        View btnViewReviews = findViewById(R.id.btn_view_reviews);
        if (btnViewReviews != null) {
            btnViewReviews.setOnClickListener(v -> {
                Intent intent = new Intent(this, ReviewsActivity.class);
                intent.putExtra(ReviewsActivity.EXTRA_MEDIA_ID, item.getId());
                startActivity(intent);
            });
        }

        MaterialButton compareBtn = findViewById(R.id.btn_compare_adaptation);
        if (compareBtn != null) {
            Integer linkedId = item.getLinkedMediaId();
            String note = item.hasAdaptationNote() ? item.getAdaptationNote() : null;

            if (linkedId == null) {
                String titleLower = item.getTitle().toLowerCase();
                for (MediaItem sample : SampleMediaData.getAllMedia()) {
                    if (sample.getLinkedMediaId() != null &&
                            (sample.getTitle().toLowerCase().contains(titleLower) ||
                                    titleLower.contains(sample.getTitle().toLowerCase()))) {
                        linkedId = sample.getLinkedMediaId();
                        if (sample.hasAdaptationNote()) {
                            note = sample.getAdaptationNote();
                        }
                        break;
                    }
                }
            }

            compareBtn.setVisibility(View.VISIBLE);
            if (note != null && !note.isEmpty()) {
                compareBtn.setText(note);
            } else {
                compareBtn.setText("Compare Adaptation");
            }

            final int sourceId = item.getId();
            final int targetId = linkedId != null ? linkedId : 14;

            compareBtn.setOnClickListener(v -> {
                Intent intent = new Intent(this, ComparisonActivity.class);
                intent.putExtra(ComparisonActivity.EXTRA_SOURCE_MEDIA_ID, sourceId);
                intent.putExtra(ComparisonActivity.EXTRA_LINKED_MEDIA_ID, targetId);
                startActivity(intent);
            });
        }
    }

    private void bindLibraryViews() {
        currentStatusText = findViewById(R.id.details_current_status_text);
        statusChipGroup = findViewById(R.id.details_status_chips);
        toggleFavoriteBtn = findViewById(R.id.btn_toggle_favorite);
        removeLibraryBtn = findViewById(R.id.btn_remove_library);

        statusChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (isUpdatingUi) return;
            int checkedId = group.getCheckedChipId();
            String newStatus = null;
            if (checkedId == R.id.chip_details_consuming) {
                newStatus = "Currently Consuming";
            } else if (checkedId == R.id.chip_details_completed) {
                newStatus = "Completed";
            } else if (checkedId == R.id.chip_details_plan) {
                newStatus = "Plan to Consume";
            } else if (checkedId == R.id.chip_details_dropped) {
                newStatus = "Dropped";
            }

            if (newStatus != null) {
                currentStatus = newStatus;
                saveLibraryItem();
            }
        });

        toggleFavoriteBtn.setOnClickListener(v -> {
            isFavorite = !isFavorite;
            if (currentStatus == null) {
                currentStatus = "Plan to Consume";
            }
            saveLibraryItem();
        });

        removeLibraryBtn.setOnClickListener(v -> removeLibraryItem());
    }

    private void loadLibraryItem() {
        if (item == null || userEmail == null) return;

        BackendApiService.getLibraryItem(userEmail, item.getMediaKey(), new BackendApiService.SingleLibraryItemCallback() {
            @Override
            public void onSuccess(JSONObject itemJson) {
                isUpdatingUi = true;
                if (itemJson != null) {
                    currentStatus = itemJson.optString("status", "Plan to Consume");
                    isFavorite = itemJson.optBoolean("isFavorite", false);
                    updateLibraryUi();
                } else {
                    currentStatus = null;
                    isFavorite = false;
                    updateLibraryUi();
                }
                isUpdatingUi = false;
            }

            @Override
            public void onError(String errorMessage) {
                // Ignore load error gracefully
            }
        });
    }

    private void updateLibraryUi() {
        if (currentStatus != null) {
            currentStatusText.setText("Status: " + currentStatus);
            removeLibraryBtn.setVisibility(View.VISIBLE);

            if (currentStatus.equals("Currently Consuming")) {
                statusChipGroup.check(R.id.chip_details_consuming);
            } else if (currentStatus.equals("Completed")) {
                statusChipGroup.check(R.id.chip_details_completed);
            } else if (currentStatus.equals("Plan to Consume")) {
                statusChipGroup.check(R.id.chip_details_plan);
            } else if (currentStatus.equals("Dropped")) {
                statusChipGroup.check(R.id.chip_details_dropped);
            } else {
                statusChipGroup.clearCheck();
            }
        } else {
            currentStatusText.setText("Status: Not in library");
            statusChipGroup.clearCheck();
            removeLibraryBtn.setVisibility(View.GONE);
        }

        if (isFavorite) {
            toggleFavoriteBtn.setText("♥ Favorited");
        } else {
            toggleFavoriteBtn.setText("♡ Add Favorite");
        }
    }

    private void saveLibraryItem() {
        if (item == null || userEmail == null || currentStatus == null) return;

        String categoryName = item.getCategory() != null ? item.getCategory().name() : "";
        String yearStr = String.valueOf(item.getYear());
        String coverUrl = item.hasCoverUrl() ? item.getCoverUrl() : "";
        int coverResId = item.getCoverResId();

        BackendApiService.updateLibraryItem(
                userEmail,
                item.getMediaKey(),
                item.getTitle(),
                item.getCreator(),
                categoryName,
                yearStr,
                coverUrl,
                coverResId,
                currentStatus,
                isFavorite,
                new BackendApiService.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(MediaDetailsActivity.this, "Library status updated!", Toast.LENGTH_SHORT).show();
                        updateLibraryUi();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(MediaDetailsActivity.this, "Failed to update library: " + errorMessage, Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void removeLibraryItem() {
        if (item == null || userEmail == null) return;

        BackendApiService.removeLibraryItem(userEmail, item.getMediaKey(), new BackendApiService.SimpleCallback() {
            @Override
            public void onSuccess() {
                currentStatus = null;
                isFavorite = false;
                isUpdatingUi = true;
                updateLibraryUi();
                isUpdatingUi = false;
                Toast.makeText(MediaDetailsActivity.this, "Removed from library", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String errorMessage) {
                Toast.makeText(MediaDetailsActivity.this, "Failed to remove: " + errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateMetadataText();
        fetchLiveRating();
        loadLibraryItem();
    }

    private void fetchLiveRating() {
        if (item != null) {
            BackendApiService.getRatingSummary(item.getMediaKey(), item.getRating(), new BackendApiService.RatingSummaryCallback() {
                @Override
                public void onSuccess(float averageRating, int count) {
                    new RatingManager(MediaDetailsActivity.this).cacheAverageRating(item.getMediaKey(), averageRating);
                    TextView metadata = findViewById(R.id.details_metadata);
                    if (metadata != null) {
                        metadata.setText(item.getYear() + " • Rating: " + String.format(Locale.getDefault(), "%.1f", averageRating));
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    updateMetadataText();
                }
            });
        }
    }

    private void updateMetadataText() {
        if (item != null) {
            TextView metadata = findViewById(R.id.details_metadata);
            if (metadata != null) {
                metadata.setText(item.getYear() + " • Rating: " + String.format(Locale.getDefault(), "%.1f", item.getRating(this)));
            }
        }
    }
}
