package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.PassingOwner;
import dev.hallonia.spike.paper.owner.SeatedOwner;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.player.PlayerOwner;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The plugin on the core's session, through the demo's own join and quit handlers, tick and stop, with stand-ins for
 * the
 * players (#260): a companion who throws on a join, on a leave, on a tick and at the stop, and a second join with no
 * quit before it. The session's rules have the core's unit tests; these hold them over the plugin's own companion and
 * body. Each companion is play's own; it throws through what the check gives it, its owner or where its event lines
 * go.
 */
final class SessionTroubleChecks {
    private static final String COULD_NOT_JOIN = "Ranger could not join you because of a problem on the server."
            + " Leave and join again to try once more.";
    static final String IN_TROUBLE = "Ranger has run into a problem and may not respond.";
    static final String LINE = "HALLONIA|demo|Ranger|";
    private static final String TAKE_OUT_THREW = LINE + "taking the body out threw; it is kept and taken out again";
    /** The event line of a companion whose errand ends with it, as it is taken out and before its body is. */
    private static final String AS_IT_IS_TAKEN_OUT = "errand ended early: chores";

    private SessionTroubleChecks() {
    }

    static List<Check> all() {
        return List.of(new JoinThatThrows(), new JoinWhoseLogThrows(), new LeaveThatThrows(), new TickThatThrows(),
                new SecondJoin(), new StopWithOneThatThrows(), new SecondLoginKeepsTheCompanion(),
                new SecondLoginKeepsTheDoubt());
    }

    /** What makes one owner's companions throw; nothing until a check says so. */
    static final class Fault {
        /** The companion's own event line that throws, once. */
        private String onEvent;
        /** Every question the companion asks its owner throws. */
        private boolean onEveryAsk;
        /** Every event line of the companion that starts so throws, so that a part of its tick fails on every tick. */
        String onEveryEventStarting;
        int thrown;
        /** Every event line the companion said, in order, whether it threw or not. */
        final List<String> seen = new ArrayList<>();
        /** How often the companion asked its owner anything: it grows only while the companion is ticked. */
        private int asked;
    }

    abstract static class Trouble implements Check {
        final List<String> wrong = new ArrayList<>();
        /** The plugin's log lines that carry a throw this check staged, each with its level, in order. */
        final List<String> logged = new ArrayList<>();
        private final Map<UUID, Fault> faults = new HashMap<>();
        private final Handler capture = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                if (entry.getThrown() != null && id().equals(entry.getThrown().getMessage())) {
                    logged.add(entry.getLevel() + " " + entry.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Arena arena;
        DemoMode demo;

        abstract void begin();

        @Override
        public final void start(Arena arena) {
            this.arena = arena;
            SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            plugin.getLogger().addHandler(capture);
            demo = new DemoMode(plugin, makers(), loop(), settings(), clock(), CheckRecordFolders.fresh(),
                    CheckDemoRecord.DEFAULT);
            begin();
        }

        /** The AI loop's side the demo tells; nobody, unless a check says so. */
        LoopCompanions loop() {
            return LoopCompanions.NONE;
        }

        /** The demo's settings; the defaults, unless a check gives its own. */
        CompanionSettings settings() {
            return CompanionSettings.DEFAULTS;
        }

        /** The demo's clock; the system's, unless a check gives its own. */
        InstantSource clock() {
            return InstantSource.system();
        }

        /**
         * How each pack slot of a replacement is written: plain, unless a check says a slot refuses. The staged fault
         * of an owner reaches a replacement too: its event lines go through the same {@link Fault} as the old one's.
         */
        PackHandOver.PackWrite packWrite = PackHandOver.PLAIN;
        /** How each such slot is looked at after it was written: plain, unless a check says it throws. */
        PackHandOver.PackLook packLook = PackHandOver.PLAIN_LOOK;

        private StoredPackMaker makers() {
            return new MakerLikePlays(new CompanionMaker(arena.held, arena.beds, DemoMode.COMPANION_NAME, event -> { },
                    StartingItems.KIT_AND_BREAD, UnaryOperator.identity(), PackHandOver.PLAIN, PackHandOver.PLAIN_LOOK)) {
                @Override
                public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
                    return new DemoCompanion(arena.held, arena.beds, name(), ownerIn(seat), eventsOf(seat), StartingItems.KIT_AND_BREAD);
                }

                @Override
                public DemoCompanion makeAsItWent(OwnerSeat<PlayerOwner> seat, Restored<ItemStack> items,
                                                  CompanionRecord record) {
                    DemoCompanion next = DemoCompanion.keepingThePack(arena.held, arena.beds, name(), ownerIn(seat),
                            eventsOf(seat), UnaryOperator.identity());
                    next.isAsItWent(items, record, PackHandOver.PLAIN, PackHandOver.PLAIN_LOOK);
                    return next;
                }

                @Override
                public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat,
                                                                          DemoCompanion old) {
                    DemoCompanion next = DemoCompanion.replacing(arena.held, arena.beds, name(), ownerIn(seat),
                            eventsOf(seat), old);
                    Optional<Replacement<DemoCompanion>> made = CompanionReplacement.make(old, next, packWrite,
                            packLook);
                    made.map(Replacement::member).map(DemoCompanion::body).ifPresent(arena::track);
                    return made;
                }
            };
        }

        private Fault faultOf(OwnerSeat<PlayerOwner> seat) {
            return faultOf(seat.login().player().getUniqueId());
        }

        /** The owner as the companion asks them: each question is counted, and throws while the fault says so. */
        private Owner ownerIn(OwnerSeat<PlayerOwner> seat) {
            Fault fault = faultOf(seat);
            Owner seated = new SeatedOwner(seat);
            return new PassingOwner() {
                @Override
                public Owner owner() {
                    fault.asked++;
                    if (fault.onEveryAsk) {
                        throw staged(fault);
                    }
                    return seated;
                }
            };
        }

        /** Where the companion's event lines go: each is noted, and throws if the fault says so. */
        private SessionLog eventsOf(OwnerSeat<PlayerOwner> seat) {
            Fault fault = faultOf(seat);
            return event -> {
                fault.seen.add(event);
                if (event.equals(fault.onEvent)) {
                    fault.onEvent = null;
                    throw staged(fault);
                }
                if (fault.onEveryEventStarting != null && event.startsWith(fault.onEveryEventStarting)) {
                    throw staged(fault);
                }
            };
        }

        private IllegalStateException staged(Fault fault) {
            fault.thrown++;
            return new IllegalStateException(id());
        }

        final Fault faultOf(UUID owner) {
            return faults.computeIfAbsent(owner, anyone -> new Fault());
        }

        final StandInPlayer playerAt(double dx) {
            return new StandInPlayer(arena.at(dx, 0, Arena.FACING_PLUS_X));
        }

        /** The same player's next login, at 4.0, with the container the login before left. */
        final StandInPlayer nextLoginOf(StandInPlayer before) {
            StandInPlayer next = new StandInPlayer(arena.at(4.0, 0, Arena.FACING_PLUS_X), StandInPlayer.NAME,
                    before.id());
            next.withTheContainerOf(before);
            return next;
        }

        static int diamondsOf(DemoCompanion companion) {
            return StoredPack.carried(companion).values().stream().filter(item -> item.getType() == Material.DIAMOND)
                    .mapToInt(ItemStack::getAmount).sum();
        }

        /** The demo's join handler; the body made, if any, is tracked, so that it is gone after the check. */
        final DemoCompanion join(StandInPlayer player) {
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            DemoCompanion companion = demo.of(player.id());
            if (companion != null && companion.body() != null) {
                arena.track(companion.body());
            }
            return companion;
        }

        final void quit(StandInPlayer player) {
            demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
        }

        /** The demo's kick handler, for a kick whose cause is a second login of the same account. */
        final void kickForASecondLogin(StandInPlayer player) {
            demo.onKick(new PlayerKickEvent(player.asPlayer(), Component.empty(), Component.empty(),
                    PlayerKickEvent.Cause.DUPLICATE_LOGIN));
        }

        final void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        /** As {@link #expect}, for work that must not let a throw out. */
        final void noThrow(String doing, Runnable work) {
            try {
                work.run();
            } catch (RuntimeException thrown) {
                wrong.add(doing + " threw out of the demo: " + thrown);
            }
        }

        final int bodiesInTheArena() {
            return arena.world.getNearbyEntitiesByType(Mannequin.class, arena.at(0, 0, 0.0F), 20.0).size();
        }

        final Outcome finish(String whatWasDone) {
            end();
            return wrong.isEmpty() ? Outcome.pass(whatWasDone) : Outcome.fail("wrong: " + String.join("; ", wrong)
                    + "; logged " + logged);
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            end();
            return Outcome.fail("timed out; wrong so far: " + wrong);
        }

        @Override
        public final void onThrow(Arena arena) {
            end();
        }

        /** What a check of its own takes back, however it ends. */
        void whenItEnds() {
        }

        private void end() {
            whenItEnds();
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture);
            demo.removeAll();
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }
    }

    /**
     * A join that cannot be completed (the welcome line throws once the body stands; the binding with a roll-back that
     * works has the core's unit tests, the scene has no seam for it) takes the companion out, body and all, and says
     * the approved line.
     */
    private static final class JoinThatThrows extends Trouble {
        @Override
        public String id() {
            return "demo_join_that_throws_is_contained";
        }

        @Override
        public String claim() {
            return "A join whose welcome line throws once the body stands: logged once, no companion"
                    + " and no body (the one made is taken out again)"
                    + " left for that player, who is told the approved line and nothing else; the other player's"
                    + " companion is untouched; joining again gives a companion with one kit, the same as the other's";
        }

        @Override
        void begin() {
            StandInPlayer other = playerAt(-10.0);
            DemoCompanion othersCompanion = join(other);
            Mannequin othersBody = othersCompanion.body();
            StandInPlayer player = playerAt(4.0);
            player.throwOnTheNextMessage(id());
            noThrow("the join", () -> join(player));
            expect(player.messagesThrown() == 1, "the throw was not staged");
            expect(demo.of(player.id()) == null, "a companion is left");
            expect(bodiesInTheArena() == 1, bodiesInTheArena() + " bodies in the arena, not the other player's 1");
            expect(player.heard().equals(List.of(COULD_NOT_JOIN)), "the player heard " + player.heard());
            expect(logged.stream().filter(("SEVERE " + LINE + "joining threw; the companion is taken out")::equals)
                    .count() == 1, "the join's line is not logged once: " + logged);
            expect(demo.of(other.id()) == othersCompanion && othersCompanion.body() == othersBody
                    && othersBody.isValid(),
                    "the other player's companion is not as it was");
            quit(player);
            DemoCompanion again = join(player);
            expect(again != null && again.body() != null && again.body().isValid(),
                    "joining again gave no companion and body");
            expect(again != null && StoredPack.carried(again).equals(StoredPack.carried(othersCompanion)),
                    "joining again gave another pack than one kit");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("the player heard only the approved line, 0 bodies left; logged " + logged);
        }
    }

    /** A join whose log line throws as the body stands: it stands and is bound, so the join is complete (#442). */
    private static final class JoinWhoseLogThrows extends Trouble {
        @Override
        public String id() {
            return "demo_join_whose_log_throws_is_logged_and_the_companion_stays";
        }

        @Override
        public String claim() {
            return "A join whose companion's log line throws as its body stands: the throw is logged as its own line,"
                    + " the companion stays with its body and the player is welcomed, not told it could not join;"
                    + " the other player's companion is untouched";
        }

        @Override
        void begin() {
            StandInPlayer other = playerAt(-10.0);
            DemoCompanion othersCompanion = join(other);
            StandInPlayer player = playerAt(4.0);
            Fault fault = faultOf(player.id());
            fault.onEvent = "body spawned";
            DemoCompanion companion = join(player);
            expect(fault.thrown == 1, "the throw was not staged");
            expect(companion != null && demo.of(player.id()) == companion, "the companion is not the player's");
            expect(companion != null && companion.body() != null && companion.body().isValid(), "it has no body");
            expect(bodiesInTheArena() == 2, bodiesInTheArena() + " bodies in the arena, not 2");
            expect(player.heard().equals(List.of(JoinLines.welcome(DemoMode.COMPANION_NAME, CompanionCommand.HELP))),
                    "the player heard " + player.heard());
            expect(fault.seen.stream().anyMatch(line -> line.contains("logging it threw")),
                    "the throw has no line of its own: " + fault.seen);
            expect(demo.of(other.id()) == othersCompanion && othersCompanion.body().isValid(),
                    "the other player's companion is not as it was");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("the player was welcomed; the log's throw has its own line; 2 bodies");
        }
    }

    private static final class LeaveThatThrows extends Trouble {
        @Override
        public String id() {
            return "demo_leave_that_throws_keeps_nothing_of_the_visit";
        }

        @Override
        public String claim() {
            return "A leave whose companion throws as it is taken out: logged once, the companion no longer the"
                    + " player's,"
                    + " nothing kept from that visit and the place kept before it forgotten (issue 454), the other"
                    + " player's companion untouched; what went into the pack since the last tick is in the owner's"
                    + " record, and the next join brings another companion with it, once";
        }

        @Override
        void begin() {
            StandInPlayer other = playerAt(-10.0);
            DemoCompanion othersCompanion = join(other);
            Mannequin othersBody = othersCompanion.body();
            StandInPlayer player = playerAt(4.0);
            join(player);
            quit(player);
            Location before = demo.keptPlaceOf(player.id()).orElseThrow();
            DemoCompanion companion = join(player);
            Location elsewhere = before.clone().add(3.0, 0.0, 0.0);
            expect(companion.body().teleport(elsewhere) && companion.body().getLocation().distance(elsewhere) < 0.01,
                    "the body was not moved, so the two places are the same");
            expect(companion.start(new LoopChecks.Chores("chores")), "the errand was not taken on");
            companion.pack().getInventory().addItem(new ItemStack(Material.DIAMOND, 3));
            faultOf(player.id()).onEvent = AS_IT_IS_TAKEN_OUT;
            noThrow("the leave", () -> quit(player));
            expect(faultOf(player.id()).thrown == 1, "the throw was not staged");
            expect(demo.of(player.id()) == null, "the companion is still the player's");
            expect(demo.keptPlaceOf(player.id()).isEmpty(), "a place is kept: " + demo.keptPlaceOf(player.id()));
            expect(logged.equals(List.of("SEVERE " + TAKE_OUT_THREW)), "the log");
            expect(demo.of(other.id()) == othersCompanion && othersCompanion.body() == othersBody
                    && othersBody.isValid(),
                    "the other player's companion is not as it was");
            expect(StoredPack.count(player, Material.DIAMOND) == 3, "diamonds in the record after the leave: "
                    + StoredPack.count(player, Material.DIAMOND) + ", not 3");
            DemoCompanion next = join(player);
            expect(next != null && next != companion && diamondsOf(next) == 3,
                    "the next join did not bring another companion with the 3 diamonds");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("no place is kept, the visit before's forgotten; the 3 diamonds came with the next join;"
                    + " logged " + logged);
        }
    }

    private static final class TickThatThrows extends Trouble {
        private static final int THROWS_FROM = 5;
        private static final int THROWS_UNTIL = 15;
        private static final int VERDICT_AT = 25;
        private StandInPlayer player;
        private StandInPlayer other;
        private DemoCompanion companion;
        private DemoCompanion othersCompanion;
        private Mannequin body;
        /** What the other companion had asked as the trouble began, and as it ended. */
        private int othersAskedBefore;
        private int othersAskedAfter;
        /** The ticks in which something threw. One tick can throw more than once, as each part of it is run. */
        private int ticksThatThrew;

        @Override
        public String id() {
            return "demo_tick_that_throws_is_told_once_and_the_companion_kept";
        }

        @Override
        public String claim() {
            return "A companion whose tick throws for 10 ticks is kept, body and all, and ticked again in each;"
                    + " logged once;"
                    + " its owner is told the warning line once, word for word, and nothing more while it lasts"
                    + " or after; the other player's companion carries on and its owner is told nothing";
        }

        @Override
        void begin() {
            player = playerAt(4.0);
            other = playerAt(-10.0);
            companion = join(player);
            othersCompanion = join(other);
            body = companion.body();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            Fault fault = faultOf(player.id());
            fault.onEveryAsk = tick >= THROWS_FROM && tick < THROWS_UNTIL;
            if (tick == THROWS_FROM) {
                othersAskedBefore = faultOf(other.id()).asked;
            }
            int thrownBefore = fault.thrown;
            noThrow("tick " + tick, demo::tick);
            if (fault.thrown > thrownBefore) {
                ticksThatThrew++;
            }
            if (tick == THROWS_UNTIL - 1) {
                othersAskedAfter = faultOf(other.id()).asked;
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expect(ticksThatThrew == THROWS_UNTIL - THROWS_FROM, "threw in " + ticksThatThrew
                    + " ticks, not in each of 10");
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid(),
                    "the companion or its body is not the one from before");
            expect(player.heard().size() == 2 && player.heard().getLast().equals(IN_TROUBLE),
                    "the player heard " + player.heard());
            expect(othersAskedAfter >= othersAskedBefore + THROWS_UNTIL - THROWS_FROM,
                    "the other companion was not ticked in each of the 10");
            expect(other.heard().size() == 1, "the other player heard " + other.heard());
            expect(demo.of(other.id()) == othersCompanion && othersCompanion.body().isValid(),
                    "the other player's companion is not as it was");
            expect(logged.equals(List.of("SEVERE " + LINE + "its tick threw; the other companions carry on, and"
                    + " this is not logged again while it lasts")), "the log");
            return finish("threw in " + ticksThatThrew + " ticks, " + fault.thrown + " times in all;"
                    + " the owner heard \"" + player.heard().getLast()
                    + "\" once;"
                    + " logged " + logged);
        }
    }

    private static final class SecondJoin extends Trouble {
        private static final int NEW_LOGIN_SNEAKS_AT = 5;
        private static final int OLD_LOGIN_SNEAKS_AT = 10;
        private static final int VERDICT_AT = 15;
        private StandInPlayer oldLogin;
        private StandInPlayer newLogin;
        private DemoCompanion companion;
        private Mannequin body;

        @Override
        public String id() {
            return "demo_second_join_keeps_the_companion";
        }

        @Override
        public String claim() {
            return "A second join of the same player with no quit before it keeps the companion: the same one,"
                    + " the same one"
                    + " body, what it carried still in its pack; it answers the new login, whose sneaking it"
                    + " follows and not the old one's; the new login is told the greeting, and then that the pack is"
                    + " as it was at the last save";
        }

        @Override
        void begin() {
            oldLogin = playerAt(0.0);
            newLogin = new StandInPlayer(arena.at(0.0, 0, Arena.FACING_PLUS_X), StandInPlayer.NAME, oldLogin.id());
            companion = join(oldLogin);
            body = companion.body();
            companion.pack().getInventory().addItem(new ItemStack(Material.DIAMOND, 3));
            // The old login never quits, so it leaves no image: the container the new one comes with has the word. A
            // tick writes the diamonds into it first.
            noThrow("the tick before the second join", demo::tick);
            newLogin.withTheContainerOf(oldLogin);
            noThrow("the second join", () -> join(newLogin));
            expect(demo.of(newLogin.id()) == companion, "the companion is not the first join's");
            expect(newLogin.heardLineStarting("Ranger is your companion. /companion follow"), "no greeting: "
                    + newLogin.heard());
            expect(newLogin.heard().size() == 2
                    && newLogin.heard().getLast().equals(JoinLines.asAtTheLastSave(DemoMode.COMPANION_NAME)),
                    "the new login heard " + newLogin.heard());
            expect(oldLogin.heard().size() == 1, "the old login heard " + oldLogin.heard());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            newLogin.sneak(tick >= NEW_LOGIN_SNEAKS_AT && tick < OLD_LOGIN_SNEAKS_AT);
            oldLogin.sneak(tick >= OLD_LOGIN_SNEAKS_AT);
            demo.tick();
            Pose pose = demo.of(newLogin.id()).body().getPose();
            if (tick == OLD_LOGIN_SNEAKS_AT - 1) {
                expect(pose == Pose.SNEAKING, "with the new login sneaking the pose was " + pose);
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expect(pose == Pose.STANDING, "with only the old login sneaking the pose was " + pose);
            expect(companion.body() == body && body.isValid() && bodiesInTheArena() == 1,
                    "not the one body of the first join; " + bodiesInTheArena() + " in the arena");
            expect(diamondsOf(companion) == 3, diamondsOf(companion) + " diamonds in its pack, not 3");
            return finish("the same companion and body, 1 in the arena, its 3 diamonds kept, its pose the new"
                    + " login's");
        }
    }

    private static final class StopWithOneThatThrows extends Trouble {
        @Override
        public String id() {
            return "demo_stop_with_one_that_throws_ends_the_others";
        }

        @Override
        public String claim() {
            return "At the stop, with three companions, the first of them throwing as it is taken out: logged"
                    + " once, the"
                    + " other two bodies gone, no companion left, and the operator rights of all three players"
                    + " taken back; what went into each pack since the last tick is in its own owner's record";
        }

        /** The ids are the check's own, 1 to 3, so that the companion that throws is the first the stop comes to. */
        @Override
        void begin() {
            List<StandInPlayer> players = new ArrayList<>();
            List<Mannequin> bodies = new ArrayList<>();
            for (int number = 1; number <= 3; number++) {
                StandInPlayer player = new StandInPlayer(arena.at(-14.0 + 6.0 * number, 0, Arena.FACING_PLUS_X),
                        StandInPlayer.NAME, new UUID(0L, number));
                players.add(player);
                bodies.add(join(player).body());
                expect(player.isOperator(), "player " + number + " was not made an operator");
            }
            UUID first = players.getFirst().id();
            expect(demo.all().iterator().next() == demo.of(first), "the one that throws is not the first");
            expect(demo.of(first).start(new LoopChecks.Chores("chores")), "the errand was not taken on");
            // As many as the player's number, so that a record written to another owner shows.
            for (int number = 1; number <= 3; number++) {
                demo.of(players.get(number - 1).id()).pack().getInventory()
                        .addItem(new ItemStack(Material.DIAMOND, number));
            }
            faultOf(first).onEvent = AS_IT_IS_TAKEN_OUT;
            noThrow("the stop", demo::removeAll);
            expect(faultOf(first).thrown == 1, "the throw was not staged");
            expect(!bodies.get(1).isValid() && !bodies.get(2).isValid(), "a body of the other two is still in"
                    + " the world");
            expect(demo.all().isEmpty(), demo.all().size() + " companions left");
            expect(players.stream().noneMatch(StandInPlayer::isOperator), "a player is still an operator");
            expect(logged.equals(List.of("SEVERE " + TAKE_OUT_THREW)), "the log");
            List<Integer> stored = players.stream().map(player -> StoredPack.count(player, Material.DIAMOND)).toList();
            expect(stored.equals(List.of(1, 2, 3)), "diamonds in the three records: " + stored);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("the other two bodies gone, 0 operators left, each record as its pack was; logged "
                    + logged);
        }
    }

    private static final class SecondLoginKeepsTheCompanion extends Trouble {
        private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
        private static final Duration LIMIT = CompanionSettings.DEFAULTS.secondLoginWait();
        private Instant now = START;
        /** What the AI loop's side was told about the companion, in order: the made, the waits, the back, the ended. */
        private final List<String> told = new ArrayList<>();

        @Override
        public String id() {
            return "demo_second_login_keeps_the_companion_until_the_limit";
        }

        @Override
        public String claim() {
            return "A leave caused by a second login (a kick with that cause, then the quit) keeps the companion:"
                    + " one body still there and counted once, not ticked, a meal under way given up with the food back"
                    + " in the pack, uneaten, and nothing in use, the AI loop's side told that it waits, the operator"
                    + " right taken back; a join of the same id in time has the same companion, the same"
                    + " body and its 3 diamonds, the loop told it is back, the right given; a second such leave runs"
                    + " out at the limit by the check's clock, and then there is no companion and no body";
        }

        @Override
        LoopCompanions loop() {
            return (LoopCompanions) Proxy.newProxyInstance(LoopCompanions.class.getClassLoader(),
                    new Class<?>[] {LoopCompanions.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "made", "waits", "isBack", "ended" -> told.add(method.getName());
                            default -> {
                            }
                        }
                        try {
                            return method.invoke(LoopCompanions.NONE, args);
                        } catch (InvocationTargetException thrown) {
                            throw thrown.getCause();
                        }
                    });
        }

        @Override
        InstantSource clock() {
            return () -> now;
        }

        private static int applesIn(DemoCompanion companion) {
            int count = 0;
            for (ItemStack stack : companion.pack().getInventory().getContents()) {
                if (stack != null && stack.getType() == Material.GOLDEN_APPLE) {
                    count += stack.getAmount();
                }
            }
            return count;
        }

        @Override
        void begin() {
            StandInPlayer player = playerAt(4.0);
            DemoCompanion companion = join(player);
            Mannequin body = companion.body();
            companion.pack().getInventory().addItem(new ItemStack(Material.DIAMOND, 3));
            expect(player.isOperator(), "joining did not make the player an operator");
            expect(told.equals(List.of("made")), "the loop's side was told " + told);
            // Hurt to under half its health, it wants a golden apple, and is eating one as the wait begins.
            body.setHealth(8.0);
            companion.pack().getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 1));
            int apples = applesIn(companion);
            for (int tries = 0; tries < 5 && !body.hasActiveItem(); tries++) {
                noThrow("a tick before the leave", demo::tick);
            }
            expect(body.hasActiveItem() && applesIn(companion) == apples - 1, "cannot stage: it is not eating an"
                    + " apple taken from the pack; apples " + applesIn(companion) + " of " + apples);

            kickForASecondLogin(player);
            quit(player);
            expect(!player.isOperator(), "the leave for a second login left the operator right");
            expect(!body.hasActiveItem(), "the body is still using an item while it waits");
            expect(applesIn(companion) == apples, "the apple is not back in the pack, or was eaten; apples "
                    + applesIn(companion) + " of " + apples);
            expect(demo.of(player.id()) == companion && companion.body() == body && body.isValid()
                    && bodiesInTheArena() == 1, "not the one body still there; " + bodiesInTheArena() + " in the"
                    + " arena");
            int askedBefore = faultOf(player.id()).asked;
            noThrow("a tick while it waits", demo::tick);
            expect(faultOf(player.id()).asked == askedBefore, "the companion was ticked while it waits");
            expect(told.equals(List.of("made", "waits")), "the loop's side was told " + told);

            now = START.plusSeconds(60);
            StandInPlayer again = nextLoginOf(player);
            noThrow("the second login's join", () -> join(again));
            expect(again.isOperator(), "the second login was not made an operator");
            expect(demo.of(again.id()) == companion && companion.body() == body && body.isValid()
                    && bodiesInTheArena() == 1, "not the same companion and body; " + bodiesInTheArena() + " in the"
                    + " arena");
            expect(diamondsOf(companion) == 3, diamondsOf(companion) + " diamonds in its pack, not 3");
            expect(told.equals(List.of("made", "waits", "isBack")), "the loop's side was told " + told);
            noThrow("a tick after the join", demo::tick);
            expect(faultOf(player.id()).asked > askedBefore, "the companion is not ticked after the join");

            kickForASecondLogin(again);
            quit(again);
            expect(!again.isOperator(), "the second leave for a second login left the operator right");
            now = START.plusSeconds(60).plus(LIMIT).minusSeconds(1);
            noThrow("a tick a second short of the limit", demo::tick);
            expect(demo.of(player.id()) == companion && body.isValid(), "ended a second short of the limit, or"
                    + " by the first wait's time");
            now = START.plusSeconds(60).plus(LIMIT);
            noThrow("the tick at the limit", demo::tick);
            expect(demo.of(player.id()) == null, "the companion is still the player's at the limit");
            expect(!body.isValid() && bodiesInTheArena() == 0, "a body is left; " + bodiesInTheArena() + " in the"
                    + " arena");
            expect(told.equals(List.of("made", "waits", "isBack", "waits", "ended")), "the loop's side was told "
                    + told);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("one body kept and counted once, not ticked while it waited, its meal given up and the apple"
                    + " back in the pack, its 3 diamonds kept; the"
                    + " loop told " + told + "; gone at the limit");
        }
    }

    /**
     * What ends items in doubt, with a wait that is not the default, so that a typed number in the line would show. The
     * doubt ends with the companion; the pack is in the record and comes with the next one, as the line says.
     */
    private static final class SecondLoginKeepsTheDoubt extends Trouble {
        private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
        private static final int WAIT = 45;
        private static final String IN_DOUBT_LINE = "Something went wrong as Ranger moved items, so some may be missing"
                + " or doubled. Ranger has stopped work and moves no more items; they still follow and fight. Take what"
                + " you need from their pack. If you are an operator, /companion fresh ends this and keeps the pack,"
                + " once it says \"Ranger is as new\". Logging out and back in ends it too, and keeps the pack as it"
                + " was last saved; after a second login, once the server stops waiting for you (45 seconds).";
        private Instant now = START;

        @Override
        public String id() {
            return "demo_items_in_doubt_last_through_a_quick_second_login_and_end_past_the_wait";
        }

        @Override
        public String claim() {
            return "With second-login-wait-seconds at 45 and items in doubt: a second login back after 44 seconds has"
                    + " the same companion with its 3 diamonds, still in doubt, which refuses a job with the line that"
                    + " names the 45 seconds; one away for 45 seconds has another companion, with the 3 diamonds and"
                    + " not in doubt, which takes a job; after an ordinary quit the next join has another one at once,"
                    + " with the 3 diamonds and not in doubt";
        }

        @Override
        CompanionSettings settings() {
            return new CompanionSettings(CompanionSettings.DEFAULTS.keptPlaceMinutes(), WAIT);
        }

        @Override
        InstantSource clock() {
            return () -> now;
        }

        private static boolean hasTheDiamonds(DemoCompanion companion) {
            return diamondsOf(companion) == 3;
        }

        @Override
        void begin() {
            StandInPlayer first = playerAt(4.0);
            DemoCompanion companion = join(first);
            companion.pack().getInventory().addItem(new ItemStack(Material.DIAMOND, 3));
            OneMoveChecks.putInDoubt(companion.pack());
            expect(first.heard().getLast().equals(IN_DOUBT_LINE), "the owner heard " + first.heard());

            kickForASecondLogin(first);
            quit(first);
            now = START.plusSeconds(WAIT - 1);
            noThrow("a tick a second short of the wait", demo::tick);
            StandInPlayer inside = nextLoginOf(first);
            noThrow("the join inside the wait", () -> join(inside));
            expect(demo.of(first.id()) == companion && companion.pack().moves().inDoubt() && hasTheDiamonds(companion),
                    "inside the wait: not the same companion, in doubt, with its diamonds");
            expect(!companion.start(new LoopChecks.Chores("chores")), "inside the wait a job was taken on");
            expect(!inside.heard().isEmpty() && inside.heard().getLast().equals(IN_DOUBT_LINE),
                    "the second login heard " + inside.heard());

            kickForASecondLogin(inside);
            quit(inside);
            now = now.plusSeconds(WAIT);
            noThrow("the tick at the end of the wait", demo::tick);
            expect(demo.of(first.id()) == null, "the companion is still there at the end of the wait");
            StandInPlayer past = nextLoginOf(inside);
            DemoCompanion next = join(past);
            expect(next != null && next != companion && !next.pack().moves().inDoubt() && hasTheDiamonds(next),
                    "past the wait: not another companion, without doubt and with the diamonds");
            expect(next != null && next.start(new LoopChecks.Chores("chores")), "past the wait a job was refused");

            if (next != null) {
                OneMoveChecks.putInDoubt(next.pack());
            }
            quit(past);
            expect(demo.of(first.id()) == null, "the companion is still there after an ordinary quit");
            DemoCompanion last = join(nextLoginOf(past));
            expect(last != null && last != next && !last.pack().moves().inDoubt() && hasTheDiamonds(last),
                    "after an ordinary quit: not another companion, without doubt and with the diamonds");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return finish("in doubt with its diamonds after 44 seconds of a second login, another one without doubt"
                    + " after 45, and after an ordinary quit at once");
        }
    }
}
