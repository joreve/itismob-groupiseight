package com.itismob.s03.groupiseight.adapted.helpers;

import android.content.Context;
import android.content.SharedPreferences;

public class RatingManager {

    private static final String PREFS_NAME = "adapted_ratings_prefs";
    private static final String KEY_USER_RATING_PREFIX = "user_rating_";
    private static final String KEY_AVG_PREFIX = "avg_rating_";

    private final SharedPreferences prefs;

    public RatingManager(Context context) {
        Context appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Saves the user's personal rating locally for quick retrieval in RatingActivity.
     */
    public void saveUserRating(String userEmail, String mediaKey, float rating) {
        String normalizedEmail = userEmail != null ? userEmail.trim().toLowerCase() : "guest";
        String userKey = KEY_USER_RATING_PREFIX + normalizedEmail + "_" + mediaKey;
        prefs.edit().putFloat(userKey, rating).apply();
    }

    /**
     * Returns the user's previously submitted rating for a media item, or -1 if not rated yet.
     */
    public float getUserRating(String userEmail, String mediaKey) {
        String normalizedEmail = userEmail != null ? userEmail.trim().toLowerCase() : "guest";
        String userKey = KEY_USER_RATING_PREFIX + normalizedEmail + "_" + mediaKey;
        return prefs.getFloat(userKey, -1f);
    }

    /**
     * Gets the current average rating for a media item (from local cache or fallback base rating).
     */
    public float getAverageRating(String mediaKey, float baseRating) {
        String avgKey = KEY_AVG_PREFIX + mediaKey;
        float cachedAvg = prefs.getFloat(avgKey, -1f);
        if (cachedAvg >= 0) {
            return cachedAvg;
        }
        return baseRating > 0 ? baseRating : 0.0f;
    }

    /**
     * Caches the authoritative average rating from the backend database.
     */
    public void cacheAverageRating(String mediaKey, float averageRating) {
        prefs.edit().putFloat(KEY_AVG_PREFIX + mediaKey, averageRating).apply();
    }
}
