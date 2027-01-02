package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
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
                new BookTellsADeathAndAReturn(false), new JobThatEndsByItself(),
                new JoinThatThrowsAndTheBook(), new RefusedBody(true), new RefusedBody(false), new PackThatCannotBeRead(), new DeathATickHasSeen(),
                new DeathNoTickHasSeen("decision_log_death_just_before_a_quit", "in the tick of its owner's quit"),
                new DeathNoTickHasSeen("decision_log_death_during_a_second_logins_wait",
                        "while it waits for its owner's second login, before the server stops,"),
                new DeathNoTickHasSeen("decision_log_death_just_before_fresh", "in the tick of /companion fresh"),
                new DeathNoTickHasSeen("decision_log_death_just_before_it_leaves", "in the tick it leaves by itself"),
                new DeathNoTickHasSeen("decision_log_death_just_before_a_hold", "just before its owner types hold"),
                new DeathNoTickHasSeen("decision_log_death_just_before_a_new_job", "just before it is given another"),
                new FollowAndHoldTypedQuickly());
    }

    /** An owner who joins a demo of the check's own, ticked as the plugin does, and the log of a normal start. */
    abstract static class Scene implements Check {
        static final int FROM = 10;
        static final String JOB = "stand-in chores";
        final List<String> wrong = new ArrayList<>();
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        AiOrderChecks.TypedScene owner;
        private Path data;
        private AiLoop.Started started;
        private boolean demoIsOver = true;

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
                ending.onEnd(this::theServerStops);
                StandInPlayer player = new StandInPlayer(
                        arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X), StandInPlayer.NAME);
                Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
                player.sleptIn(bedSide, bedSide);
                theServerStarts(arena, player);
                beforeTheJoin(arena, player);
                ownerJoins();
            });
        }

        /** The plugin's side of a server's start, over the check's one data folder: the log, then the demo. */
        final void theServerStarts(Arena arena, StandInPlayer player) {
            started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                    DecisionLogChecks.settings("ai-loop:\n  enabled: false\n"), data);
            owner = new AiOrderChecks.TypedScene(new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held,
                    arena.beds, started.companions(), settings(), InstantSource.system(), CheckRecordFolders.fresh(),
                    CheckDemoRecord.DEFAULT), player);
            demoIsOver = false;
        }

        final void ownerJoins() {
            owner.demo.onJoin(new PlayerJoinEvent(owner.player.asPlayer(), Component.empty()));
        }

        /** As the plugin's stop does, before the log is closed; once. */
        final void stopTheDemo() {
            if (!demoIsOver) {
                demoIsOver = true;
                owner.demo.removeAll();
            }
        }

        final void theServerStops() {
            stopTheDemo();
            if (started != null) {
                started.stop();
                started = null;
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
            return Outcome.fail("timed out; wrong " + wrong + "; log " + lines() + seen());
        }

        /** What the log says for the book as an item, as the demo asks it; empty until it was read. */
        final Optional<LifeBook.FromLog> lifeBook() {
            return started.companions().lifeBook(owner.player.id(), DemoMode.COMPANION_NAME, true);
        }

        /** What a check that timed out has seen besides. */
        String seen() {
            return "";
        }

        /** This companion's lines of the kinds the book adds, in the check's own day files. */
        List<Map<String, Object>> lines() {
            return linesOf("job_ended", "companion_died", "companion_returned", "error");
        }

        final List<Map<String, Object>> linesOf(String... kinds) {
            return everybodysLinesOf(kinds).stream()
                    .filter(line -> owner.key().equals(line.get("companion")))
                    .toList();
        }

        final List<Map<String, Object>> everybodysLinesOf(String... kinds) {
            return DecisionLogChecks.linesIn(data.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> List.of(kinds).contains(line.get("line")))
                    .toList();
        }

        /** Another owner's join brought nobody: a line in the same log that is not about this companion. */
        final void anotherOwnerHasAnError() {
            started.companions().didNotCome(UUID.randomUUID(), "SomebodyElse", KnownError.UNKNOWN);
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
     * hear the same again, without a job that ended since; asked after the pause, with it.
     */
    private static final class BookTellsADeathAndAReturn extends KilledByACreeper {
        /** After the answer, well within the pause, which begins as the book has been read. */
        private static final int ASKS_AGAIN_AFTER = (int) BookReads.PAUSE_TICKS / 2;
        /** After the answer: the pause is over, and a third answer would have been heard. */
        private static final int ASKS_LAST_AFTER = (int) BookReads.PAUSE_TICKS + 20;
        private final boolean places;
        private int heardBefore;
        private int ticks;
        private int answeredAt;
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
                    + "tick, tells the owner once the heading, the death and the return, oldest first, "
                    + (places ? "with their places" : "and no place, with the book's setting off")
                    + "; typed again within 3 seconds it tells the same again, without the job that ended meanwhile, and "
                    + "typed later, with that job";
        }

        @Override
        CompanionSettings settings() {
            return new CompanionSettings(30, 120, places);
        }

        @Override
        Outcome back(Mannequin body) {
            ticks++;
            if (ticks == 1) {
                expected = List.of("Ranger's book, the newest last:",
                        "Day 1: Ranger died" + at(diedAt) + " by a creeper, while " + JOB + ".",
                        "Day 1: Ranger came back" + at(body.getLocation()) + ".");
                heardBefore = owner.player.heard().size();
                owner.type("book");
                owner.type("book");
                return null;
            }
            if (answeredAt == 0) {
                if (!bookHeard().isEmpty()) {
                    answeredAt = ticks;
                    owner.companion().start(new ShortJob());
                }
                return null;
            }
            if (ticks == answeredAt + ASKS_AGAIN_AFTER) {
                expectEqual(1, lines().stream().filter(line -> "job_ended".equals(line.get("line"))).toList().size(),
                        "jobs that ended meanwhile");
                owner.type("book");
            }
            if (ticks == answeredAt + ASKS_LAST_AFTER) {
                expectEqual(Stream.concat(expected.stream(), expected.stream()).toList(), bookHeard(),
                        "the owner heard");
                heardBefore = owner.player.heard().size();
                owner.type("book");
            }
            if (ticks <= answeredAt + ASKS_LAST_AFTER || bookHeard().isEmpty()) {
                return null;
            }
            List<String> withTheJob = new ArrayList<>(expected);
            withTheJob.add("Day 1: Ranger's job ended, " + JOB + ": "
                    + (places ? "the chores are done. 1 of 1." : "other."));
            expectEqual(withTheJob, bookHeard(), "the owner heard, asking after the pause");
            return wrong.isEmpty() ? Outcome.pass("heard: " + withTheJob) : Outcome.fail("wrong: " + wrong);
        }

        /** What the owner heard of the book; they also hear of the jobs themselves. */
        private List<String> bookHeard() {
            return owner.heardSince(heardBefore).stream()
                    .filter(line -> line.startsWith("Ranger's book") || line.startsWith("Day ")).toList();
        }

        private String at(Location at) {
            return places ? " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() : "";
        }
    }

    /**
     * The book as an item (the design, sections 2 and 3): asked on each tick after a death and the return, then after a
     * job's end, then after its owner has left and come again. Registered by {@link LifeBookChecks}, after all others.
     */
    static final class LifeBookDrawnFromTheLog extends KilledByACreeper {
        private static final String JOB_ENDED =
                "Day 1: Ranger's job ended, " + JOB + ": the chores are done. 1 of 1.";
        private List<String> diary;
        private boolean askedOnce;
        private boolean jobStarted;
        private boolean cameAgain;

        @Override
        public String id() {
            return "life_book_draws_its_pages_from_the_log";
        }

        @Override
        public String claim() {
            return "After a death and a return the book has the first day, one login and the two, the newest first; a job"
                    + " that ends is added at its front; after a log-out and a login there are two logins and the same"
                    + " diary";
        }

        @Override
        Outcome back(Mannequin body) {
            Optional<LifeBook.FromLog> read = lifeBook();
            if (!askedOnce) {
                askedOnce = true;
                expectEqual(Optional.empty(), read, "the book before the log was read");
                diary = new ArrayList<>(List.of("Day 1: Ranger came back" + numbers(body.getLocation()) + ".",
                        "Day 1: Ranger died" + numbers(diedAt) + " by a creeper, while " + JOB + "."));
                return null;
            }
            if (read.isEmpty() || read.get().diary().size() < diary.size()
                    || read.get().logins() < (cameAgain ? 2 : 1)) {
                return null;
            }
            expectEqual(diary, read.get().diary(), "the diary");
            expectEqual(true, read.get().firstDay().isPresent(), "a first day");
            expectEqual(read.get().logins(), read.get().newestLogins().size(), "the logins shown");
            expectEqual(true, read.get().newestLogins().stream()
                    .allMatch(login -> login.matches("\\d{4}-\\d\\d-\\d\\d,\\d\\d:\\d\\d")),
                    "each login as date,time: " + read.get().newestLogins());
            if (!jobStarted) {
                jobStarted = true;
                owner.companion().start(new ShortJob());
                diary.addFirst(JOB_ENDED);
            } else if (!cameAgain) {
                cameAgain = true;
                owner.quit();
                ownerJoins();
            } else {
                return wrong.isEmpty() ? Outcome.pass("the book: " + read.get()) : Outcome.fail("wrong: " + wrong);
            }
            return null;
        }

        private static String numbers(Location at) {
            return " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ();
        }
    }

    /** Killed, ticked once dead, then its owner quits: its end does not tell the death a second time. */
    private static final class DeathATickHasSeen extends Scene {
        private boolean killed;

        @Override
        public String id() {
            return "decision_log_death_told_at_its_tick_is_not_told_at_the_quit";
        }

        @Override
        public String claim() {
            return "A companion killed, ticked once dead, and its owner then quits: the log has one companion_died line";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            Mannequin body = owner.companion().body();
            if (tick < FROM || body == null) {
                return null;
            }
            if (!killed) {
                killed = true;
                body.setHealth(0.0);
                return null;
            }
            expectLines("companion_died");
            owner.quit();
            expectLines("companion_died");
            return verdict();
        }
    }

    /**
     * Killed with a job in hand, and what ends its job comes before its next tick: its owner quits; it waits for their
     * second login, unticked, as the server stops; it is made fresh; it leaves by itself; or an order sets the job
     * aside. The death is in the log once, with its job.
     */
    private static final class DeathNoTickHasSeen extends Scene {
        private final String id;
        private final String when;

        DeathNoTickHasSeen(String id, String when) {
            this.id = id;
            this.when = when;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "A companion killed with a job in hand " + when
                    + " leaves one companion_died line with the job, though no tick saw it dead";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            Mannequin body = owner.companion().body();
            if (tick < FROM || body == null) {
                return null;
            }
            owner.companion().start(new LoopChecks.Chores(JOB));
            switch (id) {
                case "decision_log_death_just_before_a_quit" -> {
                    kill(body);
                    owner.quit();
                }
                case "decision_log_death_during_a_second_logins_wait" -> {
                    owner.demo.onKick(new PlayerKickEvent(owner.player.asPlayer(), Component.empty(),
                            Component.empty(), PlayerKickEvent.Cause.DUPLICATE_LOGIN));
                    owner.quit();
                    expectEqual(true, owner.companion() != null, "it waits for the second login");
                    kill(body);
                    stopTheDemo();
                }
                case "decision_log_death_just_before_fresh" -> {
                    owner.player.asPlayer().setOp(true);
                    kill(body);
                    owner.type("fresh");
                }
                case "decision_log_death_just_before_a_hold" -> {
                    kill(body);
                    owner.type("hold");
                    owner.demo.tick();
                }
                case "decision_log_death_just_before_a_new_job" -> {
                    kill(body);
                    owner.companion().start(new LoopChecks.Chores("other chores"));
                    owner.demo.tick();
                }
                default -> {
                    kill(body);
                    expectEqual(true, owner.demo.leaveFor(owner.player.id()), "it leaves");
                }
            }
            expectLines("companion_died");
            if (wrong.isEmpty()) {
                expectEqual(Map.of("name", JOB, "doing", JOB, "progress", ""), lines().getFirst().get("job"),
                        "the job");
            }
            return verdict();
        }

        private void kill(Mannequin body) {
            body.setHealth(0.0);
            expectLines();
        }
    }

    /**
     * Typed in turn, far more often than the log has lines a minute for (LIM-36); then another owner's line is written,
     * and its owner quits.
     */
    private static final class FollowAndHoldTypedQuickly extends Scene {
        private static final int TYPED = 30;
        private static final int WRITTEN = 10;

        @Override
        public String id() {
            return "decision_log_follow_and_hold_typed_quickly_are_counted";
        }

        @Override
        public String claim() {
            return "/companion follow and hold typed " + TYPED + " times at once leave " + WRITTEN
                    + " order_typed lines with their table_row lines, and one more that counts the rest before the next"
                    + " line of anybody, another owner's error";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick < FROM || owner.companion().body() == null) {
                return null;
            }
            for (int typed = 1; typed <= TYPED; typed++) {
                owner.type(typed % 2 == 0 ? "hold" : "follow");
            }
            expectEqual(Stance.Order.HOLD, owner.companion().order(), "the order");
            anotherOwnerHasAnError();
            owner.quit();
            List<Map<String, Object>> orders = linesOf("order_typed");
            expectEqual(WRITTEN + 1, orders.size(), "the orders' lines");
            expectEqual(WRITTEN, linesOf("table_row").size(), "the table's lines");
            expectEqual("hold", orders.getLast().get("word"), "the last order");
            expectEqual((long) (TYPED - WRITTEN), orders.getLast().getOrDefault("times", 1L), "how many it stands for");
            List<Object> all = everybodysLinesOf("order_typed", "error").stream().map(line -> line.get("line")).toList();
            expectEqual(List.of("order_typed", "error"), all.subList(all.size() - 2, all.size()),
                    "the count and the other owner's line");
            expectEqual("companion_ended", linesOf("order_typed", "companion_ended").getLast().get("line"), "the last line");
            return verdict();
        }
    }

    /** Done at its first tick. */
    private static final class ShortJob implements Errand {
        @Override
        public String name() {
            return Scene.JOB;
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

    /** A job that ends by itself has one {@code job_ended} line, with what its owner is told. */
    private static final class JobThatEndsByItself extends Scene {
        private static final int LOOKS_AT = FROM + 20;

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
