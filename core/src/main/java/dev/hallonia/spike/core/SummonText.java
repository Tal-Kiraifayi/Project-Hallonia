package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads, from a command's text, whether it is a summon of a mannequin whose data's tags hold a tag, for a platform that
 * hands a command over as text only. It follows the game's own grammar (26.3 source: SummonCommand, Identifier,
 * SnbtGrammar) as far as the forms people type: the command itself, or the one after {@code execute ... run} or
 * {@code return run}; the last {@code Tags} of the outer data, as the game keeps the last of a repeated key. A text it
 * cannot read to the end is not such a summon, and is left to the game. An escape in a quoted string is stepped over,
 * not decoded, so a tag written with one is missed.
 */
public final class SummonText {
    private static final Set<String> MANNEQUIN = Set.of("mannequin", "minecraft:mannequin", ":mannequin");
    private static final String RUN = " run ";
    /** The command, the entity, three for the position, and the data. */
    private static final int WORDS = 6;
    /** As deep as the game lets data nest. */
    private static final int DEEPEST = 512;

    private final String text;
    private int at;
    private int depth;

    private SummonText(String text) {
        this.text = text;
    }

    /** The text may start with one slash. */
    public static boolean summonsAMannequinTagged(String tag, String typed) {
        String command = typed.startsWith("/") ? typed.substring(1) : typed;
        while (startsWith(command, "execute") || startsWith(command, "return")) {
            int run = command.indexOf(RUN);
            if (run < 0) {
                return false;
            }
            command = command.substring(run + RUN.length());
        }
        String[] words = command.split(" ", WORDS);
        return startsWith(command, "summon") && words.length == WORDS && MANNEQUIN.contains(words[1])
                && new SummonText(words[WORDS - 1]).tags().contains(tag);
    }

    private static boolean startsWith(String command, String name) {
        return command.startsWith(name + " ") || command.startsWith("minecraft:" + name + " ");
    }

    /** The outer data's tags, or none if the text is not one whole piece of data. */
    private List<?> tags() {
        try {
            next('{');
            List<?> tags = compound();
            skipSpaces();
            return at == text.length() ? tags : List.of();
        } catch (Unreadable e) {
            return List.of();
        }
    }

    /** What follows an opening brace, to its closing one: the last {@code Tags} in it, if that is a list. */
    private List<?> compound() {
        List<?> tags = List.of();
        while (!found('}')) {
            String key = string();
            next(':');
            Object value = value();
            if (key.equals("Tags")) {
                tags = value instanceof List<?> list ? list : List.of();
            }
            if (!found(',')) {
                next('}');
                break;
            }
        }
        return tags;
    }

    /** What follows an opening bracket, to its closing one. An array's type letter and semicolon read as one more. */
    private List<Object> list(char close) {
        List<Object> values = new ArrayList<>();
        while (!found(close)) {
            values.add(value());
            if (!found(',') && !found(';')) {
                next(close);
                break;
            }
        }
        return values;
    }

    /** A string or a number as its text, a list as a list; a compound, or an operation's answer, as nothing of use. */
    private Object value() {
        if (++depth > DEEPEST) {
            throw new Unreadable();
        }
        Object value;
        if (found('{')) {
            compound();
            value = "";
        } else if (found('[')) {
            value = list(']');
        } else {
            value = string();
            if (found('(')) {
                list(')');
                value = "";
            }
        }
        depth--;
        return value;
    }

    /** A string in either quote, or a bare word; an empty bare word is unreadable. */
    private String string() {
        skipSpaces();
        int start = at;
        char quote = at < text.length() ? text.charAt(at) : ' ';
        if (quote == '"' || quote == '\'') {
            for (at++; at < text.length() && text.charAt(at) != quote; at++) {
                at += text.charAt(at) == '\\' ? 1 : 0;
            }
            if (at >= text.length()) {
                throw new Unreadable();
            }
            return text.substring(start + 1, at++);
        }
        while (at < text.length() && isBare(text.charAt(at))) {
            at++;
        }
        if (at == start) {
            throw new Unreadable();
        }
        return text.substring(start, at);
    }

    private static boolean isBare(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "_-.+".indexOf(c) >= 0;
    }

    private void next(char wanted) {
        if (!found(wanted)) {
            throw new Unreadable();
        }
    }

    /** Whether the next character past any spaces is this one, and if so steps over it. */
    private boolean found(char wanted) {
        skipSpaces();
        boolean here = at < text.length() && text.charAt(at) == wanted;
        at += here ? 1 : 0;
        return here;
    }

    private void skipSpaces() {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
    }

    /** The text is not data as the game writes it. */
    private static final class Unreadable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unreadable() {
            super(null, null, false, false);
        }
    }
}
