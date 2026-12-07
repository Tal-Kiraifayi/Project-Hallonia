package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Story S0.2.2 of the Epic 0 design, "A request becomes an order", as the owner and an AI app would meet it: the typed
 * {@code /companion ask}, and the AI's {@code give_order} through the typed command's entry point (loop contract,
 * section 3).
 *
 * <p>How each set-up came to be: the companions are made by a demo's own join handler, for stand-in players who join;
 * the orders and requests are typed through the command a player types, and the AI's calls go over HTTP to
 * 127.0.0.1 as an app sends them; errands the checks give are stand-ins, put in hand directly. Nothing a player built is
 * touched.
 */
final class AiOrderChecks {
    private AiOrderChecks() {
    }

    static List<Check> all() {
        return List.of(new OrderWhileDeadInReturn());
    }

    /** A demo the AI loop is not told of, with one stand-in player who has joined it, ticked by the check. */
    static final class TypedScene {
        final DemoMode demo;
        final StandInPlayer player;

        TypedScene(DemoMode demo, StandInPlayer player) {
            this.demo = demo;
            this.player = player;
        }

        /** The stand-in joins at the owner's place in the arena, its bed beside it, so a companion comes back there. */
        static TypedScene joined(Arena arena, DemoMode demo, String name) {
            StandInPlayer player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X), name);
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            return new TypedScene(demo, player);
        }

        DemoCompanion companion() {
            return demo.of(player.id());
        }

        /** {@code /companion <words>}, through the command a player types. */
        void type(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        /** The lines the owner heard from index {@code from} on. */
        List<String> heardSince(int from) {
            return List.copyOf(player.heard().subList(from, player.heard().size()));
        }
    }

    /**
     * Contract N4: an order to a companion that is dead in its 5-second return passes the checks, as a typed command does,
     * since its body is not null; {@code follow} and {@code hold} set the order; a {@code gather} starts an errand that
     * runs after the return; the work done before death was already forgotten on its first dead tick. The check kills the
     * body directly; the errands it had before are stand-ins put in hand directly; the orders are typed.
     */
    private static final class OrderWhileDeadInReturn implements Check {
        private static final int KILL_AT = 10;
        private final List<String> wrong = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private TypedScene scene;
        private Mannequin deadBody;
        private int ordersTypedAt = -1;
        private int heardBeforeReturn;
        private boolean returned;

        @Override
        public String id() {
            return "loop_order_while_dead_in_return";
        }

        @Override
        public String claim() {
            return "Killed and in its 5-second return, the companion has already forgotten its errand and backlog, obeys a typed "
                    + "hold and follow at once, takes a typed gather as started, and works that errand once it is back";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public void start(Arena arena) {
            scene = TypedScene.joined(arena, new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class)), "stand-in");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            try {
                scene.demo.tick();
                return step(tick);
            } catch (RuntimeException | Error thrown) {
                scene.demo.removeAll();
                throw thrown;
            }
        }

        private Outcome step(int tick) {
            DemoCompanion companion = scene.companion();
            if (deadBody == null) {
                if (tick < KILL_AT || companion.body() == null) {
                    return null;
                }
                companion.start(new LoopChecks.Chores("chores set aside"));
                companion.order(DemoCompanion.Order.FOLLOW);
                companion.start(new LoopChecks.Chores("chores in hand"));
                deadBody = companion.body();
                deadBody.setHealth(0.0);
                return null;
            }
            if (ordersTypedAt < 0) {
                return typeWhileDead(companion, tick);
            }
            if (!returned) {
                if (companion.body() == deadBody || companion.body() == null || companion.body().isDead()) {
                    return tick - ordersTypedAt > 200 ? end(Outcome.fail("it did not come back; seen " + seen)) : null;
                }
                returned = true;
                heardBeforeReturn = scene.player.heard().size();
                seen.add("back by tick " + tick);
                return null;
            }
            boolean stoppedAfterReturn = scene.heardSince(heardBeforeReturn).stream()
                    .anyMatch(line -> line.startsWith(DemoCompanion.NAME + " has stopped gathering wood"));
            if (!stoppedAfterReturn) {
                return tick - ordersTypedAt > 300 ? end(Outcome.fail("the gather did not run after the return; seen " + seen)) : null;
            }
            seen.add("the gather ran after the return and stopped with no tree in reach, by tick " + tick);
            return end(wrong.isEmpty() ? Outcome.pass(String.join("; ", seen))
                    : Outcome.fail("wrong: " + wrong + " / " + String.join("; ", seen)));
        }

        /** On the first tick its body is dead, its return has begun; the orders are typed on the tick after. */
        private Outcome typeWhileDead(DemoCompanion companion, int tick) {
            if (!deadBody.isDead()) {
                return end(Outcome.fail("the body was not dead after it was killed"));
            }
            expect(!companion.isOnErrand() && companion.waitingJobs() == 0, "after its first dead tick it still had an errand ("
                    + companion.isOnErrand() + ") or " + companion.waitingJobs() + " waiting jobs");
            int heard = scene.player.heard().size();
            scene.type("hold");
            expect(companion.order() == DemoCompanion.Order.HOLD, "a typed hold while dead left the order " + companion.order());
            scene.type("follow");
            expect(companion.order() == DemoCompanion.Order.FOLLOW, "a typed follow while dead left the order " + companion.order());
            scene.type("gather", "wood");
            expect(companion.isOnErrand(), "a typed gather while dead started no errand");
            List<String> lines = scene.heardSince(heard);
            expect(lines.size() == 1 && lines.getFirst().startsWith(DemoCompanion.NAME + " will gather 8 logs"),
                    "while dead the owner heard " + lines);
            expect(companion.body() == deadBody && deadBody.isDead(), "the orders were not all typed while it was dead");
            seen.add("dead from tick " + (tick - 1) + "; hold, follow and gather wood typed at tick " + tick + ", heard " + lines);
            ordersTypedAt = tick;
            return null;
        }

        private void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        private Outcome end(Outcome outcome) {
            scene.demo.removeAll();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return end(Outcome.fail("timed out; wrong " + wrong + "; seen " + seen));
        }
    }
}
