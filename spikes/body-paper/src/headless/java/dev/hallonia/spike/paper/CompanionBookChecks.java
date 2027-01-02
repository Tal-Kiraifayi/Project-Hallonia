package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * What the decision log keeps for the Book of Life (its design, section 3), in a real server: a death by a creeper with
 * a job in hand, and the return; a death no tick has seen before its owner's quit or the server's stop; a job that ends
 * by itself; and an error from each of the places that tell one. The AI's endpoint is off, as in a normal start. The
 * stand-in owner, the stand-in jobs and the creeper, which does the damage through the game's own damage call, are put
 * there by the check.
 */
final class CompanionBookChecks {
    private CompanionBookChecks() {
    }

    static List<Check> all() {
        return List.of(new DeathAndReturnInTheLog(), new BookTellsADeathAndAReturn(true),
                new BookTellsADeathAndAReturn(false), new DeathNoTickHasSeen(false), new DeathNoTickHasSeen(true),
                new JobThatEndsByItself(), new JoinThatThrowsAndTheBook(), new RefusedBody(true),
                new RefusedBody(false), new PackThatCannotBeRead());
    }

    /** An owner who joins a demo of the check's own, ticked as the plugin does, and the log of a normal start. */
    private abstract static class Scene implements Check {
        static final int FROM = 10;
        static final String JOB = "stand-in chores";
        final List<String> wrong = new ArrayList<>();
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        AiOrderChecks.TypedScene owner;
        private Path data;
        private boolean stopped;

        /** The companion's settings of the check's own demo. */
        CompanionSettings settings() {
            return CompanionSettings.DEFAULTS;
        }

        void beforeTheJoin(Arena arena, StandInPlayer player) {
        }

        /** Each tick, after the demo's own; an outcome ends the check. */
        abstract Outcome play(Arena arena, int tick);

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                data = CheckRecordFolders.fresh();
                AiLoop.Started started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                        DecisionLogChecks.settings("ai-loop:\n  enabled: false\n"), data);
                DemoMode demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                        started.companions(), settings(), InstantSource.system(), CheckRecordFolders.fresh(),
                        CheckDemoRecord.DEFAULT);
                StandInPlayer player = new StandInPlayer(
                        arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X), StandInPlayer.NAME);
                Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
                player.sleptIn(bedSide, bedSide);
                owner = new AiOrderChecks.TypedScene(demo, player);
                ending.onEnd(() -> {
                    stopTheDemo();
                    started.stop();
                });
                beforeTheJoin(arena, player);
                demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            });
        }

        /** As the plugin's stop does, before the log is closed; once. */
        final void stopTheDemo() {
            if (!stopped) {
                stopped = true;
                owner.demo.removeAll();
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                owner.demo.tick();
                return play(arena, tick);
            });
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong + "; log " + lines());
        }

        /** This companion's lines of the kinds the book adds, in the check's own day files. */
        List<Map<String, Object>> lines() {
            return DecisionLogChecks.linesIn(data.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> owner.key().equals(line.get("companion")))
                    .filter(line -> List.of("job_ended", "companion_died", "companion_returned", "error")
                            .contains(line.get("line")))
                    .toList();
        }

        void expectEqual(Object expected, Object found, String what) {
            if (!expected.equals(found)) {
                wrong.add(what + ": " + found + ", not " + expected);
            }
        }

        final void expectLines(String... kinds) {
            expectEqual(List.of(kinds), lines().stream().map(line -> line.get("line")).toList(), "the lines");
        }

        final Outcome verdict() {
            return wrong.isEmpty() ? Outcome.pass("lines: " + lines())
                    : Outcome.fail("wrong: " + wrong + "; lines: " + lines());
        }

        static Map<String, Object> place(Location at) {
            return Map.of("world", at.getWorld().getName(), "x", (long) at.getBlockX(), "y", (long) at.getBlockY(),
                    "z", (long) at.getBlockZ());
        }
    }

    /** A companion with a job in hand, killed by a creeper, then ticked as the demo does until it is back. */
    private abstract static class KilledByACreeper extends Scene {
        Location diedAt;
        private Creeper creeper;
        private Mannequin dead;

        /** Called on each tick once it is back; an outcome ends the check. */
        abstract Outcome back(Mannequin body);

        @Override
        final Outcome play(Arena arena, int tick) {
            Mannequin body = owner.companion().body();
            if (dead == null) {
                if (tick >= FROM && body != null) {
                    kill(arena, body);
                }
                return null;
            }
            if (creeper.isValid()) {
                // Its first tick dead is over. A monster within 10 blocks would hold the return.
                creeper.remove();
            }
            return body == null || body == dead || body.isDead() ? null : back(body);
        }

        private void kill(Arena arena, Mannequin body) {
            owner.companion().start(new LoopChecks.Chores(JOB));
            creeper = arena.mob(Creeper.class, 0, 3);
            creeper.setAI(false);
            dead = body;
            diedAt = body.getLocation();
            body.damage(1000.0, Checks.attackBy(creeper));
            if (!body.isDead()) {
                wrong.add("the damage did not kill it");
            }
        }
    }

    /**
     * The loop contract, section 5: {@code companion_died} with the place, the kind of damage, the kind of who did it
     * and the job in hand, and {@code companion_returned} with the place of the new body; each once, and no
     * {@code job_ended}, as the death's line names the job.
     */
    private static final class DeathAndReturnInTheLog extends KilledByACreeper {
        @Override
        public String id() {
            return "decision_log_death_and_return";
        }

        @Override
        public String claim() {
            return "With the AI endpoint off, a companion killed by a creeper with a job in hand leaves one "
                    + "companion_died line (place, minecraft:mob_attack, minecraft:creeper, the job) and, once it is "
                    + "back, one companion_returned line with its new place";
        }

        @Override
        Outcome back(Mannequin body) {
            expectLines("companion_died", "companion_returned");
            if (wrong.isEmpty()) {
                Map<String, Object> died = lines().getFirst();
                expectEqual(place(diedAt), died.get("at"), "where it died");
                expectEqual("minecraft:mob_attack", died.get("cause"), "the cause");
                expectEqual("minecraft:creeper", died.get("by"), "who did it");
                expectEqual(Map.of("name", JOB, "doing", JOB, "progress", ""), died.get("job"), "the job");
                expectEqual(place(body.getLocation()), lines().getLast().get("at"), "where it came back");
            }
            return verdict();
        }
    }

    /**
     * The owner, 2027-01-01: "Day 12: Ranger died at 120, 64, -310 by a creeper, while mining iron." and "A settings
     * switch turns places and words off." Once it is back its owner types {@code /companion book}, twice in one tick,
     * and hears their book once: the heading, the death and the return, on day 1, with the places or, with
     * {@code companion.book-shows-places-and-words} false, without them. Asked again in the pause after the answer they
     * hear nothing, and after the pause their book again.
     */
    private static final class BookTellsADeathAndAReturn extends KilledByACreeper {
        /** Within the pause, which begins at the answer, after the first asking. */
        private static final int ASKS_AGAIN_AT = (int) BookReads.PAUSE_TICKS / 2;
        /** Long after that, so that a second answer would be heard. */
        private static final int LISTENS_FOR = (int) BookReads.PAUSE_TICKS + 20;
        /** The pause is over, also if the read took its time. */
        private static final int ASKS_LAST_AT = LISTENS_FOR + 100;
        private final boolean places;
        private int heardBefore;
        private int ticks;
        private List<String> expected;

        BookTellsADeathAndAReturn(boolean places) {
            this.places = places;
        }

        @Override
        public String id() {
            return places ? "companion_book_tells_a_death_and_a_return" : "companion_book_with_places_off";
        }

        @Override
        public String claim() {
            return "After a death by a creeper with a job in hand and the return, /companion book, typed twice in one "
                    + "tick and again within 3 seconds, tells the owner once the heading, the death and the return, "
                    + "oldest first, " + (places ? "with their places" : "and no place, with the book's setting off")
                    + "; typed later, it tells them again";
        }

        @Override
        CompanionSettings settings() {
            return new CompanionSettings(30, 120, places);
        }

        @Override
        Outcome back(Mannequin body) {
            if (ticks++ == 0) {
                expected = List.of("Ranger's book, the newest last:",
                        "Day 1: Ranger died" + at(diedAt) + " by a creeper, while " + JOB + ".",
                        "Day 1: Ranger came back" + at(body.getLocation()) + ".");
                heardBefore = owner.player.heard().size();
                owner.type("book");
                owner.type("book");
            }
            if (ticks == ASKS_AGAIN_AT) {
                owner.type("book");
            }
            if (ticks == LISTENS_FOR) {
                expectEqual(expected, owner.heardSince(heardBefore), "the owner heard");
                heardBefore = owner.player.heard().size();
            }
            if (ticks == ASKS_LAST_AT) {
                owner.type("book");
            }
            if (ticks < ASKS_LAST_AT + ASKS_AGAIN_AT) {
                return null;
            }
            expectEqual(expected, owner.heardSince(heardBefore), "the owner heard, asking after the pause");
            return wrong.isEmpty() ? Outcome.pass("heard: " + expected) : Outcome.fail("wrong: " + wrong);
        }

        private String at(Location at) {
            return places ? " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() : "";
        }
    }

    /**
     * Killed with a job in hand, and its end comes before its next tick: its owner quits in the same tick, or it waits
     * for their second login, unticked, as the server stops. The death is in the log once, with its job.
     */
    private static final class DeathNoTickHasSeen extends Scene {
        private final boolean waiting;

        DeathNoTickHasSeen(boolean waiting) {
            this.waiting = waiting;
        }

        @Override
        public String id() {
            return waiting ? "decision_log_death_during_a_second_logins_wait" : "decision_log_death_just_before_a_quit";
        }

        @Override
        public String claim() {
            return "A companion killed with a job in hand " + (waiting
                    ? "while it waits for its owner's second login, before the server stops,"
                    : "in the tick of its owner's quit")
                    + " leaves one companion_died line with the job, though no tick saw it dead";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            Mannequin body = owner.companion().body();
            if (tick < FROM || body == null) {
                return null;
            }
            owner.companion().start(new LoopChecks.Chores(JOB));
            if (waiting) {
                owner.demo.onKick(new PlayerKickEvent(owner.player.asPlayer(), Component.empty(), Component.empty(),
                        PlayerKickEvent.Cause.DUPLICATE_LOGIN));
                owner.quit();
                expectEqual(true, owner.companion() != null, "it waits for the second login");
            }
            body.setHealth(0.0);
            expectLines();
            if (waiting) {
                stopTheDemo();
            } else {
                owner.quit();
            }
            expectLines("companion_died");
            if (wrong.isEmpty()) {
                expectEqual(Map.of("name", JOB, "doing", JOB, "progress", ""), lines().getFirst().get("job"),
                        "the job");
            }
            return verdict();
        }
    }

    /** A job that ends by itself has one {@code job_ended} line, with what its owner is told. */
    private static final class JobThatEndsByItself extends Scene {
        private static final int LOOKS_AT = FROM + 20;

        /** Done at its first tick. */
        private static final class ShortJob implements Errand {
            @Override
            public String name() {
                return JOB;
            }

            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                return false;
            }

            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "the chores are done", "1 of 1");
            }
        }

        @Override
        public String id() {
            return "decision_log_job_that_ends_by_itself";
        }

        @Override
        public String claim() {
            return "A job that ends by itself leaves one job_ended line with its name, reason and tally, and no other"
                    + " line of the book";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                owner.companion().start(new ShortJob());
            }
            if (tick < LOOKS_AT) {
                return null;
            }
            expectLines("job_ended");
            if (wrong.isEmpty()) {
                Map<String, Object> ended = lines().getFirst();
                expectEqual(List.of(JOB, "the chores are done", "1 of 1"),
                        List.of(ended.get("errand"), ended.get("reason"), ended.get("tally")), "what the line says");
            }
            return verdict();
        }
    }

    /** One error's line, with this code, a while after it is there; then the verdict. */
    private abstract static class ErrorScene extends Scene {
        private static final int SETTLED = 20;
        private final String code;
        private int ticksThere;

        ErrorScene(String code) {
            this.code = code;
        }

        /** True on each tick from the one {@link #SETTLED} ticks after the error's line came; false until then. */
        final boolean isSettled() {
            if (lines().stream().anyMatch(line -> "error".equals(line.get("line")))) {
                ticksThere++;
            }
            return ticksThere >= SETTLED;
        }

        final void expectTheCode() {
            expectEqual(List.of(code), lines().stream().filter(line -> "error".equals(line.get("line")))
                    .map(line -> line.get("code")).toList(), "the errors' codes");
        }
    }

    /** Nobody came: the error is in the log for the owner, and {@code /companion book} tells it them. */
    private static final class JoinThatThrowsAndTheBook extends ErrorScene {
        private int heardBefore = -1;

        JoinThatThrowsAndTheBook() {
            super("unknown");
        }

        @Override
        public String id() {
            return "decision_log_join_that_throws_and_the_book";
        }

        @Override
        public String claim() {
            return "A join that throws leaves one error line with the code unknown, and the owner, who has no companion,"
                    + " is told that error by /companion book";
        }

        @Override
        void beforeTheJoin(Arena arena, StandInPlayer player) {
            player.throwOnTheNextMessage(id());
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                expectEqual(true, owner.companion() == null, "nobody came");
                heardBefore = owner.player.heard().size();
                owner.type("book");
            }
            if (tick < FROM || !isSettled() || owner.player.heard().size() == heardBefore) {
                return null;
            }
            expectLines("error");
            expectTheCode();
            expectEqual(List.of("Ranger's book, the newest last:", "Day 1: Ranger met an error: unknown."),
                    owner.heardSince(heardBefore), "the owner heard");
            return verdict();
        }
    }

    /** Another plugin cancels the spawn of its body, its first one or the one it returns in after a death. */
    private static final class RefusedBody extends ErrorScene implements Listener {
        private static final double NEAR = 20.0;
        private final boolean atTheJoin;
        private boolean refusing;
        private Location middle;

        RefusedBody(boolean atTheJoin) {
            super("body-refused");
            this.atTheJoin = atTheJoin;
        }

        @Override
        public String id() {
            return atTheJoin ? "decision_log_body_refused_at_the_join" : "decision_log_body_refused_at_the_return";
        }

        @Override
        public String claim() {
            return "A plugin that cancels the spawn of the body " + (atTheJoin ? "at the join"
                    : "in which it would return after a death") + " leaves one error line with the code body-refused";
        }

        @Override
        void beforeTheJoin(Arena arena, StandInPlayer player) {
            middle = arena.at(0, 0, 0.0F);
            refusing = atTheJoin;
            Checks.listen(this);
            ending.onEnd(() -> HandlerList.unregisterAll(this));
        }

        @EventHandler
        public void onSpawn(CreatureSpawnEvent event) {
            Location at = event.getLocation();
            if (refusing && Companions.isCompanion(event.getEntity()) && at.getWorld().equals(middle.getWorld())
                    && at.distance(middle) < NEAR) {
                event.setCancelled(true);
            }
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (!refusing && tick >= FROM && owner.companion().body() != null) {
                refusing = true;
                owner.companion().body().setHealth(0.0);
            }
            if (!isSettled()) {
                return null;
            }
            if (atTheJoin) {
                expectLines("error");
            } else {
                expectLines("companion_died", "error");
            }
            expectTheCode();
            return verdict();
        }
    }

    /** The saved pack is not in a form this version knows: the error is the live record's to tell, at a tick. */
    private static final class PackThatCannotBeRead extends ErrorScene {
        PackThatCannotBeRead() {
            super("not-our-shape");
        }

        @Override
        public String id() {
            return "decision_log_pack_that_cannot_be_read";
        }

        @Override
        public String claim() {
            return "A join with a saved pack that is not in a known form leaves one error line with the code"
                    + " not-our-shape";
        }

        @Override
        void beforeTheJoin(Arena arena, StandInPlayer player) {
            PersistentDataContainer container = player.asPlayer().getPersistentDataContainer();
            PersistentDataContainer junk = container.getAdapterContext().newPersistentDataContainer();
            junk.set(new NamespacedKey("hallonia", "slots"), PersistentDataType.BYTE_ARRAY, new byte[] {1, 2, 3});
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, junk);
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (!isSettled()) {
                return null;
            }
            expectLines("error");
            expectTheCode();
            return verdict();
        }
    }
}
