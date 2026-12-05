package com.itismob.s03.groupiseight.adapted.api;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BackendApiService {

    // 10.0.2.2 maps to your PC's localhost when using the Android Emulator.
    // Replace with your deployed Render/Railway URL later (or your PC's Wi-Fi IP for a physical phone).
    private static final String BASE_URL = "http://10.0.2.2:3000/api";

    private static final ExecutorService executor = Executors.newCachedThreadPool();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static class ProfileData {
        public String email;
        public String bio;
        public String memberSince;
        public int trackedCount;
        public int reviewsCount;
        public int comparisonsCount;
        public int favoritesCount;
        public JSONArray favorites;
    }

    public interface ProfileCallback {
        void onSuccess(ProfileData data);
        void onError(String errorMessage);
    }

    public interface SimpleCallback {
        void onSuccess();
        void onError(String errorMessage);
    }

    public interface ReviewsCallback {
        void onSuccess(JSONArray reviewsJson);
        void onError(String errorMessage);
    }

    public interface CommentsCallback {
        void onSuccess(JSONArray commentsJson);
        void onError(String errorMessage);
    }

    public interface ComparisonVotesCallback {
        void onSuccess(JSONObject voteStats);
        void onError(String errorMessage);
    }

    public interface RatingCallback {
        void onSuccess(float newAverageRating);
        void onError(String errorMessage);
    }

    public interface RatingSummaryCallback {
        void onSuccess(float averageRating, int count);
        void onError(String errorMessage);
    }

    public interface LibraryCallback {
        void onSuccess(JSONArray itemsJson);
        void onError(String errorMessage);
    }

    public interface SingleLibraryItemCallback {
        void onSuccess(JSONObject itemJson); // null if not found
        void onError(String errorMessage);
    }

    public static void getUserProfile(String email, ProfileCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(email.trim().toLowerCase(), "UTF-8");
                URL url = new URL(BASE_URL + "/users/" + encodedEmail + "/profile");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    JSONObject stats = json.optJSONObject("stats");

                    ProfileData data = new ProfileData();
                    data.email = json.optString("email", email);
                    data.bio = json.optString("bio", "");
                    data.memberSince = json.optString("memberSince", "");
                    if (stats != null) {
                        data.trackedCount = stats.optInt("tracked", 0);
                        data.reviewsCount = stats.optInt("reviews", 0);
                        data.comparisonsCount = stats.optInt("comparisons", 0);
                        data.favoritesCount = stats.optInt("favorites", 0);
                    }
                    data.favorites = json.optJSONArray("favorites");
                    if (data.favorites == null) {
                        data.favorites = new JSONArray();
                    }

                    mainHandler.post(() -> callback.onSuccess(data));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void updateUserBio(String email, String newBio, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(email.trim().toLowerCase(), "UTF-8");
                URL url = new URL(BASE_URL + "/users/" + encodedEmail + "/bio");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PUT");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("bio", newBio);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Update failed (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getReviewsForMedia(int mediaId, ReviewsCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/reviews?mediaId=" + mediaId);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONArray json = new JSONArray(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void addReview(int mediaId, String userEmail, String authorName, float rating, String reviewText, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/reviews");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("mediaId", mediaId);
                payload.put("userEmail", userEmail);
                payload.put("authorName", authorName);
                payload.put("rating", rating);
                payload.put("reviewText", reviewText);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to post review (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void toggleReviewLike(String reviewMongoId, String userEmail, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/reviews/" + reviewMongoId + "/like");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("userEmail", userEmail);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Like failed (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void updateReview(String reviewMongoId, String userEmail, float rating, String reviewText, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/reviews/" + URLEncoder.encode(reviewMongoId, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PUT");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("rating", rating);
                payload.put("reviewText", reviewText);
                payload.put("userEmail", userEmail != null ? userEmail.trim().toLowerCase() : "");

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to edit review (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void deleteReview(String reviewMongoId, String userEmail, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(userEmail != null ? userEmail.trim().toLowerCase() : "", "UTF-8");
                URL url = new URL(BASE_URL + "/reviews/" + URLEncoder.encode(reviewMongoId, "UTF-8") + "?userEmail=" + encodedEmail);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to delete review (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getCommentsForReview(String reviewMongoId, CommentsCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments?reviewId=" + URLEncoder.encode(reviewMongoId, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONArray json = new JSONArray(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getCommentsForPair(String pairKey, CommentsCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments?pairKey=" + URLEncoder.encode(pairKey, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONArray json = new JSONArray(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void addCommentForPair(String pairKey, String userEmail, String authorName, String commentText, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("pairKey", pairKey);
                payload.put("userEmail", userEmail);
                payload.put("authorName", authorName);
                payload.put("commentText", commentText);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to post comment (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void toggleCommentLike(String commentMongoId, String userEmail, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments/" + commentMongoId + "/like");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("userEmail", userEmail);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Like failed (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getComparisonVotes(String pairKey, String userEmail, ComparisonVotesCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String urlStr = BASE_URL + "/comparisonvotes?pairKey=" + URLEncoder.encode(pairKey, "UTF-8");
                if (userEmail != null && !userEmail.isEmpty()) {
                    urlStr += "&userEmail=" + URLEncoder.encode(userEmail, "UTF-8");
                }
                URL url = new URL(urlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + ")"));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void submitComparisonVote(String pairKey, String userEmail, String verdict, ComparisonVotesCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comparisonvotes");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("pairKey", pairKey);
                payload.put("userEmail", userEmail);
                payload.put("verdict", verdict);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + ")"));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void addComment(String reviewMongoId, String userEmail, String authorName, String commentText, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("reviewId", reviewMongoId);
                payload.put("userEmail", userEmail);
                payload.put("authorName", authorName);
                payload.put("commentText", commentText);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to post comment (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void updateComment(String commentMongoId, String userEmail, String newCommentText, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/comments/" + URLEncoder.encode(commentMongoId, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PUT");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("commentText", newCommentText);
                payload.put("userEmail", userEmail != null ? userEmail.trim().toLowerCase() : "");

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to edit comment (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void deleteComment(String commentMongoId, String userEmail, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(userEmail != null ? userEmail.trim().toLowerCase() : "", "UTF-8");
                URL url = new URL(BASE_URL + "/comments/" + URLEncoder.encode(commentMongoId, "UTF-8") + "?userEmail=" + encodedEmail);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to delete comment (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void submitRating(String mediaKey, String userEmail, float rating, float baseRating, RatingCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/ratings");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("mediaKey", mediaKey);
                payload.put("userEmail", userEmail);
                payload.put("rating", rating);
                payload.put("baseRating", baseRating);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    float newAvg = (float) json.optDouble("averageRating", rating);
                    mainHandler.post(() -> callback.onSuccess(newAvg));
                } else {
                    mainHandler.post(() -> callback.onError("Failed to submit rating (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getRatingSummary(String mediaKey, float baseRating, RatingSummaryCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/ratings?mediaKey=" + URLEncoder.encode(mediaKey, "UTF-8") + "&baseRating=" + baseRating);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    float avg = (float) json.optDouble("averageRating", baseRating);
                    int count = json.optInt("count", 0);
                    mainHandler.post(() -> callback.onSuccess(avg, count));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + ")"));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getLibraryItems(String userEmail, LibraryCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(userEmail.trim().toLowerCase(), "UTF-8");
                URL url = new URL(BASE_URL + "/library?userEmail=" + encodedEmail);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    JSONArray json = new JSONArray(responseBody);
                    mainHandler.post(() -> callback.onSuccess(json));
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void getLibraryItem(String userEmail, String mediaKey, SingleLibraryItemCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(userEmail.trim().toLowerCase(), "UTF-8");
                String encodedKey = URLEncoder.encode(mediaKey, "UTF-8");
                URL url = new URL(BASE_URL + "/library?userEmail=" + encodedEmail + "&mediaKey=" + encodedKey);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                String responseBody = readStream(responseCode >= 200 && responseCode < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream());

                if (responseCode >= 200 && responseCode < 300) {
                    if (responseBody.trim().isEmpty() || responseBody.trim().equals("null")) {
                        mainHandler.post(() -> callback.onSuccess(null));
                    } else {
                        JSONObject json = new JSONObject(responseBody);
                        mainHandler.post(() -> callback.onSuccess(json));
                    }
                } else {
                    mainHandler.post(() -> callback.onError("Server error (" + responseCode + "): " + responseBody));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void updateLibraryItem(
            String userEmail,
            String mediaKey,
            String title,
            String creator,
            String category,
            String year,
            String coverUrl,
            int coverResId,
            String status,
            boolean isFavorite,
            SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/library");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("userEmail", userEmail.trim().toLowerCase());
                payload.put("mediaKey", mediaKey);
                payload.put("title", title);
                payload.put("creator", creator != null ? creator : "");
                payload.put("category", category != null ? category : "");
                payload.put("year", year != null ? year : "");
                payload.put("coverUrl", coverUrl != null ? coverUrl : "");
                payload.put("coverResId", coverResId);
                payload.put("status", status);
                payload.put("isFavorite", isFavorite);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to update library (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void removeLibraryItem(String userEmail, String mediaKey, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encodedEmail = URLEncoder.encode(userEmail.trim().toLowerCase(), "UTF-8");
                String encodedKey = URLEncoder.encode(mediaKey, "UTF-8");
                URL url = new URL(BASE_URL + "/library?userEmail=" + encodedEmail + "&mediaKey=" + encodedKey);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Failed to remove item (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void registerUser(String email, String passwordHash, String birthday, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/users/register");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("email", email);
                payload.put("passwordHash", passwordHash);
                payload.put("birthday", birthday);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Registration failed (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static void loginUser(String email, String passwordHash, SimpleCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(BASE_URL + "/users/login");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                JSONObject payload = new JSONObject();
                payload.put("email", email);
                payload.put("passwordHash", passwordHash);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    mainHandler.post(callback::onSuccess);
                } else {
                    String err = readStream(conn.getErrorStream());
                    mainHandler.post(() -> callback.onError("Login failed (" + responseCode + "): " + err));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError("Connection failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static String readStream(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }
}