package dev.hallonia.spike.core.loop;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Text written by a person, always carried as an object and never as a bare string, so that a text from anyone but the
 * owner is marked untrusted by its {@code from} (loop contract, section 2; OWASP LLM01).
 */
public record PersonText(String text, Writer from, boolean cut) {
    public enum Writer {
        OWNER, PLAYER;

        String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The owner's words of a {@code request}, cut at the game's chat line limit. */
    public static PersonText byOwner(String text) {
        String kept = TextCut.person(text, TextCut.WORDS);
        return new PersonText(kept, Writer.OWNER, kept.length() < text.length());
    }

    Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("text", text);
        map.put("from", from.wire());
        map.put("cut", cut);
        return map;
    }
}
