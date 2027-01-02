package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.Checks.fmt;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.paper.body.Appearance;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.body.MannequinMaker;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.world.WorldGround;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * HAL-DEF-34: a body whose spawn another plugin cancels. The same id, scene and expected values as the mod's check of
 * that name, with Paper's own event and chunk calls.
 *
 * <p>In a far chunk of its own, held by the check's plugin ticket, a {@link BodyPresence} on Paper's own
 * {@link MannequinMaker} and {@link WorldGround} arrives on scene tick 0, with do-nothing body changes and death return
 * and a check-only owner standing in that chunk. A listener of the check's own cancels the spawn of each companion's
 * body in that chunk, as a protection plugin does, through scene tick 199, and lets every one through after that. The
 * presence's {@code tick()} runs once on each scene tick from 1 to 450.
 *
 * <p>Judged, each expected value written here: a body asked for on scene ticks 0, 20, 60 and 140, each refused, and on
 * 300, where it stands; two lines in the log, the refusal and "body spawned", so none of a spawn or an unload that was
 * not; the owner told once; the same line given for a typed word while refused, and none after; no refused body's id
 * held; one companion mannequin in the chunk at the end, here. On every way out, a throw and a timeout included, the
 * listener is taken off, the body taken out and the chunk let go.
 *
 * @platform.paper chunk-full-by-scene: the scene's far chunk is loaded to full by World#getChunkAt and held by
 *     World#addPluginChunkTicket, as in BodyMadeAsItsChunkBecomesFullCheck.
 */
final class PresenceWaitsWhileRefusedCheck implements Check, Listener {
    private static final String NAME = "Ranger";
    private static final String REFUSED = "HALLONIA|error|body-refused|";
    private static final String SPAWNED = "body spawned";
    /** The listener cancels on scene ticks 0 to 199. */
    private static final int REFUSING_TICKS = 200;
    /** The scene's last tick, where it is judged: a body that stands from tick 300 has stayed 100 ticks by then. */
    private static final int TICKS = 450;
    private static final List<Integer> ASKED_ON = List.of(0, 20, 60, 140, 300);
    /** The middle of a far chunk no other check uses. */
    private static final int X = -200_000 + 8;
    private static final int Z = 64_000 + 8;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;
    private final List<String> answers = new ArrayList<>();
    /** The scene ticks on which the presence asked its maker for a body. */
    private final List<Integer> askedOn = new ArrayList<>();
    private final List<MannequinBody> made = new ArrayList<>();
    private final List<UUID> refused = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private StandInOwner owner;
    private BodyPresence<MannequinBody> presence;
    private Optional<String> lineWhileRefused = Optional.empty();
    private int sceneTick;
    private boolean asExpected = true;
    private String notStaged;
    private boolean held;

    static List<Check> all() {
        return List.of(new PresenceWaitsWhileRefusedCheck());
    }

    @Override
    public String id() {
        return "presence_waits_while_a_body_is_refused";
    }

    @Override
    public String claim() {
        return "A body whose spawn another plugin cancels is logged and told as refused, once, never as spawned or"
                + " unloaded; it is tried after waits doubling from 20 ticks, and stands once the plugin lets it";
    }

    @Override
    public int timeoutTicks() {
        return TICKS + 40;
    }

    @Override
    public void start(Arena arena) {
    }

    /** As a protection plugin would, but for the companion's bodies in this scene's chunk only. */
    @EventHandler
    public void onSpawn(CreatureSpawnEvent event) {
        Location at = event.getLocation();
        if (sceneTick < REFUSING_TICKS && Companions.isCompanion(event.getEntity())
                && at.getBlockX() >> 4 == CHUNK_X && at.getBlockZ() >> 4 == CHUNK_Z) {
            refused.add(event.getEntity().getUniqueId());
            event.setCancelled(true);
        }
    }

    /** Every way out lets the scene go: a throw lets it go before it is passed on. */
    @Override
    public Outcome tick(Arena arena, int tick) {
        try {
            return step(arena.world, tick);
        } catch (RuntimeException | Error thrown) {
            letGoAfter(thrown, arena.world);
            throw thrown;
        }
    }

    private Outcome step(World world, int tick) {
        sceneTick = tick - 1;
        if (sceneTick == 0) {
            return arrive(world);
        }
        presence.tick();
        if (sceneTick == REFUSING_TICKS - 1) {
            lineWhileRefused = presence.refusedLine();
        }
        if (sceneTick < TICKS) {
            return null;
        }
        judge(world);
        return finish(world);
    }

    private Outcome arrive(World world) {
        if (world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            notStaged = "the far chunk is full before the scene loads it";
            return finish(world);
        }
        world.getChunkAt(CHUNK_X, CHUNK_Z);
        world.addPluginChunkTicket(CHUNK_X, CHUNK_Z, JavaPlugin.getPlugin(SpikePlugin.class));
        held = true;
        Checks.listen(this);
        owner = new StandInOwner(new Location(world, X + 0.5, world.getHighestBlockYAt(X, Z) + 1, Z + 0.5, 0.0F, 0.0F));
        Sleep sleep = SleepScene.whereEveryBedIsAllowed(
                JavaPlugin.getPlugin(SpikePlugin.class).bedMarks(), line -> { });
        CompanionPack pack = new CompanionPack(NAME);
        Appearance appearance = new Appearance(owner, sleep, () -> pack, line -> { });
        MannequinMaker maker = new MannequinMaker(heldBodies(), NAME, appearance);
        presence = new BodyPresence<>(NAME, owner, new WorldGround(), standing -> {
            askedOn.add(sceneTick);
            Optional<MannequinBody> body = maker.make(standing);
            body.ifPresent(made::add);
            return body;
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        if (askedOn.isEmpty()) {
            notStaged = "no body was asked for on arrival";
            return finish(world);
        }
        return null;
    }

    private static HeldBodies heldBodies() {
        return JavaPlugin.getPlugin(SpikePlugin.class).heldBodies();
    }

    private void judge(World world) {
        String ownersLine = JoinLines.bodyRefused(NAME);
        record(fmt("a body asked for on ticks %s (%s)", askedOn, ASKED_ON), askedOn.equals(ASKED_ON));
        record(fmt("spawns cancelled: %d (4)", refused.size()), refused.size() == 4);
        record(fmt("lines said: %s (\"%s...\", then \"%s\", no other)", said, REFUSED, SPAWNED),
                said.size() == 2 && said.getFirst().startsWith(REFUSED) && said.getLast().equals(SPAWNED));
        record(fmt("told: %s (\"%s\", once)", owner.told(), ownersLine), owner.told().equals(List.of(ownersLine)));
        record(fmt("the line for a typed word while refused: %s (that one)", lineWhileRefused.orElse("none")),
                lineWhileRefused.equals(Optional.of(ownersLine)));
        record(fmt("and at t%d: %s (none)", TICKS, presence.refusedLine().orElse("none")),
                presence.refusedLine().isEmpty());
        long stillHeld = refused.stream().filter(heldBodies()::holds).count();
        record(fmt("refused bodies whose id is held: %d (0)", stillHeld), stillHeld == 0);
        MannequinBody body = presence.body().orElse(null);
        boolean stands = body != null && body.isInTheWorld() && presence.presence() == Presence.HERE;
        record(fmt("the body in the world and here at t%d: %s (yes)", TICKS, stands ? "yes" : "no"), stands);
        long tagged = Arrays.stream(world.getChunkAt(CHUNK_X, CHUNK_Z).getEntities())
                .filter(Companions::isCompanion).count();
        record(fmt("mannequins with the companion's tag in the chunk then: %d (1)", tagged), tagged == 1);
    }

    private void record(String what, boolean expected) {
        answers.add(what + (expected ? "" : " (not as expected)"));
        asExpected &= expected;
    }

    private Outcome finish(World world) {
        letGo(world);
        List<String> parts = new ArrayList<>(answers);
        if (notStaged != null) {
            parts.add("cannot stage: " + notStaged);
        }
        String detail = String.join("; ", parts);
        return asExpected && notStaged == null ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    /** The listener off first, then each body made taken out, then the chunk let go. Safe to run twice. */
    private void letGo(World world) {
        HandlerList.unregisterAll(this);
        made.forEach(MannequinBody::takeOutOfTheWorld);
        if (held) {
            held = false;
            world.removePluginChunkTicket(CHUNK_X, CHUNK_Z, JavaPlugin.getPlugin(SpikePlugin.class));
        }
    }

    /** As {@link #letGo}, after a throw; a throw while letting go is added to the first, not put in its place. */
    private void letGoAfter(Throwable thrown, World world) {
        try {
            letGo(world);
        } catch (RuntimeException | Error whileLettingGo) {
            thrown.addSuppressed(whileLettingGo);
        }
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        notStaged = "timed out";
        return finish(arena.world);
    }

    private static final class DoNothingChanges implements BodyPresence.BodyChanges<MannequinBody> {
        @Override
        public void bodyMade(MannequinBody body) {
        }

        @Override
        public void remaking(MannequinBody body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, MannequinBody body) {
        }

        @Override
        public void lettingGo(MannequinBody body) {
        }
    }

    private static final class DoNothingDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        @Override
        public String comeLine() {
            return "";
        }
    }
}
