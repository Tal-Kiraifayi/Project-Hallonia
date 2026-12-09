package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * The evaluation set's snapshots ({@code ai/evaluation/set.json}) are ones the game can send: every field path in each
 * case's snapshot, with its JSON type, is one the game's snapshot carries. The game's paths come from the core's own wire
 * form, a snapshot with every field that can be absent present, written as the endpoint writes it. So the test fails if
 * the set uses a field the game never sends, or the game renames one.
 */
class EvaluationSetSnapshotsTest {
    /** The pack maps item ids, which vary, to counts: any key there is one path. */
    private static final String PACK = "companion.pack.";

    private static Snapshot everyFieldPresent() {
        Snapshot.Companion companion = new Snapshot.Companion("Ranger", Presence.HERE,
                new Snapshot.Place("world", 1, 64, -2), 19.5, 20.0, 18, Snapshot.HungerState.HEALING, Snapshot.Order.FOLLOW,
                Snapshot.Walking.FOLLOWING, new Snapshot.Job("gather wood", "gathering wood", "3 of 8 logs"),
                List.of(new Snapshot.WaitingJob("gather crops", 12.0)), Map.of("oak_log", 3), "iron_sword", "zombie");
        Snapshot.Owner owner = new Snapshot.Owner(new Snapshot.Place("world", 4, 64, -2), 3.0, false, false);
        return new Snapshot(companion, owner);
    }

    /** Each path with its JSON type: object, array, string, number or boolean. Array items are under {@code []}. */
    private static Set<String> pathsOf(JsonElement element, String path, Set<String> into) {
        if (element.isJsonObject()) {
            into.add(path + " object");
            for (Map.Entry<String, JsonElement> field : ((JsonObject) element).entrySet()) {
                String below = path.isEmpty() ? field.getKey() : path + "." + field.getKey();
                pathsOf(field.getValue(), below.startsWith(PACK) ? PACK + "*" : below, into);
            }
        } else if (element.isJsonArray()) {
            into.add(path + " array");
            element.getAsJsonArray().forEach(item -> pathsOf(item, path + "[]", into));
        } else if (element.isJsonPrimitive()) {
            JsonPrimitive value = element.getAsJsonPrimitive();
            into.add(path + (value.isNumber() ? " number" : value.isBoolean() ? " boolean" : " string"));
        } else {
            into.add(path + " null");
        }
        return into;
    }

    @Test
    void everySnapshotOfTheSetUsesOnlyPathsAndTypesTheGameSends() throws IOException {
        String file = System.getProperty("hallonia.evaluationSet");
        assertNotNull(file, "the evaluation set's path was not given (-Dhallonia.evaluationSet)");
        Set<String> game = pathsOf(JsonParser.parseString(new GsonJson().write(everyFieldPresent().toMap())), "", new TreeSet<>());
        JsonObject set = JsonParser.parseString(Files.readString(Path.of(file))).getAsJsonObject();
        List<String> unknown = new ArrayList<>();
        int cases = 0;
        for (JsonElement testCase : set.getAsJsonArray("cases")) {
            cases++;
            JsonObject asked = testCase.getAsJsonObject();
            for (String path : pathsOf(asked.get("snapshot"), "", new TreeSet<>())) {
                if (!game.contains(path)) {
                    unknown.add(asked.get("id").getAsString() + ": " + path);
                }
            }
        }
        assertFalse(cases == 0, "the set has no case");
        assertEquals(List.of(), unknown, "paths the game never sends; the game sends " + game);
    }
}
