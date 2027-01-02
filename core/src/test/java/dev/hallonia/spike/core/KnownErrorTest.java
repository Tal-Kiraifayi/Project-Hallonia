package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The table of known errors. Expectations: the Book of Life's design, "Errors" (a code is a word, never used twice; the
 * log line is {@code HALLONIA|error|<code>|<where>|<cause>|do: <action>}), and the owner's sentences as the game told
 * them before there was a table, written out here.
 */
class KnownErrorTest {
    private static final String NAME = "Wren";

    /** The codes as they are out in logs and AI apps: one may be added; none may change or go. */
    @Test
    void theCodesAreTheseAndEachIsThereOnce() {
        assertEquals(List.of("earlier-build", "start-mode", "body-refused", "earlier-body", "newer-format",
                "not-our-shape", "unknown"), Arrays.stream(KnownError.values()).map(KnownError::code).toList());
    }

    @ParameterizedTest
    @EnumSource(KnownError.class)
    void everyCodeIsAWordWithAnActionAndALineOfSixFields(KnownError error) {
        assertTrue(error.code().matches("[a-z]+(-[a-z]+)*"), error.code());
        assertFalse(error.action().isBlank(), error + " has no action");
        String[] fields = error.line().split("\\|", -1);
        assertEquals(6, fields.length, error.line());
        assertTrue(Stream.of(fields).noneMatch(String::isBlank), error.line());
        assertEquals("HALLONIA|error|" + error.code(), String.join("|", fields[0], fields[1], fields[2]));
        assertEquals("do: " + error.action(), fields[5]);
    }

    /** Also an unknown error's line, whose place and cause are its own; not a line that only speaks of an error. */
    @ParameterizedTest
    @EnumSource(KnownError.class)
    void itsLineIsReadBackAsIt(KnownError error) {
        assertEquals(Optional.of(error), KnownError.ofLine(error.line()));
        assertEquals(Optional.empty(), KnownError.ofLine("Wren: " + error.line()));
    }

    @Test
    void anUnknownErrorsLineIsReadBackAsUnknown() {
        assertEquals(Optional.of(KnownError.UNKNOWN),
                KnownError.ofLine(KnownError.unknownLine("joining", new IllegalStateException("a name"))));
    }

    @ParameterizedTest
    @EnumSource(KnownError.class)
    void aKnownIssueItNamesHasARow(KnownError error) throws IOException {
        if (error.knownIssue().isPresent()) {
            String row = "| " + error.knownIssue().get() + " |";
            try (Stream<String> lines = Files.lines(knownIssues())) {
                assertEquals(1, lines.filter(line -> line.startsWith(row)).count(), row);
            }
        }
    }

    /** From the build's own folder up, as the core is built by itself and inside each platform's build. */
    private static Path knownIssues() {
        Path folder = Path.of("").toAbsolutePath();
        while (folder != null && !Files.exists(folder.resolve("docs/known-issues.md"))) {
            folder = folder.getParent();
        }
        return Optional.ofNullable(folder).orElseThrow().resolve("docs/known-issues.md");
    }

    @Test
    void theOperatorsLineOfARefusedBody() {
        assertEquals("HALLONIA|error|body-refused|making the body|a plugin or a mod refused it"
                + "|do: allow mannequins there; the companion then comes by itself", KnownError.BODY_REFUSED.line());
    }

    @Test
    void theOwnersSentencesAreTheOnesThereWere() {
        assertEquals(Optional.of("Wren can't appear here: something on this server, probably a plugin or a mod, doesn't"
                + " allow it. They'll keep trying."), KnownError.BODY_REFUSED.ownerLine(NAME));
        assertEquals(Optional.of("Wren will join you as soon as the server has cleared away their old body."),
                KnownError.EARLIER_BODY.ownerLine(NAME));
        assertEquals(Optional.of("Wren's saved pack can't be read: it was saved by a newer version of the server. That"
                + " isn't supported, so they came with an empty pack."), KnownError.NEWER_FORMAT.ownerLine(NAME));
        assertEquals(Optional.of("Wren's saved pack can't be read: it is not in a form this version of the server knows."
                + " That isn't supported, so they came with an empty pack."), KnownError.NOT_OUR_SHAPE.ownerLine(NAME));
        assertEquals(Optional.of("Wren could not join you because of a problem on the server. Leave and join again to"
                + " try once more."), KnownError.UNKNOWN.ownerLine(NAME));
    }

    @Test
    void withNoCompanionStartedNoPlayerIsTold() {
        assertEquals(Optional.empty(), KnownError.EARLIER_BUILD.ownerLine(NAME));
        assertEquals(Optional.empty(), KnownError.START_MODE.ownerLine(NAME));
    }

    @ParameterizedTest
    @EnumSource(Reading.Cause.class)
    void aPackThatCannotBeReadKeepsTheCodeOfItsCause(Reading.Cause cause) {
        assertEquals(cause.code(), KnownError.of(cause).code());
    }

    /** The class and the line that threw, and not the message: it may name a player. */
    @Test
    void anUnknownErrorIsLoggedWithItsFingerprintAndNotItsMessage() {
        IllegalStateException threw = new IllegalStateException("a player's name");
        threw.setStackTrace(new StackTraceElement[] {new StackTraceElement("a.B", "c", "B.java", 7)});

        assertEquals("HALLONIA|error|unknown|joining|java.lang.IllegalStateException at a.B.c(B.java:7)"
                + "|do: the owner leaves and joins again; if it comes back, start the server again and report it with"
                + " its stack trace",
                KnownError.unknownLine("joining", threw));
    }

    /** As of a server of another version, where a method is missing. */
    @Test
    void anErrorOfTheMachineHasItsLineToo() {
        NoSuchMethodError threw = new NoSuchMethodError("a method");
        threw.setStackTrace(new StackTraceElement[] {new StackTraceElement("a.B", "c", "B.java", 7)});

        assertTrue(KnownError.unknownLine("starting the plugin", threw).startsWith(
                "HALLONIA|error|unknown|starting the plugin|java.lang.NoSuchMethodError at a.B.c(B.java:7)|do: "));
    }

    @Test
    void aBodyHeldBackByAnEarlierOneHasThatRowsLineWhereverItWasTried() {
        assertEquals("HALLONIA|error|earlier-body|making the body|the body of this owner's earlier companion is not out"
                + " of the world yet|do: wait, it is tried again each second; if it lasts, restart the server",
                KnownError.lineOf("making the body", new EarlierBodyStands()));
    }

    @Test
    void anyOtherThrowHasAnUnknownErrorsLine() {
        IllegalStateException threw = new IllegalStateException();

        assertEquals(KnownError.unknownLine("coming back", threw), KnownError.lineOf("coming back", threw));
    }

    @ParameterizedTest
    @EnumSource(KnownError.class)
    void everyRowsLineIsKnownAsAnErrorsLine(KnownError error) {
        assertTrue(KnownError.isLine(error.line()), error.line());
        assertFalse(KnownError.isLine("P|" + error.line()), "only at the start");
    }

    @Test
    void anErrorsLineGetsNoPrefixAndAnyOtherDoes() {
        assertEquals("P|body spawned", KnownError.withPrefix("P|", "body spawned"));
        assertEquals(KnownError.BODY_REFUSED.line(), KnownError.withPrefix("P|", KnownError.BODY_REFUSED.line()));
    }
}
