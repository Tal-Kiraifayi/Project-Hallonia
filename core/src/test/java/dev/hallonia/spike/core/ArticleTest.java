package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: Article Javadoc ("an" before a vowel, "a" otherwise). */
class ArticleTest {
    @Test
    void anBeforeAVowel() {
        assertEquals("an oak", Article.of("oak"));
        assertEquals("an item frame", Article.of("item frame"));
    }

    @Test
    void aBeforeAConsonant() {
        assertEquals("a torch", Article.of("torch"));
        assertEquals("a dark oak", Article.of("dark oak"));
    }

    @Test
    void anEmptyNounGetsA() {
        assertEquals("a ", Article.of(""));
    }

    /**
     * Article.java:3: "Goes by the first letter only." So a vowel letter that sounds like a consonant still gets "an"
     * ("unit"), and a silent h still gets "a" ("hour"). It catches a rule that goes by the sound, or by more of the
     * word, or that leaves "u" out of its vowels.
     */
    @Test
    void theFirstLetterAloneDecidesNotTheSound() {
        assertEquals("an unit", Article.of("unit"));
        assertEquals("a hour", Article.of("hour"));
    }
}
