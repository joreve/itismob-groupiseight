package com.itismob.s03.groupiseight.adapted.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Offline tests for the pure matching rules of {@link AdaptationVerifier} (titles, authors, study guides,
 * publication dates, edition selection). No network, no Android, no JSON: runs as a plain local unit test.
 */
public class AdaptationRulesTest {

    // ------------------------------------------------------------------ helpers

    private static AdaptationVerifier.Volume vol(String id, String title, String subtitle, String author,
                                                 String publishedDate) {
        return new AdaptationVerifier.Volume(id, title, subtitle, Arrays.asList(author), "Ace Books",
                publishedDate, "A novel.", Arrays.asList("Fiction"), "BOOK");
    }

    private static AdaptationVerifier.BookCheck check(int adaptationYear, String screenTitle, String novelist,
                                                      AdaptationVerifier.Volume... volumes) {
        return AdaptationVerifier.verifyBook(Arrays.asList(screenTitle), Arrays.asList(novelist),
                adaptationYear, Arrays.asList(volumes));
    }

    // ------------------------------------------------------------------ titles

    @Test
    public void titlesMatch_acceptsSameTitleDespiteCaseArticlesAccentsAndPunctuation() {
        assertTrue(AdaptationVerifier.titlesMatch("Dune", "Dune", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Dune", "DUNE", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Game of Thrones", "A Game of Thrones", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Les Mis\u00e9rables", "Les Miserables", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Pride & Prejudice", "Pride and Prejudice", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Don't Look Up", "Don\u2019t Look Up", ""));
    }

    @Test
    public void titlesMatch_ignoresOnlyPlainDescriptorSubtitlesAndEditionMarkers() {
        assertTrue(AdaptationVerifier.titlesMatch("Gone Girl", "Gone Girl", "A Novel"));
        assertTrue(AdaptationVerifier.titlesMatch("Gone Girl", "Gone Girl: A Novel", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Dune", "Dune (Movie Tie-In Edition)", ""));
        assertTrue(AdaptationVerifier.titlesMatch("Dune Messiah", "Dune: Messiah", ""));
    }

    @Test
    public void titlesMatch_rejectsFalseTitleMatches() {
        assertFalse("sequel is a different book", AdaptationVerifier.titlesMatch("Dune", "Dune: Messiah", ""));
        assertFalse(AdaptationVerifier.titlesMatch("Dune", "Dune", "Messiah"));
        assertFalse(AdaptationVerifier.titlesMatch("Dune", "Dune Messiah", ""));
        assertFalse(AdaptationVerifier.titlesMatch("The Hunger Games", "Mockingjay", ""));
        assertFalse("film subtitle must not collapse to the first book",
                AdaptationVerifier.titlesMatch("The Hunger Games: Mockingjay - Part 1", "The Hunger Games", ""));
        assertFalse(AdaptationVerifier.titlesMatch("Dune", "Dune Study Guide", ""));
        assertFalse(AdaptationVerifier.titlesMatch("Dune", "", ""));
        assertFalse(AdaptationVerifier.titlesMatch("", "Dune", ""));
    }

    @Test
    public void genericSubtitle_onlyForDescriptorsLikeANovel() {
        assertTrue(AdaptationVerifier.isGenericSubtitle("A Novel"));
        assertTrue(AdaptationVerifier.isGenericSubtitle("A Thriller"));
        assertTrue(AdaptationVerifier.isGenericSubtitle("A Love Story"));
        assertTrue(AdaptationVerifier.isGenericSubtitle("A Novel of Suspense"));
        assertFalse(AdaptationVerifier.isGenericSubtitle("Messiah"));
        assertFalse(AdaptationVerifier.isGenericSubtitle("Book Two"));
        assertFalse(AdaptationVerifier.isGenericSubtitle("The Edge of Reason"));
    }

    // ------------------------------------------------------------------ authors

    @Test
    public void namesMatch_isStrictButToleratesInitialsAccentsAndCase() {
        assertTrue(AdaptationVerifier.namesMatch("J. R. R. Tolkien", "J.R.R. Tolkien"));
        assertTrue(AdaptationVerifier.namesMatch("George R. R. Martin", "George R.R. Martin"));
        assertTrue(AdaptationVerifier.namesMatch("Frank Herbert", "frank herbert"));
        assertTrue(AdaptationVerifier.namesMatch("Gabriel Garc\u00eda M\u00e1rquez", "Gabriel Garcia Marquez"));
        assertFalse(AdaptationVerifier.namesMatch("Frank Herbert", "Brian Herbert"));
        assertFalse(AdaptationVerifier.namesMatch("Suzanne Collins", "Suzanne Marie Collins"));
        assertFalse(AdaptationVerifier.namesMatch("Stephen King", "Stephen Kingsley"));
        assertFalse(AdaptationVerifier.namesMatch("", ""));
    }

    // ------------------------------------------------------------------ study guides and look-alikes

    @Test
    public void studyMaterialIsRecognised() {
        assertTrue(AdaptationVerifier.isStudyMaterial(vol("1", "Dune Study Guide", "", "Frank Herbert", "2020")));
        assertTrue(AdaptationVerifier.isStudyMaterial(
                vol("2", "SuperSummary Study Guide: Dune", "", "Frank Herbert", "2020")));
        assertTrue(AdaptationVerifier.isStudyMaterial(
                vol("3", "Summary of Dune by Frank Herbert", "", "Frank Herbert", "2020")));
        assertTrue(AdaptationVerifier.isStudyMaterial(vol("4", "Dune: The Graphic Novel", "", "Frank Herbert", "2020")));
        assertTrue(AdaptationVerifier.isStudyMaterial(new AdaptationVerifier.Volume("5", "Dune", "",
                Arrays.asList("Frank Herbert"), "SparkNotes", "2020", "", null, "BOOK")));
        assertTrue(AdaptationVerifier.isStudyMaterial(new AdaptationVerifier.Volume("6", "Dune", "",
                Arrays.asList("Frank Herbert"), "Ace", "2020", "", Arrays.asList("Study Aids"), "BOOK")));
        assertTrue(AdaptationVerifier.isStudyMaterial(new AdaptationVerifier.Volume("7", "Dune", "",
                Arrays.asList("Frank Herbert"), "Ace", "2020", "", Arrays.asList("Literary Criticism"), "BOOK")));
        assertTrue(AdaptationVerifier.isStudyMaterial(new AdaptationVerifier.Volume("8", "Dune", "",
                Arrays.asList("Frank Herbert"), "Ace", "2020", "A study guide for Dune.", null, "BOOK")));
    }

    @Test
    public void ordinaryNovelsAreNotStudyMaterial() {
        assertFalse(AdaptationVerifier.isStudyMaterial(vol("1", "Dune", "", "Frank Herbert", "1965")));
        assertFalse(AdaptationVerifier.isStudyMaterial(vol("2", "Gone Girl", "A Novel", "Gillian Flynn", "2012")));
    }

    // ------------------------------------------------------------------ publication dates

    @Test
    public void publicationYear_acceptsOnlyWellFormedPlausibleDates() {
        assertEquals(1965, AdaptationVerifier.publicationYear("1965"));
        assertEquals(1965, AdaptationVerifier.publicationYear("1965-08"));
        assertEquals(1965, AdaptationVerifier.publicationYear("1965-08-01"));
        assertEquals(1999, AdaptationVerifier.publicationYear(" 1999 "));
        assertEquals(0, AdaptationVerifier.publicationYear("0000"));
        assertEquals(0, AdaptationVerifier.publicationYear("c1996"));
        assertEquals(0, AdaptationVerifier.publicationYear("96"));
        assertEquals(0, AdaptationVerifier.publicationYear("1965-13-01"));
        assertEquals(0, AdaptationVerifier.publicationYear("1200"));
        assertEquals(0, AdaptationVerifier.publicationYear(""));
        assertEquals(0, AdaptationVerifier.publicationYear(null));
    }

    // ------------------------------------------------------------------ verifyBook

    @Test
    public void verifyBook_confirmsMatchingEditionPublishedBeforeTheAdaptation() {
        AdaptationVerifier.BookCheck c = check(2021, "Dune", "Frank Herbert",
                vol("v1", "Dune", "", "Frank Herbert", "1965-08-01"));
        assertNotNull(c.match);
        assertEquals("Dune", c.match.title);
        assertEquals("Frank Herbert", c.match.author);
        assertEquals(1965, c.match.year);
    }

    @Test
    public void verifyBook_usesTheEarliestConfirmedEditionAndGoogleSpelling() {
        AdaptationVerifier.BookCheck c = check(2001, "The Fellowship of the Ring", "J. R. R. Tolkien",
                vol("late", "The Fellowship of the Ring", "", "J.R.R. Tolkien", "2011"),
                vol("early", "The Fellowship of the Ring", "", "J.R.R. Tolkien", "1954"),
                vol("mid", "The Fellowship of the Ring", "", "J.R.R. Tolkien", "1990-05"));
        assertNotNull(c.match);
        assertEquals(1954, c.match.year);
        assertEquals("early", c.match.volumeId);
        assertEquals("J.R.R. Tolkien", c.match.author);
    }

    @Test
    public void verifyBook_rejectsBookNotStrictlyEarlierThanTheAdaptation() {
        AdaptationVerifier.BookCheck sameYear = check(2021, "Dune", "Frank Herbert",
                vol("v1", "Dune", "", "Frank Herbert", "2021"));
        assertNull(sameYear.match);
        assertTrue(sameYear.tooLate);

        AdaptationVerifier.BookCheck reissueOnly = check(1984, "Dune", "Frank Herbert",
                vol("v1", "Dune", "", "Frank Herbert", "2005"));
        assertNull("a later reissue is not proof the book came first", reissueOnly.match);
        assertTrue(reissueOnly.tooLate);
    }

    @Test
    public void verifyBook_rejectsWrongAuthorOrWrongTitle() {
        assertNull(check(2021, "Dune", "Frank Herbert", vol("v1", "Dune", "", "Some Other Author", "1990")).match);
        assertNull(check(2021, "Dune", "Frank Herbert", vol("v1", "Dune Messiah", "", "Frank Herbert", "1969")).match);
        assertNull(check(2021, "Dune", "Frank Herbert", vol("v1", "Dune: Messiah", "", "Frank Herbert", "1969")).match);
    }

    @Test
    public void verifyBook_ignoresStudyGuidesEvenWithMatchingTitleAndAuthor() {
        AdaptationVerifier.Volume guide = new AdaptationVerifier.Volume("g", "Dune", "",
                Arrays.asList("Frank Herbert"), "Cliffs Notes", "1990", "", Arrays.asList("Study Aids"), "BOOK");
        AdaptationVerifier.Volume summary = vol("s", "Summary of Dune", "", "Frank Herbert", "1990");
        AdaptationVerifier.BookCheck c = check(2021, "Dune", "Frank Herbert", guide, summary);
        assertNull(c.match);
        assertFalse(c.tooLate);
    }

    @Test
    public void verifyBook_ignoresInvalidDatesAndNonBooks() {
        AdaptationVerifier.Volume magazine = new AdaptationVerifier.Volume("m", "Dune", "",
                Arrays.asList("Frank Herbert"), "Pub", "1965", "", null, "MAGAZINE");
        AdaptationVerifier.BookCheck c = check(2021, "Dune", "Frank Herbert", magazine,
                vol("a", "Dune", "", "Frank Herbert", "0000"),
                vol("b", "Dune", "", "Frank Herbert", ""),
                vol("c", "Dune", "", "Frank Herbert", "c1965"));
        assertNull(c.match);
        assertFalse(c.tooLate);

        // A valid dated edition among the invalid ones is still found.
        AdaptationVerifier.BookCheck d = check(2021, "Dune", "Frank Herbert",
                vol("a", "Dune", "", "Frank Herbert", "0000"), vol("v", "Dune", "", "Frank Herbert", "1965"));
        assertNotNull(d.match);
        assertEquals("v", d.match.volumeId);
    }

    @Test
    public void verifyBook_noVolumesMeansNoMatch() {
        AdaptationVerifier.BookCheck c = AdaptationVerifier.verifyBook(Arrays.asList("Dune"),
                Arrays.asList("Frank Herbert"), 2021, Collections.<AdaptationVerifier.Volume>emptyList());
        assertNull(c.match);
        assertFalse(c.tooLate);
    }

    @Test
    public void verifyBook_acceptsAnyOfSeveralNovelCreditsAndScreenTitles() {
        List<String> titles = new ArrayList<>(Arrays.asList("The Little Prince", "Le Petit Prince"));
        List<String> novelists = new ArrayList<>(Arrays.asList("Someone Else", "Antoine de Saint-Exup\u00e9ry"));
        AdaptationVerifier.BookCheck c = AdaptationVerifier.verifyBook(titles, novelists, 2015,
                Arrays.asList(vol("p", "Le Petit Prince", "", "Antoine de Saint-Exupery", "1943")));
        assertNotNull(c.match);
        assertEquals(1943, c.match.year);
    }

    @Test
    public void displayTitle_dropsDescriptorsButKeepsRealSubtitles() {
        assertEquals("Gone Girl", AdaptationVerifier.displayTitle(vol("1", "Gone Girl", "A Novel", "G", "2012")));
        assertEquals("Dune", AdaptationVerifier.displayTitle(vol("2", "Dune (Movie Tie-In Edition)", "", "F", "1965")));
        assertEquals("Dune: Messiah", AdaptationVerifier.displayTitle(vol("3", "Dune", "Messiah", "F", "1969")));
    }
}
