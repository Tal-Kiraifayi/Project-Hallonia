package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.Article;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The words of the Book of Life's diary, made from the decision log's lines (its design, sections 3 and 4): jobs,
 * deaths, returns, errors and what the owner asked. The owner, 2027-01-01: "Yes, as in the log": "Day 12: Ranger died
 * at 120, 64, -310 by a creeper, while mining iron."
 *
 * @param firstDay the day of the companion's first line in the log, which is day 1; days are UTC, as the log's are
 * @param placesAndWords false: no place and nothing the owner typed is shown; the log keeps both all the same
 */
public record Diary(String name, LocalDate firstDay, boolean placesAndWords) {
    /** How many of the newest entries {@code /companion book} tells: what the chat shows at once. */
    public static final int NEWEST_TOLD = 10;
    private static final Set<String> KINDS = Stream.of(LogLine.Kind.JOB_ENDED, LogLine.Kind.COMPANION_DIED,
            LogLine.Kind.COMPANION_RETURNED, LogLine.Kind.ERROR).map(LogLine.Kind::wire).collect(Collectors.toSet());
    /** Kinds of damage that read badly after "by"; any other is shown as the game calls it. */
    private static final Map<String, String> CAUSES = Map.of("minecraft:fall", "from a fall",
            "minecraft:drown", "by drowning", "minecraft:lava", "in lava", "minecraft:in_fire", "in a fire",
            "minecraft:on_fire", "by burning", "minecraft:starve", "of hunger",
            "minecraft:out_of_world", "in the void", "minecraft:in_wall", "by suffocating");

    /** Whether this line of the log is an entry of a diary that shows places and words, or does not. */
    public static boolean isEntry(Map<String, Object> line, boolean placesAndWords) {
        return KINDS.contains(line.get("line")) || placesAndWords && isRequest(line);
    }

    private static boolean isRequest(Map<String, Object> line) {
        return LogLine.Kind.EVENT_MADE.wire().equals(line.get("line"))
                && EventKind.REQUEST.wire().equals(line.get("kind"));
    }

    /** What the owner is told before the sentences, if there are any. */
    public static String heading(String name) {
        return name + "'s book, the newest last:";
    }

    public static String nothingYet(String name) {
        return "Nothing is written in " + name + "'s book yet.";
    }

    public static String cannotBeRead(String name) {
        return name + "'s book can't be read now. The server's log says why.";
    }

    /** One sentence for each entry, the oldest first; the same one again in a row is one with a count. */
    public List<String> sentences(List<Map<String, Object>> newestFirst) {
        List<String> told = new ArrayList<>();
        int times = 1;
        String before = null;
        for (Map<String, Object> line : newestFirst.reversed()) {
            String sentence = "Day " + day(line) + ": " + sentence(line);
            boolean again = sentence.equals(before);
            times = again ? times + 1 : 1;
            if (again) {
                told.removeLast();
            }
            told.add(again ? sentence + " (" + times + " times)" : sentence);
            before = sentence;
        }
        return told;
    }

    private long day(Map<String, Object> line) {
        LocalDate day = LocalDate.parse(String.valueOf(line.get("t")).substring(0, "yyyy-mm-dd".length()));
        return ChronoUnit.DAYS.between(firstDay, day) + 1;
    }

    private String sentence(Map<String, Object> line) {
        if (isRequest(line)) {
            return "you asked: \"" + part(line, "words").get("text") + "\"";
        }
        return switch (LogLine.Kind.valueOf(String.valueOf(line.get("line")).toUpperCase(Locale.ROOT))) {
            case COMPANION_DIED -> name + " died" + place(line) + cause(line) + job(line) + ".";
            case COMPANION_RETURNED -> name + " came back" + place(line) + ".";
            case JOB_ENDED -> name + "'s job ended, " + line.get("errand") + ending(line) + ".";
            case ERROR -> name + " met an error: " + line.get("code") + ".";
            default -> throw new IllegalArgumentException("no entry: " + line.get("line"));
        };
    }

    private String place(Map<String, Object> line) {
        Map<?, ?> at = part(line, "at");
        return placesAndWords ? " at " + at.get("x") + ", " + at.get("y") + ", " + at.get("z") : "";
    }

    private static String cause(Map<String, Object> line) {
        if (line.get("by") != null) {
            return " by " + Article.of(words(line.get("by")));
        }
        Object cause = line.get("cause");
        return cause == null ? "" : " " + CAUSES.getOrDefault(cause, "by " + words(cause));
    }

    private static String job(Map<String, Object> line) {
        return line.get("job") == null ? "" : ", while " + part(line, "job").get("doing");
    }

    /** The words the owner was told, which may name a place; else, or with neither, the code's. */
    private String ending(Map<String, Object> line) {
        String told = Stream.of("reason", "tally").map(line::get).map(String::valueOf)
                .filter(words -> placesAndWords && !words.isBlank())
                .map(words -> words.endsWith(".") ? words.substring(0, words.length() - 1) : words)
                .collect(Collectors.joining(". "));
        return ": " + (told.isEmpty() ? words(line.get("reason_code")) : told);
    }

    /** The game's name or a code in words: {@code minecraft:cave_spider} is "cave spider". */
    private static String words(Object key) {
        String text = String.valueOf(key);
        return text.substring(text.indexOf(':') + 1).replace('_', ' ');
    }

    private static Map<?, ?> part(Map<String, Object> line, String name) {
        return line.get(name) instanceof Map<?, ?> part ? part : Map.of();
    }
}
