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

    /** The line for the server's log when the endpoint stays shut, or empty when it opens. */
    public Optional<String> offLine() {
        return opens ? Optional.empty() : Optional.of(LoopLines.off(port));
    }
}
