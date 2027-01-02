package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The job after a death (the Book of Life's design, section 4; requirement P-09), in a real server. The owner,
 * 2027-01-01: "Their cause of death goes in book of life and a note of their current task for rezz and resume", and on a
 * stop after several deaths "No. What you can do is it will keep going, and then the person will tell the companion to
 * stop and go to something new if they actually want that." The stand-in owner, the job of {@link Steps} and the death
 * (health set to 0) are put there by the check; the AI's endpoint is off, as in a normal start. What an order that
 * waits at the death does is in the unit tests ({@code WorkloadTest}).
 */
final class JobAfterDeathChecks {
    private static final String BACK_TO_IT = "Ranger is back to " + Steps.NAME + ".";

    private JobAfterDeathChecks() {
    }

    static List<Check> all() {
        List<Check> checks = new ArrayList<>(List.of(new GoesOn(1), new GoesOn(2), new ItsTreeIsGone(),
                new HoldWhileDead()));
        for (Ends how : Ends.values()) {
            checks.add(new IsOver(how));
        }
        return checks;
    }

    /** A job of several steps, one a tick, which knows whether one was done far from its owner. */
    private static final class Steps implements Errand {
        static final String NAME = "stand-in steps";
        static final int ALL = 20;
        private int done;
        private boolean farFromItsOwner;

        @Override
        public String name() {
            return NAME;
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public String progress() {
            return done + " of " + ALL;
        }

        @Override
        public boolean tick(Worker worker) {
            farFromItsOwner |= WorkArea.ownerIsFar(worker);
            return ++done < ALL;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }
    }

    /** An owner with a companion, and the decision log of a start with no endpoint. */
    private abstract static class Scene implements Check {
        static final int FROM = 10;
        final List<String> wrong = new ArrayList<>();
        final Steps job = new Steps();
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        AiOrderChecks.TypedScene owner;
        private Path data;
        /** Ends the server side that runs now: its companions, then its log. */
        private Runnable stop = () -> { };
        private Mannequin dead;

        void setUp(Arena arena) {
        }

        /** Each tick from {@link #FROM} on, after the demo's own; an outcome ends the check. */
        abstract Outcome play(Arena arena, int tick);

        @Override
        public int timeoutTicks() {
            return 800;
        }

        @Override
        public void start(Arena arena) {
            ending.guardedStart(() -> {
                data = CheckRecordFolders.fresh();
                ending.onEnd(() -> stop.run());
                owner = AiOrderChecks.TypedScene.joined(arena, startedDemo(arena), StandInPlayer.NAME);
                setUp(arena);
            });
        }

        private DemoMode startedDemo(Arena arena) {
            AiLoop.Started started = AiLoop.start(JavaPlugin.getPlugin(SpikePlugin.class),
                    DecisionLogChecks.settings("ai-loop:\n  enabled: false\n"), data);
            DemoMode demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    started.companions(), CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            stop = () -> {
                demo.removeAll();
                started.stop();
            };
            return demo;
        }

        /** The server stops and starts, and the owner joins it again. */
        void restartTheServer(Arena arena) {
            stop.run();
            owner = new AiOrderChecks.TypedScene(startedDemo(arena), owner.player);
            join();
        }

        void join() {
            owner.demo.onJoin(new PlayerJoinEvent(owner.player.asPlayer(), Component.empty()));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                owner.demo.tick();
                return tick < FROM ? null : play(arena, tick);
            });
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; wrong " + wrong + "; steps " + job.progress() + "; log " + lines()
                    + "; heard " + owner.player.heard());
        }

        void kill() {
            dead = owner.companion().body();
            dead.setHealth(0.0);
        }

        boolean wasKilled() {
            return dead != null;
        }

        /** Dead, and its first tick dead is over. */
        boolean isDead() {
            return owner.companion().presence() == Presence.DEAD;
        }

        boolean isBack() {
            Mannequin body = owner.companion().body();
            return body != null && body != dead && !body.isDead();
        }

        /** This companion's lines of the Book of Life's kinds. */
        List<Map<String, Object>> lines() {
            return DecisionLogChecks.linesIn(data.resolve(LogKeeping.FOLDER)).stream()
                    .filter(line -> owner.key().equals(line.get("companion")))
                    .filter(line -> List.of("job_ended", "companion_died", "companion_returned", "error")
                            .contains(line.get("line")))
                    .toList();
        }

        /** Each of these lines once, in this order, and no other of the book's. */
        void expectLines(String... kinds) {
            expectEqual(List.of(kinds), lines().stream().map(line -> line.get("line")).toList(), "the log's lines");
        }

        void expectHeard(int times, String line) {
            expectEqual(times, (int) owner.player.heard().stream().filter(line::equals).count(), "times heard: " + line);
        }

        void expectEqual(Object expected, Object found, String what) {
            if (!Objects.equals(expected, found)) {
                wrong.add(what + ": " + found + ", not " + expected);
            }
        }

        Outcome verdict() {
            String seen = "steps " + job.progress() + "; log " + lines();
            return wrong.isEmpty() ? Outcome.pass(seen) : Outcome.fail("wrong: " + wrong + "; " + seen);
        }
    }

    /**
     * Killed in the middle of its job, once or twice in a row, the second time as it comes back: its bed is 20 blocks
     * from its owner, further than it works from them, so it walks to them first and then does the steps that were left.
     */
    private static final class GoesOn extends Scene {
        private static final int BED_DX = 14;
        private static final int KILLED_AFTER = 5;
        private final int deaths;
        private int died;
        private String progress;

        GoesOn(int deaths) {
            this.deaths = deaths;
        }

        @Override
        public String id() {
            return deaths == 1 ? "job_after_death_goes_on_once_near_its_owner"
                    : "job_after_death_goes_on_after_two_deaths_in_a_row";
        }

        @Override
        public String claim() {
            return "Killed " + (deaths == 1 ? "once" : "twice in a row") + " in the middle of a job of " + Steps.ALL
                    + " steps, with its bed 20 blocks from its owner, the companion walks to its owner and does the steps"
                    + " that were left, by itself, its owner told once; the log has each death and return once, the job"
                    + " in the first death's line, and one job_ended at the end";
        }

        @Override
        void setUp(Arena arena) {
            Location bed = arena.at(BED_DX, 0, 90.0F);
            owner.player.sleptIn(bed, bed);
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                owner.companion().start(job);
            }
            if (died == 0 ? job.done == KILLED_AFTER : died < deaths && isBack()) {
                progress = job.progress();
                died++;
                kill();
                return null;
            }
            if (job.done < Steps.ALL) {
                return null;
            }
            expectLines(deaths == 1 ? new String[] {"companion_died", "companion_returned", "job_ended"}
                    : new String[] {"companion_died", "companion_returned", "companion_died", "companion_returned",
                            "job_ended"});
            if (wrong.isEmpty()) {
                expectEqual(Map.of("name", Steps.NAME, "doing", Steps.NAME, "progress", KILLED_AFTER + " of " + Steps.ALL),
                        lines().getFirst().get("job"), "the job in the first death's line");
                expectEqual(KILLED_AFTER + " of " + Steps.ALL, progress, "the steps done at the last death");
            }
            expectEqual(false, job.farFromItsOwner, "a step was done far from its owner");
            expectHeard(1, BACK_TO_IT);
            return verdict();
        }
    }

    /** Killed with a tree part cut, and the tree is gone when it comes back: the job ends as with no tree in range. */
    private static final class ItsTreeIsGone extends Scene {
        private static final int TREE_DX = 2;
        private static final int LOGS = 4;
        private boolean treeTaken;

        @Override
        public String id() {
            return "job_after_death_ends_by_itself_if_its_tree_is_gone";
        }

        @Override
        public String claim() {
            return "Killed with a tree part cut, and the tree taken away while it is dead, the companion goes back to"
                    + " gathering wood, finds no tree and stops, its owner told once; the log has one job_ended";
        }

        @Override
        void setUp(Arena arena) {
            GatherChecks.GatherCheck.plantTree(arena, TREE_DX, 0, LOGS);
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                owner.type("gather", "wood");
            }
            if (!wasKilled()) {
                if (owner.companion().workload().inHand().flatMap(Errand::partDone).isPresent()) {
                    kill();
                }
                return null;
            }
            if (!treeTaken) {
                if (isDead()) {
                    takeTheTree(arena);
                }
                return null;
            }
            long stopped = owner.player.heard().stream()
                    .filter(line -> line.startsWith("Ranger has stopped gathering wood")).count();
            if (stopped == 0) {
                return null;
            }
            expectEqual(1L, stopped, "times told that it stopped");
            expectHeard(1, TriageChecks.BACK_TO_WOOD);
            expectEqual(false, owner.companion().workload().hasErrand(), "a job is in hand");
            expectLines("companion_died", "companion_returned", "job_ended");
            return verdict();
        }

        /** From the top down, so that nothing is left to decay or to be planted on. */
        private void takeTheTree(Arena arena) {
            arena.block(TREE_DX + 1, LOGS + 1, 0, Material.AIR);
            for (int dy = LOGS + 1; dy >= 1; dy--) {
                arena.block(TREE_DX, dy, 0, Material.AIR);
            }
            arena.block(TREE_DX, 0, 0, Material.STONE);
            treeTaken = true;
        }
    }

    /** Told to hold while it is dead: that stands after the return, and the job waits until its owner says resume. */
    private static final class HoldWhileDead extends Scene {
        private static final int LOOKS_AFTER = 40;
        private boolean told;
        private int ticksBack;

        @Override
        public String id() {
            return "job_after_death_waits_if_its_owner_says_hold_while_it_is_dead";
        }

        @Override
        public String claim() {
            return "/companion hold typed while the companion is dead: back, it holds and does no step of its job until"
                    + " /companion resume; then it does those that were left, and the log has one job_ended";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                owner.companion().start(job);
                return null;
            }
            if (!wasKilled()) {
                kill();
                return null;
            }
            if (!told) {
                if (isDead()) {
                    owner.type("hold");
                    told = true;
                }
                return null;
            }
            if (!isBack()) {
                return null;
            }
            ticksBack++;
            if (ticksBack == LOOKS_AFTER) {
                expectEqual(Stance.Order.HOLD, owner.companion().order(), "the order");
                expectEqual(false, owner.companion().workload().hasErrand(), "a job is in hand");
                expectEqual(1, owner.companion().workload().waitingJobs(), "the jobs waiting");
                expectHeard(0, BACK_TO_IT);
                owner.type("resume");
            }
            if (job.done < Steps.ALL) {
                return null;
            }
            expectEqual(true, ticksBack > LOOKS_AFTER, "the job was done after the resume only");
            expectLines("companion_died", "companion_returned", "job_ended");
            return verdict();
        }
    }

    /** What ends a dead companion's work, as it ends a living one's (LIM-5). */
    private enum Ends {
        ITS_OWNER_LEAVES("job_after_death_is_over_once_its_owner_leaves",
                "its owner leaves the server and joins again") {
            @Override
            void happen(Scene scene, Arena arena) {
                scene.owner.quit();
                scene.join();
            }
        },
        THE_SERVER_STOPS("job_after_death_is_over_once_the_server_stops",
                "the server side stops and starts, and its owner joins it") {
            @Override
            void happen(Scene scene, Arena arena) {
                scene.restartTheServer(arena);
            }
        },
        FRESH("job_after_death_is_over_with_fresh", "an operator types /companion fresh") {
            @Override
            void happen(Scene scene, Arena arena) {
                scene.owner.player.asPlayer().setOp(true);
                scene.owner.type("fresh");
            }
        };

        private final String id;
        private final String what;

        Ends(String id, String what) {
            this.id = id;
            this.what = what;
        }

        abstract void happen(Scene scene, Arena arena);
    }

    /** Killed at its job, and while it is dead something ends its work: the next companion does not go on with it. */
    private static final class IsOver extends Scene {
        /** Past the end of the old companion's return, 101 ticks from the kill. */
        private static final int WATCHED_FOR = 160;
        private final Ends how;
        private int endedAt = -1;
        private int doneThen;

        IsOver(Ends how) {
            this.how = how;
        }

        @Override
        public String id() {
            return how.id;
        }

        @Override
        public String claim() {
            return "Killed at its job, and while it is dead " + how.what + ": the companion that is there then has no job"
                    + " and no step is done; the log keeps the one death with its job, no return and no job_ended";
        }

        @Override
        Outcome play(Arena arena, int tick) {
            if (tick == FROM) {
                owner.companion().start(job);
                return null;
            }
            if (!wasKilled()) {
                kill();
                return null;
            }
            if (endedAt < 0) {
                if (isDead()) {
                    endedAt = tick;
                    doneThen = job.done;
                    how.happen(this, arena);
                }
                return null;
            }
            if (tick < endedAt + WATCHED_FOR) {
                return null;
            }
            expectEqual(Presence.HERE, owner.companion().presence(), "the companion is");
            expectEqual(false, owner.companion().workload().hasErrand(), "a job is in hand");
            expectEqual(0, owner.companion().workload().waitingJobs(), "the jobs waiting");
            expectEqual(doneThen, job.done, "the steps done");
            expectHeard(0, BACK_TO_IT);
            expectLines("companion_died");
            return verdict();
        }
    }
}
