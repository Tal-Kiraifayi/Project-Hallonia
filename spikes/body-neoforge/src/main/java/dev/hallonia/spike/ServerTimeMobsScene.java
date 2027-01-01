package dev.hallonia.spike;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.ServerTimeRules;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Steering;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The scene of step 3 (issue #177, S0.5.4) on NeoForge, the same as Paper's {@code ServerTimeScene.Mobs}: 200 zombies
 * on the arena's floor, 20 to a row in 10 rows a block apart and 1.5 apart along the row, round one companion in the
 * middle; the farthest is 15.3 blocks from it, and the floor is walled and roofed (no zombie leaves it or burns). On
 * the side "rule" each zombie gets {@link HuntCompanionGoal}, the mod's own rule (the one {@link MobHunting} adds); on
 * the other it gets nothing, so the difference between the two blocks is that goal and no other thing. The zombies
 * cannot be hurt, and the companion's health is put back every tick on both sides. The companion ticks on both
 * sides. Each tick the scene counts, the same way on both sides, the zombies alive and within reach, the zombies that
 * carry the rule, the zombies that have the companion's body as target, and whether the companion is there.
 *
 * <p>It is a {@link SessionCheck} for its session, owner and the bodies it lets go of; {@link ServerTimeMobsRun}, not
 * the checks' runner, drives it, and the check's outcome is never asked for.
 *
 * @platform.neoforge mobs-with-rule: The rule is HuntCompanionGoal.attachTo (a Goal in Mob#targetSelector), told
 *     apart by HuntCompanionGoal.isAttachedTo; the zombies are made with Arena#mob (EntityType#create,
 *     Level#addFreshEntity) and made unhurtable with Entity#setPermanentlyInvulnerable; the target is Mob#getTarget.
 *     Hypothesis: rehearsed in short blocks on a PC, not measured.
 */
final class ServerTimeMobsScene extends SessionCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String NAME = "mobs200";
    static final int COUNT = 200;
    /**
     * Own number, the Paper scene's: inside the zombie's follow range (35 in the game's code, written to the file) and
     * beyond the floor's diagonal (33.6), so that a zombie on the floor is in reach wherever the companion stands.
     */
    static final double REACH = 34.0;
    private static final int PER_ROW = 20;
    private static final double STEP = 1.5;
    private static final double FIRST_DX = -14.0;
    private static final double FIRST_DZ = -5.0;
    /** The walls stand just outside the arena's floor (dx +-16, dz +-7) and reach the roof. */
    private static final int WALL_DX = Arena.HALF_LENGTH + 1;
    private static final int WALL_DZ = Arena.HALF_WIDTH + 1;
    /** The companion stands in the middle of the floor; farther than this from it at the start is a fault. */
    private static final double STARTS_WITHIN = 3.0;

    private final boolean rule;
    private final UUID ownerId = idOf(NAME);
    private final List<Zombie> mobs = new ArrayList<>();
    private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
    private CheckOwner owner;
    private Arena arena;
    private double followRange;
    private int near;
    private int carrying;
    private int targeting;
    private boolean companionThere;
    private UUID bodyId;
    private int ageBefore;
    private int toldAtStart;
    private int searchesAtStart;
    private int searchesBefore;
    private int observed;
    private boolean hadOpponent;
    private boolean lossLogged;
    private final List<String> problems = new ArrayList<>();

    ServerTimeMobsScene(HeldBodies held, boolean rule) {
        super(held);
        this.rule = rule;
    }

    @Override
    public String id() {
        return "server_time_" + NAME;
    }

    @Override
    public String claim() {
        return "200 zombies near one companion, with the hunting rule or without it, for the server-time measurement";
    }

    @Override
    public int timeoutTicks() {
        return Integer.MAX_VALUE;
    }

    /** The floor, the room and the roof, and the walls round the floor. */
    void build(Arena toBuild) {
        arena = toBuild;
        toBuild.build();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int dx = -WALL_DX; dx <= WALL_DX; dx++) {
            for (int dz = -WALL_DZ; dz <= WALL_DZ; dz++) {
                if (Math.abs(dx) == WALL_DX || Math.abs(dz) == WALL_DZ) {
                    for (int dy = 1; dy <= Arena.ROOF_DY; dy++) {
                        toBuild.block(dx, dy, dz, stone);
                    }
                }
            }
        }
        for (int dx = -Arena.HALF_LENGTH; dx <= Arena.HALF_LENGTH; dx++) {
            for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                if (ServerTimeRules.beyondTheLeash(dx, dz)) {
                    for (int dy = 1; dy <= Arena.ROOF_DY; dy++) {
                        toBuild.block(dx, dy, dz, stone);
                    }
                }
            }
        }
    }

    /** Joins the owner, so that the companion's body is made, and puts the zombies. Returns faults found. */
    List<String> populate(MinecraftServer server, boolean withMobs) {
        List<String> faults = new ArrayList<>();
        session = session(server, new LevelGround(server), new CompanionFights(lines::add));
        owner = ownerAt(arena, 0, 0);
        session.joined(ownerId, owner);
        if (made.size() != 1) {
            faults.add(made.size() + " bodies made by the join, not 1");
            return faults;
        }
        Mannequin body = made.getLast().mannequin();
        bodyId = body.getUUID();
        double away = Math.hypot(body.getX() - arena.x(0), body.getZ() - arena.z(0));
        if (away > STARTS_WITHIN) {
            faults.add(String.format(Locale.ROOT, "the companion starts %.2f blocks from the middle", away));
        }
        if (withMobs) {
            for (int i = 0; i < COUNT; i++) {
                Zombie zombie = arena.mob(EntityTypes.ZOMBIE, FIRST_DX + STEP * (i % PER_ROW), FIRST_DZ + i / PER_ROW);
                zombie.setPermanentlyInvulnerable(true);
                if (rule) {
                    HuntCompanionGoal.attachTo(zombie, lines::add);
                }
                mobs.add(zombie);
            }
            followRange = mobs.get(0).getAttributeValue(Attributes.FOLLOW_RANGE);
        }
        return faults;
    }

    /** One tick of the companion's session: what is timed as "the companion's own tick". */
    @Override
    Outcome step(Arena inArena, int tick) {
        session.tick();
        return null;
    }

    /** The measured ticks begin: what counts from here is counted from here. */
    void measuring() {
        toldAtStart = owner.told().size();
        ageBefore = body().map(MannequinBody::ageInTicks).orElse(0);
        searchesAtStart = searches();
        searchesBefore = searchesAtStart;
    }

    /** The same every tick on both sides: who is alive and near, who carries the rule, who targets the body. */
    void observe() {
        Optional<MannequinBody> body = body();
        companionThere = body.isPresent() && body.get().mannequin().isAlive();
        near = 0;
        carrying = 0;
        targeting = 0;
        Mannequin mannequin = companionThere ? body.get().mannequin() : null;
        if (mannequin != null && mannequin.getHealth() < mannequin.getMaxHealth()) {
            mannequin.setHealth(mannequin.getMaxHealth());
        }
        observed++;
        watchBody(mannequin);
        for (Zombie zombie : mobs) {
            if (!zombie.isAlive()) {
                continue;
            }
            if (mannequin != null && zombie.distanceToSqr(mannequin) <= REACH * REACH) {
                near++;
            }
            if (HuntCompanionGoal.isAttachedTo(zombie)) {
                carrying++;
            }
            if (mannequin != null && zombie.getTarget() == mannequin) {
                targeting++;
            }
        }
    }

    /**
     * The first tick the body is gone, or is not on the floor (inside the walls and not below it), is written down with
     * its place, as Paper's {@code watchBodies} does; a block that holds one is invalid. The first tick after a fight
     * that the body has no opponent is logged once with its place and its distance from the owner, for diagnosis.
     */
    private void watchBody(Mannequin mannequin) {
        if (mannequin == null) {
            if (problems.isEmpty()) {
                problems.add("companion at tick " + observed + ": no body, dead or gone");
            }
            return;
        }
        double dx = mannequin.getX() - arena.x(0);
        double dz = mannequin.getZ() - arena.z(0);
        boolean onTheFloor = mannequin.getY() >= Arena.FLOOR_Y - 1 && Math.abs(dx) <= Arena.HALF_LENGTH + 0.5
                && Math.abs(dz) <= Arena.HALF_WIDTH + 0.5;
        if (!onTheFloor && problems.isEmpty()) {
            problems.add(String.format(Locale.ROOT, "companion at tick %d: off the floor, at %.1f %.1f %.1f (dx, height"
                    + " over the floor, dz) from the middle", observed, dx, mannequin.getY() - Arena.FLOOR_Y, dz));
        }
        boolean hasOpponent = session.companionOf(ownerId).flatMap(SessionCompanion::opponent).isPresent();
        if (hadOpponent && !hasOpponent && !lossLogged) {
            lossLogged = true;
            LOGGER.info("HALLONIA|server time|tick {}: no opponent, body at {} {} {} from the middle", observed,
                    String.format(Locale.ROOT, "%.2f", dx), String.format(Locale.ROOT, "%.2f", mannequin.getY() - Arena.FLOOR_Y),
                    String.format(Locale.ROOT, "%.2f", dz));
        }
        hadOpponent = hasOpponent;
    }

    /** The five columns of a row that are the companion's own, and the scene's four (see {@link Row}). */
    Row row() {
        Optional<MannequinBody> body = body();
        int age = body.map(MannequinBody::ageInTicks).orElse(0);
        boolean aged = body.isPresent() && body.get().mannequin().getUUID().equals(bodyId) && age > ageBefore;
        ageBefore = age;
        Optional<SessionCompanion<MannequinBody>> companion = session.companionOf(ownerId);
        int searches = searches();
        int searched = searches > searchesAtStart ? 1 : 0;
        int searching = searches > searchesBefore ? 1 : 0;
        searchesBefore = searches;
        return new Row(aged ? 1 : 0, companion.flatMap(SessionCompanion::opponent).isPresent() ? 1 : 0,
                companion.flatMap(SessionCompanion::steering).filter(Steering::isWalking).isPresent() ? 1 : 0,
                searched, searching, owner.told().size() - toldAtStart, near, carrying, targeting,
                companionThere ? 1 : 0);
    }

    /** What a row holds of the companion and the scene: the columns aged to companion of the file. */
    record Row(int aged, int opponent, int walking, int searched, int searching, int said, int mobs, int carrying,
               int targeting, int companion) {
    }

    /** The "# mobs" line of a block: the scene, the block, the side, the mobs made, the follow range read. */
    String note(int block) {
        StringBuilder lines = new StringBuilder();
        for (String problem : problems) {
            lines.append("# fault\tscene ").append(NAME).append(' ').append(block).append('\t').append(problem)
                    .append('\n');
        }
        return lines.append(String.format(Locale.ROOT, "# mobs\t%s\t%d\t%s\t%d\t%.1f", NAME, block,
                rule ? "rule" : "norule", mobs.size(), followRange)).toString();
    }

    /** The zombies and the companion go; the arena's own entities are taken out with {@link Arena#cleanup}. */
    void remove() {
        if (arena != null) {
            letGo(arena.level);
            arena.cleanup();
        }
        mobs.clear();
    }

    private Optional<MannequinBody> body() {
        return session == null ? Optional.empty() : bodyOf(session, ownerId);
    }

    private int searches() {
        return session == null ? 0 : session.companionOf(ownerId).flatMap(SessionCompanion::steering)
                .map(steering -> steering.searches()).orElse(0);
    }
}
