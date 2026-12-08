package dev.hallonia.spike.core.loop;

import java.util.Optional;

/**
 * Whether the endpoint is opened at start-up, and on which port. With {@code ai-loop.enabled} false nothing of the loop
 * runs and one line says so (owner, 2026-12-06, "EP yes").
 */
public record EndpointStart(boolean opens, int port) {
    public static EndpointStart of(LoopSettings settings) {
        return new EndpointStart(settings.enabled(), settings.port());
    }

    /**
     * Whether the loop's clock is started, which asks E-06 row 13's question once a second: with the endpoint and only
     * with it, so with the loop off no timer of the loop runs and nothing is queued (the Epic 0 design, S0.2.3,
     * criterion 6).
     */
    public boolean startsTheClock() {
        return opens;
    }

    /** The line for the server's log when the endpoint stays shut, or empty when it opens. */
    public Optional<String> offLine() {
        return opens ? Optional.empty() : Optional.of(LoopLines.off(port));
    }
}
