package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.server.ServerExceptionEvent;
import com.destroystokyo.paper.exception.ServerSchedulerException;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.TimeAway;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.PersonText;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * An order to a companion who is away, their body gone with an unloaded area, and beside it the true case of a companion
 * who has not arrived yet. The Epic 0 design, decision 37, and the loop contract, section 3, the row
 * {@code refused_unloaded} (the owner, 2026-12-08): such an order is refused; a typed word tells the owner's own line
 * {@code tooFarAway}, "Ranger is too far away", at once and each time it is typed, and changes nothing; the AI's order is
 * answered {@code refused_unloaded} and the owner is told nothing. "Away" is asked before "not arrived", and the tick in
 * which the body has gone but the companion's own tick has not yet seen it counts as away.
 *
 * <p>How each set-up came to be: each check starts a loop of its own, as the checks of the AI's orders do ({@link AiOrderChecks}),
 * and a stand-in player joins its demo, which makes the companion. For the away scenes the companion is brought onto a
 * floor held loaded by the check's own chunk ticket ({@link HeldArea}, conjured by command, put back to what was there when the check ends, on a finish, a timeout and a throw, by {@code CheckEnd})
 * by a typed {@code come}, and set to hold there by a typed {@code hold}; their owner goes back to the arena and the check
 * lets the ticket go, so the area unloads by the scene, never by chance. Orders are typed through the command a player
 * types; the AI's orders go over HTTP; the requests the AI answers are put on the queue through the core, directly, as the
 * check for a companion not arrived does. Nothing a player built is touched.
 */
final class AwayOrderChecks {
    /** The owner's part {@code tooFarAway} (the loop contract, W3), filled with the companion's name, written out. */
    private static final String TOO_FAR_AWAY = "Ranger is too far away";
    /** The typed command's line for a companion who has not arrived yet, written out. */
    private static final String WAITING = "Ranger is waiting: there is no ground under you they can stand on.";
    /** The tick on which the check lets its floor's ticket go. */
    private static final int LET_GO_AT = 10;
    /**
     * Clock time for the scene to reach the state a check waits for. In ticks that is at most about 400; 120 seconds
     * leaves room for a server slowed to a few ticks a second by every check running at once.
     */
    private static final long SCENE_LIMIT_SECONDS = 120;
    /** Ticks after the line told once after 10 seconds away is due, to see that it came once and nothing more. */
    private static final int WATCH_PAST_THE_TEN_SECONDS = 20;

    private AwayOrderChecks() {
    }

    /** The lines the owner heard for words typed in one main-thread task, and the check's last tick before that task. */
    private record Typed(int afterTick, List<String> heard) {
    }

    static List<Check> all() {
        return List.of(
                new TypedOrderWhileAway(),
                new AiOrderWhileAway(),
                new OrderInTheTickTheBodyWent(),
                new TypedOrderBeforeArrival(),
                new AskWhileAway(),
                new RequestScreenWhileAway(),
                new HandOverWhileAway(),
                new SmeltLineWhileAway());
    }

    /**
     * The scene of the away checks. The demo ticks the companion each tick, as the demo does, until the check stops it:
     * a check that must not see the companion's own tick run stops it on the tick the floor is let go, or on the tick that
     * tick has found the body gone.
     */
    private abstract static class AwayCheck extends AiOrderChecks.AiPlayCheck {
        /** The lines the owner was told during the companion's own ticks from the floor's let-go on, each as "tick N: line". */
        final List<String> toldOnItsTicks = Collections.synchronizedList(new ArrayList<>());
        AiOrderChecks.TypedScene owner;
        private HeldArea area;
        volatile int lastTick = -1;
        /** The first tick on which the companion still refers to a body that is no longer valid; -1 until then. */
        volatile int bodyNotValidAt = -1;
        /** The tick on which the companion's own tick found their body gone with their area; -1 until then. */
        volatile int wentAt = -1;
        /** The companion's own ticks run since the one that found their body gone; written on the main thread. */
        volatile int ticksSinceWent;
        /** The tick on which the line told once after 10 seconds away is due: their 200th own tick after wentAt; -1 until then. */
        volatile int dueAt = -1;
        private volatile boolean ticking = true;

        /** Called in the tick the area is let go, just before it goes: the body is still there. Nothing by default. */
        void beforeTheAreaGoes() {
        }

        /** True to stop the companion's ticks on the tick their area is let go, so that their own tick never sees the body go. */
        abstract boolean freezesAsItsAreaGoes();

        /** True to stop the companion's ticks once their own tick has found their body gone. */
        abstract boolean freezesOnceItSawItsBodyGo();

        @Override
        void setUp(Arena arena) {
            area = HeldArea.besideArena(arena);
            ending.onEnd(area::putBack);
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME);
            owner.player.moveTo(area.place());
            owner.type("come");
            owner.type("hold");
            owner.player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Mannequin body = owner.companion().body();
            expect(body != null && body.getLocation().distance(area.place()) < 3.0,
                    "come did not bring the companion onto the held floor: body at "
                            + (body == null ? "nothing" : body.getLocation()));
        }

        @Override
        void everyTick(int tick) {
            lastTick = tick;
            DemoCompanion companion = owner.companion();
            if (tick == LET_GO_AT) {
                ticking = !freezesAsItsAreaGoes();
                beforeTheAreaGoes();
                area.letGo();
            }
            if (ticking) {
                int heard = owner.player.heard().size();
                own.demo.tick();
                if (wentAt >= 0 && dueAt < 0 && ++ticksSinceWent == TimeAway.TOO_FAR_AWAY_TICKS) {
                    dueAt = tick;
                }
                if (tick >= LET_GO_AT) {
                    owner.heardSince(heard).forEach(line -> toldOnItsTicks.add("tick " + tick + ": " + line));
                }
            }
            if (companion == null || tick < LET_GO_AT) {
                return;
            }
            Mannequin body = companion.body();
            if (bodyNotValidAt < 0 && body != null && !body.isValid()) {
                bodyNotValidAt = tick;
            }
            if (wentAt < 0 && body == null && companion.waitsUnloaded()) {
                wentAt = tick;
                ticking = !freezesOnceItSawItsBodyGo();
            }
        }

        /**
         * Once their own tick has found the body gone, the request screen is closed, once (issue 115): the closing is
         * the demo's own, at the end of that tick, so no pick or click is left to answer.
         */
        void expectScreenClosedOnce(String when) throws Exception {
            expectEqual(1, onMain(owner.player::screensClosed), "screens closed " + when);
            seen.add(when + ": the request screen closed once");
        }

        /** The demo ticks the companion again, from the next tick, until their own tick has found their body gone. */
        void tickAgain() {
            ticking = true;
        }

        void untilItsOwnTickSawTheBodyGo() throws InterruptedException {
            until(() -> wentAt >= 0, SCENE_LIMIT_SECONDS, "their own tick never found their body gone with their area");
            seen.add("their own tick found their body gone at tick " + wentAt);
        }

        /** A request put on the queue through the core, directly; returns the version it was made with. */
        long requestQueued(String words) throws Exception {
            return onMain(() -> {
                own.loop().loop().raise(owner.key(), new EventDetail.Request(PersonText.byOwner(words)));
                return own.loop().loop().queued(owner.key()).getLast().version();
            });
        }

        int queued() throws Exception {
            return onMain(() -> own.loop().loop().queued(owner.key()).size());
        }

        /** The words typed one after another in one tick, and the lines the owner heard for them. */
        List<String> typed(List<List<String>> words) throws Exception {
            return typedAfterTick(words).heard();
        }

        /**
         * As {@link #typed}, with the check's last tick read in the same main-thread task that types the words and gathers
         * the lines: the words were typed after that tick and before the next.
         */
        Typed typedAfterTick(List<List<String>> words) throws Exception {
            return onMain(() -> {
                int from = owner.player.heard().size();
                words.forEach(each -> owner.type(each.toArray(String[]::new)));
                return new Typed(lastTick, owner.heardSince(from));
            });
        }

        /** The companion's state in an event's snapshot. */
        @SuppressWarnings("unchecked")
        static Object stateIn(Map<String, Object> event) {
            Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
            Map<String, Object> companion = snapshot == null ? null : (Map<String, Object>) snapshot.get("companion");
            return companion == null ? null : companion.get("state");
        }

        /**
         * The AI's order for a request put on the queue now: its answer must be {@code outcome} with the version the request
         * was made with, and the owner told nothing; the snapshot the AI read with the request must say {@code state}.
         */
        void aiOrderRefused(String word, String outcome, String state, Object... arguments) throws Exception {
            long version = requestQueued("fetch wood");
            Map<String, Object> event = nextEvent();
            expectEqual(state, stateIn(event), "the companion's state in the snapshot for " + word);
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) event.get("event_id"), word, arguments);
            expectEqual(answer(outcome, List.of(), List.of(), version), answer, "the AI's " + word + " " + List.of(arguments));
            expectEqual(List.of(), heardSince(owner, from), "lines told for the AI's " + word);
            seen.add("the AI's " + word + " " + List.of(arguments) + ": " + answer.get("outcome") + " at version "
                    + answer.get("version") + ", snapshot " + stateIn(event));
        }

        /** The order and the work as they were when the floor was let go: hold, nothing in hand, nothing waiting. */
        void expectNothingChanged(String after) throws Exception {
            DemoCompanion companion = onMain(() -> owner.companion());
            expectEqual(Stance.Order.HOLD, onMain(() -> companion.order()), "the order after " + after);
            expect(!onMain(() -> companion.workload().hasErrand()), "an errand in hand after " + after);
            expectEqual(0, onMain(() -> companion.workload().waitingJobs()), "jobs waiting after " + after);
        }
    }

    /**
     * The typed word (the Epic 0 design, decision 37): once the companion's own tick has found their body gone,
     * a typed {@code follow}, {@code gather wood}, {@code resume}, {@code backlog} and {@code follow} again each tell
     * "Ranger is too far away" at once and nothing else, change nothing and keep a waiting request. The line told once
     * after 10 seconds away still comes, once, on the 200th of their ticks after they found their body gone (the loop contract,
     * W3): the typed answers neither count as it nor stop it. After it, a typed {@code follow} is still answered so.
     */
    private static final class TypedOrderWhileAway extends AwayCheck {
        @Override
        public String id() {
            return "loop_typed_order_to_a_companion_away_tells_too_far_away";
        }

        @Override
        public String claim() {
            return "Their body gone with their area, each typed order to the companion tells their owner \"Ranger is too far away\" at "
                    + "once and nothing else, changes nothing and keeps a waiting request, and the line told once after 10 "
                    + "seconds away still comes, once";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return false;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            // Held from the tick its own tick found the body gone until the words are typed and checked, then let run, so
            // the words are typed before the line due on their 200th own tick however long the thread took.
            return true;
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            untilItsOwnTickSawTheBodyGo();
            requestQueued("fetch wood");
            Typed fiveWords = typedAfterTick(List.of(List.of("follow"), List.of("gather", "wood"), List.of("resume"),
                    List.of("backlog"), List.of("follow")));
            List<String> heard = fiveWords.heard();
            int typedAt = fiveWords.afterTick();
            int ownTicksRun = onMain(() -> ticksSinceWent);
            expect(ownTicksRun < TimeAway.TOO_FAR_AWAY_TICKS, "the five words were typed after " + ownTicksRun
                    + " of their own ticks, not before the line told once after 10 seconds away was due on the "
                    + TimeAway.TOO_FAR_AWAY_TICKS + "th, so they prove nothing about it");
            expectEqual(Collections.nCopies(5, TOO_FAR_AWAY), heard, "lines for follow, gather wood, resume, backlog, follow");
            expectNothingChanged("the typed words");
            expectEqual(1, queued(), "requests queued after the typed words");
            seen.add("typed after tick " + typedAt + ", " + ownTicksRun + " of their own ticks after the body went, heard " + heard);
            onMain(() -> {
                tickAgain();
                return null;
            });
            until(() -> dueAt >= 0 && lastTick >= dueAt + WATCH_PAST_THE_TEN_SECONDS, SCENE_LIMIT_SECONDS,
                    "the scene did not reach their " + TimeAway.TOO_FAR_AWAY_TICKS + "th own tick and "
                            + WATCH_PAST_THE_TEN_SECONDS + " more");
            int due = dueAt;
            List<String> told = onMain(() -> List.copyOf(toldOnItsTicks));
            expectEqual(List.of("tick " + due + ": " + TOO_FAR_AWAY), told, "lines told on their own ticks after the body went");
            List<String> after = typed(List.of(List.of("follow")));
            expectEqual(List.of(TOO_FAR_AWAY), after, "lines for a follow typed after the 10 seconds");
            expectNothingChanged("the follow typed after the 10 seconds");
            expectEqual(1, queued(), "requests queued after the follow typed after the 10 seconds");
            seen.add("told on their own ticks: " + told + "; follow typed after them: " + after);
        }
    }

    /**
     * The AI's order (decision 37; the loop contract, section 3, the row {@code refused_unloaded}): once the
     * companion's own tick has found their body gone, the AI's {@code follow} and {@code NO_CHANGE} are answered
     * {@code refused_unloaded} with the version unchanged and the owner told nothing, the snapshot saying {@code unloaded};
     * a {@code gather} with a bad argument is still {@code refused_bad_argument}, the check before. "Away" is asked before
     * "not arrived": the companion has no body now, as one not yet arrived has none. The companion is not ticked after they
     * found their body gone, so the state holds while the AI plays.
     */
    private static final class AiOrderWhileAway extends AwayCheck {
        @Override
        public String id() {
            return "loop_ai_order_to_a_companion_away_is_refused_unloaded";
        }

        @Override
        public String claim() {
            return "Their body gone with their area, the AI's give_order follow and NO_CHANGE are refused_unloaded, raise no version "
                    + "and tell the owner nothing, with the snapshot saying unloaded; a bad argument is still refused_bad_argument";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return false;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            untilItsOwnTickSawTheBodyGo();
            aiOrderRefused("follow", "refused_unloaded", "unloaded");
            aiOrderRefused("NO_CHANGE", "refused_unloaded", "unloaded");
            aiOrderRefused("gather", "refused_bad_argument", "unloaded", "kind", "stone");
            expectNothingChanged("the AI's orders");
            expect(onMain(() -> owner.companion().body() == null && owner.companion().waitsUnloaded()),
                    "the companion was not still away with no body at the end, so this proves nothing");
        }
    }

    /**
     * The one tick in which the body has gone but the companion's own tick has not yet seen it counts as away (decision
     * 37; the loop contract, section 3, the row {@code refused_unloaded}). It is staged by not ticking the companion from
     * the tick the floor is let go: the game takes the body out of its lookup when the chunk drops below full, so the
     * companion still refers to a body that is no longer valid, and stays so until their next tick, which never comes. In
     * play the same state lasts from the game's chunk step to the companion's next tick. A typed {@code follow} tells
     * "Ranger is too far away" and changes nothing; the AI's {@code follow} is {@code refused_unloaded}; the snapshot says
     * {@code unloaded}; a waiting request is kept.
     */
    private static final class OrderInTheTickTheBodyWent extends AwayCheck {
        @Override
        public String id() {
            return "loop_order_in_the_tick_its_body_went_is_refused_unloaded";
        }

        @Override
        public String claim() {
            return "Their body gone with their area before their own tick has seen it go, a typed follow tells \"Ranger is too far "
                    + "away\" and changes nothing, and the AI's give_order follow is refused_unloaded and tells nothing";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return true;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            until(() -> bodyNotValidAt >= 0, SCENE_LIMIT_SECONDS, "their body never stopped being valid after their area was let go");
            seen.add("their body was no longer valid at tick " + bodyNotValidAt + ", their own tick not run since tick " + (LET_GO_AT - 1));
            long version = requestQueued("fetch wood");
            List<String> heard = typed(List.of(List.of("follow")));
            expectEqual(List.of(TOO_FAR_AWAY), heard, "lines for a follow typed in the tick their body went");
            expectNothingChanged("the typed follow");
            expectEqual(1, queued(), "requests queued after the typed follow");
            if (queued() == 0) {
                // A typed follow taken on dropped it: another, so that the AI's order is still answered and shown.
                requestQueued("fetch wood");
            }
            Map<String, Object> kept = nextEvent();
            expectEqual(version, kept.get("version"), "the kept request's version");
            expectEqual("unloaded", stateIn(kept), "the companion's state in the kept request's snapshot");
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) kept.get("event_id"), "follow");
            expectEqual(answer("refused_unloaded", List.of(), List.of(), version), answer, "the AI's follow");
            expectEqual(List.of(), heardSince(owner, from), "lines told for the AI's follow");
            expectNothingChanged("the AI's follow");
            expect(onMain(() -> owner.companion().body() != null && !owner.companion().body().isValid()
                            && wentAt < 0), "the companion's own tick saw the body go, so this proves nothing");
            seen.add("typed follow heard " + heard + "; the AI's follow: " + answer.get("outcome") + " at version "
                    + answer.get("version") + ", snapshot " + stateIn(kept));
        }
    }

    /**
     * The true case of "not arrived", pinned before and after the order for a companion away came: their owner stands
     * 30 blocks up over a pit of lava beyond the arena's edge, conjured by command and cleared at the end, with no
     * ground beside them, under them or within 16 blocks (as the arrival checks have it), so they have had no body yet
     * when their owner joins (the Epic 0 design, decision 38). Each typed {@code follow}, {@code hold}, {@code gather
     * wood} and {@code resume} tells the waiting line, changes nothing and keeps a waiting request; the AI's {@code
     * follow} is {@code refused_not_arrived} and tells nothing; the snapshot says {@code arriving}. The companion is
     * not ticked.
     */
    private static final class TypedOrderBeforeArrival extends AiOrderChecks.AiPlayCheck {
        private AiOrderChecks.TypedScene owner;

        @Override
        public String id() {
            return "loop_typed_order_to_a_companion_not_arrived_tells_the_wait";
        }

        @Override
        public String claim() {
            return "To a companion that has not arrived, each typed order tells the waiting line and changes nothing, a waiting "
                    + "request is kept, the AI's give_order follow is refused_not_arrived and tells nothing, and the snapshot says"
                    + " arriving";
        }

        @Override
        void setUp(Arena arena) {
            List<Block> pit = ArrivalChecks.WaitsForGround.lavaPit(arena);
            ending.onEnd(() -> pit.forEach(block -> block.setType(Material.AIR)));
            Location inTheAir = ArrivalChecks.WaitsForGround.highOverThePit(arena);
            StandInPlayer player = new StandInPlayer(inTheAir, StandInPlayer.NAME);
            player.sleptIn(inTheAir, inTheAir);
            own.demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            owner = new AiOrderChecks.TypedScene(own.demo, player);
        }

        @Override
        void play() throws Exception {
            expect(onMain(() -> owner.companion().body() == null && !owner.companion().waitsUnloaded()),
                    "the companion has a body or is away, so this proves nothing");
            call("wait_for_event", Map.of());
            long version = onMain(() -> {
                own.loop().loop().raise(owner.key(), new EventDetail.Request(PersonText.byOwner("fetch wood")));
                return own.loop().loop().queued(owner.key()).getLast().version();
            });
            List<String> heard = onMain(() -> {
                int from = owner.player.heard().size();
                for (String[] words : List.of(new String[] {"follow"}, new String[] {"hold"}, new String[] {"gather", "wood"},
                        new String[] {"resume"})) {
                    owner.type(words);
                }
                return owner.heardSince(from);
            });
            expectEqual(Collections.nCopies(4, WAITING), heard, "lines for follow, hold, gather wood, resume");
            expectEqual(Stance.Order.FOLLOW, onMain(() -> owner.companion().order()),
                    "the order after the typed words");
            expect(!onMain(() -> owner.companion().workload().hasErrand()), "an errand in hand after the typed words");
            expectEqual(1, onMain(() -> own.loop().loop().queued(owner.key()).size()), "requests queued after the typed words");
            Map<String, Object> kept = nextEvent();
            expectEqual(version, kept.get("version"), "the kept request's version");
            expectEqual("arriving", AwayCheck.stateIn(kept), "the companion's state in the snapshot");
            int from = heardCount(owner);
            Map<String, Object> answer = order((String) kept.get("event_id"), "follow");
            expectEqual(answer("refused_not_arrived", List.of(), List.of(), version), answer, "the AI's follow");
            expectEqual(List.of(), heardSince(owner, from), "lines told for the AI's follow");
            seen.add("typed follow, hold, gather wood, resume heard " + heard + "; the AI's follow: "
                    + answer.get("outcome") + " at version " + answer.get("version") + ", snapshot " + AwayCheck.stateIn(kept));
        }
    }

    /**
     * {@code /companion ask} while the companion is away follows the owner's choice for the other typed words (the Epic 0
     * design, decision 37; Proposed for ask): with words, "Ranger is too far away" and no request raised; with no words,
     * the usage line first, as before. Both in the tick in which the body has gone but the companion's own tick has not
     * yet seen it, staged by not ticking the companion from the tick the floor is let go, and then, the companion ticked
     * again, once their own tick has found the body gone. An AI is attached by a wait call first, so a request taken
     * would be raised.
     */
    private static final class AskWhileAway extends AwayCheck {
        private static final String USAGE = "/companion ask <words>";

        @Override
        public String id() {
            return "loop_ask_to_a_companion_away_tells_too_far_away";
        }

        @Override
        public String claim() {
            return "Their body gone with their area, before and after their own tick has seen it go, /companion ask with words "
                    + "tells \"Ranger is too far away\" and raises no request, and with no words still gets the usage line";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return true;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            until(() -> bodyNotValidAt >= 0, SCENE_LIMIT_SECONDS, "their body never stopped being valid after their area was let go");
            asked("in the tick their body went");
            expect(onMain(() -> owner.companion().body() != null) && wentAt < 0,
                    "the companion's own tick saw the body go before the first asks, so they prove nothing");
            tickAgain();
            untilItsOwnTickSawTheBodyGo();
            asked("once their own tick saw the body go");
        }

        private void asked(String when) throws Exception {
            List<String> withWords = typed(List.of(List.of("ask", "come", "here")));
            expectEqual(List.of(TOO_FAR_AWAY), withWords, "lines for ask come here " + when);
            expectEqual(0, queued(), "requests queued after ask come here " + when);
            List<String> noWords = typed(List.of(List.of("ask")));
            expectEqual(List.of(USAGE), noWords, "lines for ask with no words " + when);
            seen.add(when + ": ask come here heard " + withWords + ", ask heard " + noWords);
        }
    }

    /**
     * The request screen open when the body goes: a line picked on it is the typed word it stands for (the loop contract,
     * section 6), so while the companion is away it tells "Ranger is too far away" and is not taken on (the Epic 0 design,
     * decision 37). The screen is opened by a typed {@code /companion trade} while the companion stands on the held floor;
     * 2 oak logs are put in the pack directly, so that a craft from the pack alone is on it. The line is picked by handing
     * the demo's own listener the event the game raises when a player picks one, with a stand-in for the screen
     * ({@link AiOrderChecks#screenOf}): first in the tick in which the body has gone but the companion's own tick has not
     * yet seen it, then, the companion ticked again, once their own tick has found the body gone. A request queued
     * before is kept.
     */
    private static final class RequestScreenWhileAway extends AwayCheck {
        private int craftLine = -1;

        @Override
        public String id() {
            return "loop_request_screen_line_to_a_companion_away_tells_too_far_away";
        }

        @Override
        public String claim() {
            return "The request screen open when their body goes with their area, a craft picked on it before their "
                    + "own tick has seen the body go tells \"Ranger is too far away\", starts no errand and keeps a "
                    + "waiting request; once their own tick has seen it go the screen is closed, once, and a pick says "
                    + "and starts nothing";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return true;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void setUp(Arena arena) {
            super.setUp(arena);
            DemoCompanion companion = owner.companion();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            owner.player.moveTo(owner.companion().body().getLocation());
            owner.type("trade");
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size() && craftLine < 0; line++) {
                if (!offers.get(line).needsOwnersItems() && !offers.get(line).smelted()) {
                    craftLine = line;
                }
            }
            expect(craftLine >= 0, "no craft from the pack alone was on the screen");
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            requestQueued("fetch wood");
            until(() -> bodyNotValidAt >= 0, SCENE_LIMIT_SECONDS, "their body never stopped being valid after their area was let go");
            picked("in the tick their body went", List.of(TOO_FAR_AWAY));
            expect(onMain(() -> owner.companion().body() != null) && wentAt < 0,
                    "the companion's own tick saw the body go before the first pick, so it proves nothing");
            tickAgain();
            untilItsOwnTickSawTheBodyGo();
            expectScreenClosedOnce("once their own tick saw the body go");
            picked("once their own tick saw the body go", List.of());
        }

        private void picked(String when, List<String> told) throws Exception {
            List<String> heard = onMain(() -> {
                int from = owner.player.heard().size();
                own.demo.requests().onLineChosen(new TradeSelectEvent(AiOrderChecks.screenOf(owner.player), craftLine));
                return owner.heardSince(from);
            });
            expectEqual(told, heard, "lines for the craft picked " + when);
            expectNothingChanged("the craft picked " + when);
            expectEqual(1, queued(), "requests queued after the craft picked " + when);
            seen.add(when + ": line " + craftLine + " picked, heard " + heard);
        }
    }

    /**
     * The hand-over on the request screen's result slot, the screen open when the body goes: the order it makes is the
     * typed word it stands for, so while the companion is away it tells "Ranger is too far away", nothing is asked and
     * nothing is taken from the owner (the Epic 0 design, decision 37). 2 oak logs are put in the pack directly and the
     * stand-in carries 1 coal and 1 stick, put in its inventory directly, so that the torch line, which needs the
     * owner's items, is on the screen a typed {@code /companion trade} opens while the companion stands on the held floor.
     * The click is handed to the demo's own listener as the event the game raises for a click on the result slot, with
     * a stand-in for the trade screen whose two price slots hold the coal and the stick: first in the tick in which the
     * body has gone but the companion's own tick has not yet seen it, then once their own tick has found it gone.
     */
    private static final class HandOverWhileAway extends AwayCheck {
        private static final int RESULT_SLOT = 2;
        private Inventory priceSlots;

        @Override
        public String id() {
            return "loop_request_screen_hand_over_to_a_companion_away_tells_too_far_away";
        }

        @Override
        public String claim() {
            return "The request screen open when their body goes with their area, a click on the result of a line that needs the "
                    + "owner's items before their own tick has seen the body go tells \"Ranger is too far away\", "
                    + "takes nothing from the price slots, starts no errand and keeps a waiting request; once their "
                    + "own tick has "
                    + "seen it go the screen is closed, once, and a click says and takes nothing";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            return true;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void setUp(Arena arena) {
            super.setUp(arena);
            PackStore.of(owner.companion().pack()).add(Material.OAK_LOG, 2);
            owner.player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            owner.player.moveTo(owner.companion().body().getLocation());
            owner.type("trade");
            priceSlots = Bukkit.createInventory(null, 9);
            priceSlots.setItem(0, new ItemStack(Material.COAL, 1));
            priceSlots.setItem(1, new ItemStack(Material.STICK, 1));
        }

        @Override
        void play() throws Exception {
            call("wait_for_event", Map.of());
            requestQueued("fetch wood");
            until(() -> bodyNotValidAt >= 0, SCENE_LIMIT_SECONDS, "their body never stopped being valid after their area was let go");
            clicked("in the tick their body went", List.of(TOO_FAR_AWAY));
            expect(onMain(() -> owner.companion().body() != null) && wentAt < 0,
                    "the companion's own tick saw the body go before the first click, so it proves nothing");
            tickAgain();
            untilItsOwnTickSawTheBodyGo();
            expectScreenClosedOnce("once their own tick saw the body go");
            clicked("once their own tick saw the body go", List.of());
        }

        private void clicked(String when, List<String> told) throws Exception {
            String packBefore = onMain(() -> CompanionPack.stockOf(owner.companion().pack().storage()).toString());
            List<String> heard = onMain(() -> {
                int from = owner.player.heard().size();
                InventoryClickEvent click = new InventoryClickEvent(AiOrderChecks.screenWith(owner.player, priceSlots,
                        new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT, RESULT_SLOT,
                        ClickType.LEFT, InventoryAction.PICKUP_ALL);
                own.demo.requests().onResultClicked(click);
                expect(click.isCancelled() == !told.isEmpty(), "the click on the result " + when + " was cancelled: "
                        + click.isCancelled());
                return owner.heardSince(from);
            });
            expectEqual(told, heard, "lines for the hand-over " + when);
            expectEqual("1 coal, 1 stick", onMain(() -> CompanionPack.stockOf(priceSlots.getContents()).toString()),
                    "the price slots after the hand-over " + when);
            expectEqual(packBefore, onMain(() -> CompanionPack.stockOf(owner.companion().pack().storage()).toString()),
                    "the pack after the hand-over " + when);
            expectNothingChanged("the hand-over " + when);
            expectEqual(1, queued(), "requests queued after the hand-over " + when);
            seen.add(when + ": the torch's result clicked, heard " + heard);
        }
    }

    /**
     * A smelt line picked on the request screen once the companion's own tick has found their body gone with their area,
     * the screen opened while they stood on the held floor: "Ranger is too far away", no errand, and nothing thrown on
     * the ticks after. Taken on, a smelt line closes the screen on the next tick and opens the furnace's screen beside
     * the companion, who then has no body to stand beside. The pack holds 2 oak logs, put there directly, so that
     * charcoal from the pack alone is on the screen a typed {@code /companion trade} opens; the line is picked by handing
     * the demo's own listener the event the game raises when a player picks one. The companion is not ticked after
     * their own tick found the body gone.
     *
     * @platform.paper scheduler-exception: A task the plugin hands to the next tick that throws is caught by the
     *     scheduler, which logs it and raises ServerExceptionEvent with a ServerSchedulerException; the check listens for
     *     that event. Read with javap in CraftScheduler; Tested headless.
     * @platform.neoforge scheduler-exception: Work handed to the next tick goes through the server's own task queue,
     *     where BlockableEventLoop#doRunTask catches and logs a throw ("Error executing task on ...") and raises no event;
     *     a check would have to catch it in the task itself. Read in the 26.1.2 source. Not built.
     */
    private static final class SmeltLineWhileAway extends AwayCheck implements Listener {
        private static final int WATCH_TICKS = 5;
        private static final int FURNACE_BESIDE = 2;
        private final List<String> thrown = Collections.synchronizedList(new ArrayList<>());
        private int smeltLine = -1;
        private TradeSelectEvent pick;
        private volatile int pickedAt = -1;
        private volatile boolean picked;
        private volatile boolean bodyMissingAtTheTask;

        @Override
        public String id() {
            return "loop_request_screen_smelt_line_to_a_companion_away_throws_nothing";
        }

        @Override
        public String claim() {
            return "A smelt line picked on the request screen in the tick their area is let go, so that the next-tick "
                    + "task of the pick meets a body that is not there (HAL-DEF-4), is taken on, closes the screen "
                    + "once and throws nothing on the ticks after";
        }

        @Override
        boolean freezesAsItsAreaGoes() {
            // As the other away checks: no tick of the demo follows in this call to make the body anew at once.
            return true;
        }

        @Override
        boolean freezesOnceItSawItsBodyGo() {
            return true;
        }

        @Override
        void setUp(Arena arena) {
            super.setUp(arena);
            Bukkit.getPluginManager().registerEvents(this, JavaPlugin.getPlugin(SpikePlugin.class));
            ending.onEnd(() -> HandlerList.unregisterAll(this));
            DemoCompanion companion = owner.companion();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            // A furnace in reach, so that the smelt is taken on and its next-tick task has a furnace screen to open.
            Block furnace = companion.body().getLocation().getBlock().getRelative(FURNACE_BESIDE, 0, 0);
            furnace.setType(Material.FURNACE);
            ending.onEnd(() -> furnace.setType(Material.AIR));
            owner.player.moveTo(owner.companion().body().getLocation());
            owner.type("trade");
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.player.asPlayer().getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size() && smeltLine < 0; line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted()) {
                    smeltLine = line;
                }
            }
            expect(smeltLine >= 0, "no smelt from the pack alone was on the screen");
        }

        /** A task of the plugin's own that threw on a later tick, with the request screens in its trace. */
        @EventHandler
        public void onTaskThrew(ServerExceptionEvent event) {
            if (event.getException() instanceof ServerSchedulerException failed && failed.getCause() != null
                    && java.util.Arrays.stream(failed.getCause().getStackTrace())
                            .anyMatch(frame -> frame.getClassName().endsWith("RequestScreens"))) {
                thrown.add(failed.getCause().toString());
            }
        }

        /**
         * The pick is taken on while the body stands, and in the same call the body is removed: the pick's task, which
         * waits for the next tick, meets a companion with no body (HAL-DEF-4). Both are asserted, so that the check
         * cannot pass without having staged that.
         */
        @Override
        void beforeTheAreaGoes() {
            DemoCompanion companion = owner.companion();
            pick = new TradeSelectEvent(AiOrderChecks.screenOf(owner.player), smeltLine);
            own.demo.requests().onLineChosen(pick);
            expect(companion.workload().hasErrand(), "not staged: the smelt line was not taken on");
            companion.body().remove();
            expect(companion.presence() == Presence.AWAY || companion.body() == null,
                    "not staged: the companion still has a body in the world: " + companion.presence());
            // Queued after the pick's own task, so it runs just after it in the same tick: the body must be missing
            // at that moment, not only when it was taken away.
            Bukkit.getScheduler().runTask(JavaPlugin.getPlugin(SpikePlugin.class), () -> bodyMissingAtTheTask =
                    companion.presence() == Presence.AWAY || companion.body() == null);
            pickedAt = lastTick;
            picked = true;
        }

        @Override
        void play() throws Exception {
            until(() -> picked && lastTick >= pickedAt + WATCH_TICKS, SCENE_LIMIT_SECONDS,
                    "the scene did not reach tick " + (pickedAt + WATCH_TICKS));
            expect(bodyMissingAtTheTask, "not staged: the body was there again when the pick's task ran");
            expect(onMain(() -> owner.player.screensClosed()) >= 1, "the screen was not closed");
            expect(onMain(() -> owner.player.opened().stream()
                    .noneMatch(inventory -> inventory.getType() == InventoryType.FURNACE)),
                    "the furnace's screen was opened beside a body that was not there");
            expectEqual(List.of(), List.copyOf(thrown), "what the request screens' next-tick task threw");
            seen.add("smelt line " + smeltLine + " picked at tick " + pickedAt + "; thrown " + thrown);
        }
    }
}
