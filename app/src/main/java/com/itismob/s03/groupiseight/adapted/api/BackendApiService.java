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
    private static final String BASE_URL = "http://127.0.0.1:3000/api";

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