package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** The loop contract's section 7: the {@code Origin}, {@code Host} and size rules, one test per case. */
class HttpRulesTest {
    private static final int PORT = 25580;
    private static final String HOST = "127.0.0.1:" + PORT;
    private final HttpRules rules = new HttpRules(PORT);

    @Test
    void noOriginIsAccepted() {
        assertEquals(OptionalInt.empty(), rules.refusal("POST", "/mcp", null, HOST));
    }

    @Test
    void anOriginOnEachLoopbackHostIsAcceptedOnAnyPort() {
        assertTrue(HttpRules.originAllowed("http://127.0.0.1:" + PORT));
        assertTrue(HttpRules.originAllowed("http://localhost:3000"));
        assertTrue(HttpRules.originAllowed("http://[::1]:8080"));
        assertTrue(HttpRules.originAllowed("https://LOCALHOST"));
    }

    @Test
    void anyOtherOriginIsRefusedWith403() {
        assertEquals(OptionalInt.of(403), rules.refusal("POST", "/mcp", "http://evil.example", HOST));
        assertFalse(HttpRules.originAllowed("http://127.0.0.1.evil.example"));
        assertFalse(HttpRules.originAllowed("http://localhost.evil.example:" + PORT));
        assertFalse(HttpRules.originAllowed("null"));
        assertFalse(HttpRules.originAllowed("not an origin"));
    }

    @Test
    void aHostOfTheLoopbackAddressOrLocalhostWithThePortIsAccepted() {
        assertTrue(rules.hostAllowed("127.0.0.1:" + PORT));
        assertTrue(rules.hostAllowed("localhost:" + PORT));
        assertTrue(rules.hostAllowed("LocalHost:" + PORT));
    }

    @Test
    void anyOtherHostIsRefusedWith403() {
        assertEquals(OptionalInt.of(403), rules.refusal("POST", "/mcp", null, "evil.example:" + PORT));
        assertFalse(rules.hostAllowed("127.0.0.1"));
        assertFalse(rules.hostAllowed("127.0.0.1:" + (PORT + 1)));
        assertFalse(rules.hostAllowed("[::1]:" + PORT));
        assertFalse(rules.hostAllowed(null));
    }

    @Test
    void aGetIsRefusedWith405() {
        assertEquals(OptionalInt.of(405), rules.refusal("GET", "/mcp", null, HOST));
        assertEquals(OptionalInt.of(405), rules.refusal("DELETE", "/mcp", null, HOST));
    }

    @Test
    void anotherPathIsNotFound() {
        assertEquals(OptionalInt.of(404), rules.refusal("POST", "/", null, HOST));
        assertEquals(OptionalInt.of(404), rules.refusal("POST", "/mcp/", null, HOST));
    }

    @Test
    void aForeignOriginIsRefusedBeforeTheMethodIsLookedAt() {
        assertEquals(OptionalInt.of(403), rules.refusal("GET", "/mcp", "http://evil.example", HOST));
    }

    @Test
    void aBodyOf64KiBIsReadAndOneByteMoreIsRefused() {
        assertFalse(HttpRules.bodyTooLarge(65_536));
        assertTrue(HttpRules.bodyTooLarge(65_537));
        assertEquals(413, HttpRules.CONTENT_TOO_LARGE);
    }
}
