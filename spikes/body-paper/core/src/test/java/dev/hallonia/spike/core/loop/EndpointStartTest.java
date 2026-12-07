package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Owner, 2026-12-06 ("EP yes"): {@code ai-loop.enabled} false opens no port; the lines name the port (ORC). */
class EndpointStartTest {
    @Test
    void withEnabledFalseTheEndpointDoesNotOpenAndOneLineNamesThePort() {
        LoopSettings settings = LoopSettings.read(Map.of("enabled", false, "port", 25581), line -> { });
        EndpointStart start = EndpointStart.of(settings);
        assertFalse(start.opens());
        assertEquals(Optional.of("SPIKE|ai-loop|off|ai-loop.enabled is false; port 25581 not opened"), start.offLine());
    }

    @Test
    void byDefaultTheEndpointOpensOnItsPortWithNoOffLine() {
        EndpointStart start = EndpointStart.of(LoopSettings.DEFAULTS);
        assertTrue(start.opens());
        assertEquals(25580, start.port());
        assertEquals(Optional.empty(), start.offLine());
    }

    @Test
    void theListeningAndNotStartedLinesNameTheAddressAndThePort() {
        assertEquals("SPIKE|ai-loop|listening|127.0.0.1:25580", LoopLines.listening(25580));
        assertEquals("SPIKE|ai-loop|not started|port 25580: Address already in use",
                LoopLines.notStarted(25580, "Address already in use"));
    }
}
