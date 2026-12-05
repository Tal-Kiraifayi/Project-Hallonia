package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.TickGuard;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;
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
                new OperatorsOnLocalServerOnly());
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

    /** After dying it stays away while a monster is near its owner or its owner is dead, then comes back. */
    private static final class SafeReturn extends ScriptedCompanionCheck {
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
                owner.die();
            }
            if (tick == OWNER_ALIVE_AT) {
                awayWhileOwnerDead = body().isDead();
                owner.revive();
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
                    VERDICT_AT, back, fromOwner, owner.told().size(), log());
            return verdict(awayWhileMonsterNear && saidDelayed && awayWhileOwnerDead && back && fromOwner <= 2.5
                    && timesSaid("body spawned") == 2 && owner.told().size() == 1, detail);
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

    /** The rule that decides whether the demo makes its players operators, by itself. */
    private static final class OperatorsOnLocalServerOnly implements Check {
        private static final List<String> THIS_MACHINE_ONLY = List.of("127.0.0.1", "127.0.1.1", "localhost", "::1");
        private static final List<String> REACHABLE = List.of("", "0.0.0.0", "192.168.1.20", "10.0.0.5", "203.0.113.7", "::");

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

    /** An errand runs when the companion is free, finishes by itself, and is ended by a new order. */
    private static final class ErrandRuns extends ScriptedCompanionCheck {
        private static final int WORK_TICKS = 10;
        private static final int FIRST_AT = 5;
        private static final int SECOND_AT = 30;
        private static final int ORDER_AT = 35;
        private static final int VERDICT_AT = 40;
        private final Counting first = new Counting();
        private final Counting second = new Counting();
        private boolean busyBetween;

        /** Finishes after a set number of working ticks, and counts what the companion asked of it. */
        private static final class Counting implements Errand {
            private int worked;
            private int paused;

            @Override
            public String name() {
                return "count";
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
            return "The demo companion works on an errand until it is finished, and a new order ends one early";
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
                busyBetween = companion.isOnErrand();
            }
            if (tick == SECOND_AT) {
                companion.start(second);
            }
            if (tick == ORDER_AT) {
                companion.order(DemoCompanion.Order.FOLLOW);
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("first errand: worked %d ticks, paused %d times; second: worked %d, paused %d;"
                            + " on an errand at the end: %b; log: %s",
                    first.worked, first.paused, second.worked, second.paused, companion.isOnErrand(), log());
            boolean firstRanOut = first.worked == WORK_TICKS && first.paused == 0 && !busyBetween
                    && timesSaid("errand finished: count") == 1;
            boolean secondCutShort = second.worked == ORDER_AT - SECOND_AT && second.paused == 1
                    && timesSaid("errand ended early: count") == 1;
            return verdict(firstRanOut && secondCutShort && timesSaid("errand started: count") == 2
                    && !companion.isOnErrand(), detail);
        }
    }
}
