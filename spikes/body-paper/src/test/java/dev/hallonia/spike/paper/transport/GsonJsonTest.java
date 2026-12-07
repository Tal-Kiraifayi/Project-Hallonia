package dev.hallonia.spike.paper.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParseException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How the endpoint reads and writes JSON text (review threads T14 and T15). */
class GsonJsonTest {
    private final GsonJson json = new GsonJson();

    @Test
    void aValidRequestParses() {
        assertEquals(Map.of("jsonrpc", "2.0", "id", 1L, "method", "ping"),
                json.parse("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"));
    }

    /** T14: JSON, not Gson's lenient superset of it. */
    @Test
    void unquotedNamesAreNotJson() {
        assertThrows(JsonParseException.class, () -> json.parse("{jsonrpc:\"2.0\",id:1,method:\"ping\"}"));
    }

    @Test
    void singleQuotedStringsAreNotJson() {
        assertThrows(JsonParseException.class, () -> json.parse("{\"jsonrpc\":'2.0',\"id\":1,\"method\":'ping'}"));
    }

    /** T15: a whole-number id comes back exactly as it was sent, however large. */
    @Test
    void aWholeNumberIdRoundTripsExactly() {
        assertEquals("{\"id\":1}", json.write(json.parse("{\"id\":1}")));
        assertEquals("{\"id\":9223372036854775809}", json.write(json.parse("{\"id\":9223372036854775809}")));
    }

    @Test
    void anIdWithAFractionStillWorks() {
        assertEquals("{\"id\":1.5}", json.write(json.parse("{\"id\":1.5}")));
    }
}
