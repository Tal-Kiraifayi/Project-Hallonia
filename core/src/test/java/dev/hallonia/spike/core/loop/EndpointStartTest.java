package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Owner, 2026-12-06 ("EP yes"): {@code ai-loop.enabled} false opens no port; the lines name the port. */
class EndpointStartTest {
    @Test
    void withEnabledFalseTheEndpointDoesNotOpenAndOneLineNamesThePort() {
        LoopSettings settings = LoopSettings.read(Map.of("enabled", false, "port", 25581), line -> { });
        EndpointStart start = EndpointStart.of(settings);
        assertFalse(start.opens());
        assertEquals(Optional.of("HALLONIA|ai-loop|off|ai-loop.enabled is false; port 25581 not opened."
                + " To switch it on, put \"enabled: true\" under \"ai-loop:\" in the plugin's config.yml"),
                start.offLine());
    }

    @Test
    void byDefaultTheEndpointOpensOnItsPortWithNoOffLine() {
        EndpointStart start = EndpointStart.of(LoopSettings.DEFAULTS);
        assertTrue(start.opens());
        assertEquals(25580, start.port());
        assertEquals(Optional.empty(), start.offLine());
    }

    /**
     * EndpointStart.java:6: "Whether the endpoint is opened at start-up, and on which port"; the port is
     * {@code ai-loop.port} (docs/epic-0-loop-contract.md:278, the Port row). Enabled with a port of its own, the
     * endpoint opens on that port and there is no off line. It catches a start that takes the configured port only
     * when the endpoint stays shut, and the default one when it opens.
     */
    @Test
    void enabledWithAPortOfItsOwnTheEndpointOpensOnThatPortWithNoOffLine() {
        LoopSettings settings = LoopSettings.read(Map.of("enabled", true, "port", 25581), line -> { });
        EndpointStart start = EndpointStart.of(settings);
        assertTrue(start.opens());
        assertEquals(25581, start.port());
        assertEquals(Optional.empty(), start.offLine());
    }

    @Test
    void theListeningAndNotStartedLinesNameTheAddressAndThePort() {
        assertEquals("HALLONIA|ai-loop|listening|127.0.0.1:25580", LoopLines.listening(25580));
        assertEquals("HALLONIA|ai-loop|not started|port 25580: Address already in use",
                LoopLines.notStarted(25580, "Address already in use"));
    }
}
