package dev.hallonia.spike.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.core.loop.QueueChange;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

/**
 * Two things an AI app meets that the first seven checks did not prove on a server: the tool list's words
 * as the endpoint serves them, against the repository's own file; and a queued request delivered after an order from
 * the AI, refreshed through the real main-thread hand-off.
 */
final class LoopWireChecks {
    /** The repository's tool list file, passed to the server by the Gradle task; never the copy in the plugin jar. */
    static final String TOOL_FILE_PROPERTY = "hallonia.loopTools";
    /** The four tools of the loop contract's section 1; {@code stop}, the last, since S0.2.4. */
    private static final Set<String> SERVED_TOOLS = Set.of("wait_for_event", "give_order", "get_status", "stop");

    private LoopWireChecks() {
    }

    static List<Check> all() {
        return List.of(new ToolsListMatchesTheFile(), new RefreshedRequestAfterAnAiOrder(), new SnapshotReadsTheLiveCompanion());
    }

    private static final class ToolsListMatchesTheFile implements Check {
        private CompletableFuture<Check.Outcome> result;
        private String problem;

        @Override
        public String id() {
            return "loop_tools_list_matches_the_file";
        }

        @Override
        public String claim() {
            return "tools/list over HTTP serves the four tools, wait_for_event, give_order, get_status and stop, word "
                    + "for word as ai/loop-tools.json in the repository has them, in the file's order";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            AiLoop loop = LoopChecks.pluginsLoop();
            String file = System.getProperty(TOOL_FILE_PROPERTY);
            if (loop == null) {
                problem = "the plugin's AI loop did not start";
            } else if (file == null) {
                problem = "the repository's tool list file was not given (-D" + TOOL_FILE_PROPERTY + ")";
            } else {
                int port = loop.settings().port();
                result = LoopHttp.inTheBackground(() -> compare(port, Path.of(file)));
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (problem != null) {
                return Outcome.fail(problem);
            }
            return result.isDone() ? result.join() : null;
        }

        /** Both sides parsed separately into Gson's own tree, which compares every word and number exactly. */
        private static Outcome compare(int port, Path file) {
            JsonArray expected = new JsonArray();
            try {
                JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("tools").forEach(entry -> {
                    if (SERVED_TOOLS.contains(entry.getAsJsonObject().get("name").getAsString())) {
                        expected.add(entry);
                    }
                });
            } catch (IOException | RuntimeException unreadable) {
                return Outcome.fail("the repository's file could not be read: " + unreadable);
            }
            LoopHttp.Answer answer = LoopHttp.sendNow(port,
                    LoopHttp.post(port, "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}"));
            if (answer.status() != 200) {
                return Outcome.fail("tools/list answered HTTP " + answer.status() + " " + answer.body());
            }
            JsonElement served = JsonParser.parseString(answer.body()).getAsJsonObject().getAsJsonObject("result").get("tools");
            List<String> names = new ArrayList<>();
            served.getAsJsonArray().forEach(entry -> names.add(entry.getAsJsonObject().get("name").getAsString()));
            return expected.equals(served)
                    ? Outcome.pass("served " + names + ", equal to the file's entries, " + expected.toString().length()
                            + " characters of JSON")
                    : Outcome.fail("served " + served + " / the file's " + expected);
        }
    }

    private static final class RefreshedRequestAfterAnAiOrder implements Check {
        /** Unhurt at 17 food it does not eat (hunger_eats_bread), so the level holds until the snapshot is taken. */
        private static final int FOOD_AFTER_THE_ORDER = 17;
        private final LoopChecks.CheckEnd turn = new LoopChecks.CheckEnd(this);
        private AiLoop loop;
        private LoopChecks.StandInCompanion standIn;
        private String raisedId;
        private Object raisedAt;
        private Object raisedFood;
        private CompletableFuture<LoopHttp.Answer> waitCall;

        @Override
        public String id() {
            return "loop_refreshed_request_after_ai_order";
        }

        @Override
        public String claim() {
            return "A request queued before an order from the AI comes back from wait_for_event with the new version, a "
                    + "snapshot taken at delivery through the main-thread hand-off, and the time it was made unchanged";
        }

        @Override
        public int timeoutTicks() {
            return 1600;
        }

        @Override
        public void start(Arena arena) {
            loop = LoopChecks.pluginsLoop();
            standIn = LoopChecks.StandInCompanion.beside(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return turn.guarded(() -> step(arena, tick));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            turn.end();
            return Outcome.fail("timed out");
        }

        private Outcome step(Arena arena, int tick) {
            if (loop == null) {
                return Outcome.fail("the plugin's AI loop did not start");
            }
            standIn.tick(arena);
            if (!turn.holdsTurn()) {
                if (!turn.takeTurn()) {
                    return null;
                }
                standIn.registerWith(loop, turn);
            }
            if (waitCall == null) {
                if (standIn.companion().body() == null || tick < 10) {
                    return null;
                }
                return raiseThenOrderThenWait();
            }
            return waitCall.isDone() ? judge(waitCall.join()) : null;
        }

        @SuppressWarnings("unchecked")
        private Outcome raiseThenOrderThenWait() {
            Optional<QueueChange> raised = loop.loop().raise(standIn.key(),
                    new EventDetail.Request(PersonText.byOwner("come and look at this")));
            if (raised.isEmpty()) {
                return Outcome.fail("the request was not raised");
            }
            Map<String, Object> made = raised.get().event().toMap();
            raisedId = (String) made.get("event_id");
            raisedAt = made.get("made_at");
            raisedFood = ((Map<String, Object>) ((Map<String, Object>) made.get("snapshot")).get("companion")).get("food");
            standIn.companion().hunger().set(FOOD_AFTER_THE_ORDER, 0.0F);
            loop.loop().aiOrderRaisedVersion(standIn.key());
            int port = loop.settings().port();
            waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event")));
            return null;
        }

        @SuppressWarnings("unchecked")
        private Outcome judge(LoopHttp.Answer answer) {
            if (answer.status() != 200) {
                return Outcome.fail("wait_for_event answered HTTP " + answer.status() + " " + answer.body());
            }
            Map<String, Object> tool = LoopHttp.toolAnswer(answer);
            if (!(tool.get("event") instanceof Map<?, ?> eventMap)) {
                return Outcome.fail("no event: " + tool);
            }
            Map<String, Object> event = (Map<String, Object>) eventMap;
            if (!(event.get("snapshot") instanceof Map<?, ?> snapshot)) {
                return Outcome.fail("the event's snapshot is " + event.get("snapshot"));
            }
            Object food = ((Map<String, Object>) snapshot.get("companion")).get("food");
            List<String> wrong = new ArrayList<>();
            if (!raisedId.equals(event.get("event_id"))) {
                wrong.add("event_id " + event.get("event_id") + ", raised as " + raisedId);
            }
            if (!(event.get("version") instanceof Long version && version == 1L)) {
                wrong.add("version " + event.get("version"));
            }
            if (!raisedAt.equals(event.get("made_at"))) {
                wrong.add("made_at " + event.get("made_at") + ", made at " + raisedAt);
            }
            if (!(food instanceof Long level && level == FOOD_AFTER_THE_ORDER)) {
                wrong.add("snapshot food " + food + ", not the " + FOOD_AFTER_THE_ORDER + " set after the order");
            }
            String found = "event " + raisedId + " made " + raisedAt + " with food " + raisedFood + "; delivered with version "
                    + event.get("version") + ", made_at " + event.get("made_at") + ", food " + food;
            return wrong.isEmpty() ? Outcome.pass(found) : Outcome.fail("wrong: " + wrong + " / " + found);
        }
    }

    /**
     * What the snapshot reads from the companion as it is now (loop contract, section 2), taken through the
     * adapter's own read on the main thread: the item in its body's hand, not the pack's slot; no {@code walking} while it
     * walks to work, {@code following} while it walks after its owner; and no distance to a waiting job once its owner is
     * in another world. The companion is made as {@code /companion fresh} makes one; the bread in its hand and the walk
     * to a spot 10 blocks off are put there directly by the check; its owner moves as the check scripts.
     */
    private static final class SnapshotReadsTheLiveCompanion implements Check {
        private static final int WALK_TO_WORK_AT = 10;
        private static final int TO_WORK_SNAPSHOT_AT = 25;
        private static final int OWNER_WALKS_OFF_AT = 30;
        private static final int FOLLOWING_SNAPSHOT_AT = 45;
        private static final int OTHER_WORLD_AT = 50;
        private static final int OTHER_WORLD_SNAPSHOT_AT = 52;
        private static final int OWNER_BACK_AT = 55;
        private static final int DEAD_SNAPSHOT_AT = 57;
        private final List<String> wrong = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private LoopChecks.StandInCompanion standIn;
        private Location workSpot;

        @Override
        public String id() {
            return "loop_snapshot_reads_the_live_companion";
        }

        @Override
        public String claim() {
            return "The snapshot's held is the item in the companion's hand, it has no walking while the companion walks to "
                    + "work and following while it walks after its owner, a waiting job has no distance once its owner is in "
                    + "another world, and while dead its hunger reads as with no body and its owner has no distance";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            standIn = LoopChecks.StandInCompanion.beside(arena);
            workSpot = arena.at(10, 0, 0.0F);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            try {
                standIn.tick(arena);
                return step(arena, tick);
            } catch (RuntimeException | Error thrown) {
                standIn.companion().remove();
                throw thrown;
            }
        }

        private Outcome step(Arena arena, int tick) {
            DemoCompanion companion = standIn.companion();
            if (tick == WALK_TO_WORK_AT) {
                if (companion.body() == null) {
                    return end(Outcome.fail("no body by tick " + tick));
                }
                companion.start(new WalkToTheSpot(workSpot));
                companion.body().getEquipment().setItemInMainHand(new ItemStack(Material.BREAD));
            } else if (tick == TO_WORK_SNAPSHOT_AT) {
                Map<String, Object> read = companionPart();
                seen.add("to work: walking " + read.get("walking") + ", held " + read.get("held"));
                expect(companion.steering().isWalking(), "it was not walking to the spot, so this proves nothing");
                expect(!read.containsKey("walking"), "walking " + read.get("walking") + " while it walked to work");
                expect("bread".equals(read.get("held")), "held " + read.get("held") + " with bread in its hand");
                companion.order(Stance.Order.FOLLOW);
            } else if (tick == OWNER_WALKS_OFF_AT) {
                standIn.owner().moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX - 12, 0, Arena.FACING_PLUS_X));
            } else if (tick == FOLLOWING_SNAPSHOT_AT) {
                Map<String, Object> read = companionPart();
                seen.add("after its owner: walking " + read.get("walking") + ", waiting " + read.get("waiting_jobs"));
                expect("following".equals(read.get("walking")), "walking " + read.get("walking") + " while it followed");
                expect(firstWaitingJob(read).get("blocks_from_owner") instanceof Number,
                        "no distance to the waiting job with its owner in the same world: " + read.get("waiting_jobs"));
            } else if (tick == OTHER_WORLD_AT) {
                World other = Bukkit.getWorlds().stream().filter(world -> world != arena.world).findFirst().orElse(null);
                if (other == null) {
                    return end(Outcome.fail("the server has no second world to move the owner to"));
                }
                standIn.owner().moveTo(new Location(other, 0.5, 100.0, 0.5));
            } else if (tick == OTHER_WORLD_SNAPSHOT_AT) {
                Map<String, Object> read = companionPart();
                seen.add("owner in another world: waiting " + read.get("waiting_jobs"));
                expect(!firstWaitingJob(read).containsKey("blocks_from_owner"),
                        "a distance to the waiting job with its owner in another world: " + read.get("waiting_jobs"));
            } else if (tick == OWNER_BACK_AT) {
                standIn.owner().moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            } else if (tick == DEAD_SNAPSHOT_AT) {
                return deadSnapshot();
            }
            return null;
        }

        /**
         * Killed, in its 5-second return: no body ticks, so its hunger reads as with no body at all (steady at this food
         * level), and there is no distance from a body that is not standing anywhere (contract, section 2: {@code at} only
         * while alive). The check kills it directly, with its owner back in its world.
         */
        @SuppressWarnings("unchecked")
        private Outcome deadSnapshot() {
            standIn.companion().body().setHealth(0.0);
            Snapshot snapshot = CompanionSnapshot.of(standIn.companion(), standIn.owner());
            Map<String, Object> read = (Map<String, Object>) snapshot.toMap().get("companion");
            Map<String, Object> owner = (Map<String, Object>) snapshot.toMap().get("owner");
            seen.add("dead: state " + read.get("state") + ", hunger_state " + read.get("hunger_state") + ", owner "
                    + owner.keySet());
            expect("dead".equals(read.get("state")), "state " + read.get("state") + " after it was killed");
            expect("steady".equals(read.get("hunger_state")), "hunger_state " + read.get("hunger_state") + " while dead");
            expect(!owner.containsKey("blocks_away"), "owner.blocks_away " + owner.get("blocks_away") + " while dead");
            return end(wrong.isEmpty() ? Outcome.pass(String.join("; ", seen))
                    : Outcome.fail("wrong: " + wrong + " / " + String.join("; ", seen)));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return end(Outcome.fail("timed out; seen " + seen));
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> companionPart() {
            return (Map<String, Object>) CompanionSnapshot.of(standIn.companion(), standIn.owner()).toMap().get("companion");
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> firstWaitingJob(Map<String, Object> companion) {
            List<Object> waiting = (List<Object>) companion.get("waiting_jobs");
            return waiting.isEmpty() ? Map.of() : (Map<String, Object>) waiting.getFirst();
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        private Outcome end(Outcome outcome) {
            standIn.companion().remove();
            return outcome;
        }
    }

    /** An errand that walks to one spot and stays there, as the walk to a table, a furnace or a tree does. */
    private record WalkToTheSpot(Location spot) implements Errand {
        @Override
        public String name() {
            return "walk to the spot";
        }

        /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            worker.steering().closeIn(spot, 1.0);
            return true;
        }
    }
}
