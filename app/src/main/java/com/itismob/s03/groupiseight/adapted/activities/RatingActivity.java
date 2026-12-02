package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.RatingManager;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import java.util.Locale;

public class RatingActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!new AuthManager(this).isLoggedIn()) {
            Toast.makeText(this, "Please log in or register to access this feature", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_rating);

        MaterialToolbar toolbar = findViewById(R.id.rating_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        int mediaId = getIntent().getIntExtra("extra_media_id", -1);
        MediaItem item = SampleMediaData.getMediaById(mediaId);

        if (item != null) {
            ((TextView) findViewById(R.id.rating_media_title)).setText("Rate " + item.getTitle());
        }

        RatingBar ratingBar = findViewById(R.id.media_rating_bar);
        RatingManager ratingManager = new RatingManager(this);
        AuthManager authManager = new AuthManager(this);
        String userEmail = authManager.getLoggedInEmail();

        if (item != null) {
            float existingRating = ratingManager.getUserRating(userEmail, item.getMediaKey());
            if (existingRating > 0) {
                ratingBar.setRating(existingRating);
            }
        }

        findViewById(R.id.btn_submit_rating).setOnClickListener(v -> {
            float rating = ratingBar.getRating();
            if (rating == 0.0f) {
                Toast.makeText(this, "Please select a rating", Toast.LENGTH_SHORT).show();
            } else if (item != null) {
                ratingManager.saveUserRating(userEmail, item.getMediaKey(), rating);

                BackendApiService.submitRating(item.getMediaKey(), userEmail, rating, item.getRating(), new BackendApiService.RatingCallback() {
                    @Override
                    public void onSuccess(float newAverageRating) {
                        ratingManager.cacheAverageRating(item.getMediaKey(), newAverageRating);
                        String msg = String.format(Locale.getDefault(), "Rating submitted! New average: %.1f ★", newAverageRating);
                        Toast.makeText(RatingActivity.this, msg, Toast.LENGTH_SHORT).show();
                        finish();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(RatingActivity.this, "Saved locally. Server error: " + errorMessage, Toast.LENGTH_SHORT).show();
                        finish();
                    }
                });
            } else {
                finish();
            }
        });
    }
}