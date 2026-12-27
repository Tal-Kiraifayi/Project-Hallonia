package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The look of the reload checks at their packs: once for the roster, and the same outcome for every start. */
class ReloadTurnTest {
    @Test
    void startsOneTickApartAllGetTheOutcomeOfTheFirstLookNotATakenPack(@TempDir Path packs) throws IOException {
        ReloadTurn.Looked roster = new ReloadTurn.Looked();
        String first = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        // The first check made its pack in its first tick; the second check starts after that.
        Files.createDirectory(packs.resolve(ReloadTurn.NAMESPACES.get(0)));
        String second = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        assertNull(first);
        assertNull(second);
        assertNotNull(ReloadTurn.refusal(ReloadTurn.WORLD, packs), "a look made now would refuse");
    }

    @Test
    void aFolderThereBeforeTheFirstStartRefusesEveryStartWithTheSameWords(@TempDir Path packs) throws IOException {
        Files.createDirectory(packs.resolve(ReloadTurn.NAMESPACES.get(2)));
        ReloadTurn.Looked roster = new ReloadTurn.Looked();
        String first = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        Files.delete(packs.resolve(ReloadTurn.NAMESPACES.get(2)));
        String second = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        assertTrue(first.contains(ReloadTurn.NAMESPACES.get(2)), first);
        assertEquals(first, second);
    }

    @Test
    void anotherWorldRefuses(@TempDir Path packs) {
        assertTrue(ReloadTurn.refusal("world", packs).startsWith("inconclusive: started in the world world"));
    }
}
