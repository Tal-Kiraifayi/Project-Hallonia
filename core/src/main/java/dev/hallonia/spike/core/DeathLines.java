package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lines its owner hears around a companion's death and return: the owner's six parts, each by the owner's name and
 * in the owner's words as typed, punctuation included (the owner, 2026-12-07: "perhaps these that can mix and match as
 * needed", and "All these should be in chat."). A line the owner hears is one part, or two joined by {@link #join}. No
 * other place holds these words.
 *
 * <p>A part names its values as the owner wrote them: {@code $name} is the companion's name, {@code $location} what its
 * home is called ("your bed", "your respawn anchor", "your respawn point", "the world's spawn", or "your side" when it comes back beside its owner, {@link ReturnRule}), and
 * {@code $MM:SS} the
 * time left on its return's countdown ({@link #clock}).
 *
 * <p>The entries keep the owner's names, so they break the usual naming of Java constants on purpose.
 */
public enum DeathLines {
    deathNotice("$name is dead."),
    resurrectTimer("Resurrection at $location in $MM:SS"),
    resurrectedStatus("$name is resurrected now at $location."),
    tooFarAway("$name is too far away"),
    monsterNearby("$name cannot resurrect until monsters are gone"),
    noValidLocation("$name cannot manifest here");

    private static final int SECONDS_PER_MINUTE = 60;
    private static final Pattern VALUE = Pattern.compile("\\$(name|location|MM:SS)");

    /**
     * What a part is filled from. The companion's name is always given; where it comes back and the countdown only where
     * the part names them.
     */
    public record Values(String name, Optional<String> location, OptionalInt countdownTicks) {
        public Values {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(location, "location");
            Objects.requireNonNull(countdownTicks, "countdownTicks");
        }

        public static Values of(String name) {
            return new Values(name, Optional.empty(), OptionalInt.empty());
        }

        /** With what its home is called, for {@code $location}. */
        public Values at(String home) {
            return new Values(name, Optional.of(home), countdownTicks);
        }

        /** With the ticks left on its return's countdown, for {@code $MM:SS}. */
        public Values in(int ticksLeft) {
            return new Values(name, location, OptionalInt.of(ticksLeft));
        }
    }

    private final String words;

    DeathLines(String words) {
        this.words = words;
    }

    /** The part as the owner wrote it, its values unfilled. */
    public String words() {
        return words;
    }

    /** The part with its values filled in; a value the part names and the values lack is an error. */
    public String fill(Values values) {
        Matcher named = VALUE.matcher(words);
        StringBuilder line = new StringBuilder();
        while (named.find()) {
            named.appendReplacement(line, Matcher.quoteReplacement(valueOf(named.group(1), values)));
        }
        named.appendTail(line);
        return line.toString();
    }

    private String valueOf(String key, Values values) {
        return switch (key) {
            case "name" -> values.name();
            case "location" -> values.location().orElseThrow(() -> missing(key));
            default -> clock(values.countdownTicks().orElseThrow(() -> missing(key)));
        };
    }

    private IllegalArgumentException missing(String key) {
        return new IllegalArgumentException(name() + " names $" + key + ", and no value was given for it");
    }

    /**
     * The owner's part {@code tooFarAway}, filled with the companion's name: told once after 10 seconds away, and as
     * the answer to a typed word each time it is typed while the body is away (the Epic 0 design, decisions 30, 33 and
     * 37; the loop contract, W3 and section 3, the row {@code refused_unloaded}).
     */
    public static String tooFarAwayLine(String name) {
        return tooFarAway.fill(Values.of(name));
    }

    /** Two parts as one line, joined by one space. */
    public static String join(String first, String second) {
        return first + " " + second;
    }

    /**
     * {@code $MM:SS}: the ticks left on a running countdown as minutes and seconds, two digits each, the seconds rounded
     * up, so it never reads 00:00 while the countdown runs (Proposed). 100 ticks read 00:05, 81 read 00:05, 80 read 00:04.
     */
    public static String clock(int ticksLeft) {
        if (ticksLeft < 1) {
            throw new IllegalArgumentException("a running countdown has at least 1 tick left, not " + ticksLeft);
        }
        int seconds = GameTime.secondsRoundedUp(ticksLeft);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE);
    }
}
