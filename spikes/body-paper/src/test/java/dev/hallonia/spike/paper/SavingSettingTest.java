package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Expectations: the page's fact P4, the key {@code players.disable-saving}; no file or no key means "saving". */
class SavingSettingTest {
    @TempDir
    Path folder;

    private Path file(String text) throws IOException {
        Path file = folder.resolve("paper-global.yml");
        Files.writeString(file, text);
        return file;
    }

    @Test
    void onUnderPlayersMeansDisabled() throws IOException {
        assertTrue(SavingSetting.disabledIn(file("_version: 31\nplayers:\n  disable-saving: true\n  other: 1\n")));
    }

    @Test
    void offUnderPlayersMeansSaving() throws IOException {
        assertFalse(SavingSetting.disabledIn(file("players:\n  disable-saving: false\n")));
    }

    @Test
    void theSameKeyUnderAnotherSectionCountsForNothing() throws IOException {
        assertFalse(SavingSetting.disabledIn(file("misc:\n  disable-saving: true\nplayers:\n  x: 1\n")));
    }

    @Test
    void aCommentAfterTheValueAndTheCaseOfTheWordAreRead() throws IOException {
        assertTrue(SavingSetting.disabledIn(file("players:\n  disable-saving: True # off by default\n")));
    }

    @Test
    void aCommentedKeyCountsForNothing() throws IOException {
        assertFalse(SavingSetting.disabledIn(file("players:\n  # disable-saving: true\n")));
    }

    @Test
    void noKeyAndNoFileMeanSaving() throws IOException {
        assertFalse(SavingSetting.disabledIn(file("players:\n  x: 1\n")));
        assertFalse(SavingSetting.disabledIn(folder.resolve("none.yml")));
    }
}
