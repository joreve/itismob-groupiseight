package com.itismob.s03.groupiseight.adapted.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline tests of the full Trending Adaptations pipeline with fake TMDB and Google Books sources.
 *
 * These parse JSON, and Android's local-unit-test stub of org.json does not work on the JVM. When no working
 * org.json is on the test classpath the whole class is SKIPPED (not failed). To run it in Android Studio, add
 * {@code testImplementation("org.json:json:20231013")} to app/build.gradle.kts (not added to your project).
 */
public class AdaptationPipelineTest {

    @BeforeClass
    public static void requireWorkingOrgJson() {
        try {
            Assume.assumeTrue(new JSONObject("{\"a\":1}").getInt("a") == 1);
        } catch (Throwable t) {
            Assume.assumeNoException("org.json is stubbed in this test runtime", t);
        }
    }

    private static final long FAR_FUTURE = Long.MAX_VALUE;

    // ------------------------------------------------------------------ fake sources and JSON builders

    private static final class FakeTmdb implements AdaptationVerifier.Tmdb {
        String movieDiscover = "{\"results\":[]}";
        String tvDiscover = "{\"results\":[]}";
        boolean movieDiscoverFails;
        boolean tvDiscoverFails;
        final Map<String, String> details = new HashMap<>();
        final List<String> failingDetails = new ArrayList<>();
        int detailsCalls;

        @Override
        public String discover(boolean movie) throws Exception {
            if (movie ? movieDiscoverFails : tvDiscoverFails) {
                throw new java.io.IOException("HTTP 503");
            }
            return movie ? movieDiscover : tvDiscover;
        }

        @Override
        public String details(boolean movie, String tmdbId) throws Exception {
            detailsCalls++;
            String key = (movie ? "m" : "t") + tmdbId;
            if (failingDetails.contains(key)) {
                throw new java.io.IOException("HTTP 500");
            }
            String body = details.get(key);
            if (body == null) {
                throw new IllegalStateException("unexpected details request " + key);
            }
            return body;
        }
    }

    /** Google Books fake: volumes per "title|author" query; unknown queries return no volumes. */
    private static final class FakeBooks implements AdaptationVerifier.Books {
        final Map<String, List<AdaptationVerifier.Volume>> byQuery = new HashMap<>();
        int calls;
        boolean fail;

        FakeBooks on(String title, String author, AdaptationVerifier.Volume... volumes) {
            byQuery.put(title + "|" + author, Arrays.asList(volumes));
            return this;
        }

        @Override
        public List<AdaptationVerifier.Volume> editions(String title, String author) throws Exception {
            calls++;
            if (fail) {
                throw new java.io.IOException("Google Books HTTP 429");
            }
            List<AdaptationVerifier.Volume> v = byQuery.get(title + "|" + author);
            return v == null ? new ArrayList<AdaptationVerifier.Volume>() : v;
        }
    }

    private static AdaptationVerifier.Volume vol(String id, String title, String author, String date) {
        return new AdaptationVerifier.Volume(id, title, "", Arrays.asList(author), "Pub", date, "", null, "BOOK");
    }

    private static String movieItem(int id, String title, String date, double popularity) {
        return "{\"id\":" + id + ",\"title\":\"" + title + "\",\"original_title\":\"" + title
                + "\",\"release_date\":\"" + date + "\",\"popularity\":" + popularity
                + ",\"vote_average\":7.6,\"poster_path\":\"/p" + id + ".jpg\"}";
    }

    private static String tvItem(int id, String name, String date, double popularity) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"original_name\":\"" + name
                + "\",\"first_air_date\":\"" + date + "\",\"popularity\":" + popularity
                + ",\"vote_average\":8.4,\"poster_path\":null}";
    }

    private static String results(String... items) {
        return "{\"page\":1,\"results\":[" + String.join(",", items) + "]}";
    }

    /** Movie details: keyword list under keywords.keywords, credits under credits.crew with a top-level "job". */
    private static String movieDetails(boolean hasKeyword, String novelist) {
        String kw = hasKeyword ? "{\"id\":818,\"name\":\"based on novel or book\"}" : "{\"id\":9748,\"name\":\"revenge\"}";
        String crew = "{\"name\":\"A Director\",\"job\":\"Director\",\"department\":\"Directing\"}"
                + (novelist == null ? "" : ",{\"name\":\"" + novelist + "\",\"job\":\"Novel\",\"department\":\"Writing\"}");
        return "{\"id\":1,\"keywords\":{\"keywords\":[" + kw + "]},\"credits\":{\"crew\":[" + crew + "]}}";
    }

    /** TV details: keyword list under keywords.results, aggregate_credits.crew entries each with a jobs[] array. */
    private static String tvDetails(boolean hasKeyword, String novelist) {
        String kw = hasKeyword ? "{\"id\":818,\"name\":\"based on novel or book\"}" : "{\"id\":1,\"name\":\"other\"}";
        String crew = "{\"name\":\"A Producer\",\"department\":\"Production\",\"jobs\":[{\"job\":\"Executive Producer\",\"episode_count\":10}]}"
                + (novelist == null ? "" : ",{\"name\":\"" + novelist + "\",\"department\":\"Writing\","
                + "\"jobs\":[{\"credit_id\":\"x\",\"job\":\"Novel\",\"episode_count\":10}]}");
        return "{\"id\":2,\"keywords\":{\"results\":[" + kw + "]},\"aggregate_credits\":{\"crew\":[" + crew + "]}}";
    }

    private FakeTmdb tmdb;
    private FakeBooks books;

    @Before
    public void setUp() {
        tmdb = new FakeTmdb();
        books = new FakeBooks();
    }

    private AdaptationVerifier.Outcome run() throws Exception {
        return AdaptationVerifier.run(tmdb, books, 10, 30, FAR_FUTURE);
    }

    private static boolean logHas(AdaptationVerifier.Outcome o, String fragment) {
        for (String line : o.log) {
            if (line.contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ valid adaptations

    @Test
    public void verifiesMovieAndTvAdaptationsInPopularityOrder() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.tvDiscover = results(tvItem(2, "Game of Thrones", "2011-04-17", 95.5));
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        tmdb.details.put("t2", tvDetails(true, "George R. R. Martin"));
        books.on("Dune", "Frank Herbert", vol("d", "Dune", "Frank Herbert", "1965"));
        books.on("Game of Thrones", "George R. R. Martin",
                vol("g", "A Game of Thrones", "George R.R. Martin", "1996-08-01"));

        AdaptationVerifier.Outcome o = run();

        assertEquals(2, o.verified.size());
        assertEquals("TV (more popular) first", "TV_SERIES:2", o.verified.get(0).candidate.key());
        assertEquals("A Game of Thrones", o.verified.get(0).bookTitle);
        assertEquals("George R.R. Martin", o.verified.get(0).bookAuthor);
        assertEquals(1996, o.verified.get(0).bookYear);
        assertEquals("MOVIE:1", o.verified.get(1).candidate.key());
        assertEquals("Frank Herbert", o.verified.get(1).bookAuthor);
        assertEquals(0, o.transientErrors);
    }

    @Test
    public void usesTheOriginalTitleWhenTheEnglishTitleFindsNoBook() throws Exception {
        tmdb.movieDiscover = "{\"results\":[{\"id\":7,\"title\":\"The Little Prince\","
                + "\"original_title\":\"Le Petit Prince\",\"release_date\":\"2015-07-29\",\"popularity\":10}]}";
        tmdb.details.put("m7", movieDetails(true, "Antoine de Saint-Exup\u00e9ry"));
        books.on("Le Petit Prince", "Antoine de Saint-Exup\u00e9ry",
                vol("p", "Le Petit Prince", "Antoine de Saint-Exupery", "1943"));

        AdaptationVerifier.Outcome o = run();

        assertEquals(1, o.verified.size());
        assertEquals("Le Petit Prince", o.verified.get(0).bookTitle);
    }

    // ------------------------------------------------------------------ rejections

    @Test
    public void rejectsMissingNovelCreditWithoutAskingGoogleBooks() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.tvDiscover = results(tvItem(2, "Game of Thrones", "2011-04-17", 70.0));
        tmdb.details.put("m1", movieDetails(true, null));
        tmdb.details.put("t2", tvDetails(true, null));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertEquals("no Novel credit means no Google Books request", 0, books.calls);
        assertTrue(logHas(o, "no named Novel credit"));
    }

    @Test
    public void rejectsWhenDetailsContradictKeyword818() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.tvDiscover = results(tvItem(2, "Game of Thrones", "2011-04-17", 70.0));
        tmdb.details.put("m1", movieDetails(false, "Frank Herbert"));
        tmdb.details.put("t2", tvDetails(false, "George R. R. Martin"));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertEquals(0, books.calls);
    }

    @Test
    public void rejectsFalseTitleAndWrongAuthorMatches() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        books.on("Dune", "Frank Herbert",
                vol("a", "Dune Messiah", "Frank Herbert", "1969"),
                vol("b", "Dune: Messiah", "Frank Herbert", "1969"),
                vol("c", "Dune", "Some Other Author", "1990"));

        assertTrue(run().verified.isEmpty());
    }

    @Test
    public void rejectsBookPublishedAfterOrInTheSameYearAsTheAdaptation() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Late Book", "2010-01-01", 80.0),
                movieItem(2, "Same Year", "2012-05-05", 70.0));
        tmdb.details.put("m1", movieDetails(true, "An Author"));
        tmdb.details.put("m2", movieDetails(true, "An Author"));
        books.on("Late Book", "An Author", vol("a", "Late Book", "An Author", "2015"));
        books.on("Same Year", "An Author", vol("b", "Same Year", "An Author", "2012-01-01"));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertTrue(logHas(o, "not earlier than the adaptation"));
    }

    @Test
    public void rejectsInvalidOrMissingPublicationDates() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dateless", "2010-01-01", 80.0));
        tmdb.details.put("m1", movieDetails(true, "An Author"));
        books.on("Dateless", "An Author", vol("a", "Dateless", "An Author", "0000"),
                vol("b", "Dateless", "An Author", ""), vol("c", "Dateless", "An Author", "c1990"));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertTrue(logHas(o, "no valid date 3"));
    }

    @Test
    public void rejectsStudyGuidesAndSummariesAsTheOnlyBookResults() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        books.on("Dune", "Frank Herbert",
                vol("a", "Dune Study Guide", "Frank Herbert", "1990"),
                vol("b", "Summary of Dune", "Frank Herbert", "1991"),
                new AdaptationVerifier.Volume("c", "Dune", "", Arrays.asList("Frank Herbert"), "Cliffs Notes",
                        "1992", "", Arrays.asList("Study Aids"), "BOOK"));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertTrue(logHas(o, "study/summary 3"));
    }

    @Test
    public void rejectsTitleWithNoBookResults() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 80.0));
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        assertTrue(run().verified.isEmpty());
        assertTrue("it did ask Google Books", books.calls > 0);
    }

    // ------------------------------------------------------------------ separate movie / TV credit structures

    @Test
    public void movieAndTvCreditStructuresAreParsedSeparately() throws Exception {
        String movie = movieDetails(true, "Frank Herbert");
        String tv = tvDetails(true, "George R. R. Martin");

        assertEquals(Arrays.asList("Frank Herbert"), AdaptationVerifier.novelistsFromMovieCredits(movie));
        assertEquals(Arrays.asList("George R. R. Martin"), AdaptationVerifier.novelistsFromTvAggregateCredits(tv));

        assertTrue("TV payload has no movie-style credits", AdaptationVerifier.novelistsFromMovieCredits(tv).isEmpty());
        assertTrue("movie payload has no TV aggregate credits",
                AdaptationVerifier.novelistsFromTvAggregateCredits(movie).isEmpty());
    }

    @Test
    public void onlyTheNovelJobCountsAndNamesAreDeduplicated() throws Exception {
        String movie = "{\"credits\":{\"crew\":["
                + "{\"name\":\"W. Writer\",\"job\":\"Screenplay\"},"
                + "{\"name\":\"B. Book\",\"job\":\"Book\"},"
                + "{\"name\":\"N. Ovelist\",\"job\":\"Novelization\"},"
                + "{\"name\":\"Frank Herbert\",\"job\":\"Novel\"},"
                + "{\"name\":\"frank herbert\",\"job\":\"Novel\"},"
                + "{\"name\":\"\",\"job\":\"Novel\"}]}}";
        assertEquals(Arrays.asList("Frank Herbert"), AdaptationVerifier.novelistsFromMovieCredits(movie));

        String tv = "{\"aggregate_credits\":{\"crew\":["
                + "{\"name\":\"T. Writer\",\"jobs\":[{\"job\":\"Writer\"},{\"job\":\"Story\"}]},"
                + "{\"name\":\"Jane Austen\",\"jobs\":[{\"job\":\"Writer\"},{\"job\":\"Novel\"}]}]}}";
        assertEquals(Arrays.asList("Jane Austen"), AdaptationVerifier.novelistsFromTvAggregateCredits(tv));
    }

    @Test
    public void keywordListShapesDifferBetweenMovieAndTv() throws Exception {
        assertFalse(AdaptationVerifier.keywordConflict(movieDetails(true, null), true));
        assertTrue(AdaptationVerifier.keywordConflict(movieDetails(false, null), true));
        assertFalse(AdaptationVerifier.keywordConflict(tvDetails(true, null), false));
        assertTrue(AdaptationVerifier.keywordConflict(tvDetails(false, null), false));
        assertFalse("no keyword list is not a conflict", AdaptationVerifier.keywordConflict("{}", true));
    }

    // ------------------------------------------------------------------ duplicates, ordering, limits, empty

    @Test
    public void removesDuplicatesByIdAndByTitleAndYear() throws Exception {
        tmdb.movieDiscover = results(
                movieItem(1, "Dune", "2021-10-22", 80.0),
                movieItem(1, "Dune", "2021-10-22", 80.0),          // same TMDB id repeated
                movieItem(5, "Dune", "2021-09-01", 60.0));         // same title and year, different id
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        tmdb.details.put("m5", movieDetails(true, "Frank Herbert"));
        books.on("Dune", "Frank Herbert", vol("d", "Dune", "Frank Herbert", "1965"));

        AdaptationVerifier.Outcome o = run();

        assertEquals(1, o.verified.size());
        assertEquals("MOVIE:1", o.verified.get(0).candidate.key());
        assertEquals("duplicates are never even looked up", 1, tmdb.detailsCalls);
        assertTrue(logHas(o, "duplicate"));
    }

    @Test
    public void capsAtTenAndOrdersByTmdbPopularityNotDiscoverOrder() throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            // discover order is ascending popularity; the pipeline must still put the most popular first
            items.add(movieItem(i, "Book " + i, "2020-01-01", i * 10.0));
            tmdb.details.put("m" + i, movieDetails(true, "Author " + i));
            books.on("Book " + i, "Author " + i, vol("v" + i, "Book " + i, "Author " + i, "1900"));
        }
        tmdb.movieDiscover = results(items.toArray(new String[0]));

        AdaptationVerifier.Outcome o = run();

        assertEquals(10, o.verified.size());
        assertEquals("MOVIE:12", o.verified.get(0).candidate.key());
        assertEquals("MOVIE:3", o.verified.get(9).candidate.key());
        assertEquals("stops as soon as 10 are verified", 10, tmdb.detailsCalls);
    }

    @Test
    public void emptyDiscoverGivesAnEmptyResultNotAnError() throws Exception {
        AdaptationVerifier.Outcome o = run();
        assertTrue(o.verified.isEmpty());
        assertEquals(0, o.transientErrors);
        assertEquals(0, tmdb.detailsCalls);
    }

    @Test
    public void discoverEntriesWithoutIdTitleOrYearAreIgnored() throws Exception {
        tmdb.movieDiscover = results(
                "{\"title\":\"No id\",\"release_date\":\"2020-01-01\"}",
                "{\"id\":3,\"title\":\"\",\"release_date\":\"2020-01-01\"}",
                "{\"id\":4,\"title\":\"No date\",\"release_date\":\"\"}",
                "{\"id\":5,\"title\":\"Partial\",\"release_date\":\"20\"}");
        assertTrue(run().verified.isEmpty());
        assertEquals(0, tmdb.detailsCalls);
    }

    @Test
    public void candidateLimitAndDeadlineAreRespected() throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            items.add(movieItem(i, "Book " + i, "2020-01-01", 100.0 - i));
            tmdb.details.put("m" + i, movieDetails(true, null));
        }
        tmdb.movieDiscover = results(items.toArray(new String[0]));

        AdaptationVerifier.run(tmdb, books, 10, 2, FAR_FUTURE);
        assertEquals("only the 2 most popular candidates are examined", 2, tmdb.detailsCalls);

        tmdb.detailsCalls = 0;
        AdaptationVerifier.Outcome late = AdaptationVerifier.run(tmdb, books, 10, 30, System.currentTimeMillis() - 1);
        assertEquals(0, tmdb.detailsCalls);
        assertTrue(late.verified.isEmpty());
    }

    // ------------------------------------------------------------------ failures are never accepted

    @Test
    public void throwsOnlyWhenBothDiscoverRequestsFail() throws Exception {
        tmdb.movieDiscoverFails = true;
        tmdb.tvDiscoverFails = true;
        try {
            run();
            fail("expected an exception");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("503"));
        }

        tmdb.movieDiscoverFails = true;
        tmdb.tvDiscoverFails = false;
        tmdb.tvDiscover = results(tvItem(2, "Game of Thrones", "2011-04-17", 70.0));
        tmdb.details.put("t2", tvDetails(true, "George R. R. Martin"));
        books.on("Game of Thrones", "George R. R. Martin", vol("g", "A Game of Thrones", "George R. R. Martin", "1996"));
        AdaptationVerifier.Outcome partial = run();
        assertEquals(1, partial.verified.size());
        assertEquals("a failed request is reported so the result is not cached", 1, partial.transientErrors);
    }

    @Test
    public void failedRequestsSkipTheCandidateInsteadOfAcceptingIt() throws Exception {
        tmdb.movieDiscover = results(movieItem(1, "Dune", "2021-10-22", 90.0),
                movieItem(2, "Gone Girl", "2014-10-03", 80.0));
        tmdb.failingDetails.add("m1");
        tmdb.details.put("m2", movieDetails(true, "Gillian Flynn"));
        books.on("Gone Girl", "Gillian Flynn", vol("g", "Gone Girl", "Gillian Flynn", "2012-05-24"));

        AdaptationVerifier.Outcome o = run();

        assertEquals(1, o.verified.size());
        assertEquals("MOVIE:2", o.verified.get(0).candidate.key());
        assertEquals(1, o.transientErrors);

        // Google Books failing (e.g. HTTP 429) must also never produce an accepted item.
        books.fail = true;
        tmdb.failingDetails.clear();
        tmdb.details.put("m1", movieDetails(true, "Frank Herbert"));
        AdaptationVerifier.Outcome failing = run();
        assertTrue(failing.verified.isEmpty());
        assertTrue(failing.transientErrors > 0);
    }

    @Test
    public void stopsAfterTooManyFailedRequests() throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            items.add(movieItem(i, "Book " + i, "2020-01-01", 100.0 - i));
            tmdb.failingDetails.add("m" + i);
        }
        tmdb.movieDiscover = results(items.toArray(new String[0]));

        AdaptationVerifier.Outcome o = run();

        assertTrue(o.verified.isEmpty());
        assertEquals("gives up instead of hammering a failing service", 5, o.transientErrors);
        assertEquals(5, tmdb.detailsCalls);
    }

    // ------------------------------------------------------------------ Google Books JSON

    @Test
    public void parseVolumesReadsEditionFieldsAndSkipsBrokenEntries() throws Exception {
        String json = "{\"items\":["
                + "{\"id\":\"a1\",\"volumeInfo\":{\"title\":\"Dune\",\"subtitle\":\"A Novel\","
                + "\"authors\":[\"Frank Herbert\"],\"publisher\":\"Ace\",\"publishedDate\":\"1965-08\","
                + "\"categories\":[\"Fiction\"],\"printType\":\"BOOK\"}},"
                + "{\"id\":\"a2\",\"volumeInfo\":{\"authors\":[\"No Title\"]}},"
                + "{\"volumeInfo\":{\"title\":\"No id\"}},"
                + "{\"id\":\"a3\"}]}";
        List<AdaptationVerifier.Volume> v = AdaptationVerifier.parseVolumes(json);
        assertEquals(1, v.size());
        assertEquals("Dune", v.get(0).title);
        assertEquals("A Novel", v.get(0).subtitle);
        assertEquals(Arrays.asList("Frank Herbert"), v.get(0).authors);
        assertEquals("1965-08", v.get(0).publishedDate);
        assertTrue(AdaptationVerifier.parseVolumes("{\"totalItems\":0}").isEmpty());
    }
}
