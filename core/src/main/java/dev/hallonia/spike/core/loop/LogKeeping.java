package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Where the decision log's lines go and how long its files are kept (loop contract, section 5, "Place and form" and
 * "What is in it, and where it stays"): one file a day, {@code decision-log/<yyyy-mm-dd>.jsonl} in the plugin's data
 * folder, the day being the UTC date of a line's {@code t}; files older than {@code ai-loop.log-days} days deleted when
 * the loop starts, 0 keeping every file. Only a file whose name has the log's own form is ever touched.
 */
public final class LogKeeping {
    /** The folder in the plugin's data folder. */
    public static final String FOLDER = "decision-log";
    private static final String ENDING = ".jsonl";
    private static final Pattern NAME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}\\.jsonl");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);

    private LogKeeping() {
    }

    /** The day file a line made at {@code t} goes to: the UTC date of {@code t}. */
    public static String fileName(Instant t) {
        return DAY.format(t.atZone(ZoneOffset.UTC).toLocalDate()) + ENDING;
    }

    /**
     * The files of the log's own form older than {@code logDays} days on {@code today}: a file dated D is older when D
     * is before {@code today} minus {@code logDays} days, so with 30 a file of 30 days ago is kept and one of 31 days
     * ago goes. With 0, none: every file is kept. A name not of the form {@code yyyy-mm-dd.jsonl}, or not a real date,
     * is never among them.
     *
     * @param today the UTC date when the loop starts, from the one interface's clock
     */
    public static List<String> toDelete(Collection<String> names, LocalDate today, int logDays) {
        if (logDays == 0) {
            return List.of();
        }
        LocalDate oldestKept = today.minusDays(logDays);
        return names.stream()
                .filter(name -> dayOf(name).filter(day -> day.isBefore(oldestKept)).isPresent())
                .sorted()
                .toList();
    }

    /** The date a file of the log's own form is for; empty for any other name. */
    static Optional<LocalDate> dayOf(String name) {
        if (!NAME.matcher(name).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(name.substring(0, name.length() - ENDING.length()), DAY));
        } catch (DateTimeParseException notADate) {
            return Optional.empty();
        }
    }
}
