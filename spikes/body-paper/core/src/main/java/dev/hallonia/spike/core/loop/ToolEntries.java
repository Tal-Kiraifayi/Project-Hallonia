package dev.hallonia.spike.core.loop;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The tool list's entries the endpoint serves: from the file's entries (each with {@code name}, {@code description} and
 * {@code inputSchema}), those of the tools that exist, unchanged and in the file's order. A file that leaves out a
 * tool that exists, or holds an entry not in that form, is a build defect and refused here.
 */
public final class ToolEntries {
    private ToolEntries() {
    }

    /** @throws IllegalArgumentException if the entries are not in the file's form or one of {@code tools} has none */
    public static List<Map<String, Object>> served(List<?> fileEntries, List<Tool> tools) {
        Set<String> existing = tools.stream().map(Tool::name).collect(Collectors.toSet());
        List<Map<String, Object>> entries = fileEntries.stream().map(ToolEntries::entry).toList();
        List<Map<String, Object>> served = entries.stream().filter(entry -> existing.contains(entry.get("name"))).toList();
        Set<Object> named = served.stream().map(entry -> entry.get("name")).collect(Collectors.toSet());
        existing.stream().filter(name -> !named.contains(name)).findFirst().ifPresent(missing -> {
            throw new IllegalArgumentException("the tool list has no entry for " + missing);
        });
        return served;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(Object fileEntry) {
        if (!(fileEntry instanceof Map<?, ?> map) || !(map.get("name") instanceof String)
                || !(map.get("description") instanceof String) || !(map.get("inputSchema") instanceof Map)) {
            throw new IllegalArgumentException("a tool list entry is not {name, description, inputSchema}: " + fileEntry);
        }
        return (Map<String, Object>) map;
    }
}
