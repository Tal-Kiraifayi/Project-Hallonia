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
}
