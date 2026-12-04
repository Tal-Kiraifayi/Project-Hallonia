package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * The demo companion run whole, with a stand-in for its owner. These cover the rules that otherwise run
 * only when a player has joined: what it does in a fight, when its owner sleeps, sneaks or walks off, and
 * when it comes back after dying. They prove what the server does, not what a client draws.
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
                new PoseFollowsOwner());
    }

    /** An owner with no player behind it. A check changes its fields to script what a player would do. */
    private static final class StandInOwner implements Owner {
        private final List<String> told = new ArrayList<>();
        private Location at;
        private boolean sleeping;
        private boolean sneaking;
        private boolean dead;

        StandInOwner(Location at) {
            this.at = at;
        }

        void moveTo(Location where) {
            at = where;
            sleeping = false;
        }

        /** Where the game puts a sleeping player: in the bed's head block. */
        void lieIn(Block bedHead) {
            at = bedHead.getLocation().add(0.5, 0.6875, 0.5);
            sleeping = true;
        }

        @Override
        public Location location() {
            return at.clone();
        }

        @Override
        public boolean isSleeping() {
            return sleeping;
        }

        @Override
        public boolean isSneaking() {
            return sneaking;
        }

        @Override
        public boolean isDead() {
            return dead;
        }

        /** No mob can be after an owner that has no body. The mobs in these checks go for the companion. */
        @Override
        public boolean isTargetOf(Mob mob) {
            return false;
        }

        @Override
        public void tell(String message) {
            told.add(message);
        }
    }

    /** Ticks one demo companion beside a stand-in owner, and hands each check what the companion reported. */
    private abstract static class Scripted implements Check {
        static final double OWNER_DX = -6.0;
        final List<String> said = new ArrayList<>();
        StandInOwner owner;
        DemoCompanion companion;
        private Mannequin tracked;
        private int heard;

        /** The owner stands at the given offset facing +X, so the companion appears 2 blocks further along +X. */
        void startCompanion(Arena arena, double ownerDx, double ownerDz) {
            owner = new StandInOwner(arena.at(ownerDx, ownerDz, Arena.FACING_PLUS_X));
            companion = new DemoCompanion(owner, said::add);
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            companion.tick();
            if (companion.body() != tracked) {
                tracked = arena.track(companion.body());
            }
            List<String> fresh = List.copyOf(said.subList(heard, said.size()));
            heard = said.size();
            return observe(arena, tick, fresh);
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

    /** A whole fight: it stands up, closes in facing the mob, keeps its shield up except to swing, and kills it. */
    private static final class Fight extends Scripted implements Listener {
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
            owner.sneaking = true;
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
    private static final class SleepsWithOwner extends Scripted {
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
    private static final class HoldStaysAwake extends Scripted {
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
                companion.order(DemoCompanion.Order.HOLD);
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
    private static final class MobWakesIt extends Scripted {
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

    /** After dying it stays away while a monster is near its owner or its owner is dead, then comes back. */
    private static final class SafeReturn extends Scripted {
        private static final int KILLED_AT = 5;
        private static final int MONSTER_LEAVES_AT = 150;
        private static final int OWNER_ALIVE_AT = 170;
        private static final int VERDICT_AT = 173;
        private Zombie monster;
        private boolean awayWhileMonsterNear;
        private boolean saidDelayed;
        private boolean awayWhileOwnerDead;

        @Override
        public String id() {
            return "demo_safe_return";
        }

        @Override
        public String claim() {
            return "After dying, the demo companion does not come back while a monster is within 10 blocks of its owner "
                    + "or its owner is dead, and appears beside its owner once neither is true";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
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
                owner.dead = true;
            }
            if (tick == OWNER_ALIVE_AT) {
                awayWhileOwnerDead = body().isDead();
                owner.dead = false;
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            boolean back = !body().isDead();
            double fromOwner = FollowSteering.horizontalDistance(body().getLocation(), owner.location());
            String detail = Checks.fmt("killed at tick %d; still away at tick %d with a monster near: %b, and said so: %b; "
                            + "still away at tick %d with its owner dead: %b; back at tick %d: %b, %.1f blocks from its owner; "
                            + "owner was told %d time(s); log: %s",
                    KILLED_AT, MONSTER_LEAVES_AT, awayWhileMonsterNear, saidDelayed, OWNER_ALIVE_AT, awayWhileOwnerDead,
                    VERDICT_AT, back, fromOwner, owner.told.size(), log());
            return verdict(awayWhileMonsterNear && saidDelayed && awayWhileOwnerDead && back && fromOwner <= 2.5
                    && timesSaid("body spawned") == 2 && owner.told.size() == 1, detail);
        }
    }

    /** Its pose follows its owner, and a pose asked for by command lasts only until it has to walk. */
    private static final class PoseFollowsOwner extends Scripted {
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
                case 5 -> owner.sneaking = true;
                case 8 -> {
                    crouchedWithOwner = has(Pose.SNEAKING);
                    owner.sneaking = false;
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
}
