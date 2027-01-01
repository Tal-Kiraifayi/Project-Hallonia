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
                + "|do: try once more; if it comes back, report it with its stack trace",
                KnownError.unknownLine("joining", threw));
    }

    @Test
    void anErrorsLineGetsNoPrefixAndAnyOtherDoes() {
        assertEquals("P|body spawned", KnownError.withPrefix("P|", "body spawned"));
        assertEquals(KnownError.BODY_REFUSED.line(), KnownError.withPrefix("P|", KnownError.BODY_REFUSED.line()));
    }
}
