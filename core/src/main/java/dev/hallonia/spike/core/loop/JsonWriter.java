package dev.hallonia.spike.core.loop;

/**
 * Writes plain maps, lists, strings, numbers and true or false as JSON text. The core has no JSON library (decision
 * record 1); the adapter's transport provides one (loop contract, section 7). A tool's answer goes in its result as text.
 */
public interface JsonWriter {
    String write(Object value);
}
