package com.itismob.s03.groupiseight.adapted.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.adapters.CommentAdapter;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.models.CommentModel;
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
 * Displays comment thread for a review and allows posting, editing, and deleting comments.
 */
public class CommentsActivity extends AppCompatActivity implements CommentAdapter.OnCommentActionListener {

    public static final String EXTRA_REVIEW_ID = "extra_review_id";

    private int reviewId;
    private String reviewMongoId;
    private String currentUserEmail;
    private final List<CommentModel> commentsList = new ArrayList<>();
    private CommentAdapter adapter;
    private RecyclerView rvComments;
    private View emptyStateView;
    private EditText etCommentInput;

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
        currentUserEmail = authManager.getLoggedInEmail();

        setContentView(R.layout.activity_comments);

        reviewId = getIntent().getIntExtra(EXTRA_REVIEW_ID, -1);
        reviewMongoId = getIntent().getStringExtra("extra_review_mongo_id");

        ReviewModel review = SampleMediaData.getReviewById(reviewId);

        MaterialToolbar toolbar = findViewById(R.id.comments_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        TextView tvHeaderAuthor = findViewById(R.id.tv_comment_header_author);
        TextView tvHeaderReview = findViewById(R.id.tv_comment_header_review);

        String passedAuthor = getIntent().getStringExtra("extra_review_author");
        String passedText = getIntent().getStringExtra("extra_review_text");
        float passedRating = getIntent().getFloatExtra("extra_review_rating", -1f);

        if (passedAuthor != null && !passedAuthor.isEmpty()) {
            String ratingStr = passedRating > 0 ? String.format(Locale.ROOT, "★ %.1f", passedRating) : "";
            tvHeaderAuthor.setText("Review by " + passedAuthor + (ratingStr.isEmpty() ? "" : (" (" + ratingStr + ")")));
            tvHeaderReview.setText("\"" + (passedText != null ? passedText : "") + "\"");
        } else if (review != null) {
            tvHeaderAuthor.setText("Review by " + review.getAuthorName() + " (" + String.format(Locale.ROOT, "★ %.1f", review.getRating()) + ")");
            tvHeaderReview.setText("\"" + review.getReviewText() + "\"");
        } else {
            tvHeaderAuthor.setText("Community Discussion Thread");
            tvHeaderReview.setText("Comments");
        }

        rvComments = findViewById(R.id.rv_comments);
        emptyStateView = findViewById(R.id.layout_comments_empty);
        etCommentInput = findViewById(R.id.et_comment_input);
        MaterialButton btnSend = findViewById(R.id.btn_send_comment);

        rvComments.setLayoutManager(new LinearLayoutManager(this));
        adapter = new CommentAdapter(commentsList, currentUserEmail, this);
        rvComments.setAdapter(adapter);

        loadComments();

        btnSend.setOnClickListener(v -> postComment());
    }

    private void loadComments() {
        String targetKey = (reviewMongoId != null && !reviewMongoId.isEmpty()) ? reviewMongoId : (reviewId != -1 ? String.valueOf(reviewId) : null);
        if (targetKey != null) {
            BackendApiService.getCommentsForReview(targetKey, new BackendApiService.CommentsCallback() {
                @Override
                public void onSuccess(JSONArray commentsJson) {
                    if (commentsJson != null && commentsJson.length() > 0) {
                        parseBackendComments(commentsJson);
                    } else if (commentsList.isEmpty()) {
                        loadSampleComments();
                    }
                    updateUi();
                }

                @Override
                public void onError(String errorMessage) {
                    if (commentsList.isEmpty()) {
                        loadSampleComments();
                    }
                    updateUi();
                }
            });
        } else {
            if (commentsList.isEmpty()) {
                loadSampleComments();
            }
            updateUi();
        }
    }

    private void parseBackendComments(JSONArray commentsJson) {
        commentsList.clear();
        for (int i = 0; i < commentsJson.length(); i++) {
            JSONObject obj = commentsJson.optJSONObject(i);
            if (obj == null) continue;

            String mongoId = obj.optString("_id", "");
            String commentUserEmail = obj.optString("userEmail", "");
            String author = obj.optString("authorName", commentUserEmail.isEmpty() ? "Community User" : commentUserEmail);
            String text = obj.optString("commentText", obj.optString("text", ""));
            String createdAt = obj.optString("createdAt", "");
            JSONArray likesArray = obj.optJSONArray("likes");
            int likesCount = likesArray != null ? likesArray.length() : 0;

            String dateStr = formatDate(createdAt);

            CommentModel model = new CommentModel(
                    i + 1,
                    mongoId,
                    commentUserEmail,
                    reviewId,
                    author,
                    dateStr,
                    text,
                    R.drawable.ic_person_avatar,
                    null,
                    likesCount
            );
            commentsList.add(model);
        }
    }

    private void loadSampleComments() {
        commentsList.clear();
        List<CommentModel> loaded = SampleMediaData.getCommentsForReview(reviewId);
        commentsList.addAll(loaded);
    }

    private void updateUi() {
        if (commentsList.isEmpty()) {
            rvComments.setVisibility(View.GONE);
            emptyStateView.setVisibility(View.VISIBLE);
        } else {
            rvComments.setVisibility(View.VISIBLE);
            emptyStateView.setVisibility(View.GONE);
            adapter.updateComments(commentsList);
            rvComments.post(() -> rvComments.smoothScrollToPosition(commentsList.size() - 1));
        }
    }

    private String formatDate(String rawDate) {
        if (rawDate == null || rawDate.isEmpty()) return "Just now";
        try {
            SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            Date date = isoFormat.parse(rawDate);
            if (date != null) {
                SimpleDateFormat outFormat = new SimpleDateFormat("MMM d, HH:mm", Locale.US);
                return outFormat.format(date);
            }
        } catch (Exception ignored) {
        }
        return "Just now";
    }

    private void postComment() {
        String input = etCommentInput.getText().toString().trim();
        if (TextUtils.isEmpty(input)) {
            Toast.makeText(this, "Please write a comment first", Toast.LENGTH_SHORT).show();
            return;
        }

        String authorName = currentUserEmail != null ? currentUserEmail : "Community User";

        // Optimistic UI update: add comment to list immediately so it appears on screen without delay
        CommentModel newLocalComment = new CommentModel(
                commentsList.size() + 1,
                null,
                currentUserEmail,
                reviewId,
                authorName,
                "Just now",
                input,
                R.drawable.ic_person_avatar,
                null,
                0
        );
        commentsList.add(newLocalComment);
        etCommentInput.setText("");
        updateUi();

        if (reviewMongoId != null && !reviewMongoId.isEmpty()) {
            BackendApiService.addComment(reviewMongoId, currentUserEmail, authorName, input, new BackendApiService.SimpleCallback() {
                @Override
                public void onSuccess() {
                    Toast.makeText(CommentsActivity.this, "Comment posted!", Toast.LENGTH_SHORT).show();
                    loadComments();
                }

                @Override
                public void onError(String errorMessage) {
                    Toast.makeText(CommentsActivity.this, "Server error: " + errorMessage, Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            SampleMediaData.addComment(reviewId, authorName, input);
            Toast.makeText(this, "Comment posted!", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onEditComment(CommentModel comment, int position) {
        if (comment == null) return;

        EditText input = new EditText(this);
        input.setText(comment.getCommentText());
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding, padding, padding);

        new AlertDialog.Builder(this)
                .setTitle("Edit Comment")
                .setView(input)
                .setPositiveButton("Save", (dialog, which) -> {
                    String updatedText = input.getText().toString().trim();
                    if (updatedText.isEmpty()) {
                        Toast.makeText(this, "Comment cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (comment.getMongoId() != null && !comment.getMongoId().isEmpty()) {
                        BackendApiService.updateComment(comment.getMongoId(), currentUserEmail, updatedText, new BackendApiService.SimpleCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(CommentsActivity.this, "Comment updated!", Toast.LENGTH_SHORT).show();
                                loadComments();
                            }

                            @Override
                            public void onError(String errorMessage) {
                                Toast.makeText(CommentsActivity.this, "Failed to update comment: " + errorMessage, Toast.LENGTH_SHORT).show();
                            }
                        });
                    } else {
                        Toast.makeText(this, "Comment updated locally", Toast.LENGTH_SHORT).show();
                        loadComments();
                    }
                })
                .setNeutralButton("Delete", (dialog, which) -> {
                    // Optimistically remove comment locally so it vanishes immediately from screen
                    commentsList.remove(comment);
                    updateUi();

                    if (comment.getMongoId() != null && !comment.getMongoId().isEmpty()) {
                        BackendApiService.deleteComment(comment.getMongoId(), currentUserEmail, new BackendApiService.SimpleCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(CommentsActivity.this, "Comment deleted", Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onError(String errorMessage) {
                                Toast.makeText(CommentsActivity.this, "Server error on delete: " + errorMessage, Toast.LENGTH_SHORT).show();
                                loadComments();
                            }
                        });
                    } else {
                        Toast.makeText(this, "Comment deleted", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
