package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Fight;
import dev.hallonia.spike.core.HealthWatch;
import dev.hallonia.spike.paper.fight.ShieldArm;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * CMB-05 in a running fight: what one plain hit does to where the companion stands while it fights another mob. The
 * measure is the game's rule ({@link MovementChecks#pushDistance}), not the plugin's code.
 *
 * <p>The rule has two halves ({@code LivingEntity.hurtServer}, 26.3 source). A hit pushes at 0.4 and flashes red. But
 * a hit that a shield stops whole neither pushes nor flashes, and it starts the half second in which the next hit only
 * counts for what it takes over the last one: that next hit takes its health and, again, neither pushes nor flashes.
 */
final class FightPushChecks {
    private FightPushChecks() {
    }

    static List<Check> all() {
        return List.of(new HitInAFight(false), new HitInAFight(true));
    }

    /**
     * The demo companion, in its kit, fights a zombie 3 blocks in front of it: within its reach, so it stands, turns to
     * it, strikes every 12 ticks and has its shield up in between. That opponent has 200 health, so the fight outlasts
     * the scene. A second zombie, after nobody, stands one block off, behind and to the side, outside the shield's arc.
     * Both have their AI off and hit only when the check calls their attack. Once the companion has struck, stands
     * still and its shield counts, the second zombie lands one plain hit; in the other scene the opponent's hit on the
     * shield comes {@link #AFTER_THE_BLOCK} ticks before it.
     *
     * <p>The push goes past the opponent's side and ends within reach of it, so the companion has no cause to walk, and
     * all it moves is the push.
     *
     * @platform.paper hit-in-a-fight: LivingEntity#attack on a mob calls the game's Mob.doHurtTarget; the moment of
     *     invulnerability is read with getNoDamageTicks. Hypothesis: no server has run these checks.
     * @platform.neoforge hit-in-a-fight: Mob#doHurtTarget(ServerLevel, Entity) and Entity#damageCooldownTime, in the
     *     mod's FightChecks. Hypothesis: no server has run these checks.
     */
    private static final class HitInAFight extends ScriptedCompanionCheck implements Listener {
        private static final int FOES_AT = 30;
        /** For the first strike and a shield that counts again: a strike comes every 12 ticks. */
        private static final int READY_WITHIN = 60;
        private static final int WATCH_FOR = 60;
        /** At rest for the last this many ticks of the watch, at least. */
        private static final int STILL_FOR = 20;
        /** Less than this across in a tick is no progress: the game sets a slower body's speed to 0. */
        private static final double NO_PROGRESS = 0.003;
        private static final double OPPONENT_DX = 3.0;
        /** One block from the companion, 127 degrees off where it looks: a shield covers 90 to each side. */
        private static final double HITTER_DX = -0.6;
        private static final double HITTER_DZ = 0.8;
        private static final double OPPONENTS_HEALTH = 200.0;
        /** A shield counts 5 ticks after it goes up (0.25 seconds in its own data), and one to spare. */
        private static final int SHIELD_COUNTS_AFTER = 6;
        /** Well within the 10 ticks in which a hit only counts for what it takes over the last one. */
        private static final int AFTER_THE_BLOCK = 4;
        private static final int SHORTENED_ABOVE = 10;
        /** {@code LivingEntity.dealDefaultKnockback}, written here. */
        private static final double HIT_STRENGTH = 0.4;
        /** As {@code knockback_from_one_hit_matches_the_rule} has it. */
        private static final double TOLERANCE = 0.10;
        private static final double MOST_SIDEWAYS = 0.05;
        /** Not pushed: a push at 0.4 moves it that far in its first tick. */
        private static final double NOT_MOVED = 0.01;
        /** Five strikes fit in the 60 ticks watched; the one before the hit may push the first back. */
        private static final int LEAST_STRIKES_AFTER = 3;
        private final boolean afterABlock;
        private final List<Double> finalDamages = new ArrayList<>();
        private Zombie opponent;
        private Zombie hitter;
        private Location last;
        private Location stoodAt;
        private int strikesBefore;
        private int strikesAfter;
        private int blockedAt = -1;
        private int hitAt = -1;
        private int heardBefore;
        private int shortenedFor;
        private double healthBefore = Double.NaN;
        private double healthAfter = Double.NaN;
        private double mostMoveWhileStill;
        private boolean lostItsOpponent;

        HitInAFight(boolean afterABlock) {
            this.afterABlock = afterABlock;
        }

        @Override
        public String id() {
            return afterABlock ? "fight_a_hit_right_after_a_blocked_one_hurts_and_does_not_push"
                    : "fight_a_hit_in_a_fight_pushes_as_the_rule";
        }

        @Override
        public String claim() {
            return afterABlock
                    ? "In a fight, a plain hit from behind 4 ticks after one its shield stopped takes the companion's"
                            + " health and does not move it, as the game has it, and the fight goes on"
                    : "In a fight, in its kit and with its shield up, the companion is pushed by one plain hit from"
                            + " behind as far as the game's rule at 0.4 works out (within 0.10 blocks), and the fight"
                            + " goes on";
        }

        @Override
        public int timeoutTicks() {
            return FOES_AT + READY_WITHIN + WATCH_FOR + 20;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (companion != null && event.getEntity().equals(body())) {
                finalDamages.add(event.getFinalDamage());
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < FOES_AT) {
                return null;
            }
            if (tick == FOES_AT) {
                putFoes(arena);
                last = body().getLocation();
                return null;
            }
            int struckNow = (int) fresh.stream().filter(line -> line.startsWith(Fight.STRUCK_PREFIX + "ZOMBIE ")).count();
            Location here = body().getLocation();
            double moved = FollowSteering.horizontalDistance(last, here);
            last = here;
            if (hitAt < 0) {
                strikesBefore += struckNow;
                hitOnceReady(tick, moved < NO_PROGRESS);
                return null;
            }
            strikesAfter += struckNow;
            lostItsOpponent |= fresh.contains(Fight.NO_OPPONENT);
            if (tick > hitAt + WATCH_FOR - STILL_FOR) {
                mostMoveWhileStill = Math.max(mostMoveWhileStill, moved);
            }
            return tick < hitAt + WATCH_FOR ? null : finish(verdictNow());
        }

        private void putFoes(Arena arena) {
            double dx = body().getLocation().getX() - arena.x(0);
            double dz = body().getLocation().getZ() - arena.z(0);
            opponent = arena.mob(Zombie.class, dx + OPPONENT_DX, dz);
            opponent.setAI(false);
            opponent.getAttribute(Attribute.MAX_HEALTH).setBaseValue(OPPONENTS_HEALTH);
            opponent.setHealth(OPPONENTS_HEALTH);
            opponent.setTarget(body());
            hitter = arena.mob(Zombie.class, dx + HITTER_DX, dz + HITTER_DZ);
            hitter.setAI(false);
        }

        private void hitOnceReady(int tick, boolean still) {
            if (blockedAt >= 0) {
                if (tick == blockedAt + AFTER_THE_BLOCK) {
                    land(tick);
                }
                return;
            }
            boolean shieldCounts = ShieldArm.isRaised(body())
                    && body().getActiveItemUsedTime() >= SHIELD_COUNTS_AFTER;
            if (strikesBefore == 0 || !still || !shieldCounts) {
                return;
            }
            if (afterABlock) {
                opponent.attack(body());
                blockedAt = tick;
            } else {
                land(tick);
            }
        }

        private void land(int tick) {
            hitAt = tick;
            stoodAt = body().getLocation();
            shortenedFor = body().getNoDamageTicks();
            healthBefore = body().getHealth();
            heardBefore = said.size();
            hitter.attack(body());
            healthAfter = body().getHealth();
        }

        private Outcome verdictNow() {
            Location rest = body().getLocation();
            double lineX = stoodAt.getX() - hitter.getLocation().getX();
            double lineZ = stoodAt.getZ() - hitter.getLocation().getZ();
            double length = Math.hypot(lineX, lineZ);
            double moveX = rest.getX() - stoodAt.getX();
            double moveZ = rest.getZ() - stoodAt.getZ();
            double pushed = (moveX * lineX + moveZ * lineZ) / length;
            double sideways = Math.abs(moveX * lineZ - moveZ * lineX) / length;
            double expected = afterABlock ? 0.0 : MovementChecks.pushDistance(HIT_STRENGTH);
            double within = afterABlock ? NOT_MOVED : TOLERANCE;
            boolean right = Math.abs(pushed - expected) <= within && sideways <= MOST_SIDEWAYS
                    && mostMoveWhileStill < NO_PROGRESS;
            long took = said.subList(heardBefore, said.size()).stream()
                    .filter(line -> line.startsWith(HealthWatch.TOOK_PREFIX)).count();
            boolean hurtOnce = healthAfter < healthBefore && took == 1;
            boolean goesOn = strikesAfter >= LEAST_STRIKES_AFTER && !lostItsOpponent && !opponent.isDead();
            String detail = Checks.fmt("pushed %.3f blocks away from the zombie that hit it, the rule gives %.3f"
                            + " (within %.2f asked), sideways %.3f (at most %.2f), moved at most %.4f in a tick of"
                            + " the last %d"
                            + " (under %.3f): %b; health %.2f to %.2f, took lines %d (1): %b; strikes before the hit"
                            + " %d, after it %d (at least %d), lost its opponent %b: %b; %s",
                    pushed, expected, within, sideways, MOST_SIDEWAYS, mostMoveWhileStill, STILL_FOR, NO_PROGRESS,
                    right, healthBefore, healthAfter, took, hurtOnce, strikesBefore, strikesAfter, LEAST_STRIKES_AFTER,
                    lostItsOpponent, goesOn, staging());
            return isStaged() ? verdict(right && hurtOnce && goesOn, detail) : Outcome.fail("cannot stage: " + detail);
        }

        /** The kit is on, nothing resists a push, and the hits came as the scene has them. */
        private boolean isStaged() {
            boolean hitsAsMeant = afterABlock
                    ? finalDamages.size() == 2 && finalDamages.getFirst() == 0.0 && shortenedFor > SHORTENED_ABOVE
                    : finalDamages.size() == 1 && shortenedFor == 0;
            return hitsAsMeant && valueOf(Attribute.ARMOR) > 0.0 && valueOf(Attribute.KNOCKBACK_RESISTANCE) == 0.0;
        }

        private String staging() {
            return Checks.fmt("damage of each hit on it %s; ticks left of the last hit's invulnerability %d;"
                            + " armour %.1f, knockback resistance %.1f", finalDamages, shortenedFor,
                    valueOf(Attribute.ARMOR), valueOf(Attribute.KNOCKBACK_RESISTANCE));
        }

        private double valueOf(Attribute attribute) {
            return body().getAttribute(attribute) == null ? 0.0 : body().getAttribute(attribute).getValue();
        }

        private Outcome finish(Outcome outcome) {
            HandlerList.unregisterAll(this);
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: strikes %d, blocked at tick %d, hit at tick %d; log: %s",
                    strikesBefore, blockedAt, hitAt, log())));
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }
    }
}
