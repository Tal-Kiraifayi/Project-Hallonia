package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.TickGuard;
import dev.hallonia.spike.core.loop.EventDetail;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The demo companion run whole, with a stand-in for its owner. These cover the rules that otherwise run
 * only when a player has joined: what it does in a fight, when its owner sleeps, sneaks or walks off, and
 * when it comes back after dying, and how it runs an errand. They prove what the server does, not what a
 * client draws.
 */
final class DemoChecks {
    private DemoChecks() {
    }

    static List<Check> all() {
        return List.of(
                new Fight(),
                new SleepsWithOwner(),
                new HoldStaysAwake(),
                new MobWakesIt(),
                new SafeReturn(),
                new PoseFollowsOwner(),
                new ErrandRuns(),
                new OneThrowsOthersTick(),
                new OperatorsOnLocalServerOnly(),
                new JoinCommandsQuit(),
                new RightClickOpensScreens(),
                new MadeFresh(),
                new DeadBodyDoesNoWork(),
                new JoinsWhereItStood(),
                new FirstJoinAtBed(),
                new FirstJoinAtWorldSpawn(),
                new JoinsWhereItStoodWhenUnloadedJustBefore(),
                new JoinsAtBedAfterLeavingWhileDead(),
                new RightTakenBackAfterAHardStop());
    }

    /**
     * As {@link JoinsWhereItStood}, but its body goes with its chunk in the same tick as its owner leaves, before the
     * companion's next tick has seen it go (here by Entity#remove, as {@code ArrivalChecks} stands in for an unloaded
     * chunk). It appears where it stood all the same, not at its owner's bed.
     */
    private static final class JoinsWhereItStoodWhenUnloadedJustBefore extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_where_it_stood_unloaded_as_its_owner_left";
        }

        @Override
        public String claim() {
            return "Its body unloaded with its chunk in the tick its owner left, the demo companion appears where it stood when"
                    + " they join again, not at their bed";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(8, 2, Arena.FACING_PLUS_X));
            }
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                companion.body().remove();
                quit();
                player.moveTo(arena.at(8 - 30, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            double fromWhereItStood = FollowSteering.horizontalDistance(companion.body().getLocation(), stood);
            expect(fromWhereItStood < 0.75, Checks.fmt("it appeared %.2f blocks from where it stood", fromWhereItStood));
            String done = Checks.fmt("stood %.1f blocks from the bed when its body went and its owner left; on joining again it"
                    + " appeared %.2f blocks from there", stood.distance(arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 0.0F)),
                    fromWhereItStood);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * Leaving and joining again, so that it appears where it stood; then killed, and its owner leaves while it is
     * dead. On the next join it appears at its owner's bed, where it would have come back, not where it stood two
     * visits before.
     */
    private static final class JoinsAtBedAfterLeavingWhileDead extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private static final int KILLED_AT = 86;
        private static final int QUIT_DEAD_AT = 90;
        private static final int REJOIN_AGAIN_AT = 95;
        private Location stood;
        private double firstBackFromWhereItStood = -1.0;

        @Override
        public String id() {
            return "demo_join_at_bed_after_leaving_while_dead";
        }

        @Override
        public String claim() {
            return "Its owner having left while it was dead, the demo companion appears at their bed on the next join, not where"
                    + " it stood when they left the time before";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AGAIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(8, 2, Arena.FACING_PLUS_X));
            }
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
            }
            if (tick == REJOIN_AT) {
                rejoin();
                firstBackFromWhereItStood = FollowSteering.horizontalDistance(companion.body().getLocation(), stood);
            }
            if (tick == KILLED_AT) {
                companion.body().setHealth(0.0);
            }
            if (tick == QUIT_DEAD_AT) {
                quit();
            }
            if (tick < REJOIN_AGAIN_AT) {
                return null;
            }
            rejoin();
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 0.0F);
            double fromBed = FollowSteering.horizontalDistance(companion.body().getLocation(), bedSide);
            double fromWhereItStood = FollowSteering.horizontalDistance(companion.body().getLocation(), stood);
            expect(firstBackFromWhereItStood >= 0.0 && firstBackFromWhereItStood < 0.75,
                    Checks.fmt("on the first join again it appeared %.2f blocks from where it stood", firstBackFromWhereItStood));
            expect(fromBed < 0.75, Checks.fmt("after leaving while it was dead, it appeared %.2f blocks from the bed and %.2f from"
                    + " where it stood", fromBed, fromWhereItStood));
            String done = Checks.fmt("appeared where it stood (%.2f blocks off) on joining again; after leaving while it was dead,"
                    + " at the bed (%.2f blocks off), %.1f from where it stood", firstBackFromWhereItStood, fromBed, fromWhereItStood);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * Joining, leaving and joining again 30 blocks away, as a player who logs out and in somewhere else: the second
     * companion appears where the first stood when its owner left, not beside them.
     */
    private static final class JoinsWhereItStood extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_where_it_stood";
        }

        @Override
        public String claim() {
            return "Its owner having left and joined again 30 blocks away, the demo companion appears where it stood when they"
                    + " left, not beside them";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(8, 2, Arena.FACING_PLUS_X));
            }
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(8 - 30, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            Location at = companion.body().getLocation();
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            double fromOwner = FollowSteering.horizontalDistance(at, player.asPlayer().getLocation());
            expect(fromWhereItStood < 0.75, Checks.fmt("it appeared %.2f blocks from where it stood", fromWhereItStood));
            expect(fromOwner > 25.0, Checks.fmt("it appeared %.1f blocks from its owner", fromOwner));
            String done = Checks.fmt("stood %.1f blocks from the bed when its owner left; on joining again it appeared %.2f blocks"
                    + " from there and %.1f from its owner", stood.distance(arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 0.0F)),
                    fromWhereItStood, fromOwner);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * A first join by an owner who has slept in a bed: a red bed set down by command 6 blocks along the arena from
     * them, the game's own respawn place beside it. It appears there, and killed, its owner hears it comes back at
     * their bed.
     */
    private static final class FirstJoinAtBed extends DemoWithStandInPlayer {
        private static final int BED_DZ = 4;
        private static final int KILLED_AT = 5;
        private Location bedSide;

        @Override
        public String id() {
            return "demo_first_join_at_bed";
        }

        @Override
        public String claim() {
            return "On its owner's first join, the demo companion appears at the bed they slept in, not beside them, and killed,"
                    + " its owner is told it comes back at their bed";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            Block head = Checks.placeBed(arena, BED_DZ, false);
            bedSide = arena.at(0, BED_DZ - 1, 0.0F);
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            player.sleptIn(head.getLocation(), bedSide);
            rejoin();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == 1) {
                double fromBed = FollowSteering.horizontalDistance(companion.body().getLocation(), bedSide);
                expect(fromBed < 0.01, Checks.fmt("it appeared %.2f blocks from the bed's side", fromBed));
                companion.body().setHealth(0.0);
            }
            if (tick < KILLED_AT) {
                return null;
            }
            String told = "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.";
            expect(player.heard().contains(told), "its owner did not hear where it comes back: " + player.heard());
            demo.removeAll();
            return verdict("appeared at the bed's side; killed, its owner heard: " + told);
        }
    }

    /**
     * A first join by an owner with no bed: it appears at the world's spawn, on the ground there, and says once that
     * it cannot keep up, its owner being far from there. The chunk at the world's spawn is kept loaded by the check
     * while it runs, as a player near it would keep it.
     */
    private static final class FirstJoinAtWorldSpawn extends DemoWithStandInPlayer {
        private static final int VERDICT_AT = 10;
        private Location spawn;
        private boolean forcedHere;

        @Override
        public String id() {
            return "demo_first_join_at_world_spawn";
        }

        @Override
        public String claim() {
            return "On its owner's first join with no bed, the demo companion appears at the world's spawn and says once that it"
                    + " cannot keep up and where it waits";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            spawn = Bukkit.getWorlds().getFirst().getSpawnLocation();
            forcedHere = !spawn.getWorld().isChunkForceLoaded(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4);
            spawn.getWorld().setChunkForceLoaded(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4, true);
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            rejoin();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick < VERDICT_AT) {
                return null;
            }
            Location at = companion.body().getLocation();
            double fromSpawn = FollowSteering.horizontalDistance(at, spawn);
            expect(fromSpawn <= 3.5 && Math.abs(at.getY() - spawn.getY()) <= 3.0, Checks.fmt("it appeared %.1f blocks across from the"
                    + " world's spawn", fromSpawn));
            String told = Checks.fmt("Ranger cannot keep up with you. They wait at %d %d %d.", at.getBlockX(), at.getBlockY(),
                    at.getBlockZ());
            expect(player.heard().stream().filter(told::equals).count() == 1, "not told once that it cannot keep up: " + player.heard());
            demo.removeAll();
            letChunkGo();
            return verdict(Checks.fmt("appeared %.1f blocks across from the world's spawn; its owner heard: %s", fromSpawn, told));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            letChunkGo();
            return super.onTimeout(arena);
        }

        /** Only if this check forced it: the spawn's chunk can be an arena's, which must stay loaded. */
        private void letChunkGo() {
            if (forcedHere) {
                spawn.getWorld().setChunkForceLoaded(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4, false);
            }
        }
    }

    /** A whole fight: it stands up, closes in facing the mob, keeps its shield up except to swing, and kills it. */
    private static final class Fight extends ScriptedCompanionCheck implements Listener {
        private static final int MOB_ARRIVES_AT = 10;
        private Zombie zombie;
        private Location startedAt;
        private boolean crouchedBefore;
        private boolean inFight;
        private boolean stoodThroughout = true;
        private boolean shieldUpOnAStrike;
        private int fightTicks;
        private int shieldTicks;
        private int blockedHits;
        private double walked;
        private double worstAim;
        private int deadAt = -1;

        @Override
        public String id() {
            return "demo_fight";
        }

        @Override
        public String claim() {
            return "The demo companion, crouched beside its owner, stands up when a zombie comes for it, walks to it facing it, "
                    + "keeps its shield up except on the ticks it strikes, kills it, then lowers the shield";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sneak(true);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (event.getEntity().equals(body()) && event.getFinalDamage() == 0.0) {
                blockedHits++;
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < MOB_ARRIVES_AT) {
                crouchedBefore |= has(Pose.SNEAKING);
                return null;
            }
            if (tick == MOB_ARRIVES_AT) {
                startedAt = body().getLocation();
                zombie = arena.mob(Zombie.class, OWNER_DX + 10, 0);
                HuntCompanionGoal.attachTo(zombie);
                return null;
            }
            boolean struck = false;
            for (String line : fresh) {
                inFight = line.startsWith("opponent") || (inFight && !line.startsWith("no opponent"));
                struck |= line.startsWith("struck");
            }
            if (inFight && !zombie.isDead()) {
                noteFightTick(struck);
            }
            if (!zombie.isDead()) {
                return null;
            }
            deadAt = deadAt < 0 ? tick : deadAt;
            return tick < deadAt + 2 ? null : finish();
        }

        private void noteFightTick(boolean struck) {
            boolean shieldUp = ShieldArm.isRaised(body());
            fightTicks++;
            shieldTicks += shieldUp ? 1 : 0;
            shieldUpOnAStrike |= struck && shieldUp;
            stoodThroughout &= has(Pose.STANDING);
            walked = Math.max(walked, FollowSteering.horizontalDistance(startedAt, body().getLocation()));
            float wanted = FollowSteering.yawTowards(body().getLocation(), zombie.getLocation());
            worstAim = Math.max(worstAim, Math.abs(Location.normalizeYaw(body().getLocation().getYaw() - wanted)));
        }

        private Outcome finish() {
            HandlerList.unregisterAll(this);
            int strikes = timesSaid("struck");
            boolean shieldDownAfter = !ShieldArm.isRaised(body());
            String detail = Checks.fmt("crouched before: %b; stood through the fight: %b; fight lasted %d ticks, shield up for %d of them; "
                            + "%d strikes, shield up on a strike tick: %b; %d hits blocked, health %.1f; walked %.1f blocks to the mob, "
                            + "worst aim %.1f degrees off it; after the kill: shield down %b, in a fight %b",
                    crouchedBefore, stoodThroughout, fightTicks, shieldTicks, strikes, shieldUpOnAStrike, blockedHits,
                    body().getHealth(), walked, worstAim, shieldDownAfter, inFight);
            return verdict(crouchedBefore && stoodThroughout && strikes >= 3 && shieldTicks > 0 && !shieldUpOnAStrike
                    && walked >= 1.0 && worstAim <= 1.0 && shieldDownAfter && !inFight, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("the zombie was still alive after " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /** It lies down when its owner goes to bed and gets up when its owner does. */
    private static final class SleepsWithOwner extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 20;
        private static final int ASLEEP_FOR = 20;
        private Block ownerBed;
        private Location standingAt;
        private boolean sleptWhileOwnerWasUp;
        private boolean weightlessAsleep;
        private int asleepAt = -1;

        @Override
        public String id() {
            return "demo_sleep_with_owner";
        }

        @Override
        public String claim() {
            return "The demo companion stays up while its owner is up, lies down when its owner goes to bed, "
                    + "and stands up with gravity back on when its owner gets up";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            startCompanion(arena, OWNER_DX, 1);
            standingAt = owner.location();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < OWNER_TO_BED_AT) {
                sleptWhileOwnerWasUp |= has(Pose.SLEEPING);
                return null;
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
                return null;
            }
            if (asleepAt < 0) {
                asleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick == asleepAt + ASLEEP_FOR) {
                weightlessAsleep = !body().hasGravity() && has(Pose.SLEEPING);
                owner.moveTo(standingAt);
                return null;
            }
            if (tick < asleepAt + ASLEEP_FOR + 2) {
                return null;
            }
            boolean up = has(Pose.STANDING) && body().hasGravity() && timesSaid("woke up") == 1;
            String detail = Checks.fmt("asleep before its owner: %b; lay down %d ticks after its owner; still lying %d ticks later: %b; "
                            + "up two ticks after its owner: %b; log: %s",
                    sleptWhileOwnerWasUp, asleepAt - OWNER_TO_BED_AT, ASLEEP_FOR, weightlessAsleep, up, log());
            return verdict(!sleptWhileOwnerWasUp && weightlessAsleep && up, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + log());
        }
    }

    /** Told to hold, it stays at its post and awake while its owner sleeps. */
    private static final class HoldStaysAwake extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int OWNER_TO_BED_AT = 10;
        private static final int VERDICT_AT = 90;
        private Block ownerBed;
        private Location post;
        private boolean everLay;

        @Override
        public String id() {
            return "demo_hold_stays_awake";
        }

        @Override
        public String claim() {
            return "Told to hold, the demo companion stays standing where it is while its owner sleeps";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
                post = body().getLocation();
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            everLay |= has(Pose.SLEEPING);
            if (tick < VERDICT_AT) {
                return null;
            }
            double moved = FollowSteering.horizontalDistance(post, body().getLocation());
            String detail = Checks.fmt("owner in bed for %d ticks; lay down: %b; moved %.2f blocks from its post; log: %s",
                    VERDICT_AT - OWNER_TO_BED_AT, everLay, moved, log());
            return verdict(!everLay && moved < 0.5 && timesSaid("going to") == 0, detail);
        }
    }

    /** Asleep, it gets up to fight a mob that comes for it, and lies down again once the mob is dead. */
    private static final class MobWakesIt extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        private static final int MOB_AFTER = 10;
        private Block ownerBed;
        private Zombie zombie;
        private int firstAsleepAt = -1;

        @Override
        public String id() {
            return "demo_mob_wakes_it";
        }

        @Override
        public String claim() {
            return "Asleep beside its sleeping owner, the demo companion gets up when a zombie comes for it, kills it, and lies down again";
        }

        @Override
        public int timeoutTicks() {
            return 700;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (firstAsleepAt < 0) {
                firstAsleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick == firstAsleepAt + MOB_AFTER) {
                zombie = arena.mob(Zombie.class, 9, 0);
                HuntCompanionGoal.attachTo(zombie);
            }
            if (zombie == null || !zombie.isDead() || timesSaid("asleep") < 2) {
                return null;
            }
            boolean wokeToFight = said.indexOf("woke up") < firstIndexOf("struck") && said.indexOf("woke up") >= 0;
            String detail = Checks.fmt("first asleep at tick %d, zombie at tick %d; woke before its first strike: %b; "
                            + "%d strikes; lying down again at tick %d, health %.1f; log: %s",
                    firstAsleepAt, firstAsleepAt + MOB_AFTER, wokeToFight, timesSaid("struck"), tick, body().getHealth(), log());
            return verdict(wokeToFight && has(Pose.SLEEPING), detail);
        }

        private int firstIndexOf(String start) {
            for (int i = 0; i < said.size(); i++) {
                if (said.get(i).startsWith(start)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("first asleep at tick %d; zombie dead: %b; times asleep: %d; log: %s",
                    firstAsleepAt, zombie != null && zombie.isDead(), timesSaid("asleep"), log()));
        }
    }

    /**
     * After dying it stays away while a monster is near where it comes back (its owner's bed, 2 blocks in front of
     * them), then comes back there, though its owner is dead by then: the owner, 2026-12-07, "So why not resurrect the
     * companions while I am dead? That is fine as long as I am still logged into the server". Until that ruling it also
     * stayed away while its owner was dead. Until it came back at its owner's respawn point, the monster was near its
     * owner and it came back beside them. Since the owner's parts of 2026-12-07 its owner hears the hold when it begins
     * and the return.
     */
    private static final class SafeReturn extends ScriptedCompanionCheck {
        private static final int KILLED_AT = 5;
        private static final int MONSTER_LEAVES_AT = 150;
        private static final int VERDICT_AT = 153;
        private Zombie monster;
        private boolean awayWhileMonsterNear;
        private boolean saidDelayed;

        @Override
        public String id() {
            return "demo_safe_return";
        }

        @Override
        public String claim() {
            return "After dying, the demo companion does not come back while a monster is within 10 blocks of its owner's bed, "
                    + "and appears at the bed once none is, though its owner is dead then";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(arena.at(OWNER_DX + 2, 0, 0.0F));
            monster = arena.mob(Zombie.class, OWNER_DX + 5, 3);
            // It only has to stand near the owner; with no AI it starts no fight and stays put.
            monster.setAI(false);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick == MONSTER_LEAVES_AT) {
                awayWhileMonsterNear = body().isDead();
                saidDelayed = timesSaid("return delayed") == 1;
                monster.remove();
                owner.die();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            boolean back = !body().isDead();
            double fromBed = FollowSteering.horizontalDistance(body().getLocation(), arena.at(OWNER_DX + 2, 0, 0.0F));
            String detail = Checks.fmt("killed at tick %d; still away at tick %d with a monster near: %b, and said so: %b; "
                            + "its owner dead from then on: %b; back at tick %d: %b, %.1f blocks from its owner's bed; "
                            + "owner was told: %s; log: %s",
                    KILLED_AT, MONSTER_LEAVES_AT, awayWhileMonsterNear, saidDelayed, owner.isDead(), VERDICT_AT, back, fromBed,
                    owner.told(), log());
            return verdict(awayWhileMonsterNear && saidDelayed && owner.isDead() && back && fromBed <= 0.5
                    && timesSaid("body spawned") == 2 && owner.told().equals(List.of(
                            "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                            "Ranger cannot resurrect until monsters are gone", "Ranger is resurrected now at your bed.")), detail);
        }
    }

    /** Its pose follows its owner, and a pose asked for by command lasts only until it has to walk. */
    private static final class PoseFollowsOwner extends ScriptedCompanionCheck {
        private boolean crouchedWithOwner;
        private boolean stoodWithOwner;
        private boolean heldAskedPose;
        private Location idleAt;

        @Override
        public String id() {
            return "demo_pose_follows_owner";
        }

        @Override
        public String claim() {
            return "The demo companion crouches while its owner sneaks and stands when they stop; a pose asked for by command "
                    + "holds while it stands idle and ends when it walks after its owner";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            switch (tick) {
                case 5 -> owner.sneak(true);
                case 8 -> {
                    crouchedWithOwner = has(Pose.SNEAKING);
                    owner.sneak(false);
                }
                case 11 -> {
                    stoodWithOwner = has(Pose.STANDING);
                    companion.pose(Pose.SNEAKING);
                }
                case 20 -> {
                    heldAskedPose = has(Pose.SNEAKING);
                    idleAt = body().getLocation();
                    owner.moveTo(arena.at(OWNER_DX + 14, 0, Arena.FACING_PLUS_X));
                }
                default -> {
                }
            }
            if (tick < 40) {
                return null;
            }
            double walked = FollowSteering.horizontalDistance(idleAt, body().getLocation());
            boolean stoodToWalk = has(Pose.STANDING);
            String detail = Checks.fmt("crouched while its owner sneaked: %b; stood when they stopped: %b; asked pose held for 9 idle ticks: %b; "
                            + "20 ticks after its owner walked off: standing %b, walked %.1f blocks; log: %s",
                    crouchedWithOwner, stoodWithOwner, heldAskedPose, stoodToWalk, walked, log());
            return verdict(crouchedWithOwner && stoodWithOwner && heldAskedPose && stoodToWalk && walked > 1.0, detail);
        }
    }

    /** The guard the demo ticks its companions through, by itself: it needs no server. */
    private static final class OneThrowsOthersTick implements Check {
        private static final int TICKS = 3;

        @Override
        public String id() {
            return "demo_tick_guard";
        }

        @Override
        public String claim() {
            return "A companion whose tick throws does not stop the next one's tick, and its trouble is reported when it"
                    + " starts and again only after it has ticked cleanly in between";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            List<String> reports = new ArrayList<>();
            TickGuard<String> guard = new TickGuard<>((key, trouble) -> reports.add(key + ": " + trouble.getMessage()));
            int[] secondTicked = new int[1];
            for (int i = 0; i < TICKS; i++) {
                guard.tick("first", () -> {
                    throw new IllegalStateException("broken");
                });
                guard.tick("second", () -> secondTicked[0]++);
            }
            List<String> whileBroken = List.copyOf(reports);
            guard.tick("first", () -> { });
            guard.tick("first", () -> {
                throw new IllegalStateException("broken again");
            });
            String detail = Checks.fmt("the first threw on %d ticks in a row: the second ticked %d times, reports: %s; after one"
                    + " clean tick and another throw, reports: %s", TICKS, secondTicked[0], whileBroken, reports);
            boolean pass = secondTicked[0] == TICKS && whileBroken.equals(List.of("first: broken"))
                    && reports.equals(List.of("first: broken", "first: broken again"));
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * The demo with a stand-in for the player: its own join handler makes the companion, as it does for a real
     * player. The demo is constructed and never started, so it registers no listener and leaves the world's
     * difficulty alone; a check calls the handler it wants to prove.
     */
    abstract static class DemoWithStandInPlayer implements Check {
        final List<String> wrong = new ArrayList<>();
        DemoMode demo;
        StandInPlayer player;
        DemoCompanion companion;
        Arena arena;
        /** Where the check's demo keeps its record of the operator rights it gave: a folder of the check's own. */
        Path recordFolder;

        /** A demo of the check's own, its record of operator rights in a folder of its own, empty when it is made. */
        DemoMode newDemo() {
            recordFolder = CheckRecordFolders.fresh();
            return new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), recordFolder);
        }

        /**
         * The stand-in has slept in a bed whose side is 2 blocks in front of where it stands, so the companion, which no
         * longer appears beside its owner on joining, appears there: where it appeared before that rule.
         */
        void join(Arena arena) {
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            this.arena = arena;
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            rejoin();
        }

        /** The join handler again, for the same stand-in, wherever it is now. */
        void rejoin() {
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            companion = demo.of(player.id());
            if (companion != null) {
                arena.track(companion.body());
            }
        }

        void quit() {
            demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
        }

        void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        String lastHeard() {
            return player.heard().isEmpty() ? "" : player.heard().getLast();
        }

        Outcome verdict(String whatWasDone) {
            return wrong.isEmpty() ? Outcome.pass(whatWasDone) : Outcome.fail("wrong: " + String.join("; ", wrong));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            demo.removeAll();
            return Outcome.fail("timed out; wrong so far: " + wrong);
        }
    }

    /** Joining, every word of the /companion command that needs no client, and quitting. */
    private static final class JoinCommandsQuit extends DemoWithStandInPlayer {
        private static final int COMMANDS_AT = 5;
        private static final int FOLLOW_AT = 45;
        private static final int POSE_AT = 105;
        private static final int COME_AT = 112;
        private static final int QUIT_AT = 113;
        private static final double OWNER_WALKS_TO_DX = 6.0;
        private Location heldAt;

        @Override
        public String id() {
            return "demo_join_commands_quit";
        }

        @Override
        public String claim() {
            return "Through the demo's own join, command and quit handlers, with a stand-in for the player: joining gives "
                    + "a companion and a greeting, each /companion word does its job or answers with help, and quitting "
                    + "removes the companion";
        }

        @Override
        public int timeoutTicks() {
            return QUIT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            expect(companion != null, "joining gave no companion");
            expect(player.isOperator(), "not made an operator on a server bound to this machine");
            expect(player.heardLineStarting("Ranger is your companion. /companion follow"),
                    "no greeting with the help");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return verdict("");
            }
            demo.tick();
            if (tick == COMMANDS_AT) {
                wordsThatAnswerAtOnce();
                tabCompletion();
                run("hold");
                heldAt = companion.body().getLocation();
                player.moveTo(arena.at(OWNER_WALKS_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (tick == FOLLOW_AT) {
                expect(companion.body().getLocation().distance(heldAt) < 0.5, "on hold it moved after its owner");
                run("follow");
            }
            if (tick == POSE_AT) {
                expect(distanceToOwner() < 4.5, "follow did not bring it to its owner: " + Checks.fmt("%.1f", distanceToOwner()) + " blocks away");
                run("hold");
                run("pose", "sneaking");
            }
            if (tick == COME_AT) {
                expect(companion.body().getPose() == Pose.SNEAKING, "pose sneaking left it " + companion.body().getPose());
                player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
                run("come");
                expect(distanceToOwner() <= 3.0, "come left it " + Checks.fmt("%.1f", distanceToOwner()) + " blocks away");
            }
            if (tick < QUIT_AT) {
                return null;
            }
            Mannequin body = companion.body();
            quit();
            expect(!body.isValid(), "quitting left the body in the world");
            expect(!player.isOperator(), "quitting left the operator rights that joining gave");
            expect(demo.of(player.id()) == null, "quitting left the companion with the demo");
            return verdict("joined: a companion, operator rights, the greeting; no word, a wrong word, hunger 6, pose with a"
                    + " wrong name, skin with no name, pack, trade, craft and kit each did their job or answered; backlog,"
                    + " resume and drop said nothing waits; mob was"
                    + " refused without operator rights; quitting took the rights back; tab completion"
                    + " offered pose, sneaking, give, resume, backlog and drop; the console was told to join; hold kept it in place while its owner"
                    + " walked 12 blocks off, follow brought it, pose sneaking showed, come put it beside its owner; quitting"
                    + " removed it; " + player.heard().size() + " chat lines heard");
        }

        private void wordsThatAnswerAtOnce() {
            run();
            expect(lastHeard().startsWith("/companion follow"), "no word did not answer with the help");
            expect(lastHeard().contains(" Right-click the companion for their pack, sneak and right-click to ask them to make"
                    + " something. They follow on foot; come fetches them when they cannot keep up. A new order is weighed"
                    + " against the job in hand: follow and hold set the job aside, backlog lists what waits, resume sends them"
                    + " back, drop forgets it. The world starts peaceful; mob <type> switches it to easy. fresh makes them as"
                    + " new beside you: what was in their pack is gone. Also: "), "the help reads " + lastHeard());
            run("nosuchword");
            expect(lastHeard().startsWith("/companion follow"), "a wrong word did not answer with the help");
            run("hunger", "6");
            expect(companion.hunger().foodLevel() == 6 && lastHeard().contains("food 6 of 20"), "hunger 6 did not set and report it");
            run("hunger", "20");
            run("pose", "nonsense");
            expect(lastHeard().startsWith("Poses a mannequin accepts"), "a wrong pose did not list the poses");
            run("skin");
            expect(lastHeard().startsWith("Skins: "), "skin with no name did not list the skins");
            run("pack");
            expect(player.opened().equals(List.of(companion.pack().getInventory())), "pack did not open the pack screen");
            int heardBefore = player.heard().size();
            run("trade");
            expect(player.tradeScreensOpened() == 0 && player.heard().size() == heardBefore + 1
                    && lastHeard().equals("Ranger can make nothing from their pack or from what you carry. Put logs, planks or"
                            + " ore in their pack (right-click Ranger) and ask again."),
                    "trade with nothing to make did not say so: " + lastHeard());
            PackStore.of(companion.pack()).add(org.bukkit.Material.OAK_LOG, 2);
            run("trade");
            expect(player.tradeScreensOpened() == 1, "trade with logs in the pack did not open the request screen");
            PackStore.of(companion.pack()).take(org.bukkit.Material.OAK_LOG, 2);
            heardBefore = player.heard().size();
            run("craft");
            expect(player.heard().size() == heardBefore + 1, "craft with no item did not answer");
            run("kit");
            expect(companion.body().getEquipment().getItemInMainHand().getType() == org.bukkit.Material.IRON_SWORD,
                    "after kit it does not hold its sword");
            for (String word : List.of("backlog", "resume", "drop")) {
                run(word);
                // The loop contract's section 3, outcome nothing_waiting, word for word.
                expect(lastHeard().equals("Nothing waits: Ranger has no jobs set aside."),
                        word + " with nothing waiting answered " + lastHeard());
            }
            player.asPlayer().setOp(false);
            run("mob", "zombie");
            expect(lastHeard().startsWith("Only an operator can spawn a mob"), "mob obeyed a player who is not an operator");
            player.asPlayer().setOp(true);
            expect(demo.command().onCommand(Bukkit.getConsoleSender(), null, "companion", new String[0]),
                    "the console was not answered");
        }

        private void tabCompletion() {
            expect(complete("po").equals(List.of("pose")), "tab after po offered " + complete("po"));
            expect(complete("pose", "sn").contains("sneaking"), "tab after pose sn offered " + complete("pose", "sn"));
            expect(complete("hunger", "g").equals(List.of("give")), "tab after hunger g offered " + complete("hunger", "g"));
            expect(complete("re").equals(List.of("resume")), "tab after re offered " + complete("re"));
            expect(complete("ba").equals(List.of("backlog")), "tab after ba offered " + complete("ba"));
            expect(complete("dr").equals(List.of("drop")), "tab after dr offered " + complete("dr"));
            expect(CompanionCommand.HELP.contains("| backlog | resume | drop |"), "the help does not name backlog, resume and drop");
        }

        private void run(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        private List<String> complete(String... words) {
            return demo.command().onTabComplete(player.asPlayer(), null, "companion", words);
        }

        private double distanceToOwner() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), player.asPlayer().getLocation());
        }
    }

    /**
     * {@code /companion fresh} on a companion that has been given things, hurt, made hungry, put on hold and
     * sent on an errand: the errand ends as a new order ends it, and the companion is as a join makes it.
     */
    private static final class MadeFresh extends DemoWithStandInPlayer {
        private static final int FRESH_AT = 10;
        private static final int VERDICT_AT = 15;
        private static final String LOG_LINE = "SPIKE|demo|Ranger|";
        private final List<String> logged = new ArrayList<>();
        private final Handler capture = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                String message = entry.getMessage();
                int at = message == null ? -1 : message.indexOf(LOG_LINE);
                if (at >= 0) {
                    logged.add(message.substring(at + LOG_LINE.length()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        private DemoCompanion old;
        private Mannequin oldBody;

        /** Never finishes on its own. */
        private static final class Chores implements Errand {
            @Override
            public String name() {
                return "chores";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                return true;
            }
        }

        @Override
        public String id() {
            return "demo_fresh";
        }

        @Override
        public String claim() {
            return "/companion fresh, from an operator only, ends the companion's errand and leaves it as a join does: its"
                    + " kit worn and held, 8 bread and nothing else in its pack, full health, food 20 with a new companion's"
                    + " saturation, following, on the ground beside its owner; the owner is told what was lost";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(capture);
            join(arena);
            if (companion == null) {
                return;
            }
            companion.pack().getInventory().addItem(new ItemStack(Material.COBBLESTONE, 64), new ItemStack(Material.DIAMOND, 3));
            companion.hunger().set(5, 0.0F);
            companion.body().setHealth(8.0);
            run("hold");
            companion.start(new Chores());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return verdict("");
            }
            demo.tick();
            if (tick == FRESH_AT) {
                List<String> offered = demo.command().onTabComplete(player.asPlayer(), null, "companion", new String[] {"fr"});
                expect(offered.equals(List.of("fresh")), "tab after fr offered " + offered);
                expect(CompanionCommand.HELP.contains("| fresh."), "the help does not name fresh");
                old = companion;
                oldBody = companion.body();
                player.asPlayer().setOp(false);
                run("fresh");
                expect(demo.of(player.id()) == old
                                && lastHeard().equals("Only an operator can make Ranger fresh: what is in their pack would be gone."),
                        "fresh obeyed a player who is not an operator");
                player.asPlayer().setOp(true);
                run("fresh");
                companion = demo.of(player.id());
                arena.track(companion.body());
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            judge(arena);
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture);
            quit();
            return verdict("as new after fresh: " + packContents(companion) + ", worn and held " + worn(companion)
                    + Checks.fmt(", health %.1f, food %d, saturation %.1f, order %s, %.1f blocks from its owner at height %.2f;",
                    companion.body().getHealth(), companion.hunger().foodLevel(), companion.hunger().saturation(),
                    companion.order(), distanceToOwner(), companion.body().getY() - arena.at(0, 0, 0.0F).getY())
                    + " the owner heard: " + lastHeard() + "; logged: " + logged);
        }

        private void judge(Arena arena) {
            expect(companion != old, "fresh kept the old companion");
            expect(!oldBody.isValid(), "the old body is still in the world");
            expect(!old.workload().hasErrand() && !companion.workload().hasErrand(), "an errand is still running");
            int ended = logged.indexOf("errand ended early: chores");
            int fresh = logged.indexOf("made fresh");
            expect(ended >= 0 && fresh > ended, "the log did not say the errand ended and then made fresh: " + logged);
            expect(packContents(companion).equals(Map.of(Material.IRON_HELMET, 1, Material.IRON_CHESTPLATE, 1,
                            Material.IRON_LEGGINGS, 1, Material.IRON_BOOTS, 1, Material.IRON_SWORD, 1, Material.SHIELD, 1,
                            Material.BREAD, 8)),
                    "the pack holds " + packContents(companion));
            expect(worn(companion).equals(Map.of(EquipmentSlot.HEAD, Material.IRON_HELMET, EquipmentSlot.CHEST,
                            Material.IRON_CHESTPLATE, EquipmentSlot.LEGS, Material.IRON_LEGGINGS, EquipmentSlot.FEET,
                            Material.IRON_BOOTS, EquipmentSlot.HAND, Material.IRON_SWORD, EquipmentSlot.OFF_HAND, Material.SHIELD)),
                    "it wears and holds " + worn(companion));
            expect(companion.body().getHealth() == companion.body().getAttribute(Attribute.MAX_HEALTH).getValue(),
                    "health is " + companion.body().getHealth());
            expect(companion.hunger().foodLevel() == HungerRules.MAX_FOOD
                    && companion.hunger().saturation() == HungerRules.START_SATURATION && companion.hunger().exhaustion() == 0.0F,
                    "hunger is " + companion.hunger().foodLevel() + " and " + companion.hunger().saturation());
            expect(companion.order() == Stance.Order.FOLLOW, "the order is " + companion.order());
            expect(distanceToOwner() <= 2.5 && companion.body().getY() == arena.at(0, 0, 0.0F).getY(),
                    "it is not on the ground beside its owner");
            expect(lastHeard().equals("Ranger is as new: their starting kit, 8 bread and nothing else. What was in their pack is gone."),
                    "the owner heard " + lastHeard());
        }

        /** Every real item in the pack, by kind, the worn row included; the row's markers and the hunger gauge left out. */
        private static Map<Material, Integer> packContents(DemoCompanion companion) {
            Map<Material, Integer> held = new EnumMap<>(Material.class);
            for (ItemStack item : companion.pack().getInventory().getContents()) {
                if (item != null && !CompanionPack.isMarker(item)) {
                    held.merge(item.getType(), item.getAmount(), Integer::sum);
                }
            }
            return held;
        }

        private static Map<EquipmentSlot, Material> worn(DemoCompanion companion) {
            Map<EquipmentSlot, Material> worn = new EnumMap<>(EquipmentSlot.class);
            EntityEquipment equipment = companion.body().getEquipment();
            for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                    EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
                worn.put(slot, equipment.getItem(slot).getType());
            }
            return worn;
        }

        private void run(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        private double distanceToOwner() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), player.asPlayer().getLocation());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture);
            return super.onTimeout(arena);
        }
    }

    /** A right-click on the companion: the pack screen, or the request screen when sneaking, and nothing for any other click. */
    private static final class RightClickOpensScreens extends DemoWithStandInPlayer {
        private static final int CLICK_AT = 5;
        private PackScreens screens;
        private Mannequin stranger;

        @Override
        public String id() {
            return "demo_right_click_screens";
        }

        @Override
        public String claim() {
            return "Through the demo's own click handler, with a stand-in for the player: a right-click on its companion "
                    + "opens the pack screen, a sneaking right-click the request screen, and a click with the other hand or "
                    + "on another mannequin is left to the game";
        }

        @Override
        public int timeoutTicks() {
            return CLICK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class), demo, new RequestScreens(JavaPlugin.getPlugin(SpikePlugin.class), LoopCompanions.NONE));
            stranger = arena.mannequin(4, 3);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return Outcome.fail("joining gave no companion");
            }
            if (tick < CLICK_AT) {
                return null;
            }
            PlayerInteractEntityEvent plain = click(companion.body(), EquipmentSlot.HAND);
            expect(plain.isCancelled() && player.opened().equals(List.of(companion.pack().getInventory())),
                    "a right-click did not open the pack screen");
            PlayerInteractEntityEvent otherHand = click(companion.body(), EquipmentSlot.OFF_HAND);
            expect(!otherHand.isCancelled() && player.opened().size() == 1, "the click's second event, for the other hand, was acted on");
            PlayerInteractEntityEvent onStranger = click(stranger, EquipmentSlot.HAND);
            expect(!onStranger.isCancelled() && player.opened().size() == 1, "a click on another mannequin was acted on");
            player.sneak(true);
            PackStore.of(companion.pack()).add(org.bukkit.Material.OAK_LOG, 2);
            PlayerInteractEntityEvent sneaking = click(companion.body(), EquipmentSlot.HAND);
            expect(sneaking.isCancelled() && player.tradeScreensOpened() == 1 && player.opened().size() == 1,
                    "a sneaking right-click with logs in the pack did not open the request screen");
            // The plugin stops with the player still online: no quit event comes, and the rights must end all the same.
            boolean wasOperator = player.isOperator();
            demo.removeAll();
            expect(wasOperator && !player.isOperator(), "stopping the demo left the operator rights that joining gave");
            expect(!companion.body().isValid(), "stopping the demo left the body in the world");
            return verdict("right-click: pack screen opened and the click cancelled; other hand: left alone; another"
                    + " mannequin: left alone; sneaking with 2 oak logs in the pack: request screen opened; stopping the"
                    + " demo with the player online took its operator rights back and removed the body");
        }

        private PlayerInteractEntityEvent click(Entity clicked, EquipmentSlot hand) {
            PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(player.asPlayer(), clicked, hand);
            screens.onRightClick(event);
            return event;
        }
    }

    /**
     * A slime's touch as the last hit. The touch is dealt in the middle of the companion's tick, so the rest of
     * that tick must not go on with a dead body: no work on its errand.
     */
    private static final class DeadBodyDoesNoWork extends ScriptedCompanionCheck {
        private static final int WORK_FROM = 5;
        private static final int TOUCH_AT = 15;
        private final WorkWatch errand = new WorkWatch();

        /** Never finishes, and counts the ticks it was asked to work, and those of them with a dead body. */
        private static final class WorkWatch implements Errand {
            private int worked;
            private int workedWhileDead;

            @Override
            public String name() {
                return "watch";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                worked++;
                workedWhileDead += worker.body().isDead() ? 1 : 0;
                return true;
            }
        }

        @Override
        public String id() {
            return "demo_dead_body_does_no_work";
        }

        @Override
        public String claim() {
            return "When a slime's touch kills the demo companion in the middle of its tick, the errand is not worked on with "
                    + "the dead body";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        /** No food, so that being hurt does not start a meal, which would pause the errand for another reason. */
        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            companion.pack().getInventory().remove(org.bukkit.Material.BREAD);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WORK_FROM) {
                companion.start(errand);
            }
            if (tick == TOUCH_AT) {
                body().setHealth(0.5);
                Slime slime = arena.mob(Slime.class, 0, 0);
                slime.setSize(2);
                slime.teleport(body().getLocation());
            }
            if (timesSaid("killed") == 0) {
                return null;
            }
            return verdict(errand.worked >= TOUCH_AT - WORK_FROM && errand.workedWhileDead == 0,
                    Checks.fmt("the errand was worked on %d ticks, %d of them with a dead body; log: %s",
                            errand.worked, errand.workedWhileDead, log()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the slime's touch did not kill it in " + timeoutTicks() + " ticks, so nothing was proven; log: " + log());
        }
    }

    /** The rule that decides whether the demo makes its players operators, by itself. */
    private static final class OperatorsOnLocalServerOnly implements Check {
        private static final List<String> THIS_MACHINE_ONLY = List.of("127.0.0.1", "127.0.1.1", "127.255.255.255", "::1");
        /** The last six look local and are not an address written out in full: host names, a short form, an octet too large. */
        private static final List<String> REACHABLE = List.of("", "0.0.0.0", "192.168.1.20", "10.0.0.5", "203.0.113.7", "::",
                "localhost", "127.0.0.1.example.org", "127.evil", "127.1", "127.0.0.256", "127.0.0.1 ");

        @Override
        public String id() {
            return "demo_operators_local_only";
        }

        @Override
        public String claim() {
            return "The demo makes its players operators only when the server-ip setting keeps the server on this machine;"
                    + " an empty setting, which listens on every network, does not";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            List<String> wrong = new ArrayList<>();
            THIS_MACHINE_ONLY.stream().filter(ip -> !DemoMode.listensOnThisMachineOnly(ip)).forEach(wrong::add);
            REACHABLE.stream().filter(DemoMode::listensOnThisMachineOnly).forEach(wrong::add);
            String detail = Checks.fmt("operators with server-ip %s; none with %s (the first is the empty setting); judged wrongly: %s",
                    THIS_MACHINE_ONLY, REACHABLE, wrong);
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * A hard stop with a player the demo made an operator. The demo is thrown away with neither a quit nor the plugin's
     * stop, and the check puts the player's id on the server's real operator list, as the game keeps a right on disk
     * through a stop (created directly). A second demo over the same folder takes the right back from the player, who is
     * not online: the server has no player with that id. The check calls the second demo's reconciling itself, so it
     * does not prove that {@code start()} calls it; the played case SES-11 in docs/manualTest_companionBody.md does. The
     * server's operator list is left as the check found it, whatever the verdict.
     */
    private static final class RightTakenBackAfterAHardStop extends DemoWithStandInPlayer {
        private int operatorsBefore;
        private int operatorsWithIt;
        private int recordedOnJoining;

        @Override
        public String id() {
            return "demo_operator_right_taken_back_after_a_hard_stop";
        }

        @Override
        public String claim() {
            return "An operator right the demo gave does not outlive a hard stop: with the demo thrown away with neither a quit"
                    + " nor a stop, and the right on the server's operator list, a second demo over the same folder takes it"
                    + " back from the player, who is not online, and empties its record";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            operatorsBefore = Bukkit.getOperators().size();
            join(arena);
            expect(player.isOperator(), "joining did not make the stand-in an operator");
            recordedOnJoining = recordLines().size();
            expect(recordLines().equals(List.of(player.id().toString())),
                    "after joining the record held " + recordedOnJoining + " lines, not the stand-in's id alone");
            onTheServersList().setOp(true);
            operatorsWithIt = Bukkit.getOperators().size();
            expect(onTheServersList().isOp(), "the id could not be put on the server's operator list");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean online;
            boolean operatorAfter;
            int recordedAfter;
            try {
                new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), recordFolder).takeBackRightsLeftFromAStop();
                online = Bukkit.getPlayer(player.id()) != null;
                operatorAfter = onTheServersList().isOp();
                recordedAfter = recordLines().size();
            } finally {
                leaveTheOperatorListAsFound();
            }
            int operatorsAfter = Bukkit.getOperators().size();
            expect(!online, "the server has a player online with the stand-in's id");
            expect(!operatorAfter, "after the second demo reconciled, the player is still an operator");
            expect(recordedAfter == 0, "after the second demo reconciled, the record holds " + recordedAfter + " lines");
            expect(operatorsAfter == operatorsBefore, "the server's operator list was not left as found");
            return verdict(Checks.fmt("joined: an operator, the record held %d line, the stand-in's id; the id put on the"
                    + " server's operator list (%d operators before, %d with it); the demo thrown away; a second demo over the"
                    + " same folder reconciled: the player, not online, an operator: %s, the record held %d lines; the"
                    + " server's operator list left at %d", recordedOnJoining, operatorsBefore, operatorsWithIt,
                    operatorAfter, recordedAfter, operatorsAfter));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            leaveTheOperatorListAsFound();
            return super.onTimeout(arena);
        }

        /** The stand-in's id as the server sees it: a player who is not online, by id. */
        private OfflinePlayer onTheServersList() {
            return Bukkit.getOfflinePlayer(player.id());
        }

        /** The check put the stand-in's id on the list, so taking it off leaves the list as found. */
        private void leaveTheOperatorListAsFound() {
            if (player != null && onTheServersList().isOp()) {
                onTheServersList().setOp(false);
            }
        }

        /** The record's lines, read here and not through the demo, so that the demo is not its own witness. */
        private List<String> recordLines() {
            Path file = recordFolder.resolve(DemoMode.RIGHTS_RECORD);
            try {
                return Files.exists(file) ? Files.readAllLines(file).stream().filter(line -> !line.isBlank()).toList() : List.of();
            } catch (IOException unreadable) {
                throw new UncheckedIOException("the check could not read the demo's record", unreadable);
            }
        }
    }

    /**
     * An errand runs when the companion is free and finishes by itself. A follow order sets the next one aside,
     * as it is, and nothing takes it up again until the owner sends it back; it then carries on where it was.
     */
    private static final class ErrandRuns extends ScriptedCompanionCheck {
        private static final int WORK_TICKS = 10;
        private static final int FIRST_AT = 5;
        private static final int SECOND_AT = 30;
        private static final int ORDER_AT = 35;
        private static final int RESUME_AT = 45;
        private static final int VERDICT_AT = 60;
        private final Counting first = new Counting();
        private final Counting second = new Counting();
        private boolean busyBetween;
        private boolean busyWhileSetAside;
        private int waitingWhileSetAside;
        private int workedWhileSetAside;

        /** Finishes after a set number of working ticks, and counts what the companion asked of it. */
        private static final class Counting implements Errand {
            private int worked;
            private int paused;

            @Override
            public String name() {
                return "count";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                worked++;
                return worked < WORK_TICKS;
            }

            @Override
            public void pause(Worker worker) {
                paused++;
            }
        }

        @Override
        public String id() {
            return "demo_errand";
        }

        @Override
        public String claim() {
            return "The demo companion works on an errand until it is finished; a follow order sets the next one aside,"
                    + " which waits until the owner says resume and then carries on to its end";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == FIRST_AT) {
                companion.start(first);
            }
            if (tick == SECOND_AT - 1) {
                busyBetween = companion.workload().hasErrand();
            }
            if (tick == SECOND_AT) {
                companion.start(second);
            }
            if (tick == ORDER_AT) {
                companion.order(Stance.Order.FOLLOW);
            }
            if (tick == RESUME_AT) {
                busyWhileSetAside = companion.workload().hasErrand();
                waitingWhileSetAside = companion.workload().waitingJobs();
                workedWhileSetAside = second.worked;
                companion.workload().resume();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("first errand: worked %d ticks, paused %d times; second: worked %d before it was"
                            + " sent back, paused %d, %d in all; while set aside: on an errand %b, %d waiting; on an errand at"
                            + " the end: %b, %d waiting; owner told: %s; log: %s",
                    first.worked, first.paused, workedWhileSetAside, second.paused, second.worked, busyWhileSetAside,
                    waitingWhileSetAside, companion.workload().hasErrand(), companion.workload().waitingJobs(),
                    owner.told(), log());
            boolean firstRanOut = first.worked == WORK_TICKS && first.paused == 0 && !busyBetween;
            boolean secondSetAside = workedWhileSetAside == ORDER_AT - SECOND_AT && second.paused == 1
                    && timesSaid("errand shelved: count") == 1 && !busyWhileSetAside && waitingWhileSetAside == 1;
            boolean secondTakenUp = second.worked == WORK_TICKS && timesSaid("errand taken up again: count") == 1;
            return verdict(firstRanOut && secondSetAside && secondTakenUp && timesSaid("errand started: count") == 2
                    && timesSaid("errand finished: count") == 2 && timesSaid("errand ended early") == 0
                    && !companion.workload().hasErrand() && companion.workload().waitingJobs() == 0, detail);
        }
    }
}
