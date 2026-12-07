package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;

/** Ticks one demo companion beside a stand-in owner, and hands each check what the companion reported. */
abstract class ScriptedCompanionCheck implements Check {
    static final double OWNER_DX = -6.0;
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
        companion = new DemoCompanion(owner, said::add);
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

    static Outcome verdict(boolean pass, String detail) {
        return pass ? Outcome.pass(detail) : Outcome.fail(detail);
    }
}
