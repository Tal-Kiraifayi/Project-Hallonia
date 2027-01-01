package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Expectations: {@link FoodWords}' own rule, the project's. The table is the record of what every food reads as. Its ids
 * are the items of Minecraft 26.3 that have a {@code minecraft:food} component by default, which is what
 * {@code /companion hunger give} asks of an item: 44 of the 1,658 in the item registry, read from the item reports the
 * game's own data generator writes ({@code --reports}) on 2026-12-10.
 */
class FoodWordsTest {
    @ParameterizedTest
    @CsvSource(textBlock = """
            # the id,               after "1 more",         after "2 more"
            apple,                  apple,                  apples
            baked_potato,           baked potato,           baked potatoes
            beef,                   beef,                   beef
            beetroot,               beetroot,               beetroots
            beetroot_soup,          beetroot soup,          beetroot soups
            bread,                  bread,                  bread
            carrot,                 carrot,                 carrots
            chicken,                chicken,                chicken
            chorus_fruit,           chorus fruit,           chorus fruit
            cod,                    cod,                    cod
            cod_bucket,             cod bucket,             cod buckets
            cooked_beef,            cooked beef,            cooked beef
            cooked_chicken,         cooked chicken,         cooked chicken
            cooked_cod,             cooked cod,             cooked cod
            cooked_mutton,          cooked mutton,          cooked mutton
            cooked_porkchop,        cooked porkchop,        cooked porkchops
            cooked_rabbit,          cooked rabbit,          cooked rabbit
            cooked_salmon,          cooked salmon,          cooked salmon
            cookie,                 cookie,                 cookies
            dried_kelp,             dried kelp,             dried kelp
            enchanted_golden_apple, enchanted golden apple, enchanted golden apples
            glow_berries,           glow berries,           glow berries
            golden_apple,           golden apple,           golden apples
            golden_carrot,          golden carrot,          golden carrots
            honey_bottle,           honey bottle,           honey bottles
            melon_slice,            melon slice,            melon slices
            mushroom_stew,          mushroom stew,          mushroom stews
            mutton,                 mutton,                 mutton
            poisonous_potato,       poisonous potato,       poisonous potatoes
            porkchop,               porkchop,               porkchops
            potato,                 potato,                 potatoes
            pufferfish,             pufferfish,             pufferfish
            pufferfish_bucket,      pufferfish bucket,      pufferfish buckets
            pumpkin_pie,            pumpkin pie,            pumpkin pies
            rabbit,                 rabbit,                 rabbit
            rabbit_stew,            rabbit stew,            rabbit stews
            rotten_flesh,           rotten flesh,           rotten flesh
            salmon,                 salmon,                 salmon
            salmon_bucket,          salmon bucket,          salmon buckets
            spider_eye,             spider eye,             spider eyes
            suspicious_stew,        suspicious stew,        suspicious stews
            sweet_berries,          sweet berries,          sweet berries
            tropical_fish,          tropical fish,          tropical fish
            tropical_fish_bucket,   tropical fish bucket,   tropical fish buckets
            """)
    void everyFoodTheGameHasReadsAsWrittenHere(String id, String one, String two) {
        assertEquals(one, FoodWords.of(1, id));
        assertEquals(two, FoodWords.of(2, id));
    }

    /** As {@link Plural}: with room for none, "0 more golden apples". */
    @Test
    void noneReadsAsSeveralDo() {
        assertEquals("golden apples", FoodWords.of(0, "golden_apple"));
    }

    /** The safe answer for a food a later version adds: its id with spaces, whatever the count. */
    @Test
    void aFoodItDoesNotKnowStaysAsItIs() {
        assertEquals("roast glow squid", FoodWords.of(1, "roast_glow_squid"));
        assertEquals("roast glow squid", FoodWords.of(2, "roast_glow_squid"));
    }

    /** It is the last word that is counted, and the whole of it. */
    @Test
    void aCountedWordElsewhereInTheNameChangesNothing() {
        assertEquals("apple jam", FoodWords.of(2, "apple_jam"));
        assertEquals("pineapple", FoodWords.of(2, "pineapple"));
    }
}
