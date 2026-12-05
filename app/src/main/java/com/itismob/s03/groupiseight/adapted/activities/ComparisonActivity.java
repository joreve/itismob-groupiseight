package com.itismob.s03.groupiseight.adapted.activities;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import com.itismob.s03.groupiseight.adapted.R;
import com.itismob.s03.groupiseight.adapted.adapters.CommentAdapter;
import com.itismob.s03.groupiseight.adapted.adapters.ComparisonAdapter;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.helpers.AuthManager;
import com.itismob.s03.groupiseight.adapted.helpers.WindowInsetsHelper;
import com.itismob.s03.groupiseight.adapted.models.CommentModel;
import com.itismob.s03.groupiseight.adapted.models.ComparisonModel;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;
import com.itismob.s03.groupiseight.adapted.api.BackendApiService;
import org.json.JSONArray;
import org.json.JSONObject;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.view.animation.AccelerateDecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Module G: Adaptation Comparison Activity
 * Allows users to compare an original work (e.g. Book) side-by-side with its adaptation (e.g. Movie/TV),
 * view adaptation faithfulness metrics, aspect breakdown, and participate in community voting and comments.
 */
public class ComparisonActivity extends AppCompatActivity {

    public static final String EXTRA_SOURCE_MEDIA_ID = "extra_source_media_id";
    public static final String EXTRA_LINKED_MEDIA_ID = "extra_linked_media_id";
    private static final String PREFS_VOTES = "comparison_votes_prefs";

    private AutoCompleteTextView pairSpinner;
    private MaterialCardView sourceCard;
    private ImageView sourceCoverImg;
    private TextView sourceBadgeTxt;
    private TextView sourceTitleTxt;
    private TextView sourceCreatorTxt;
    private TextView sourceMetaTxt;

    private MaterialCardView targetCard;
    private ImageView targetCoverImg;
    private TextView targetBadgeTxt;
    private TextView targetTitleTxt;
    private TextView targetCreatorTxt;
    private TextView targetMetaTxt;

    private TextView faithfulnessScoreTxt;
    private LinearProgressIndicator faithfulnessProgress;
    private TextView comparisonVerdictTxt;

    private MaterialButton voteSourceBtn;
    private MaterialButton voteEqualBtn;
    private MaterialButton voteTargetBtn;
    private LinearProgressIndicator communityPollProgress;
    private TextView voteStatusTxt;

    private MaterialButton swapBtn;

    private RecyclerView aspectsRecyclerView;
    private ComparisonAdapter adapter;

    private RecyclerView commentsRecyclerView;
    private CommentAdapter commentAdapter;
    private TextInputEditText etCommentInput;
    private MaterialButton btnPostComment;
    private final List<CommentModel> currentComments = new ArrayList<>();

    private int currentSourceId = -1;
    private int currentTargetId = -1;
    private ComparisonModel currentComparison;
    private final List<PairOption> availablePairs = new ArrayList<>();

    private static class PairOption {
        final int sourceId;
        final int targetId;
        final String displayName;

        PairOption(int sourceId, int targetId, String displayName) {
            this.sourceId = sourceId;
            this.targetId = targetId;
            this.displayName = displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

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
        setContentView(R.layout.activity_comparison);
        WindowInsetsHelper.applySystemBarPadding(findViewById(R.id.comparison_root), false);

        initViews();
        setupToolbar();
        setupAvailablePairs();
        parseIntentExtras();
        setupAspectsList();
        setupCommentsList();
        setupClickListeners();

        updateComparisonView();
    }

    private void initViews() {
        pairSpinner = findViewById(R.id.spinner_comparison_pairs);

        sourceCard = findViewById(R.id.card_source_media);
        sourceCoverImg = findViewById(R.id.img_source_cover);
        sourceBadgeTxt = findViewById(R.id.txt_source_badge);
        sourceTitleTxt = findViewById(R.id.txt_source_title);
        sourceCreatorTxt = findViewById(R.id.txt_source_creator);
        sourceMetaTxt = findViewById(R.id.txt_source_meta);

        targetCard = findViewById(R.id.card_target_media);
        targetCoverImg = findViewById(R.id.img_target_cover);
        targetBadgeTxt = findViewById(R.id.txt_target_badge);
        targetTitleTxt = findViewById(R.id.txt_target_title);
        targetCreatorTxt = findViewById(R.id.txt_target_creator);
        targetMetaTxt = findViewById(R.id.txt_target_meta);

        faithfulnessScoreTxt = findViewById(R.id.txt_faithfulness_score);
        faithfulnessProgress = findViewById(R.id.progress_faithfulness);
        comparisonVerdictTxt = findViewById(R.id.txt_comparison_verdict);

        voteSourceBtn = findViewById(R.id.btn_vote_source);
        voteEqualBtn = findViewById(R.id.btn_vote_equal);
        voteTargetBtn = findViewById(R.id.btn_vote_target);
        communityPollProgress = findViewById(R.id.progress_community_poll);
        voteStatusTxt = findViewById(R.id.txt_vote_status);
        swapBtn = findViewById(R.id.btn_swap_comparison);

        aspectsRecyclerView = findViewById(R.id.rv_comparison_aspects);

        commentsRecyclerView = findViewById(R.id.rv_comparison_comments);
        etCommentInput = findViewById(R.id.et_comment_input);
        btnPostComment = findViewById(R.id.btn_post_comment);
    }

    private void setupToolbar() {
        MaterialToolbar toolbar = findViewById(R.id.comparison_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupAvailablePairs() {
        availablePairs.clear();

        List<MediaItem> allMedia = SampleMediaData.getAllMedia();
        for (MediaItem item : allMedia) {
            if (item.getLinkedMediaId() != null) {
                int sourceId = item.getId();
                int linkedId = item.getLinkedMediaId();

                // Avoid duplicate pair options in reverse direction
                boolean exists = false;
                for (PairOption option : availablePairs) {
                    if ((option.sourceId == sourceId && option.targetId == linkedId) ||
                        (option.sourceId == linkedId && option.targetId == sourceId)) {
                        exists = true;
                        break;
                    }
                }

                if (!exists) {
                    MediaItem linkedItem = SampleMediaData.getMediaById(linkedId);
                    if (linkedItem != null) {
                        String label = item.getTitle() + " (" +
                                getString(item.getCategory().getLabelResId()) + " vs " +
                                getString(linkedItem.getCategory().getLabelResId()) + ")";
                        availablePairs.add(new PairOption(sourceId, linkedId, label));
                    }
                }
            }
        }

        ArrayAdapter<PairOption> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_dropdown_item_1line, availablePairs);
        pairSpinner.setAdapter(spinnerAdapter);
        pairSpinner.setOnItemClickListener((parent, view, position, id) -> {
            PairOption selected = availablePairs.get(position);
            currentSourceId = selected.sourceId;
            currentTargetId = selected.targetId;
            updateComparisonView();
        });
    }

    private void parseIntentExtras() {
        int intentSource = getIntent().getIntExtra(EXTRA_SOURCE_MEDIA_ID, -1);
        int intentLinked = getIntent().getIntExtra(EXTRA_LINKED_MEDIA_ID, -1);

        if (intentSource != -1 && intentLinked != -1) {
            currentSourceId = intentSource;
            currentTargetId = intentLinked;
        } else if (!availablePairs.isEmpty()) {
            currentSourceId = availablePairs.get(0).sourceId;
            currentTargetId = availablePairs.get(0).targetId;
        } else {
            // Default pair (Dune Book vs Dune Movie)
            currentSourceId = 2;
            currentTargetId = 14;
        }
    }

    private void setupAspectsList() {
        adapter = new ComparisonAdapter(new ArrayList<>(), "", "");
        aspectsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        aspectsRecyclerView.setAdapter(adapter);
    }

    private void setupCommentsList() {
        commentAdapter = new CommentAdapter(currentComments);
        commentAdapter.setOnCommentLikeListener((comment, position) -> {
            if (comment.getMongoId() != null) {
                String userEmail = new AuthManager(this).getLoggedInEmail();
                BackendApiService.toggleCommentLike(comment.getMongoId(), userEmail, new BackendApiService.SimpleCallback() {
                    @Override
                    public void onSuccess() {}
                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(ComparisonActivity.this, "Like failed", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
        commentsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        commentsRecyclerView.setAdapter(commentAdapter);
    }

    private void setupClickListeners() {
        sourceCard.setOnClickListener(v -> openMediaDetails(currentSourceId));
        targetCard.setOnClickListener(v -> openMediaDetails(currentTargetId));

        swapBtn.setOnClickListener(v -> swapSides());

        voteSourceBtn.setOnClickListener(v -> handleUserVote("SOURCE"));
        voteEqualBtn.setOnClickListener(v -> handleUserVote("EQUAL"));
        voteTargetBtn.setOnClickListener(v -> handleUserVote("TARGET"));

        btnPostComment.setOnClickListener(v -> postUserComment());
    }

    private void updateComparisonView() {
        MediaItem sourceItem = SampleMediaData.getMediaById(currentSourceId);
        MediaItem targetItem = SampleMediaData.getMediaById(currentTargetId);

        if (sourceItem == null || targetItem == null) {
            return;
        }

        // Update pair selector dropdown text matching selected pair
        for (int i = 0; i < availablePairs.size(); i++) {
            PairOption option = availablePairs.get(i);
            if ((option.sourceId == currentSourceId && option.targetId == currentTargetId) ||
                (option.sourceId == currentTargetId && option.targetId == currentSourceId)) {
                pairSpinner.setText(option.displayName, false);
                break;
            }
        }

        // Apply primary focus highlighting to source card (left)
        int primaryColor = MaterialColors.getColor(sourceCard, androidx.appcompat.R.attr.colorPrimary, 0);
        int outlineColor = MaterialColors.getColor(targetCard, android.R.attr.textColorSecondary, 0);
        int twoDp = (int) (2 * getResources().getDisplayMetrics().density);
        int oneDp = (int) (1 * getResources().getDisplayMetrics().density);

        sourceCard.setStrokeColor(primaryColor);
        sourceCard.setStrokeWidth(twoDp);

        targetCard.setStrokeColor(outlineColor);
        targetCard.setStrokeWidth(oneDp);

        // Bind Source Card (Primary Focus)
        sourceCoverImg.setImageResource(sourceItem.getCoverResId());
        sourceBadgeTxt.setText("★ " + getString(sourceItem.getCategory().getLabelResId()) + " (PRIMARY FOCUS)");
        sourceBadgeTxt.setTextColor(primaryColor);
        sourceTitleTxt.setText(sourceItem.getTitle());
        sourceCreatorTxt.setText(sourceItem.getCreator());
        sourceMetaTxt.setText(String.format(Locale.getDefault(), "%d • ★ %.1f",
                sourceItem.getYear(), sourceItem.getRating(this)));

        // Bind Target Card (Secondary)
        targetCoverImg.setImageResource(targetItem.getCoverResId());
        targetBadgeTxt.setText(getString(targetItem.getCategory().getLabelResId()));
        targetBadgeTxt.setTextColor(MaterialColors.getColor(targetCard, android.R.attr.textColorSecondary, 0));
        targetTitleTxt.setText(targetItem.getTitle());
        targetCreatorTxt.setText(targetItem.getCreator());
        targetMetaTxt.setText(String.format(Locale.getDefault(), "%d • ★ %.1f",
                targetItem.getYear(), targetItem.getRating(this)));

        // Load comparison model metrics
        currentComparison = ComparisonModel.getComparisonFor(currentSourceId, currentTargetId);
        faithfulnessScoreTxt.setText(String.format(Locale.getDefault(), "%d%%", currentComparison.getFaithfulnessPercentage()));
        faithfulnessProgress.setProgress(currentComparison.getFaithfulnessPercentage());
        comparisonVerdictTxt.setText(currentComparison.getVerdict());

        // Update votes and poll display from API
        fetchVotesAndPoll(sourceItem, targetItem);

        // Update aspect breakdown RecyclerView
        String sourceLabel = getString(sourceItem.getCategory().getLabelResId()).toUpperCase(Locale.getDefault()) + " VERSION";
        String targetLabel = getString(targetItem.getCategory().getLabelResId()).toUpperCase(Locale.getDefault()) + " VERSION";
        adapter.updateData(currentComparison.getAspects(), sourceLabel, targetLabel);

        // Load comments for current pair from API
        loadCommentsFromApi();
    }

    private void fetchVotesAndPoll(MediaItem sourceItem, MediaItem targetItem) {
        String pairKey = getVoteKey(currentSourceId, currentTargetId);
        String userEmail = new AuthManager(this).getLoggedInEmail();

        BackendApiService.getComparisonVotes(pairKey, userEmail, new BackendApiService.ComparisonVotesCallback() {
            @Override
            public void onSuccess(JSONObject voteStats) {
                int apiSourceVotes = voteStats.optInt("sourceVotes", 0);
                int apiTargetVotes = voteStats.optInt("targetVotes", 0);
                int equalVotes = voteStats.optInt("equalVotes", 0);
                String apiUserVote = voteStats.optString("userVote", "");

                int uiSourceVotes = currentSourceId < currentTargetId ? apiSourceVotes : apiTargetVotes;
                int uiTargetVotes = currentSourceId < currentTargetId ? apiTargetVotes : apiSourceVotes;
                String uiUserVote = mapApiVerdictToUi(apiUserVote);

                updatePollUI(sourceItem, targetItem, uiSourceVotes, uiTargetVotes, equalVotes, uiUserVote);
            }

            @Override
            public void onError(String errorMessage) {
                // Fallback to local
                updatePollUI(sourceItem, targetItem, currentComparison.getSourceVotes(), currentComparison.getTargetVotes(), 0, null);
            }
        });
    }

    private String mapApiVerdictToUi(String apiVerdict) {
        if ("EQUAL".equalsIgnoreCase(apiVerdict) || apiVerdict == null || apiVerdict.isEmpty()) {
            return apiVerdict;
        }
        if (currentSourceId < currentTargetId) {
            return apiVerdict;
        } else {
            return "SOURCE".equalsIgnoreCase(apiVerdict) ? "TARGET" : "SOURCE";
        }
    }

    private String mapUiVerdictToApi(String uiVerdict) {
        if ("EQUAL".equalsIgnoreCase(uiVerdict) || uiVerdict == null || uiVerdict.isEmpty()) {
            return uiVerdict;
        }
        if (currentSourceId < currentTargetId) {
            return uiVerdict;
        } else {
            return "SOURCE".equalsIgnoreCase(uiVerdict) ? "TARGET" : "SOURCE";
        }
    }

    private void updatePollUI(MediaItem sourceItem, MediaItem targetItem, int sourceVotes, int targetVotes, int equalVotes, String userVote) {
        int totalVotes = sourceVotes + targetVotes + equalVotes;
        int sourcePct = totalVotes > 0 ? Math.round((sourceVotes * 100f) / totalVotes) : 33;
        int targetPct = totalVotes > 0 ? Math.round((targetVotes * 100f) / totalVotes) : 33;
        int equalPct = totalVotes > 0 ? Math.round((equalVotes * 100f) / totalVotes) : 34;

        String sourceCategory = getString(sourceItem.getCategory().getLabelResId());
        String targetCategory = getString(targetItem.getCategory().getLabelResId());

        voteSourceBtn.setText(getString(R.string.comparison_vote_source_format, sourceCategory, formatVoteCount(sourceVotes)));
        voteTargetBtn.setText(getString(R.string.comparison_vote_target_format, targetCategory, formatVoteCount(targetVotes)));
        voteEqualBtn.setText(getString(R.string.comparison_vote_equal_format, formatVoteCount(equalVotes)));

        communityPollProgress.setProgress(sourcePct + (equalPct / 2)); // rough estimate for progress bar which is linear
        voteStatusTxt.setText(getString(R.string.comparison_vote_status_format, sourcePct, sourceCategory, targetPct, targetCategory, equalPct));

        // Reset highlight
        voteSourceBtn.setText(voteSourceBtn.getText().toString().replace("✓ ", ""));
        voteTargetBtn.setText(voteTargetBtn.getText().toString().replace("✓ ", ""));
        voteEqualBtn.setText(voteEqualBtn.getText().toString().replace("✓ ", ""));
        voteSourceBtn.setStrokeWidth(0);
        voteTargetBtn.setStrokeWidth(0);
        voteEqualBtn.setStrokeWidth(0);

        if ("SOURCE".equalsIgnoreCase(userVote)) {
            voteSourceBtn.setText("✓ " + voteSourceBtn.getText());
            voteSourceBtn.setStrokeWidth(4);
            highlightSide(sourceCard, targetCard, false);
        } else if ("TARGET".equalsIgnoreCase(userVote)) {
            voteTargetBtn.setText("✓ " + voteTargetBtn.getText());
            voteTargetBtn.setStrokeWidth(4);
            highlightSide(targetCard, sourceCard, false);
        } else if ("EQUAL".equalsIgnoreCase(userVote)) {
            voteEqualBtn.setText("✓ " + voteEqualBtn.getText());
            voteEqualBtn.setStrokeWidth(4);
            highlightSide(sourceCard, targetCard, true);
        } else {
            // Equal neutral state
            highlightSide(sourceCard, targetCard, true);
        }
    }

    private void highlightSide(MaterialCardView pickedCard, MaterialCardView unpickedCard, boolean isEqual) {
        if (isEqual) {
            pickedCard.animate().scaleX(1.0f).scaleY(1.0f).alpha(1.0f).setDuration(200).start();
            unpickedCard.animate().scaleX(1.0f).scaleY(1.0f).alpha(1.0f).setDuration(200).start();
            pickedCard.setCardElevation(2f * getResources().getDisplayMetrics().density);
            unpickedCard.setCardElevation(2f * getResources().getDisplayMetrics().density);
        } else {
            pickedCard.animate().scaleX(1.04f).scaleY(1.04f).alpha(1.0f).setDuration(300).start();
            unpickedCard.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.6f).setDuration(300).start();
            pickedCard.setCardElevation(8f * getResources().getDisplayMetrics().density);
            unpickedCard.setCardElevation(2f * getResources().getDisplayMetrics().density);
        }
    }

    private void handleUserVote(String verdict) {
        String pairKey = getVoteKey(currentSourceId, currentTargetId);
        String userEmail = new AuthManager(this).getLoggedInEmail();

        String apiVerdict = mapUiVerdictToApi(verdict);

        BackendApiService.submitComparisonVote(pairKey, userEmail, apiVerdict, new BackendApiService.ComparisonVotesCallback() {
            @Override
            public void onSuccess(JSONObject voteStats) {
                int apiSourceVotes = voteStats.optInt("sourceVotes", 0);
                int apiTargetVotes = voteStats.optInt("targetVotes", 0);
                int equalVotes = voteStats.optInt("equalVotes", 0);
                String apiUserVote = voteStats.optString("userVote", "");

                int uiSourceVotes = currentSourceId < currentTargetId ? apiSourceVotes : apiTargetVotes;
                int uiTargetVotes = currentSourceId < currentTargetId ? apiTargetVotes : apiSourceVotes;
                String uiUserVote = mapApiVerdictToUi(apiUserVote);

                MediaItem sourceItem = SampleMediaData.getMediaById(currentSourceId);
                MediaItem targetItem = SampleMediaData.getMediaById(currentTargetId);
                if (sourceItem != null && targetItem != null) {
                    updatePollUI(sourceItem, targetItem, uiSourceVotes, uiTargetVotes, equalVotes, uiUserVote);
                }
                
                String votedName = "Tie";
                if ("SOURCE".equalsIgnoreCase(verdict)) votedName = sourceItem != null ? sourceItem.getTitle() : "Source";
                if ("TARGET".equalsIgnoreCase(verdict)) votedName = targetItem != null ? targetItem.getTitle() : "Target";
                Toast.makeText(ComparisonActivity.this, getString(R.string.comparison_voted_source, votedName), Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String errorMessage) {
                Toast.makeText(ComparisonActivity.this, "Vote failed: " + errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void postUserComment() {
        if (etCommentInput == null) return;
        String text = etCommentInput.getText() != null ? etCommentInput.getText().toString().trim() : "";
        if (TextUtils.isEmpty(text)) {
            etCommentInput.setError(getString(R.string.comparison_comment_hint));
            return;
        }

        String pairKey = getVoteKey(currentSourceId, currentTargetId);
        AuthManager auth = new AuthManager(this);
        String email = auth.getLoggedInEmail();
        String name = email != null && email.contains("@") ? email.split("@")[0] : "User";

        BackendApiService.addCommentForPair(pairKey, email, name, text, new BackendApiService.SimpleCallback() {
            @Override
            public void onSuccess() {
                etCommentInput.setText("");
                Toast.makeText(ComparisonActivity.this, getString(R.string.comparison_comment_posted), Toast.LENGTH_SHORT).show();
                loadCommentsFromApi();
            }

            @Override
            public void onError(String errorMessage) {
                Toast.makeText(ComparisonActivity.this, "Post failed: " + errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadCommentsFromApi() {
        String pairKey = getVoteKey(currentSourceId, currentTargetId);
        BackendApiService.getCommentsForPair(pairKey, new BackendApiService.CommentsCallback() {
            @Override
            public void onSuccess(JSONArray commentsJson) {
                currentComments.clear();
                for (int i = 0; i < commentsJson.length(); i++) {
                    JSONObject obj = commentsJson.optJSONObject(i);
                    if (obj != null) {
                        String id = obj.optString("_id");
                        String author = obj.optString("authorName", "Unknown");
                        String date = obj.optString("createdAt", "").substring(0, 10);
                        String text = obj.optString("commentText", "");
                        JSONArray likes = obj.optJSONArray("likes");
                        int likesCount = likes != null ? likes.length() : 0;

                        CommentModel commentModel = new CommentModel(
                                id.hashCode(), author, date, text,
                                R.drawable.ic_adapted_logo_light_theme, pairKey, likesCount
                        );
                        commentModel.setMongoId(id);
                        if (likes != null) {
                            String myEmail = new AuthManager(ComparisonActivity.this).getLoggedInEmail();
                            if (myEmail != null) {
                                for(int j=0; j<likes.length(); j++) {
                                    if(myEmail.equalsIgnoreCase(likes.optString(j))) {
                                        commentModel.setLiked(true);
                                        break;
                                    }
                                }
                            }
                        }
                        currentComments.add(commentModel);
                    }
                }
                if (commentAdapter != null) {
                    commentAdapter.updateComments(currentComments);
                }
            }

            @Override
            public void onError(String errorMessage) {
                // Fallback to local
                loadSampleComments();
            }
        });
    }

    private void loadSampleComments() {
        currentComments.clear();
        String pairKey = getVoteKey(currentSourceId, currentTargetId);

        if (currentSourceId == 2 || currentTargetId == 2) {
            // Dune
            currentComments.add(new CommentModel(1, "Marcus V.", "2 hours ago",
                    "Denis Villeneuve captured the scale of Arrakis insanely well. The book's internal monologues were translated into Hans Zimmer's score and visual pacing.",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 24));
            currentComments.add(new CommentModel(2, "Elena R.", "5 hours ago",
                    "The book spends so much time on ecology and water discipline that felt slightly trimmed in the movie, but visually it's a masterpiece.",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 18));
            currentComments.add(new CommentModel(3, "David K.", "1 day ago",
                    "Splitting Dune into two parts was the best decision for a faithful adaptation!",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 31));
        } else if (currentSourceId == 1 || currentTargetId == 1) {
            // Hunger Games
            currentComments.add(new CommentModel(4, "Sarah T.", "3 hours ago",
                    "Jennifer Lawrence embodied Katniss's internal trauma perfectly even without the first-person narrator voice.",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 15));
            currentComments.add(new CommentModel(5, "Chris M.", "6 hours ago",
                    "Adding the Gamemaker control room scenes behind the scenes made the movie adaptation even richer than the book POV.",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 22));
        } else {
            // Default sample comments
            currentComments.add(new CommentModel(6, "Jordan P.", "4 hours ago",
                    "The adaptation captures the main dramatic arcs well while tailoring the story pacing for the screen.",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 12));
            currentComments.add(new CommentModel(7, "Taylor S.", "8 hours ago",
                    "Great character performances that bring the original work to life!",
                    R.drawable.ic_adapted_logo_light_theme, pairKey, 9));
        }

        if (commentAdapter != null) {
            commentAdapter.updateComments(currentComments);
        }
    }

    private void swapSides() {
        ObjectAnimator srcOut = ObjectAnimator.ofFloat(sourceCard, "alpha", 1f, 0f);
        ObjectAnimator tgtOut = ObjectAnimator.ofFloat(targetCard, "alpha", 1f, 0f);
        srcOut.setDuration(150);
        tgtOut.setDuration(150);

        AnimatorSet outSet = new AnimatorSet();
        outSet.playTogether(srcOut, tgtOut);
        outSet.setInterpolator(new AccelerateDecelerateInterpolator());

        outSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                int temp = currentSourceId;
                currentSourceId = currentTargetId;
                currentTargetId = temp;
                updateComparisonView();

                ObjectAnimator srcIn = ObjectAnimator.ofFloat(sourceCard, "alpha", 0f, 1f);
                ObjectAnimator tgtIn = ObjectAnimator.ofFloat(targetCard, "alpha", 0f, 1f);
                srcIn.setDuration(150);
                tgtIn.setDuration(150);
                AnimatorSet inSet = new AnimatorSet();
                inSet.playTogether(srcIn, tgtIn);
                inSet.start();
            }
        });
        outSet.start();
    }

    private void openMediaDetails(int mediaId) {
        Intent intent = new Intent(this, MediaDetailsActivity.class);
        intent.putExtra("extra_media_id", mediaId);
        startActivity(intent);
    }

    private String getVoteKey(int sourceId, int targetId) {
        int min = Math.min(sourceId, targetId);
        int max = Math.max(sourceId, targetId);
        return "vote_pair_" + min + "_" + max;
    }

    private String formatVoteCount(int count) {
        if (count >= 1000) {
            return String.format(Locale.getDefault(), "%,d", count);
        }
        return String.valueOf(count);
    }
}
