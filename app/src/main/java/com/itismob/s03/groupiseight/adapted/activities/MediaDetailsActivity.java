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
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.CoverLoader;
import com.itismob.s03.groupiseight.adapted.helpers.RatingManager;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import java.util.Locale;

public class MediaDetailsActivity extends AppCompatActivity {

    private MediaItem item;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!new AuthManager(this).isLoggedIn()) {
            Toast.makeText(this, "Please log in or register to access this feature", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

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
        if (item.getLinkedMediaId() != null) {
            compareBtn.setVisibility(View.VISIBLE);
            compareBtn.setText(item.hasAdaptationNote() ? item.getAdaptationNote() : "View Adaptation");
            compareBtn.setOnClickListener(v -> {
                Intent intent = new Intent(this, ComparisonActivity.class);
                intent.putExtra("extra_source_media_id", item.getId());
                intent.putExtra("extra_linked_media_id", item.getLinkedMediaId());
                startActivity(intent);
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateMetadataText();
        fetchLiveRating();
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