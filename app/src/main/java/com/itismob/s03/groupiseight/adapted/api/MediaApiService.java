package com.itismob.s03.groupiseight.adapted.api;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.itismob.s03.groupiseight.adapted.BuildConfig;
import com.itismob.s03.groupiseight.adapted.data.SampleMediaData;
import com.itismob.s03.groupiseight.adapted.models.MediaCategory;
import com.itismob.s03.groupiseight.adapted.models.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches media from Google Books (books), TMDB (movies, TV) and iTunes (music).
 * Uses plain HttpURLConnection + org.json (no extra dependencies). All callbacks run on the main thread.
 * Results are temporary: they are only registered in {@link ApiMediaCache}, never persisted.
 */
public final class MediaApiService {

    public interface Callback {
        void onSuccess(List<MediaItem> items);

        void onError(Exception error);
    }

    private interface Task {
        List<MediaItem> run() throws Exception;
    }

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final String TMDB_BASE = "https://api.themoviedb.org/3";
    private static final String TMDB_IMAGE = "https://image.tmdb.org/t/p/w342";

    private MediaApiService() {
    }

    // ------------------------------------------------------------------ public API

    /** Searches one category, or all four when category is null. */
    public static void search(String query, MediaCategory category, Callback callback) {
        List<Task> tasks = new ArrayList<>();
        if (category == null || category == MediaCategory.BOOK) {
            tasks.add(() -> booksSearch(query));
        }
        if (category == null || category == MediaCategory.MOVIE) {
            tasks.add(() -> tmdb("/search/movie", "&query=" + enc(query), MediaCategory.MOVIE));
        }
        if (category == null || category == MediaCategory.TV_SERIES) {
            tasks.add(() -> tmdb("/search/tv", "&query=" + enc(query), MediaCategory.TV_SERIES));
        }
        if (category == null || category == MediaCategory.MUSIC) {
            tasks.add(() -> itunes(query));
        }
        runAll(tasks, callback);
    }

    /** Popular items for one category, for the Home screen sections. */
    public static void getPopular(MediaCategory category, Callback callback) {
        List<Task> tasks = new ArrayList<>();
        switch (category) {
            case BOOK:
                tasks.add(() -> booksSearch("subject:fiction"));
                break;
            case MOVIE:
                tasks.add(() -> tmdb("/trending/movie/week", "", MediaCategory.MOVIE));
                break;
            case TV_SERIES:
                tasks.add(() -> tmdb("/trending/tv/week", "", MediaCategory.TV_SERIES));
                break;
            default:
                // Popular music: Apple's Philippines most-played chart (shared with Explore's default music via browse()).
                tasks.add(() -> appleMusicChart());
                break;
        }
        runAll(tasks, callback);
    }

    /**
     * Explore with no search text: popular media for one category, or all four when category is null.
     * Books: Google Books (fiction), Movies/TV: TMDB popular, Music: Apple RSS PH most-played chart
     * (the same source as the Home screen). Typed searches still use {@link #search} / iTunes.
     */
    public static void browse(MediaCategory category, Callback callback) {
        List<Task> tasks = new ArrayList<>();
        if (category == null || category == MediaCategory.BOOK) {
            tasks.add(() -> booksSearch("subject:fiction"));
        }
        if (category == null || category == MediaCategory.MOVIE) {
            tasks.add(() -> tmdb("/movie/popular", "", MediaCategory.MOVIE));
        }
        if (category == null || category == MediaCategory.TV_SERIES) {
            tasks.add(() -> tmdb("/tv/popular", "", MediaCategory.TV_SERIES));
        }
        if (category == null || category == MediaCategory.MUSIC) {
            // Music-only: a failure propagates so Explore shows its usual error + sample fallback.
            // All: books/movies/TV must still show, so a failed chart is replaced by sample music here.
            final boolean allTab = category == null;
            tasks.add(() -> allTab ? appleMusicChartOrSamples() : appleMusicChart());
        }
        runAll(tasks, callback);
    }

    // ------------------------------------------------------------------ task runner

    /** Runs the tasks in parallel. Succeeds if at least one provider answers; errors only if all fail. */
    private static void runAll(List<Task> tasks, Callback callback) {
        final int total = tasks.size();
        final List<List<MediaItem>> results = new ArrayList<>();
        final Exception[] lastError = new Exception[1];
        final int[] done = {0};
        final int[] failed = {0};

        for (Task task : tasks) {
            EXECUTOR.execute(() -> {
                List<MediaItem> list = null;
                Exception error = null;
                try {
                    list = task.run();
                } catch (Exception e) {
                    error = e;
                }
                final List<MediaItem> finalList = list;
                final Exception finalError = error;
                MAIN.post(() -> {
                    done[0]++;
                    if (finalError != null) {
                        failed[0]++;
                        lastError[0] = finalError;
                    } else {
                        results.add(finalList);
                    }
                    if (done[0] == total) {
                        if (failed[0] == total) {
                            callback.onError(lastError[0]);
                        } else {
                            callback.onSuccess(interleave(results));
                        }
                    }
                });
            });
        }
    }

    /** Round-robin merge so "All" shows a mix of categories instead of 20 books first. */
    private static List<MediaItem> interleave(List<List<MediaItem>> lists) {
        List<MediaItem> merged = new ArrayList<>();
        int max = 0;
        for (List<MediaItem> l : lists) {
            max = Math.max(max, l.size());
        }
        for (int i = 0; i < max; i++) {
            for (List<MediaItem> l : lists) {
                if (i < l.size()) {
                    merged.add(l.get(i));
                }
            }
        }
        return merged;
    }

    // ------------------------------------------------------------------ Google Books

    private static List<MediaItem> booksSearch(String query) throws Exception {
        return GoogleBooksClient.search(query);
    }

    // ------------------------------------------------------------------ TMDB

    private static List<MediaItem> tmdb(String path, String extraParams, MediaCategory category)
            throws Exception {
        if (BuildConfig.TMDB_API_KEY.isEmpty()) {
            throw new IllegalStateException("TMDB_API_KEY missing in local.properties");
        }
        String url = TMDB_BASE + path + "?api_key=" + BuildConfig.TMDB_API_KEY
                + "&include_adult=false" + extraParams;
        JSONArray arr = new JSONObject(get(url)).optJSONArray("results");
        List<MediaItem> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        boolean movie = category == MediaCategory.MOVIE;
        for (int i = 0; i < arr.length() && out.size() < 20; i++) {
            JSONObject o = arr.getJSONObject(i);
            String poster = o.optString("poster_path", "");
            String cover = poster.isEmpty() || poster.equals("null") ? null : TMDB_IMAGE + poster;
            String title = o.optString(movie ? "title" : "name", "Untitled");
            String date = o.optString(movie ? "release_date" : "first_air_date");
            // Search results don't include director/creator: leave it null (pending) unless we already
            // fetched it earlier; MediaAdapter then calls loadCreator() lazily for visible cards.
            String key = category.name() + ":" + o.getInt("id");
            out.add(build(key, title, ApiMediaCache.getCreator(ApiMediaCache.idFor(key)),
                    category, year(date), (float) (o.optDouble("vote_average", 0) / 2.0), null, null, cover));
        }
        return out;
    }

    // ------------------------------------------------------------------ TMDB director / creator (lazy)

    public static final String DIRECTOR_UNAVAILABLE = "Director unavailable";
    public static final String CREATOR_UNAVAILABLE = "Creator unavailable";

    public interface CreatorCallback {
        /** Main thread. Either the name(s), or "Director unavailable" / "Creator unavailable". */
        void onCreatorLoaded(String creator);
    }

    /** Callbacks waiting for an in-flight lookup, so scrolling never fires duplicate requests. Main thread only. */
    private static final Map<Integer, List<CreatorCallback>> PENDING_CREATORS = new HashMap<>();

    /**
     * Fetches the director (movies: /movie/{id}/credits) or creator (TV: /tv/{id} created_by) for one
     * TMDB item. One request per item, cached in {@link ApiMediaCache}; call from the main thread.
     */
    public static void loadCreator(MediaItem item, CreatorCallback callback) {
        MediaCategory category = item.getCategory();
        String key = ApiMediaCache.keyFor(item.getId());
        if (key == null || (category != MediaCategory.MOVIE && category != MediaCategory.TV_SERIES)) {
            return;
        }
        final int id = item.getId();
        final boolean movie = category == MediaCategory.MOVIE;
        final String unavailable = movie ? DIRECTOR_UNAVAILABLE : CREATOR_UNAVAILABLE;

        String cached = ApiMediaCache.getCreator(id);
        if (cached != null) {
            callback.onCreatorLoaded(cached);
            return;
        }
        List<CreatorCallback> waiting = PENDING_CREATORS.get(id);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        PENDING_CREATORS.put(id, waiting);

        final String tmdbId = key.substring(key.indexOf(':') + 1);
        EXECUTOR.execute(() -> {
            String names = null; // null = request failed
            try {
                if (BuildConfig.TMDB_API_KEY.isEmpty()) {
                    throw new IllegalStateException("TMDB_API_KEY missing in local.properties");
                }
                String url = movie
                        ? TMDB_BASE + "/movie/" + tmdbId + "/credits?api_key=" + BuildConfig.TMDB_API_KEY
                        : TMDB_BASE + "/tv/" + tmdbId + "?api_key=" + BuildConfig.TMDB_API_KEY;
                String body = get(url);
                names = movie ? directorsFrom(body) : creatorsFrom(body);
            } catch (Exception ignored) {
                // falls through to "unavailable"; not cached, so a later search can retry
            }
            final String result = names == null ? unavailable : (names.isEmpty() ? unavailable : names);
            final boolean cacheIt = names != null;
            MAIN.post(() -> {
                if (cacheIt) {
                    ApiMediaCache.putCreator(id, result);
                }
                List<CreatorCallback> done = PENDING_CREATORS.remove(id);
                if (done != null) {
                    for (CreatorCallback cb : done) {
                        cb.onCreatorLoaded(result);
                    }
                }
            });
        });
    }

    /** "Director" crew entries from a /movie/{id}/credits response, comma-separated (max 3); "" if none. */
    static String directorsFrom(String json) throws Exception {
        JSONArray crew = new JSONObject(json).optJSONArray("crew");
        List<String> names = new ArrayList<>();
        if (crew != null) {
            for (int i = 0; i < crew.length() && names.size() < 3; i++) {
                JSONObject c = crew.getJSONObject(i);
                String name = c.optString("name", "");
                if ("Director".equals(c.optString("job")) && !name.isEmpty() && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return join(names);
    }

    /** created_by names from a /tv/{id} response, comma-separated (max 3); "" if none. */
    static String creatorsFrom(String json) throws Exception {
        JSONArray createdBy = new JSONObject(json).optJSONArray("created_by");
        List<String> names = new ArrayList<>();
        if (createdBy != null) {
            for (int i = 0; i < createdBy.length() && names.size() < 3; i++) {
                String name = createdBy.getJSONObject(i).optString("name", "");
                if (!name.isEmpty() && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return join(names);
    }

    private static String join(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(n);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ iTunes

    private static List<MediaItem> itunes(String term) throws Exception {
        String url = "https://itunes.apple.com/search?media=music&entity=song&limit=20&term=" + enc(term);
        JSONArray arr = new JSONObject(get(url)).optJSONArray("results");
        List<MediaItem> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (!o.has("trackId")) {
                continue;
            }
            String art = o.optString("artworkUrl100", null);
            if (art != null) {
                art = art.replace("100x100bb", "400x400bb");
            }
            out.add(build("MUSIC:" + o.getLong("trackId"), o.optString("trackName", "Untitled"),
                    o.optString("artistName", "Unknown artist"), MediaCategory.MUSIC,
                    year(o.optString("releaseDate")), 0f, null, o.optString("collectionName", null), art));
        }
        return out;
    }

    // ------------------------------------------------------------------ Apple RSS chart (Home popular music)

    private static final String APPLE_CHART_URL =
            "https://rss.applemarketingtools.com/api/v2/ph/music/most-played/25/songs.json";

    private static List<MediaItem> appleMusicChart() throws Exception {
        try {
            List<MediaItem> songs = parseAppleChart(get(APPLE_CHART_URL));
            Log.d("AppleChart", "Parsed " + songs.size() + " song(s) from the PH most-played chart");
            return songs;
        } catch (Exception e) {
            Log.e("AppleChart", "Apple RSS chart failed: " + e, e);
            throw e; // caller falls back to the sample music row
        }
    }

    /** Explore "All" only: the chart, or the sample songs if the chart request failed (empty success stays empty). */
    private static List<MediaItem> appleMusicChartOrSamples() {
        try {
            return appleMusicChart();
        } catch (Exception e) {
            List<MediaItem> samples = new ArrayList<>();
            for (MediaItem item : SampleMediaData.getAllMedia()) {
                if (item.getCategory() == MediaCategory.MUSIC) {
                    samples.add(item);
                }
            }
            return samples;
        }
    }

    /**
     * Parses {"feed":{"results":[{id,name,artistName,releaseDate,artworkUrl100,url}, ...]}}.
     * Throws if the response is malformed (no feed.results) or lists songs but none are usable, so callers
     * fall back to sample music. A well-formed chart with an empty results array is a successful empty
     * result: it returns an empty list (Home still shows sample music for it; Explore shows its empty state).
     */
    static List<MediaItem> parseAppleChart(String json) throws Exception {
        JSONObject feed = new JSONObject(json).optJSONObject("feed");
        JSONArray arr = feed == null ? null : feed.optJSONArray("results");
        if (arr == null) {
            throw new java.io.IOException("Apple RSS chart response has no feed.results array");
        }
        List<MediaItem> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String songId = o.optString("id", "");
            String name = o.optString("name", "");
            if (songId.isEmpty() || name.isEmpty()) {
                continue; // unusable entry
            }
            String art = o.optString("artworkUrl100", "");
            String cover = art.isEmpty() ? null : art.replace("100x100bb", "400x400bb");
            String key = "MUSIC:" + songId;
            MediaItem item = build(key, name, o.optString("artistName", "Unknown artist"),
                    MediaCategory.MUSIC, year(o.optString("releaseDate")), 0f, null, null, cover);
            String url = o.optString("url", "");
            if (!url.isEmpty()) {
                ApiMediaCache.putSourceUrl(item.getId(), url);
            }
            out.add(item);
        }
        if (out.isEmpty() && arr.length() > 0) {
            throw new java.io.IOException("Apple RSS chart returned no usable songs");
        }
        return out;
    }

    // ------------------------------------------------------------------ Recently added (Home)

    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final int RECENT_PER_TYPE = 3;
    private static final int RECENT_DAYS_MOVIES = 60;
    private static final int RECENT_DAYS_TV = 90;
    private static final int RECENT_DAYS_BOOKS = 90;
    private static final int RECENT_DAYS_MUSIC = 90;
    /** Logcat tag for diagnosing the Recently Added music row. */
    private static final String RM = "RecentMusic";

    /** Actual release / publication date (UTC midnight, ms) of each item fetched for Recently Added. */
    private static final Map<Integer, Long> RECENT_DATES = new ConcurrentHashMap<>();

    /**
     * Newest releases for Home: up to 3 per type (books 90 days, movies 60, TV 90, music 90), merged and
     * sorted strictly by real release date, newest first. A failed provider contributes nothing; the call
     * only errors if all four fail. Never uses sample data.
     */
    public static void getRecentlyAdded(Callback callback) {
        List<Task> tasks = new ArrayList<>();
        tasks.add(() -> recentBooks());
        tasks.add(() -> tmdbRecent("/discover/movie", "primary_release_date", "release_date",
                MediaCategory.MOVIE, RECENT_DAYS_MOVIES));
        tasks.add(() -> tmdbRecent("/discover/tv", "first_air_date", "first_air_date",
                MediaCategory.TV_SERIES, RECENT_DAYS_TV));
        tasks.add(() -> recentMusic());
        runAll(tasks, new Callback() {
            @Override
            public void onSuccess(List<MediaItem> items) {
                List<MediaItem> sorted = new ArrayList<>(items);
                sortNewestFirst(sorted);
                int music = 0;
                for (MediaItem item : sorted) {
                    if (item.getCategory() == MediaCategory.MUSIC) {
                        music++;
                    }
                }
                Log.d(RM, "Recently Added final list: " + sorted.size() + " item(s), of which music: " + music);
                callback.onSuccess(sorted);
            }

            @Override
            public void onError(Exception error) {
                Log.e(RM, "Recently Added: all four providers failed: " + error);
                callback.onError(error);
            }
        });
    }

    private static List<MediaItem> recentBooks() throws Exception {
        long today = startOfTodayUtc();
        List<MediaItem> books = GoogleBooksClient.searchRecent(
                today - RECENT_DAYS_BOOKS * DAY_MS, today, RECENT_DATES);
        return newestFirstTop(books);
    }

    /**
     * TMDB discover restricted to the date window. The window query is ranked by popularity only to pick a
     * pool of real releases (not obscure entries); the items kept are the 3 newest by actual date.
     */
    private static List<MediaItem> tmdbRecent(String path, String dateParam, String dateField,
                                              MediaCategory category, int days) throws Exception {
        if (BuildConfig.TMDB_API_KEY.isEmpty()) {
            throw new IllegalStateException("TMDB_API_KEY missing in local.properties");
        }
        long today = startOfTodayUtc();
        long min = today - days * DAY_MS;
        String url = TMDB_BASE + path + "?api_key=" + BuildConfig.TMDB_API_KEY
                + "&include_adult=false&sort_by=popularity.desc"
                + "&" + dateParam + ".gte=" + formatDay(min)
                + "&" + dateParam + ".lte=" + formatDay(today);
        return newestFirstTop(parseTmdbRecent(get(url), dateField, category, min, today));
    }

    /** Parses a TMDB discover response, keeping only items with a full valid date inside [min, max]. */
    static List<MediaItem> parseTmdbRecent(String json, String dateField, MediaCategory category,
                                           long min, long max) throws Exception {
        JSONArray arr = new JSONObject(json).optJSONArray("results");
        List<MediaItem> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        boolean movie = category == MediaCategory.MOVIE;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || !o.has("id")) {
                continue;
            }
            long date = parseDate(o.optString(dateField, ""));
            String title = o.optString(movie ? "title" : "name", "");
            if (date < min || date > max || title.isEmpty()) {
                continue; // missing/partial date, outside the window, or untitled
            }
            String poster = o.optString("poster_path", "");
            String cover = poster.isEmpty() || poster.equals("null") ? null : TMDB_IMAGE + poster;
            String key = category.name() + ":" + o.getInt("id");
            MediaItem item = build(key, title, ApiMediaCache.getCreator(ApiMediaCache.idFor(key)), category,
                    year(o.optString(dateField)), (float) (o.optDouble("vote_average", 0) / 2.0),
                    null, null, cover);
            RECENT_DATES.put(item.getId(), date);
            out.add(item);
        }
        return out;
    }

    /**
     * Option A: recent songs from the existing PH most-played chart, filtered by the chart's actual
     * releaseDate (last 90 days). Reuses the unchanged chart URL and parser.
     */
    private static List<MediaItem> recentMusic() throws Exception {
        long today = startOfTodayUtc();
        long min = today - RECENT_DAYS_MUSIC * DAY_MS;
        Log.d(RM, "Request: GET " + APPLE_CHART_URL);
        Log.d(RM, "Date window (UTC): " + formatDay(min) + " .. " + formatDay(today)
                + " (" + RECENT_DAYS_MUSIC + " days)");
        try {
            String body = get(APPLE_CHART_URL);
            Log.d(RM, "Request SUCCEEDED (" + body.length() + " chars)");
            List<MediaItem> songs = filterChartByDate(body, min, today);
            List<MediaItem> top = newestFirstTop(songs);
            Log.d(RM, "Songs passing filter: " + songs.size() + "; kept after 3-per-type cap: " + top.size()
                    + " " + describeRecent(top));
            return top;
        } catch (Exception e) {
            // An HTTP error shows up as "java.io.IOException: HTTP <status code>".
            Log.e(RM, "Request or processing FAILED: " + e, e);
            throw e;
        }
    }

    private static String describeRecent(List<MediaItem> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            long d = dateOf(items.get(i));
            sb.append(i > 0 ? ", " : "").append(items.get(i).getTitle()).append(" (")
                    .append(d == Long.MIN_VALUE ? "no date" : formatDay(d)).append(")");
        }
        return sb.append("]").toString();
    }

    static List<MediaItem> filterChartByDate(String chartJson, long min, long max) throws Exception {
        JSONObject feed = new JSONObject(chartJson).optJSONObject("feed");
        JSONArray arr = feed == null ? null : feed.optJSONArray("results");
        if (arr == null) {
            throw new java.io.IOException("Apple RSS chart response has no feed.results array");
        }
        JSONArray kept = new JSONArray();
        int withDate = 0;
        long newest = Long.MIN_VALUE;
        long oldest = Long.MAX_VALUE;
        String badSample = null; // first releaseDate value that could not be parsed, for diagnosis
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            long date = parseDate(o.optString("releaseDate", ""));
            if (date >= 0) {
                withDate++;
                newest = Math.max(newest, date);
                oldest = Math.min(oldest, date);
            } else if (badSample == null) {
                badSample = o.has("releaseDate") ? "\"" + o.optString("releaseDate") + "\"" : "<field absent>";
            }
            if (date < min || date > max) {
                continue; // no full date, too old, or in the future
            }
            kept.put(o);
            RECENT_DATES.put(ApiMediaCache.idFor("MUSIC:" + o.optString("id", "")), date);
        }
        Log.d(RM, "Chart entries received: " + arr.length());
        Log.d(RM, "Entries with a valid full releaseDate: " + withDate + " of " + arr.length()
                + (badSample == null ? "" : " (first unusable value: " + badSample + ")"));
        Log.d(RM, withDate == 0 ? "Newest/oldest releaseDate: none (no valid dates)"
                : "Newest releaseDate: " + formatDay(newest) + ", oldest: " + formatDay(oldest));
        Log.d(RM, "Entries passing the date filter [" + formatDay(min) + " .. " + formatDay(max) + "]: "
                + kept.length());
        if (kept.length() == 0) {
            return new ArrayList<>(); // valid chart, nothing released recently
        }
        // Existing parser, unchanged: it just receives the already-filtered chart.
        return parseAppleChart(new JSONObject().put("feed", new JSONObject().put("results", kept)).toString());
    }

    /** Newest first by real date; unknown dates sort last. Stable for equal dates. */
    static void sortNewestFirst(List<MediaItem> items) {
        Collections.sort(items, (a, b) -> Long.compare(dateOf(b), dateOf(a)));
    }

    private static long dateOf(MediaItem item) {
        Long d = RECENT_DATES.get(item.getId());
        return d == null ? Long.MIN_VALUE : d;
    }

    private static List<MediaItem> newestFirstTop(List<MediaItem> items) {
        List<MediaItem> sorted = new ArrayList<>(items);
        sortNewestFirst(sorted);
        return new ArrayList<>(sorted.subList(0, Math.min(sorted.size(), RECENT_PER_TYPE)));
    }

    /** UTC midnight of today, in ms. */
    static long startOfTodayUtc() {
        return (System.currentTimeMillis() / DAY_MS) * DAY_MS;
    }

    /** Parses a full "yyyy-MM-dd" date (extra time part ignored) to UTC ms, or -1 if absent / partial / invalid. */
    static long parseDate(String s) {
        if (s == null || s.length() < 10 || s.charAt(4) != '-' || s.charAt(7) != '-') {
            return -1;
        }
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            f.setLenient(false);
            return f.parse(s.substring(0, 10)).getTime();
        } catch (Exception e) {
            return -1;
        }
    }

    private static String formatDay(long utcMillis) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(utcMillis));
    }

    // ------------------------------------------------------------------ Trending adaptations (Home)

    private static final String TA = "TrendingAdapt";
    private static final int ADAPT_MAX_RESULTS = 10;
    private static final int ADAPT_MAX_CANDIDATES = 30;
    private static final long ADAPT_BUDGET_MS = 45_000L;
    private static final long ADAPT_CACHE_TTL_MS = 30 * 60 * 1000L;

    /** Verified adaptations of this app session (memory only). Guarded by ADAPT_LOCK. */
    private static final Object ADAPT_LOCK = new Object();
    private static List<AdaptationVerifier.Verified> adaptCache;
    private static long adaptCachedAtMs;

    /**
     * Movies and TV shows that are verified adaptations of a book, most popular (TMDB) first, max 10. Every
     * item passed all of {@link AdaptationVerifier}'s checks (keyword 818, named Novel credit, Google Books
     * book + author, book published before the adaptation). Never uses sample data: an empty success means
     * nothing could be verified. Each item's adaptation note is noteFormat filled with (book title, author),
     * e.g. "Based on %1$s by %2$s." Results are temporary: only registered in {@link ApiMediaCache}.
     */
    public static void getTrendingAdaptations(String noteFormat, Callback callback) {
        List<Task> tasks = new ArrayList<>();
        tasks.add(() -> trendingAdaptations(noteFormat));
        runAll(tasks, callback);
    }

    private static List<MediaItem> trendingAdaptations(String noteFormat) throws Exception {
        if (BuildConfig.TMDB_API_KEY.isEmpty()) {
            throw new IllegalStateException("TMDB_API_KEY missing in local.properties");
        }
        List<AdaptationVerifier.Verified> verified = null;
        synchronized (ADAPT_LOCK) {
            if (adaptCache != null && System.currentTimeMillis() - adaptCachedAtMs < ADAPT_CACHE_TTL_MS) {
                verified = adaptCache;
                Log.d(TA, "Served " + verified.size() + " verified adaptation(s) from the session cache");
            }
        }
        if (verified == null) {
            AdaptationVerifier.Tmdb tmdb = new AdaptationVerifier.Tmdb() {
                @Override
                public String discover(boolean movie) throws Exception {
                    return get(TMDB_BASE + "/discover/" + (movie ? "movie" : "tv")
                            + "?api_key=" + BuildConfig.TMDB_API_KEY
                            + "&include_adult=false&sort_by=popularity.desc&with_keywords="
                            + AdaptationVerifier.KEYWORD_BASED_ON_NOVEL);
                }

                @Override
                public String details(boolean movie, String tmdbId) throws Exception {
                    // One request per title: details + credits (movie) / aggregate_credits (TV) + keywords.
                    return get(TMDB_BASE + (movie ? "/movie/" : "/tv/") + tmdbId
                            + "?api_key=" + BuildConfig.TMDB_API_KEY
                            + "&append_to_response=" + (movie ? "credits" : "aggregate_credits") + ",keywords");
                }
            };
            AdaptationVerifier.Outcome outcome = AdaptationVerifier.run(tmdb, GoogleBooksClient::findEditions,
                    ADAPT_MAX_RESULTS, ADAPT_MAX_CANDIDATES, System.currentTimeMillis() + ADAPT_BUDGET_MS);
            for (String line : outcome.log) {
                Log.d(TA, line);
            }
            Log.d(TA, "Examined " + outcome.candidatesExamined + " candidate(s): " + outcome.verified.size()
                    + " verified, " + outcome.transientErrors + " failed request(s)");
            verified = outcome.verified;
            if (outcome.transientErrors == 0) {
                // Only clean runs are remembered, so a network / quota hiccup is retried on the next visit.
                synchronized (ADAPT_LOCK) {
                    adaptCache = verified;
                    adaptCachedAtMs = System.currentTimeMillis();
                }
            }
        }

        List<MediaItem> out = new ArrayList<>();
        for (AdaptationVerifier.Verified v : verified) {
            AdaptationVerifier.Candidate c = v.candidate;
            MediaCategory category = c.movie ? MediaCategory.MOVIE : MediaCategory.TV_SERIES;
            int id = ApiMediaCache.idFor(category.name() + ":" + c.id);
            String cover = c.posterPath.isEmpty() ? null : TMDB_IMAGE + c.posterPath;
            // Director / creator stays pending (null) unless already fetched; MediaAdapter loads it lazily.
            MediaItem item = new MediaItem(id, c.title, ApiMediaCache.getCreator(id), category, c.year,
                    (float) (c.voteAverage / 2.0), null, null, adaptationNote(noteFormat, v), null, 0, cover);
            ApiMediaCache.put(item);
            out.add(item);
        }
        return out;
    }

    /** "Based on [book title] by [author]." from the string resource; plain fallback if the format is unusable. */
    static String adaptationNote(String noteFormat, AdaptationVerifier.Verified v) {
        try {
            return String.format(Locale.getDefault(), noteFormat, v.bookTitle, v.bookAuthor);
        } catch (RuntimeException e) { // null / malformed format string
            return "Based on " + v.bookTitle + " by " + v.bookAuthor + ".";
        }
    }

    // ------------------------------------------------------------------ Apple chart: shared request

    private static final String AC = "AppleChart";
    private static final int APPLE_CONNECT_MS = 5_000;
    private static final int APPLE_READ_MS = 10_000;
    private static final long APPLE_RETRY_DELAY_MS = 300;
    private static final long APPLE_CACHE_TTL_MS = 10 * 60 * 1000L;
    private static final int APPLE_MAX_ATTEMPTS = 2; // 1 try + 1 retry

    /** Per-URL state of the shared fetch. Guarded by synchronized (SHARED). */
    private static final class Shared {
        String body;                  // last successful raw JSON (only successes are ever cached)
        long cachedAtMs;
        FutureTask<String> inFlight;  // the network call currently running, if any
    }

    private static final Map<String, Shared> SHARED = new HashMap<>();

    /**
     * One network request shared by all callers of the same URL:
     * - a fresh cached body (younger than ttlMs) is returned with no request;
     * - if a request is already running, the caller waits for that same result (or the same failure);
     * - otherwise this caller performs the request (with one retry, see fetchWithRetry) and caches a success.
     * Failures are never cached. Waiting callers hold their pool thread only while the shared request runs.
     *
     * Theoretical worst case with the production settings: each attempt can take up to the connect timeout
     * (5 s) plus a read timeout (10 s) = 15 s, so two attempts plus the 300 ms pause is about 30.3 s. Hostname
     * resolution is not covered by the connect timeout, and the read timeout applies per read, so this is an
     * approximate bound (the chart body is small).
     */
    static String sharedFetch(String url, int connectMs, int readMs, long retryDelayMs, long ttlMs)
            throws Exception {
        FutureTask<String> task;
        boolean owner = false;
        synchronized (SHARED) {
            Shared state = SHARED.get(url);
            if (state == null) {
                state = new Shared();
                SHARED.put(url, state);
            }
            long age = System.currentTimeMillis() - state.cachedAtMs;
            if (state.body != null && age < ttlMs) {
                Log.d(AC, "Chart served from cache (age " + (age / 1000) + " s): no network request");
                return state.body;
            }
            if (state.inFlight == null) {
                state.inFlight = new FutureTask<>(() -> fetchWithRetry(url, connectMs, readMs, retryDelayMs));
                owner = true;
            } else {
                Log.d(AC, "Chart request already in flight: sharing its result");
            }
            task = state.inFlight;
        }
        if (owner) {
            try {
                task.run();
                String body = null;
                try {
                    body = task.get(); // already finished; throws if the request failed
                } catch (ExecutionException ignored) {
                    // failure is rethrown to every caller below; nothing is cached
                }
                synchronized (SHARED) {
                    Shared state = SHARED.get(url);
                    if (body != null) {
                        state.body = body;
                        state.cachedAtMs = System.currentTimeMillis();
                    }
                }
            } finally {
                synchronized (SHARED) {
                    SHARED.get(url).inFlight = null;
                }
            }
        }
        try {
            return task.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw cause instanceof Exception ? (Exception) cause : e;
        }
    }

    /** One try plus one retry, retrying only timeouts and connection errors. */
    private static String fetchWithRetry(String url, int connectMs, int readMs, long retryDelayMs)
            throws Exception {
        for (int attempt = 1; ; attempt++) {
            long start = System.nanoTime();
            Log.d(AC, "Network request, attempt " + attempt + "/" + APPLE_MAX_ATTEMPTS + ": GET " + url
                    + " (connect timeout " + connectMs + " ms, read timeout " + readMs + " ms)");
            try {
                String body = get(url, connectMs, readMs);
                Log.d(AC, "Attempt " + attempt + " succeeded in " + elapsedMs(start) + " ms (" + body.length()
                        + " chars)");
                return body;
            } catch (Exception e) {
                boolean retry = attempt < APPLE_MAX_ATTEMPTS && isRetryableNetworkError(e);
                Log.w(AC, "Attempt " + attempt + " failed after " + elapsedMs(start) + " ms: " + e
                        + (retry ? " -> retrying" : " -> giving up"));
                if (!retry) {
                    throw e;
                }
                Thread.sleep(retryDelayMs);
            }
        }
    }

    /** Timeouts and connection-level errors only. Not: HTTP status errors, DNS failures, bad JSON. */
    static boolean isRetryableNetworkError(Exception e) {
        return e instanceof java.net.SocketTimeoutException   // connect or read timeout
                || e instanceof java.net.ConnectException
                || e instanceof java.net.SocketException       // e.g. connection reset
                || e instanceof java.io.EOFException;          // connection closed mid-response
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    // ------------------------------------------------------------------ helpers

    private static MediaItem build(String key, String title, String creator, MediaCategory category,
                                   int year, float rating, String publisher, String album, String coverUrl) {
        MediaItem item = new MediaItem(ApiMediaCache.idFor(key), title, creator, category, year, rating,
                publisher, album, null, null, 0, coverUrl);
        ApiMediaCache.put(item);
        return item;
    }

    /** First 4 digits of "2008-09-14", "2008" or "2020-03-20T12:00:00Z"; 0 if absent. */
    private static int year(String date) {
        if (date == null || date.length() < 4) {
            return 0;
        }
        try {
            return Integer.parseInt(date.substring(0, 4));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    private static String get(String urlString) throws Exception {
        if (APPLE_CHART_URL.equals(urlString)) {
            // Only the exact Apple PH chart URL is shared/cached/retried. Every other URL is unchanged.
            return sharedFetch(urlString, APPLE_CONNECT_MS, APPLE_READ_MS, APPLE_RETRY_DELAY_MS, APPLE_CACHE_TTL_MS);
        }
        return get(urlString, 10_000, 10_000);
    }

    /** The original GET (same behaviour), with explicit timeouts. */
    private static String get(String urlString, int connectTimeoutMs, int readTimeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        try {
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new java.io.IOException("HTTP " + code);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                return sb.toString();
            }
        } finally {
            conn.disconnect();
        }
    }
}
