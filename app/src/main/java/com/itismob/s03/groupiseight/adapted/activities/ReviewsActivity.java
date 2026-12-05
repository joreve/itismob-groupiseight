package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.adapters.ReviewAdapter;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.RatingManager;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;
import com.itismob.s03.groupiseight.adapted.models.ReviewModel;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Activity for Module H: Reviews and Community Interaction.
 * Displays community reviews for a selected media item.
 */
public class ReviewsActivity extends AppCompatActivity implements ReviewAdapter.OnReviewActionListener {

    public static final String EXTRA_MEDIA_ID = "extra_media_id";

    private int mediaId;
    private String userEmail;
    private MediaItem mediaItem;
    private final List<ReviewModel> reviewsList = new ArrayList<>();
    private ReviewAdapter adapter;
    private RecyclerView rvReviews;
    private View emptyStateView;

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

        setContentView(R.layout.activity_reviews);

        mediaId = getIntent().getIntExtra(EXTRA_MEDIA_ID, -1);
        mediaItem = SampleMediaData.getMediaById(mediaId);

        if (mediaItem == null) {
            Toast.makeText(this, "Media not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.reviews_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        TextView tvTitle = findViewById(R.id.tv_reviews_media_title);
        TextView tvSubtitle = findViewById(R.id.tv_reviews_media_subtitle);

        tvTitle.setText(mediaItem.getTitle());
        String categoryLabel = getString(mediaItem.getCategory().getLabelResId());
        tvSubtitle.setText(categoryLabel + " • " + mediaItem.getCreator() + " (" + mediaItem.getYear() + ")");

        rvReviews = findViewById(R.id.rv_reviews);
        emptyStateView = findViewById(R.id.layout_reviews_empty);

        rvReviews.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ReviewAdapter(reviewsList, userEmail, this);
        rvReviews.setAdapter(adapter);

        findViewById(R.id.fab_add_review).setOnClickListener(v -> showWriteReviewDialog());

        loadReviews();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadReviews();
    }

    private void loadReviews() {
        BackendApiService.getReviewsForMedia(mediaId, new BackendApiService.ReviewsCallback() {
            @Override
            public void onSuccess(JSONArray reviewsJson) {
                if (reviewsJson != null && reviewsJson.length() > 0) {
                    parseBackendReviews(reviewsJson);
                } else {
                    loadSampleReviews();
                }
                updateUi();
            }

            @Override
            public void onError(String errorMessage) {
                loadSampleReviews();
                updateUi();
            }
        });
    }

    private void parseBackendReviews(JSONArray reviewsJson) {
        reviewsList.clear();
        String currentEmailNorm = userEmail != null ? userEmail.trim().toLowerCase() : "";
        RatingManager ratingManager = new RatingManager(this);
        String mediaKey = mediaItem != null ? mediaItem.getMediaKey() : null;

        for (int i = 0; i < reviewsJson.length(); i++) {
            JSONObject obj = reviewsJson.optJSONObject(i);
            if (obj == null) continue;

            String mongoId = obj.optString("_id", "");
            String reviewUserEmail = obj.optString("userEmail", "").trim().toLowerCase();
            String author = obj.optString("authorName", reviewUserEmail.isEmpty() ? "Community User" : reviewUserEmail);
            float rating = (float) obj.optDouble("rating", 5.0);

            // Check if user has a submitted rating in RatingManager for this media item
            if (mediaKey != null && !reviewUserEmail.isEmpty()) {
                float userSavedRating = ratingManager.getUserRating(reviewUserEmail, mediaKey);
                if (userSavedRating > 0) {
                    rating = userSavedRating;
                } else if (reviewUserEmail.equalsIgnoreCase(currentEmailNorm)) {
                    float myRating = ratingManager.getUserRating(currentEmailNorm, mediaKey);
                    if (myRating > 0) {
                        rating = myRating;
                    }
                }
            }

            String reviewText = obj.optString("reviewText", "");
            String createdAt = obj.optString("createdAt", "");

            JSONArray likesArray = obj.optJSONArray("likes");
            int likeCount = likesArray != null ? likesArray.length() : 0;
            boolean isLiked = false;
            if (likesArray != null) {
                for (int j = 0; j < likesArray.length(); j++) {
                    if (currentEmailNorm.equals(likesArray.optString(j, "").trim().toLowerCase())) {
                        isLiked = true;
                        break;
                    }
                }
            }

            String dateStr = formatDate(createdAt);

            ReviewModel model = new ReviewModel(
                    i + 1,
                    mongoId,
                    reviewUserEmail,
                    mediaId,
                    author,
                    rating,
                    reviewText,
                    dateStr,
                    likeCount,
                    0,
                    isLiked
            );
            reviewsList.add(model);
        }
    }

    private void loadSampleReviews() {
        reviewsList.clear();
        List<ReviewModel> loaded = SampleMediaData.getReviewsForMedia(mediaId);
        reviewsList.addAll(loaded);
    }

    private void updateUi() {
        if (reviewsList.isEmpty()) {
            rvReviews.setVisibility(View.GONE);
            emptyStateView.setVisibility(View.VISIBLE);
        } else {
            rvReviews.setVisibility(View.VISIBLE);
            emptyStateView.setVisibility(View.GONE);
            adapter.notifyDataSetChanged();
        }
    }

    private String formatDate(String rawDate) {
        if (rawDate == null || rawDate.isEmpty()) return "Recently";
        try {
            SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            Date date = isoFormat.parse(rawDate);
            if (date != null) {
                SimpleDateFormat outFormat = new SimpleDateFormat("MMM d, yyyy", Locale.US);
                return outFormat.format(date);
            }
        } catch (Exception ignored) {
        }
        return "Recently";
    }

    private void showWriteReviewDialog() {
        if (userEmail != null) {
            String normUserEmail = userEmail.trim().toLowerCase();
            for (int i = 0; i < reviewsList.size(); i++) {
                ReviewModel existing = reviewsList.get(i);
                String existingAuthor = existing.getAuthorName() != null ? existing.getAuthorName().trim().toLowerCase() : "";
                String existingUser = existing.getUserEmail() != null ? existing.getUserEmail().trim().toLowerCase() : "";
                if (normUserEmail.equals(existingAuthor) || normUserEmail.equals(existingUser)) {
                    onEditReviewClick(existing, i);
                    return;
                }
            }
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);

        TextView label = new TextView(this);
        label.setText("Your Rating:");

        RatingBar ratingBar = new RatingBar(this, null, android.R.attr.ratingBarStyle);
        ratingBar.setNumStars(5);
        ratingBar.setStepSize(0.5f);
        ratingBar.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        RatingManager ratingManager = new RatingManager(this);
        float existingRating = (userEmail != null && mediaItem != null)
                ? ratingManager.getUserRating(userEmail, mediaItem.getMediaKey()) : -1f;
        if (existingRating > 0) {
            ratingBar.setRating(existingRating);
        } else {
            ratingBar.setRating(5.0f);
        }

        EditText input = new EditText(this);
        input.setHint("Write your review here...");
        input.setMinLines(3);

        layout.addView(label);
        layout.addView(ratingBar);
        layout.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Write a Review")
                .setView(layout)
                .setPositiveButton("Post", (dialog, which) -> {
                    String reviewText = input.getText().toString().trim();
                    if (reviewText.isEmpty()) {
                        Toast.makeText(this, "Review cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    float selectedRating = ratingBar.getRating();
                    if (selectedRating == 0f) {
                        selectedRating = 5.0f;
                    }
                    final float finalRating = selectedRating;
                    String authorName = userEmail != null ? userEmail : "Community User";

                    // Save rating locally in RatingManager
                    if (mediaItem != null) {
                        ratingManager.saveUserRating(userEmail, mediaItem.getMediaKey(), finalRating);
                    }

                    BackendApiService.addReview(mediaId, userEmail, authorName, finalRating, reviewText, new BackendApiService.SimpleCallback() {
                        @Override
                        public void onSuccess() {
                            Toast.makeText(ReviewsActivity.this, "Review saved!", Toast.LENGTH_SHORT).show();
                            loadReviews();
                        }

                        @Override
                        public void onError(String errorMessage) {
                            Toast.makeText(ReviewsActivity.this, "Failed to save review: " + errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onEditReviewClick(ReviewModel review, int position) {
        if (review == null) return;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);

        TextView label = new TextView(this);
        label.setText("Your Rating:");

        RatingBar ratingBar = new RatingBar(this, null, android.R.attr.ratingBarStyle);
        ratingBar.setNumStars(5);
        ratingBar.setStepSize(0.5f);
        ratingBar.setRating(review.getRating() > 0 ? review.getRating() : 5.0f);
        ratingBar.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        EditText input = new EditText(this);
        input.setText(review.getReviewText());
        input.setMinLines(3);

        layout.addView(label);
        layout.addView(ratingBar);
        layout.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Edit Review")
                .setView(layout)
                .setPositiveButton("Save", (dialog, which) -> {
                    String reviewText = input.getText().toString().trim();
                    if (reviewText.isEmpty()) {
                        Toast.makeText(this, "Review cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    float finalRating = ratingBar.getRating() > 0 ? ratingBar.getRating() : 5.0f;

                    if (mediaItem != null) {
                        new RatingManager(this).saveUserRating(userEmail, mediaItem.getMediaKey(), finalRating);
                    }

                    if (review.getMongoId() != null && !review.getMongoId().isEmpty()) {
                        BackendApiService.updateReview(review.getMongoId(), userEmail, finalRating, reviewText, new BackendApiService.SimpleCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(ReviewsActivity.this, "Review updated!", Toast.LENGTH_SHORT).show();
                                loadReviews();
                            }

                            @Override
                            public void onError(String errorMessage) {
                                Toast.makeText(ReviewsActivity.this, "Failed to update review: " + errorMessage, Toast.LENGTH_SHORT).show();
                            }
                        });
                    } else {
                        Toast.makeText(this, "Review updated locally", Toast.LENGTH_SHORT).show();
                        loadReviews();
                    }
                })
                .setNeutralButton("Delete", (dialog, which) -> {
                    if (review.getMongoId() != null && !review.getMongoId().isEmpty()) {
                        BackendApiService.deleteReview(review.getMongoId(), userEmail, new BackendApiService.SimpleCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(ReviewsActivity.this, "Review deleted", Toast.LENGTH_SHORT).show();
                                loadReviews();
                            }

                            @Override
                            public void onError(String errorMessage) {
                                Toast.makeText(ReviewsActivity.this, "Failed to delete review: " + errorMessage, Toast.LENGTH_SHORT).show();
                            }
                        });
                    } else {
                        Toast.makeText(this, "Review removed", Toast.LENGTH_SHORT).show();
                        loadReviews();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onLikeClick(ReviewModel review, int position) {
        if (review.getMongoId() != null && !review.getMongoId().isEmpty() && userEmail != null) {
            review.toggleLike();
            adapter.notifyItemChanged(position);

            BackendApiService.toggleReviewLike(review.getMongoId(), userEmail, new BackendApiService.SimpleCallback() {
                @Override
                public void onSuccess() {
                    // Like updated on server
                }

                @Override
                public void onError(String errorMessage) {
                    Toast.makeText(ReviewsActivity.this, "Like failed: " + errorMessage, Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            SampleMediaData.toggleReviewLike(review.getId());
            adapter.notifyItemChanged(position);
        }
    }

    @Override
    public void onCommentClick(ReviewModel review) {
        Intent intent = new Intent(this, CommentsActivity.class);
        intent.putExtra(CommentsActivity.EXTRA_REVIEW_ID, review.getId());
        if (review.getMongoId() != null && !review.getMongoId().isEmpty()) {
            intent.putExtra("extra_review_mongo_id", review.getMongoId());
        }
        intent.putExtra("extra_review_author", review.getAuthorName());
        intent.putExtra("extra_review_text", review.getReviewText());
        intent.putExtra("extra_review_rating", review.getRating());
        startActivity(intent);
    }
}
