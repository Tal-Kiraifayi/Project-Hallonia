package dev.hallonia.spike.paper.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParseException;
import java.io.StringReader;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How the endpoint reads and writes JSON text: strict JSON (RFC 8259), and ids exactly (JSON-RPC 2.0, section 4). */
class GsonJsonTest {
    private final GsonJson json = new GsonJson();

    @Test
    void aValidRequestParses() {
        assertEquals(Map.of("jsonrpc", "2.0", "id", 1L, "method", "ping"),
                json.parse("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"));
    }

    /** JSON, not Gson's lenient superset of it. */
    @Test
    void unquotedNamesAreNotJson() {
        assertThrows(JsonParseException.class, () -> json.parse("{jsonrpc:\"2.0\",id:1,method:\"ping\"}"));
    }

    @Test
    void singleQuotedStringsAreNotJson() {
        assertThrows(JsonParseException.class, () -> json.parse("{\"jsonrpc\":'2.0',\"id\":1,\"method\":'ping'}"));
    }

    /** A whole-number id comes back exactly as it was sent, however large. */
    @Test
    void aWholeNumberIdRoundTripsExactly() {
        assertEquals("{\"id\":1}", json.write(json.parse("{\"id\":1}")));
        assertEquals("{\"id\":9223372036854775809}", json.write(json.parse("{\"id\":9223372036854775809}")));
    }

    /**
     * RFC 8259, section 6, leaves the range of numbers to the reader; a double cannot hold 1e999, and the writer refuses
     * an infinite one. So such a number is not JSON the endpoint can take, and reading it fails as unreadable text does.
     */
    @Test
    void aNumberBeyondADoubleIsNotJson() {
        assertThrows(JsonParseException.class, () -> json.parse("{\"jsonrpc\":\"2.0\",\"id\":1e999,\"method\":\"ping\"}"));
        assertThrows(JsonParseException.class, () -> json.parse("{\"id\":-1e999}"));
    }

    @Test
    void anIdWithAFractionStillWorks() {
        assertEquals("{\"id\":1.5}", json.write(json.parse("{\"id\":1.5}")));
    }

    /**
     * GsonJson.java:20, "a number with a fraction or an exponent is read as a double": a whole value with either
     * exponent marker is still a Double. Catches one exponent marker being missed.
     */
    @Test
    void aNumberWithAnExponentIsADoubleThoughItsValueIsWhole() {
        assertEquals(Map.of("id", 100.0), json.parse("{\"id\":1E2}"));
        assertEquals(Map.of("id", 100.0), json.parse("{\"id\":1e2}"));
    }

    /** GsonJson.java:18, "unquoted names or single quotes, is refused", for text read through a Reader as well. */
    @Test
    void unquotedNamesAreNotJsonThroughAReaderEither() {
        assertThrows(JsonParseException.class, () -> json.parse(new StringReader("{id:1}")));
    }

    /**
     * GsonJson.java:19, "A whole number stays whole and exact ... however large", through a Reader as well. Catches a
     * negative overflow rounded to a double, or a Reader path that skips the exact number handling.
     */
    @Test
    void aWholeNumberBeyondALongRoundTripsExactlyThroughAReader() {
        assertEquals("{\"id\":-9223372036854775809}",
                json.write(json.parse(new StringReader("{\"id\":-9223372036854775809}"))));
    }
}
