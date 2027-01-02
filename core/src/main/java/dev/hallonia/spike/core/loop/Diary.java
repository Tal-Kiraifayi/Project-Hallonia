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
import java.util.stream.IntStream;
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
    /** So many lines are read at most for them (Proposed): a count cut off there says "at least". */
    static final int MOST_READ = 200;
    private static final String DIED = LogLine.Kind.COMPANION_DIED.wire();
    private static final String RETURNED = LogLine.Kind.COMPANION_RETURNED.wire();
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

    /**
     * One sentence, with how often it came in a row. {@code same} is what makes two of them one: a death or a return at
     * another place is the same, and the newest one's place is told.
     */
    private record Entry(Object kind, String same, String sentence, int times, boolean moved) {
        boolean isAgain(Entry older) {
            return same.equals(older.same);
        }

        Entry countedWith(Entry older) {
            return new Entry(kind, same, sentence, older.times + times,
                    older.moved || moved || !sentence.equals(older.sentence));
        }

        String told(boolean mayBeMore) {
            return times == 1 ? sentence
                    : sentence + " (" + (mayBeMore ? "at least " : "") + times + " times"
                            + (moved ? ", the last one there" : "") + ")";
        }
    }

    /**
     * What {@code /companion book} answers. That nothing is written is said only of a log read whole: with nothing found
     * before the read's bound, the book can't be read now.
     */
    public List<String> answer(DiaryReader.Found found) {
        if (found.lines().isEmpty()) {
            return List.of(found.cutOff() ? cannotBeRead(name) : nothingYet(name));
        }
        return Stream.concat(Stream.of(heading(name)), sentences(found.lines(), found.cutOff()).stream()).toList();
    }

    /**
     * The newest {@link #NEWEST_TOLD} entries, the oldest first. The same one again in a row is one with a count, and
     * so is the same death and return again, so that one that dies again and again does not fill the book (Proposed).
     */
    List<String> sentences(List<Map<String, Object>> newestFirst) {
        return sentences(newestFirst, false);
    }

    private List<String> sentences(List<Map<String, Object>> newestFirst, boolean mayBeOlder) {
        return told(newestFirst, mayBeOlder || newestFirst.size() >= MOST_READ).stream().limit(NEWEST_TOLD).toList()
                .reversed();
    }

    /**
     * All entries of these lines, the newest first, counted as in {@link #answer}.
     *
     * @param mayBeOlder the log may have older ones that were not read: a count they would add to says "at least"
     */
    List<String> told(List<Map<String, Object>> newestFirst, boolean mayBeOlder) {
        List<Entry> entries = entries(newestFirst);
        int cutOff = mayBeOlder ? notWholeYet(entries) : 0;
        return IntStream.range(0, entries.size())
                .mapToObj(at -> entries.get(at).told(at < cutOff)).toList().reversed();
    }

    /**
     * Whether {@link #sentences} needs nothing older: all it tells have their whole count, or there are
     * {@link #MOST_READ} lines.
     */
    public boolean isEnough(List<Map<String, Object>> newestFirst) {
        List<Entry> entries = entries(newestFirst);
        return newestFirst.size() >= MOST_READ || entries.size() - notWholeYet(entries) >= NEWEST_TOLD;
    }

    /**
     * How many of the oldest entries older lines could still be counted with: the oldest; a death and return that are
     * the oldest two; and those two behind the same return, whose own death is not read yet.
     */
    private static int notWholeYet(List<Entry> entries) {
        if (isDeathAndReturnAt(0, entries)) {
            return 2;
        }
        if (isDeathAndReturnAt(1, entries) && entries.getFirst().isAgain(entries.get(2))) {
            return 3;
        }
        return Math.min(1, entries.size());
    }

    private static boolean isDeathAndReturnAt(int at, List<Entry> entries) {
        return at + 1 < entries.size() && DIED.equals(entries.get(at).kind)
                && RETURNED.equals(entries.get(at + 1).kind);
    }

    private List<Entry> entries(List<Map<String, Object>> newestFirst) {
        List<Entry> entries = new ArrayList<>();
        for (Map<String, Object> line : newestFirst.reversed()) {
            Entry entry = entry(line);
            boolean again = !entries.isEmpty() && entry.isAgain(entries.getLast());
            entries.add(again ? entry.countedWith(entries.removeLast()) : entry);
            countTheSameDeathAndReturn(entries);
        }
        return entries;
    }

    private Entry entry(Map<String, Object> line) {
        String day = "Day " + day(line) + ": ";
        Object kind = line.get("line");
        String sentence = day + sentence(line);
        boolean anyPlace = DIED.equals(kind) || RETURNED.equals(kind);
        return new Entry(kind, anyPlace ? day + new Diary(name, firstDay, false).sentence(line) : sentence, sentence, 1,
                false);
    }

    /** The last two entries, if they are a death and a return like the two before them, are counted with those. */
    private static void countTheSameDeathAndReturn(List<Entry> entries) {
        int size = entries.size();
        if (size < 4) {
            return;
        }
        Entry death = entries.get(size - 2);
        Entry comeBack = entries.get(size - 1);
        Entry olderDeath = entries.get(size - 4);
        Entry olderComeBack = entries.get(size - 3);
        if (isDeathAndReturnAt(size - 2, entries)
                && death.isAgain(olderDeath) && comeBack.isAgain(olderComeBack)) {
            entries.subList(size - 4, size).clear();
            entries.add(death.countedWith(olderDeath));
            entries.add(comeBack.countedWith(olderComeBack));
        }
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
