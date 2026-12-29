package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.plugin.java.JavaPlugin;

/** Ticks one demo companion beside a stand-in owner, and hands each check what the companion reported. */
abstract class ScriptedCompanionCheck implements Check {
    static final double OWNER_DX = -6.0;
    private static final double BODY_COUNT_REACH = 8.0;
    final List<String> said = new ArrayList<>();
    StandInOwner owner;
    DemoCompanion companion;
    private Mannequin tracked;
    private int heard;

    /** The owner stands at the given offset facing +X, so the companion appears 2 blocks further along +X. */
    void startCompanion(Arena arena, double ownerDx, double ownerDz) {
        startCompanion(arena.at(ownerDx, ownerDz, Arena.FACING_PLUS_X));
    }

    /**
     * The owner stands, or hovers, exactly here when the companion is made. It is made as {@code /companion fresh}
     * makes one, so it appears beside its owner; a companion that joins is not put there.
     */
    void startCompanion(Location ownerAt) {
        owner = new StandInOwner(ownerAt);
        companion = makeCompanion(owner, this::heard, CompanionEvents.TABLE);
    }

    /** As {@link #startCompanion(Location)}, with the starting items of a mode: the checks that ask are the mode's. */
    void startCompanion(Location ownerAt, StartingItems starting) {
        owner = new StandInOwner(ownerAt);
        SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
        companion = new DemoCompanion(plugin.heldBodies(), plugin.bedMarks(), DemoMode.COMPANION_NAME, owner,
                this::heard, starting, CompanionEvents.TABLE);
        companion.arriveBesideOwner();
    }

    /** As {@link #startCompanion(Location)}, with a name of the check's own for the companion. */
    void startCompanion(Location ownerAt, String name) {
        owner = new StandInOwner(ownerAt);
        companion = makeCompanion(name, owner, this::heard, CompanionEvents.TABLE);
    }

    /**
     * The one place a check makes a companion, as {@code /companion fresh} makes one, with the name and the events table
     * given: in play every companion has the core's own table, {@link CompanionEvents#TABLE}. Their bodies' ids go in
     * the plugin's one held set, which its entry rule asks.
     */
    static DemoCompanion makeCompanion(String name, Owner owner, Consumer<String> events, CompanionEvents.Table table) {
        SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
        DemoCompanion made = new DemoCompanion(plugin.heldBodies(), plugin.bedMarks(), name, owner, events, StartingItems.KIT_AND_BREAD, table);
        made.arriveBesideOwner();
        return made;
    }

    /**
     * As {@link #makeCompanion(String, Owner, Consumer, CompanionEvents.Table)}, with the name the demo gives its companion,
     * which is the name the checks' expected lines carry, written out.
     */
    static DemoCompanion makeCompanion(Owner owner, Consumer<String> events, CompanionEvents.Table table) {
        return makeCompanion(DemoMode.COMPANION_NAME, owner, events, table);
    }

    private void heard(String line) {
        said.add(line);
        onSaid(line);
    }

    /**
     * Called as the companion reports each line, at that moment, inside its own work: "body spawned" comes as the body is
     * made, before the rest of that tick. Nothing by default.
     */
    void onSaid(String line) {
    }

    @Override
    public final Outcome tick(Arena arena, int tick) {
        beforeCompanionTick(tick);
        companion.tick();
        if (companion.body() != null && companion.body() != tracked) {
            tracked = arena.track(companion.body());
        }
        List<String> fresh = List.copyOf(said.subList(heard, said.size()));
        heard = said.size();
        return observe(arena, tick, fresh);
    }

    /**
     * Called every tick before the companion's own tick: for what a player does between the game's last change and the
     * companion's next look at it. Nothing by default.
     */
    void beforeCompanionTick(int tick) {
    }

    /** Called every tick after the companion's own tick. {@code fresh} is what it reported this tick. */
    abstract Outcome observe(Arena arena, int tick, List<String> fresh);

    Mannequin body() {
        return companion.body();
    }

    boolean has(Pose pose) {
        return body().getPose() == pose;
    }

    int timesSaid(String start) {
        return (int) said.stream().filter(line -> line.startsWith(start)).count();
    }

    String log() {
        return String.join(" / ", said);
    }

    /**
     * Every mannequin within 8 blocks of a place, in a chunk that is full: the floor of a {@link HeldArea}, 9 blocks
     * square, or the ground around its owner.
     */
    static List<Mannequin> mannequinsNear(Location at) {
        return List.copyOf(at.getWorld().getNearbyEntitiesByType(Mannequin.class, at, BODY_COUNT_REACH));
    }

    /** True if the mannequins found are exactly one: the companion's own body. */
    boolean isOnlyItsBody(List<Mannequin> found) {
        return found.size() == 1 && companion.hasBody(found.getFirst());
    }

    /** The mannequins found, for a check's detail: how many, and for each whether it is the companion's body. */
    String bodiesFound(List<Mannequin> found) {
        return bodiesFound(found, null);
    }

    /** As {@link #bodiesFound(List)}, naming {@code formerBody}, a body the companion had before, if it is among them. */
    String bodiesFound(List<Mannequin> found, Mannequin formerBody) {
        List<String> each = new ArrayList<>();
        for (Mannequin mannequin : found) {
            String which = companion.hasBody(mannequin) ? "its body" : mannequin.equals(formerBody) ? "its former body"
                    : "another mannequin";
            each.add(Checks.fmt("%s, named %s, companion's mark %b, lived %d ticks, valid %b, health %.1f", which,
                    mannequin.getName(), Companions.isCompanion(mannequin), mannequin.getTicksLived(), mannequin.isValid(),
                    mannequin.getHealth()));
        }
        return Checks.fmt("%d mannequins [%s]", found.size(), String.join("; ", each));
    }

    static Outcome verdict(boolean pass, String detail) {
        return pass ? Outcome.pass(detail) : Outcome.fail(detail);
    }
}
