package dev.hallonia.spike.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The plugin's data folder was named after the plugin, and the plugin was named {@code HalloniaBodySpike} in the earlier
 * test builds. Its settings file, its records and its logs are moved to the folder of the plugin's name now, so that
 * nothing saved is left behind; nothing is moved over a folder that is there, and nothing is thrown (owner decision of
 * 2026-12-29, relayed: saved data of earlier test builds leads to no error and no lost item).
 */
public final class EarlierDataFolder {
    /** The earlier test builds' folder, beside the plugin's own. */
    public static final String NAME = "HalloniaBodySpike";

    private EarlierDataFolder() {
    }

    /**
     * The earlier folder, if it is still there after {@link #moveTo} (the new one was there, or the move failed) and may
     * be looked into: its record of operator rights is then taken back too, so that no right a demo gave stays. A link,
     * for the folder or the record, is not followed: it is left alone, and a line says so.
     */
    public static Optional<Path> leftBehind(Path dataFolder, String rightsRecord, Consumer<String> log) {
        Path earlier = dataFolder.resolveSibling(NAME);
        if (!Files.exists(earlier, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (!mayBeReplayed(earlier, rightsRecord, log)) {
            return Optional.empty();
        }
        return Files.isDirectory(earlier) ? Optional.of(earlier) : Optional.empty();
    }

    /**
     * Whether the rights recorded in {@code folder} may be taken back: not if the folder, its record or the record's
     * staging file is a link, because taking a right back writes the record and would write through the link. Says so,
     * in one line, when not. The same for the plugin's own folder and the earlier one.
     */
    public static boolean mayBeReplayed(Path folder, String rightsRecord, Consumer<String> log) {
        if (!isOrHoldsALink(folder, rightsRecord)) {
            return true;
        }
        log.accept("HALLONIA|data folder|the folder " + folder.getFileName() + " is or holds a link, and is left as it is:"
                + " a right it recorded is not taken back");
        return false;
    }

    /**
     * True if the folder, its rights record or that record's staging file ({@code .next}, which the write empties) is a
     * link of any kind, a junction included: nothing is renamed or replayed through it.
     */
    public static boolean isOrHoldsALink(Path earlier, String rightsRecord) {
        return isLink(earlier) || isLink(earlier.resolve(rightsRecord)) || isLink(earlier.resolve(rightsRecord + ".next"));
    }

    private static boolean isLink(Path path) {
        return isLink(path, attributes -> Files.readAttributes(path, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS));
    }

    /** What reads a path's own attributes (not the target's): a seam, so that "unreadable" can be tried. */
    public interface Attributes {
        BasicFileAttributes of(Path path) throws IOException;
    }

    /** Absent is not a link; a link, a junction or anything that cannot be read counts as one: unsafe. */
    public static boolean isLink(Path path, Attributes attributes) {
        try {
            BasicFileAttributes read = attributes.of(path);
            return read.isSymbolicLink() || read.isOther();
        } catch (NoSuchFileException absent) {
            return false;
        } catch (IOException | RuntimeException unreadable) {
            return true;
        }
    }

    /**
     * Moves the earlier folder to {@code dataFolder} if it is there and {@code dataFolder} is not; each outcome says so.
     * Not if it is or holds a link: it is left alone, silently here, and {@link #leftBehind} says so once.
     */
    public static void moveTo(Path dataFolder, String rightsRecord, Consumer<String> log) {
        Path earlier = dataFolder.resolveSibling(NAME);
        if (!Files.isDirectory(earlier, LinkOption.NOFOLLOW_LINKS) || isOrHoldsALink(earlier, rightsRecord)) {
            return;
        }
        if (Files.exists(dataFolder)) {
            log.accept("HALLONIA|data folder|the folder " + NAME + " of an earlier build is left as it is: the folder "
                    + dataFolder.getFileName() + " is there already");
            return;
        }
        try {
            Files.move(earlier, dataFolder);
            log.accept("HALLONIA|data folder|the settings and records of an earlier build are now in the folder "
                    + dataFolder.getFileName() + " (before: " + NAME + ")");
        } catch (IOException | RuntimeException cannotMove) {
            log.accept("HALLONIA|data folder|the folder " + NAME + " of an earlier build is left as it is: "
                    + cannotMove.getMessage());
        }
    }
}
