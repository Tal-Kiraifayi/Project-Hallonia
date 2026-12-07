package dev.hallonia.spike.paper.transport;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;
import com.google.gson.Strictness;
import com.google.gson.ToNumberStrategy;
import dev.hallonia.spike.core.loop.JsonWriter;
import java.io.Reader;
import java.math.BigInteger;

/**
 * JSON text to plain maps, lists, strings, numbers and true or false, and back, with Gson (loop contract, section 7: the
 * Paper API hands plugins Gson 2.14.0 in its API scope). Imports nothing of Paper, Bukkit or Adventure (S0.2.1, criterion
 * 9).
 *
 * <p>Reading is strict JSON (RFC 8259): Gson's lenient superset, with unquoted names or single quotes, is refused. A
 * whole number stays whole and exact, so a JSON-RPC id comes back as it was sent, however large (JSON-RPC 2.0, section 4);
 * a number with a fraction or an exponent is read as a double, and one beyond a double's range is refused as text
 * that is not JSON. Writing is unchanged.
 */
public final class GsonJson implements JsonWriter {
    private static final ToNumberStrategy EXACT_WHOLE_NUMBERS = in -> {
        String number = in.nextString();
        if (number.contains(".") || number.contains("e") || number.contains("E")) {
            double value = Double.parseDouble(number);
            if (Double.isInfinite(value) || Double.isNaN(value)) {
                // RFC 8259, section 6: the range is the reader's to set; beyond a double it cannot be written back.
                throw new JsonSyntaxException("a number beyond the range of a double: " + number);
            }
            return value;
        }
        try {
            return Long.parseLong(number);
        } catch (NumberFormatException beyondALong) {
            return new BigInteger(number);
        }
    };

    private final Gson reader = new GsonBuilder()
            .setObjectToNumberStrategy(EXACT_WHOLE_NUMBERS)
            .setStrictness(Strictness.STRICT)
            .create();
    private final Gson writer = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    /** @throws JsonParseException if the text is not JSON */
    public Object parse(String text) {
        return reader.fromJson(text, Object.class);
    }

    /** @throws JsonParseException if the text is not JSON */
    public Object parse(Reader text) {
        return reader.fromJson(text, Object.class);
    }

    @Override
    public String write(Object value) {
        return writer.toJson(value);
    }
}
