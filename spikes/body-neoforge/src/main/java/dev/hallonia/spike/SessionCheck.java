package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.OwnersHands;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.PutAwayLines;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionWords;
import dev.hallonia.spike.core.SteeredBody;
import dev.hallonia.spike.core.WayTurns;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

/**
 * What the session checks share. Each check makes its own session ({@link CompanionSession}) on the mod's own maker
 * and ground, and drives it with check-only owners ({@link CheckOwner}); the session's log lines and every owner's chat
 * lines go into one list of the check's own, so their order is judged from it. The maker is wrapped by the check only
 * to keep each body made, which it takes out on every way out, a timeout and a throw included; a throw is then passed
 * on to the runner, which records that the check threw. Every expected value is written in the check.
 *
 * <p>All checks of a run share one server and one {@link HeldBodies}: a check judges only its own bodies, by their
 * ids, and its own arena.
 */
abstract class SessionCheck implements Check {
    static final String OVERWORLD = "minecraft:overworld";
    /** The companions' name and the log lines' prefix each check gives its session, as the play start does. */
    static final String NAME = "Ranger";
    static final String LINE_PREFIX = "SPIKE|demo|";
    static final String LINE = "SPIKE|demo|Ranger|";
    static final String JOINING = LINE + "joining: no kept place";
    static final String SPAWNED = LINE + "body spawned";
    static final String WELCOME = "Ranger is your companion.";
    /** Feet on the arena's floor. */
    static final double FEET = Arena.FLOOR_Y + 1;
    final HeldBodies held;
    final CheckAnswers answers = new CheckAnswers();
    /** The session's log lines and every owner's chat lines, in the order they came. */
    final List<String> lines = new ArrayList<>();
    final List<MannequinBody> made = new ArrayList<>();
    private final List<Object> listeners = new ArrayList<>();
    /** The session's clock: it stands still unless a check moves it on. */
    Instant now = Instant.parse("2026-01-01T00:00:00Z");

    SessionCheck(HeldBodies held) {
        this.held = held;
    }

    /** A session of the check's own on the mod's maker and ground, each body made kept for the check. */
    CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session(MinecraftServer server) {
        return session(server, new LevelGround(server));
    }

    /** As {@link #session(MinecraftServer)}, on the ground the check gives it. */
    CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session(MinecraftServer server, Ground ground) {
        return session(server, ground, SessionListener.none());
    }

    /** As {@link #session(MinecraftServer, Ground)}, with one who is told of its companions. */
    CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session(MinecraftServer server, Ground ground,
            SessionListener<ModOwner, SessionCompanion<MannequinBody>> listener) {
        return sessionOn(server, name -> standing -> {
            MannequinBody body = new MannequinMaker(server, name, Skins.DEFAULT_BUILT_IN, held).make(standing)
                    .orElseThrow();
            made.add(body);
            return Optional.of(body);
        }, ground, onBodyMade(), listener);
    }

    /** What is done with each body made: the kit, unless the check's companions have a pack to wear it from. */
    Consumer<MannequinBody> onBodyMade() {
        return IronKit::putOn;
    }

    /**
     * A session as the play start makes it, on this body maker and ground, with the check's clock and log, and what is
     * done with each body made. Its turns at the search for a way are its own: the checks run side by side.
     */
    <B extends BodyLife & BodyPose & SteeredBody> CompanionSession<ModOwner, SessionCompanion<B>> sessionOn(
            MinecraftServer server, Function<String, BodyMaker<B>> bodies, Ground ground, Consumer<B> onBodyMade) {
        return sessionOn(server, bodies, ground, onBodyMade, SessionListener.none());
    }

    private <B extends BodyLife & BodyPose & SteeredBody> CompanionSession<ModOwner, SessionCompanion<B>> sessionOn(
            MinecraftServer server, Function<String, BodyMaker<B>> bodies, Ground ground, Consumer<B> onBodyMade,
            SessionListener<ModOwner, SessionCompanion<B>> listener) {
        SessionWords words = new SessionWords(NAME, LINE_PREFIX, JoinLines::welcome);
        return new CompanionSession<>(words, SessionCompanion.maker(words, bodies, ground,
                WayTurns.unlimited(), onBodyMade, (OwnerSeat<ModOwner> seat) -> new LevelReturn(server, seat),
                lines::add),
                new JoinRule(CompanionSettings.DEFAULTS, () -> now), listener, lines::add,
                CompanionSettings.DEFAULTS.secondLoginWait(), () -> now); // only one check leaves for a second login
    }

    /** The owner's companion's body, if they have a companion and it has a body. */
    static <B extends BodyLife & BodyPose & SteeredBody> Optional<B> bodyOf(
            CompanionSession<ModOwner, SessionCompanion<B>> session, UUID id) {
        return session.companionOf(id).flatMap(SessionCompanion::body);
    }

    /** An owner on the arena's floor at these offsets, facing +X. */
    CheckOwner ownerAt(Arena arena, double dx, double dz) {
        return new CheckOwner(new Position(OVERWORLD, arena.x(dx), FEET, arena.z(dz)), lines);
    }

    @Override
    public void start(Arena arena) {
    }

    /** Every way out lets the scene go: a throw takes the bodies out before it is passed on. */
    @Override
    public final Outcome tick(Arena arena, int tick) {
        try {
            return step(arena, tick);
        } catch (RuntimeException | Error thrown) {
            try {
                letGo(arena.level);
            } catch (RuntimeException | Error whileLettingGo) {
                thrown.addSuppressed(whileLettingGo);
            }
            throw thrown;
        }
    }

    abstract Outcome step(Arena arena, int tick);

    /** Runs a call whose point is that it does not throw: a throw is written as a value, not passed on. */
    boolean noThrow(String call, Runnable work) {
        String threw = thrown(work);
        answers.record(fmt("%s threw: %s (no)", call, threw), threw.equals("no"));
        return threw.equals("no");
    }

    /** What a call threw: "no", or "yes, " and the trouble. The one place these checks catch a throw. */
    static String thrown(Runnable work) {
        try {
            work.run();
            return "no";
        } catch (RuntimeException trouble) {
            return "yes, " + trouble;
        }
    }

    /** Adds a tick's throw, if it threw, to the ticks that threw, as "t" and the tick, then the trouble. */
    static void tickThrew(List<String> threwAt, int tick, String threw) {
        if (!threw.equals("no")) {
            threwAt.add("t" + tick + " " + threw.substring("yes, ".length()));
        }
    }

    Outcome finish(ServerLevel level) {
        letGo(level);
        return answers.outcome();
    }

    /** Until the check ends, whether it passed, failed or threw. */
    final <E extends Event> void hears(EventPriority priority, Class<E> kind, Consumer<E> listener) {
        listeners.add(listener);
        NeoForge.EVENT_BUS.addListener(priority, kind, listener);
    }

    /** Every listener of the check's is taken off the bus; it may put others on. */
    final void stopHearing() {
        listeners.forEach(NeoForge.EVENT_BUS::unregister);
        listeners.clear();
    }

    /** No longer heard, and each body made taken out. Safe to run twice: a body taken out again changes nothing. */
    void letGo(ServerLevel level) {
        stopHearing();
        made.forEach(MannequinBody::takeOutOfTheWorld);
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        answers.cannotStage("timed out");
        return finish(arena.level);
    }

    boolean isHeld(MannequinBody body) {
        return held.holds(body.mannequin().getUUID());
    }

    static String yesNo(boolean answer) {
        return answer ? "yes" : "no";
    }

    /** True if the body is within 1.5 blocks of the place. */
    static boolean isAt(MannequinBody body, double x, double y, double z) {
        return body.mannequin().position().distanceTo(new Vec3(x, y, z)) <= 1.5;
    }

    static UUID idOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A check's own owner: where they stand (facing +X unless turned), whether they sneak or are dead, their respawn
     * point (none unless given), the id they are known by (none unless given), and the chat lines they are told,
     * which go into the check's one list and their own. It can be made to throw: from a given ask of its position on,
     * on every ask from now on, on every ask but being told, or only when told.
     */
    static final class CheckOwner implements ModOwner {
        private final List<String> lines;
        private Position at;
        private boolean sneaking;
        private final List<String> told = new ArrayList<>();
        private int positionsBeforeThrowing = Integer.MAX_VALUE;
        private boolean throwing;
        private boolean throwingWhenTold;
        private boolean throwingWhenAskedIfSneaking;
        private int sneakingThrows;
        private boolean dead;
        private Supplier<Optional<Home>> respawnPoint = Optional::empty;
        private int respawnPointReads;
        private Optional<UUID> knownBy = Optional.empty();
        private CompanionPack pack = new CompanionPack();
        private OwnersHands<ItemStack> hands = (piece, refused) -> {
            refused.accept(piece);
            return PutAwayLines.Place.KEPT;
        };

        CheckOwner(Position at, List<String> lines) {
            this.at = at;
            this.lines = lines;
        }

        void moveTo(Position place) {
            at = place;
        }

        void sneak(boolean sneaks) {
            sneaking = sneaks;
        }

        void die() {
            dead = true;
        }

        /** Their respawn point from now on, asked afresh at each read. */
        void respawnsAt(Supplier<Optional<Home>> point) {
            respawnPoint = point;
        }

        /** The id the game knows them by: what bears it is taken for them, and what it tamed is theirs. */
        void isKnownBy(UUID id) {
            knownBy = Optional.of(id);
        }

        /** What their companion carries: an empty pack unless given one. */
        void has(CompanionPack theirs) {
            pack = theirs;
        }

        /** Who takes what their companion cannot keep: nobody unless given. */
        void hasHands(OwnersHands<ItemStack> theirs) {
            hands = theirs;
        }

        /** How often their respawn point was read, which in play may load its chunk. */
        int respawnPointReads() {
            return respawnPointReads;
        }

        /** The {@code n}th ask of their position from now on throws, and every one after it. */
        void throwFromPositionAsk(int n) {
            positionsBeforeThrowing = n - 1;
        }

        /** Every ask from now on throws, being told included. */
        void throwOnEveryAsk() {
            throwing = true;
            throwingWhenTold = true;
        }

        /** Every ask from now on throws but being told. */
        void throwOnEveryAskButBeingTold() {
            throwing = true;
        }

        /** Being told throws from now on; nothing else does. */
        void throwWhenTold() {
            throwingWhenTold = true;
        }

        /** Only the ask whether they sneak throws from now on, the one that reaches a companion's pose and no more. */
        void throwWhenAskedIfSneaking() {
            throwingWhenAskedIfSneaking = true;
        }

        /** How many times the ask whether they sneak has thrown. */
        int sneakingThrows() {
            return sneakingThrows;
        }

        void stopThrowing() {
            throwing = false;
            throwingWhenTold = false;
            throwingWhenAskedIfSneaking = false;
        }

        /** The lines they were told, in order. */
        List<String> told() {
            return List.copyOf(told);
        }

        @Override
        public Position position() {
            ask();
            if (positionsBeforeThrowing <= 0) {
                throw new IllegalStateException("the check's owner throws when asked where they are");
            }
            positionsBeforeThrowing--;
            return at;
        }

        @Override
        public Facing facing() {
            ask();
            return new Facing(Arena.FACING_PLUS_X, 0.0F);
        }

        @Override
        public boolean isSneaking() {
            ask();
            if (throwingWhenAskedIfSneaking) {
                sneakingThrows++;
                throw new IllegalStateException("the check's owner throws when asked if they sneak");
            }
            return sneaking;
        }

        @Override
        public boolean isDead() {
            ask();
            return dead;
        }

        @Override
        public Optional<Home> respawnPoint() {
            ask();
            respawnPointReads++;
            return respawnPoint.get();
        }

        @Override
        public boolean hasId(UUID entityId) {
            ask();
            return knownBy.filter(entityId::equals).isPresent();
        }

        @Override
        public PutAwayLines.Place take(ItemStack piece, Consumer<ItemStack> refused) {
            ask();
            return hands.take(piece, refused);
        }

        @Override
        public CompanionPack pack() {
            ask();
            return pack;
        }

        @Override
        public void tell(String line) {
            if (throwingWhenTold) {
                throw new IllegalStateException("the check's owner throws when told");
            }
            lines.add(line);
            told.add(line);
        }

        private void ask() {
            if (throwing) {
                throw new IllegalStateException("the check's owner throws at every ask");
            }
        }
    }
}
