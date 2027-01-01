package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the plugin's start takes from Paper's settings file: whether the server saves its players, kept as it was read,
 * and the one warning. A file that can't be read is told of, and the players are then taken as saved.
 */
class SavingSettingTest {
    @TempDir
    private Path folder;

    @Test
    void aServerThatSavesNobodyIsSeenAndWarnedOf() throws IOException {
        SavingSetting setting = SavingSetting.readFrom(fileSaying("players:\n  disable-saving: true\n"));
        assertTrue(setting.isDisabled());
        assertEquals(Optional.of("saving is disabled (players.disable-saving): what a companion carries is written"
                + " into each player, but the game does not save it"), setting.warning());
    }

    @Test
    void aServerThatSavesItsPlayersGivesNoWarning() throws IOException {
        assertEquals(SavingSetting.PLAYERS_ARE_SAVED,
                SavingSetting.readFrom(fileSaying("players:\n  disable-saving: false\n")));
        assertEquals(Optional.empty(), SavingSetting.PLAYERS_ARE_SAVED.warning());
    }

    /** The server's own default is that it saves them. */
    @Test
    void withoutTheKeyOrAYesOrNoUnderItThePlayersAreSaved() throws IOException {
        assertEquals(SavingSetting.PLAYERS_ARE_SAVED, SavingSetting.readFrom(fileSaying("players: {}\n")));
        assertEquals(SavingSetting.PLAYERS_ARE_SAVED,
                SavingSetting.readFrom(fileSaying("players:\n  disable-saving: sometimes\n")));
    }

    @Test
    void aMissingFileIsToldOfAndThePlayersAreTakenAsSaved() {
        assertToldAsUnread(SavingSetting.readFrom(folder.resolve("nowhere.yml")), "NoSuchFileException");
    }

    /** A file that is no YAML must not pass for one without the key. */
    @Test
    void aFileThatIsNoYamlIsToldOfAndThePlayersAreTakenAsSaved() throws IOException {
        assertToldAsUnread(SavingSetting.readFrom(fileSaying("players: [disable-saving: true\n")),
                "InvalidConfigurationException");
    }

    @Test
    void anEditAfterTheStartDoesNotCount() throws IOException {
        Path file = fileSaying("players:\n  disable-saving: false\n");
        SavingSetting atTheStart = SavingSetting.readFrom(file);
        Files.writeString(file, "players:\n  disable-saving: true\n");
        assertFalse(atTheStart.isDisabled());
    }

    private static void assertToldAsUnread(SavingSetting setting, String kind) {
        assertFalse(setting.isDisabled());
        assertEquals(Optional.of("Paper's settings file config/paper-global.yml could not be read (" + kind + "), so"
                + " it is not known whether this server saves its players (players.disable-saving). Hallonia takes it"
                + " that it does. Paper's start options for another settings folder are not supported"),
                setting.warning());
    }

    private Path fileSaying(String yaml) throws IOException {
        return Files.writeString(folder.resolve("paper-global.yml"), yaml);
    }
}
