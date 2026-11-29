package com.itismob.s03.groupiseight.adapted.api;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rules and pipeline behind Home's "Trending adaptations" row. A movie or TV show is kept only when ALL of
 * these hold (anything uncertain is rejected, never guessed):
 * <ol>
 *   <li>TMDB keyword 818 ("based on novel or book"): the discover query filters on it and the details
 *       response must not contradict it.</li>
 *   <li>A named TMDB crew member with job "Novel" (movies: {@code credits.crew[].job}; TV:
 *       {@code aggregate_credits.crew[].jobs[].job}, which are different structures).</li>
 *   <li>Google Books returns an edition whose title matches the screen title and whose author matches the
 *       Novel credit. Study guides, summaries, companions and similar are ignored.</li>
 *   <li>The earliest such edition with a valid publication date is strictly earlier than the movie release
 *       year / TV first-air year.</li>
 * </ol>
 * This class has no Android dependencies (only org.json), so it can run in plain JVM tests. The network is
 * reached through the {@link Tmdb} and {@link Books} interfaces, which {@link MediaApiService} implements
 * with the existing TMDB request code and {@link GoogleBooksClient}.
 */
final class AdaptationVerifier {

    /** TMDB keyword id for "based on novel or book". */
    static final int KEYWORD_BASED_ON_NOVEL = 818;
    static final String NOVEL_JOB = "Novel";

    /** Earliest year accepted for a printed edition; guards against bogus placeholder dates. */
    static final int MIN_BOOK_YEAR = 1450;
    private static final int MAX_NOVELISTS = 3;
    private static final int MAX_TRANSIENT_ERRORS = 5;

    private AdaptationVerifier() {
    }

    // ------------------------------------------------------------------ data

    /** TMDB requests, implemented by MediaApiService. */
    interface Tmdb {
        /** Discover results (with_keywords=818) for movies (true) or TV (false). */
        String discover(boolean movie) throws Exception;

        /** Details of one title with credits and keywords appended. */
        String details(boolean movie, String tmdbId) throws Exception;
    }

    /** Google Books lookup, implemented by GoogleBooksClient. */
    interface Books {
        List<Volume> editions(String title, String author) throws Exception;
    }

    /** One Google Books volume (an edition), reduced to what verification needs. */
    static final class Volume {
        final String id;
        final String title;
        final String subtitle;
        final List<String> authors;
        final String publisher;
        final String publishedDate;
        final String description;
        final List<String> categories;
        final String printType;

        Volume(String id, String title, String subtitle, List<String> authors, String publisher,
               String publishedDate, String description, List<String> categories, String printType) {
            this.id = nz(id);
            this.title = nz(title);
            this.subtitle = nz(subtitle);
            this.authors = authors == null ? new ArrayList<>() : authors;
            this.publisher = nz(publisher);
            this.publishedDate = nz(publishedDate);
            this.description = nz(description);
            this.categories = categories == null ? new ArrayList<>() : categories;
            this.printType = nz(printType);
        }
    }

    /** A TMDB discover result (the screen adaptation before verification). */
    static final class Candidate {
        final boolean movie;
        final String id;
        final String title;
        final String originalTitle;
        final int year;
        final double popularity;
        final double voteAverage;
        final String posterPath;

        Candidate(boolean movie, String id, String title, String originalTitle, int year,
                  double popularity, double voteAverage, String posterPath) {
            this.movie = movie;
            this.id = id;
            this.title = title;
            this.originalTitle = originalTitle;
            this.year = year;
            this.popularity = popularity;
            this.voteAverage = voteAverage;
            this.posterPath = posterPath;
        }

        String key() {
            return (movie ? "MOVIE:" : "TV_SERIES:") + id;
        }

        /** Titles the book may be known by: the TMDB title, plus the original title when it differs. */
        List<String> screenTitles() {
            List<String> titles = new ArrayList<>();
            titles.add(title);
            if (!originalTitle.isEmpty() && !fold(originalTitle).equals(fold(title))) {
                titles.add(originalTitle);
            }
            return titles;
        }
    }

    /** The edition that confirmed a book. */
    static final class BookMatch {
        final String volumeId;
        final String title;
        final String author;
        final int year;

        BookMatch(String volumeId, String title, String author, int year) {
            this.volumeId = volumeId;
            this.title = title;
            this.author = author;
            this.year = year;
        }
    }

    /** Result of checking one batch of editions: a match, or the reason there is none. */
    static final class BookCheck {
        final BookMatch match;
        final String reason;
        /** True when a matching, dated edition exists but is not earlier than the adaptation. */
        final boolean tooLate;

        BookCheck(BookMatch match, String reason, boolean tooLate) {
            this.match = match;
            this.reason = reason;
            this.tooLate = tooLate;
        }
    }

    /** A fully verified adaptation. */
    static final class Verified {
        final Candidate candidate;
        final String bookId;
        final String bookTitle;
        final String bookAuthor;
        final int bookYear;

        Verified(Candidate candidate, BookMatch book) {
            this.candidate = candidate;
            this.bookId = book.volumeId;
            this.bookTitle = book.title;
            this.bookAuthor = book.author;
            this.bookYear = book.year;
        }
    }

    /** Pipeline result: verified items in popularity order, plus a readable log of every decision. */
    static final class Outcome {
        final List<Verified> verified = new ArrayList<>();
        final List<String> log = new ArrayList<>();
        /** Requests that failed (network, quota, bad JSON). Such candidates are skipped, never accepted. */
        int transientErrors;
        int candidatesExamined;
    }

    // ------------------------------------------------------------------ pipeline

    /**
     * Discovers keyword-818 movies and TV shows, then verifies them in TMDB popularity order until
     * maxResults pass, maxCandidates were examined, or the deadline passes. Sequential on purpose (it runs
     * inside one pool task). Throws only when both discover requests fail.
     */
    static Outcome run(Tmdb tmdb, Books books, int maxResults, int maxCandidates, long deadlineMillis)
            throws Exception {
        Outcome out = new Outcome();
        List<Candidate> pool = new ArrayList<>();
        Exception discoverError = null;
        int discoverOk = 0;
        for (boolean movie : new boolean[]{true, false}) {
            try {
                List<Candidate> found = parseDiscover(tmdb.discover(movie), movie);
                pool.addAll(found);
                discoverOk++;
                out.log.add("discover " + (movie ? "movie" : "tv") + ": " + found.size() + " usable result(s)");
            } catch (Exception e) {
                discoverError = e;
                out.transientErrors++;
                out.log.add("discover " + (movie ? "movie" : "tv") + " failed: " + e);
            }
        }
        if (discoverOk == 0) {
            throw discoverError;
        }

        pool = dedupe(pool, out.log);
        if (pool.size() > maxCandidates) {
            pool = new ArrayList<>(pool.subList(0, maxCandidates));
        }

        for (Candidate c : pool) {
            if (out.verified.size() >= maxResults) {
                break;
            }
            if (System.currentTimeMillis() > deadlineMillis) {
                out.log.add("time budget reached; stopping with " + out.verified.size() + " verified");
                break;
            }
            if (out.transientErrors >= MAX_TRANSIENT_ERRORS) {
                out.log.add("too many failed requests; stopping with " + out.verified.size() + " verified");
                break;
            }
            out.candidatesExamined++;
            try {
                Verified v = verifyCandidate(tmdb, books, c, out.log);
                if (v != null) {
                    out.verified.add(v);
                }
            } catch (Exception e) {
                out.transientErrors++;
                out.log.add(c.key() + " \"" + c.title + "\" skipped (request failed): " + e);
            }
        }
        return out;
    }

    /** Most popular first; one entry per TMDB id and per (kind, normalized title, year). */
    static List<Candidate> dedupe(List<Candidate> candidates, List<String> log) {
        List<Candidate> sorted = new ArrayList<>(candidates);
        Collections.sort(sorted, (a, b) -> Double.compare(b.popularity, a.popularity)); // stable
        Set<String> seen = new HashSet<>();
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : sorted) {
            String byId = c.key();
            String byTitle = (c.movie ? "m|" : "t|") + normalizeTitle(c.title) + "|" + c.year;
            if (seen.contains(byId) || seen.contains(byTitle)) {
                log.add(c.key() + " \"" + c.title + "\" rejected: duplicate");
                continue;
            }
            seen.add(byId);
            seen.add(byTitle);
            out.add(c);
        }
        return out;
    }

    /** Returns the verified adaptation, or null when rejected. Throws on request failure (not a rejection). */
    private static Verified verifyCandidate(Tmdb tmdb, Books books, Candidate c, List<String> log)
            throws Exception {
        String body = tmdb.details(c.movie, c.id);
        if (keywordConflict(body, c.movie)) {
            log.add(c.key() + " \"" + c.title + "\" rejected: details do not list keyword 818");
            return null;
        }
        List<String> novelists = c.movie ? novelistsFromMovieCredits(body) : novelistsFromTvAggregateCredits(body);
        if (novelists.isEmpty()) {
            log.add(c.key() + " \"" + c.title + "\" rejected: no named Novel credit");
            return null;
        }
        List<String> titles = c.screenTitles();
        String lastReason = "no Google Books lookup ran";
        for (String author : novelists) {
            for (String title : titles) {
                BookCheck check = verifyBook(titles, novelists, c.year, books.editions(title, author));
                if (check.match != null) {
                    log.add(c.key() + " \"" + c.title + "\" verified: \"" + check.match.title + "\" by "
                            + check.match.author + " (" + check.match.year + ") before " + c.year);
                    return new Verified(c, check.match);
                }
                lastReason = check.reason;
                if (check.tooLate) {
                    log.add(c.key() + " \"" + c.title + "\" rejected: " + lastReason);
                    return null;
                }
            }
        }
        log.add(c.key() + " \"" + c.title + "\" rejected: " + lastReason);
        return null;
    }

    // ------------------------------------------------------------------ TMDB parsing

    /** Parses a discover response. Keeps results with an id, a title and a valid release / first-air year. */
    static List<Candidate> parseDiscover(String json, boolean movie) throws Exception {
        JSONArray arr = new JSONObject(json).optJSONArray("results");
        List<Candidate> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            long id = o.optLong("id", -1);
            String title = cleanJsonString(o.optString(movie ? "title" : "name", ""));
            String original = cleanJsonString(o.optString(movie ? "original_title" : "original_name", ""));
            int year = yearOf(o.optString(movie ? "release_date" : "first_air_date", ""));
            if (id <= 0 || title.isEmpty() || year == 0) {
                continue;
            }
            out.add(new Candidate(movie, String.valueOf(id), title, original, year,
                    o.optDouble("popularity", 0), o.optDouble("vote_average", 0),
                    cleanJsonString(o.optString("poster_path", ""))));
        }
        return out;
    }

    /**
     * Keyword 818 was already applied by discover. If the details response carries a keyword list and it does
     * NOT contain 818, the two disagree and the title is rejected. Movies: keywords.keywords[]; TV:
     * keywords.results[]. A missing list is not a conflict (the discover filter still stands).
     */
    static boolean keywordConflict(String detailsJson, boolean movie) throws Exception {
        JSONObject keywords = new JSONObject(detailsJson).optJSONObject("keywords");
        if (keywords == null) {
            return false;
        }
        JSONArray list = keywords.optJSONArray(movie ? "keywords" : "results");
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.length(); i++) {
            JSONObject k = list.optJSONObject(i);
            if (k != null && k.optInt("id", -1) == KEYWORD_BASED_ON_NOVEL) {
                return false;
            }
        }
        return true;
    }

    /** Movie credits: credits.crew[] entries with {@code "job": "Novel"}. Names de-duplicated, max 3. */
    static List<String> novelistsFromMovieCredits(String detailsJson) throws Exception {
        JSONObject credits = new JSONObject(detailsJson).optJSONObject("credits");
        JSONArray crew = credits == null ? null : credits.optJSONArray("crew");
        List<String> names = new ArrayList<>();
        if (crew == null) {
            return names;
        }
        for (int i = 0; i < crew.length() && names.size() < MAX_NOVELISTS; i++) {
            JSONObject member = crew.optJSONObject(i);
            if (member != null && isNovelJob(member.optString("job", ""))) {
                addName(names, member.optString("name", ""));
            }
        }
        return names;
    }

    /**
     * TV aggregate credits: aggregate_credits.crew[] entries, each with a {@code jobs} array of
     * {@code {"job": "Novel", ...}}. (TV crew has no top-level "job" field, so the movie parser would
     * find nothing here, and vice versa.)
     */
    static List<String> novelistsFromTvAggregateCredits(String detailsJson) throws Exception {
        JSONObject credits = new JSONObject(detailsJson).optJSONObject("aggregate_credits");
        JSONArray crew = credits == null ? null : credits.optJSONArray("crew");
        List<String> names = new ArrayList<>();
        if (crew == null) {
            return names;
        }
        for (int i = 0; i < crew.length() && names.size() < MAX_NOVELISTS; i++) {
            JSONObject member = crew.optJSONObject(i);
            JSONArray jobs = member == null ? null : member.optJSONArray("jobs");
            if (jobs == null) {
                continue;
            }
            for (int j = 0; j < jobs.length(); j++) {
                JSONObject job = jobs.optJSONObject(j);
                if (job != null && isNovelJob(job.optString("job", ""))) {
                    addName(names, member.optString("name", ""));
                    break;
                }
            }
        }
        return names;
    }

    private static boolean isNovelJob(String job) {
        return NOVEL_JOB.equalsIgnoreCase(job == null ? "" : job.trim());
    }

    private static void addName(List<String> names, String raw) {
        String name = cleanJsonString(raw);
        if (name.isEmpty()) {
            return;
        }
        for (String existing : names) {
            if (namesMatch(existing, name)) {
                return;
            }
        }
        names.add(name);
    }

    // ------------------------------------------------------------------ Google Books parsing

    /** Converts a Google Books "volumes" response into {@link Volume}s (volumes without an id/title are skipped). */
    static List<Volume> parseVolumes(String json) throws Exception {
        JSONArray arr = new JSONObject(json).optJSONArray("items");
        List<Volume> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            JSONObject info = o == null ? null : o.optJSONObject("volumeInfo");
            if (info == null) {
                continue;
            }
            String id = o.optString("id", "");
            String title = cleanJsonString(info.optString("title", ""));
            if (id.isEmpty() || title.isEmpty()) {
                continue;
            }
            out.add(new Volume(id, title, cleanJsonString(info.optString("subtitle", "")),
                    stringList(info.optJSONArray("authors")),
                    cleanJsonString(info.optString("publisher", "")),
                    cleanJsonString(info.optString("publishedDate", "")),
                    cleanJsonString(info.optString("description", "")),
                    stringList(info.optJSONArray("categories")),
                    cleanJsonString(info.optString("printType", ""))));
        }
        return out;
    }

    private static List<String> stringList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String s = cleanJsonString(arr.optString(i, ""));
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ book verification

    /**
     * Looks for confirmed editions among the volumes. An edition is confirmed only if it is a real book (not a
     * study aid), its title matches a screen title, and one of its authors matches a Novel credit. The book's
     * year is the earliest valid publication date among confirmed editions; it must be strictly earlier than
     * adaptationYear.
     */
    static BookCheck verifyBook(List<String> screenTitles, List<String> novelists, int adaptationYear,
                                List<Volume> volumes) {
        int study = 0;
        int titleMiss = 0;
        int authorMiss = 0;
        int undated = 0;
        BookMatch best = null;
        for (Volume v : volumes) {
            if (v == null) {
                continue;
            }
            if (!v.printType.isEmpty() && !"BOOK".equalsIgnoreCase(v.printType)) {
                continue;
            }
            if (isStudyMaterial(v)) {
                study++;
                continue;
            }
            if (!titleMatchesAny(screenTitles, v)) {
                titleMiss++;
                continue;
            }
            String author = matchingAuthor(v.authors, novelists);
            if (author == null) {
                authorMiss++;
                continue;
            }
            int year = publicationYear(v.publishedDate);
            if (year == 0) {
                undated++;
                continue;
            }
            if (best == null || year < best.year) {
                best = new BookMatch(v.id, displayTitle(v), author, year);
            }
        }
        if (best == null) {
            return new BookCheck(null, "no confirmed edition (title mismatch " + titleMiss + ", author mismatch "
                    + authorMiss + ", study/summary " + study + ", no valid date " + undated + ")", false);
        }
        if (best.year >= adaptationYear) {
            return new BookCheck(null, "earliest confirmed edition (" + best.year
                    + ") is not earlier than the adaptation (" + adaptationYear + ")", true);
        }
        return new BookCheck(best, "", false);
    }

    private static boolean titleMatchesAny(List<String> screenTitles, Volume v) {
        for (String t : screenTitles) {
            if (titlesMatch(t, v.title, v.subtitle)) {
                return true;
            }
        }
        return false;
    }

    private static String matchingAuthor(List<String> bookAuthors, List<String> novelists) {
        for (String author : bookAuthors) {
            for (String novelist : novelists) {
                if (namesMatch(author, novelist)) {
                    return author;
                }
            }
        }
        return null;
    }

    /**
     * Valid publication year of a Google Books publishedDate ("yyyy", "yyyy-MM" or "yyyy-MM-dd"), or 0 when the
     * value is absent, malformed ("0000", "c1996", ...) or implausibly old.
     */
    static int publicationYear(String publishedDate) {
        Matcher m = DATE.matcher(publishedDate == null ? "" : publishedDate.trim());
        if (!m.matches()) {
            return 0;
        }
        int year = Integer.parseInt(m.group(1));
        return year < MIN_BOOK_YEAR ? 0 : year;
    }

    private static final Pattern DATE =
            Pattern.compile("^(\\d{4})(?:-(?:0[1-9]|1[0-2])(?:-(?:0[1-9]|[12]\\d|3[01]))?)?$");

    // ------------------------------------------------------------------ title / name matching

    /** Lower-case, accents and punctuation removed, "&" read as "and", whitespace collapsed. */
    static String fold(String s) {
        if (s == null) {
            return "";
        }
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        t = t.replace("&", " and ").replaceAll("['\u2018\u2019`]", "");
        return t.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** {@link #fold} without a leading "the", "a" or "an", so "A Game of Thrones" equals "Game of Thrones". */
    static String normalizeTitle(String s) {
        String f = fold(s);
        for (String article : new String[]{"the ", "a ", "an "}) {
            if (f.startsWith(article) && f.length() > article.length()) {
                return f.substring(article.length());
            }
        }
        return f;
    }

    /**
     * True when the book is the screen title's book. The titles must be equal after normalization. A book
     * subtitle is ignored only when it is a plain descriptor ("A Novel", "A Thriller"); any other subtitle is
     * part of the title, so "Dune: Messiah" never matches "Dune".
     */
    static boolean titlesMatch(String screenTitle, String bookTitle, String bookSubtitle) {
        String screen = normalizeTitle(screenTitle);
        if (screen.isEmpty()) {
            return false;
        }
        String[] parts = titleParts(bookTitle, bookSubtitle);
        String identity = parts[1].isEmpty() || isGenericSubtitle(parts[1]) ? parts[0] : parts[0] + " " + parts[1];
        return !identity.trim().isEmpty() && screen.equals(normalizeTitle(identity));
    }

    /** Title shown in "Based on ...": the book title, plus its subtitle only when that is part of the title. */
    static String displayTitle(Volume v) {
        String[] parts = titleParts(v.title, v.subtitle);
        return parts[1].isEmpty() || isGenericSubtitle(parts[1]) ? parts[0] : parts[0] + ": " + parts[1];
    }

    /** {title, subtitle} with edition markers removed and a "Title: Subtitle" string split in two. */
    private static String[] titleParts(String title, String subtitle) {
        String t = stripEditionMarkers(nz(title)).trim();
        String s = stripEditionMarkers(nz(subtitle)).trim();
        if (s.isEmpty()) {
            int colon = t.indexOf(':');
            if (colon > 0) {
                s = t.substring(colon + 1).trim();
                t = t.substring(0, colon).trim();
            }
        }
        return new String[]{t, s};
    }

    private static final Pattern TRAILING_GROUP = Pattern.compile("^(.*?)\\s*[(\\[]([^)\\]]*)[)\\]]\\s*$");
    private static final Pattern EDITION_MARKER = Pattern.compile(
            "(?i)(tie[- ]?in|edition|illustrated|reprint|reissue|annotated|collector|deluxe|anniversary"
                    + "|movie|film|television|tv series|paperback|hardcover|large print)");

    /** Removes trailing "(Movie Tie-In Edition)" style groups. Other parentheses are left alone. */
    static String stripEditionMarkers(String title) {
        String t = title.trim();
        while (true) {
            Matcher m = TRAILING_GROUP.matcher(t);
            if (m.matches() && EDITION_MARKER.matcher(m.group(2)).find() && !m.group(1).trim().isEmpty()) {
                t = m.group(1).trim();
            } else {
                return t;
            }
        }
    }

    private static final Pattern GENERIC_SUBTITLE = Pattern.compile(
            "^(?:a|an|the)(?: [a-z]+){0,3} (?:novel|novella|thriller|mystery|romance|story|tale)"
                    + "(?: of(?: [a-z]+){1,4})?$");

    static boolean isGenericSubtitle(String subtitle) {
        return GENERIC_SUBTITLE.matcher(fold(subtitle)).matches();
    }

    /**
     * Same person: equal after accent/punctuation folding, with runs of single-letter initials merged so
     * "J. R. R. Tolkien" equals "J.R.R. Tolkien". Strict otherwise: no middle-name or first-name guessing.
     */
    static boolean namesMatch(String a, String b) {
        List<String> ta = nameTokens(a);
        return !ta.isEmpty() && ta.equals(nameTokens(b));
    }

    private static List<String> nameTokens(String name) {
        List<String> tokens = new ArrayList<>();
        String folded = fold(name);
        if (folded.isEmpty()) {
            return tokens;
        }
        StringBuilder initials = new StringBuilder();
        for (String token : folded.split(" ")) {
            if (token.length() == 1) {
                initials.append(token);
                continue;
            }
            if (initials.length() > 0) {
                tokens.add(initials.toString());
                initials.setLength(0);
            }
            tokens.add(token);
        }
        if (initials.length() > 0) {
            tokens.add(initials.toString());
        }
        return tokens;
    }

    // ------------------------------------------------------------------ study guides, summaries, companions

    private static final Pattern STUDY_TEXT = Pattern.compile(
            "\\b(?:study guide|summary|summaries|analysis|sparknotes|cliffsnotes|cliffs notes|shmoop"
                    + "|supersummary|super summary|bookrags|gradesaver|instaread|quicklet|bookey|workbook"
                    + "|lesson plan|teaching guide|teacher guide|reading guide|discussion guide|reader guide"
                    + "|conversation starters|trivia|companion|unofficial|critical essays|book notes"
                    + "|book review|literary guide|key takeaways|essays on|notes on"
                    + "|graphic novel|graphic adaptation|comic|comics|manga|screenplay|novelization|novelisation)\\b");
    private static final Pattern STUDY_DESCRIPTION = Pattern.compile(
            "\\b(?:study guide|summary and analysis|chapter summaries|chapter by chapter|not affiliated"
                    + "|unofficial|workbook)\\b");

    /** True for study guides, summaries, analyses, companions, comics and similar non-original volumes. */
    static boolean isStudyMaterial(Volume v) {
        if (STUDY_TEXT.matcher(fold(v.title + " " + v.subtitle + " " + v.publisher)).find()) {
            return true;
        }
        for (String category : v.categories) {
            String c = fold(category);
            if (c.contains("study aids") || c.contains("literary criticism")) {
                return true;
            }
        }
        return STUDY_DESCRIPTION.matcher(fold(v.description)).find();
    }

    // ------------------------------------------------------------------ small helpers

    /** First four digits of "2008-09-14" / "2008"; 0 when the value is not a date that starts with a year. */
    static int yearOf(String date) {
        if (date == null || date.length() < 4) {
            return 0;
        }
        for (int i = 0; i < 4; i++) {
            if (!Character.isDigit(date.charAt(i))) {
                return 0;
            }
        }
        if (date.length() > 4 && date.charAt(4) != '-') {
            return 0;
        }
        return Integer.parseInt(date.substring(0, 4));
    }

    /** org.json turns a JSON null into the text "null"; treat that as empty. */
    private static String cleanJsonString(String s) {
        String t = s == null ? "" : s.trim();
        return "null".equals(t) ? "" : t;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
