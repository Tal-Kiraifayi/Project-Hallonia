package dev.hallonia.spike.paper.transport;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.ToNumberPolicy;
import dev.hallonia.spike.core.loop.JsonWriter;
import java.io.Reader;

/**
 * JSON text to plain maps, lists, strings, numbers and true or false, and back, with Gson (loop contract, section 7: the
 * Paper API hands plugins Gson 2.14.0 in its API scope). Whole numbers stay whole, so a JSON-RPC id of 1 comes back as 1,
 * not 1.0. Imports nothing of Paper, Bukkit or Adventure (S0.2.1, criterion 9).
 */
public final class GsonJson implements JsonWriter {
    private final Gson gson = new GsonBuilder()
            .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    /** @throws JsonParseException if the text is not JSON */
    public Object parse(String text) {
        return gson.fromJson(text, Object.class);
    }

    /** @throws JsonParseException if the text is not JSON */
    public Object parse(Reader text) {
        return gson.fromJson(text, Object.class);
    }

    @Override
    public String write(Object value) {
        return gson.toJson(value);
    }
}
