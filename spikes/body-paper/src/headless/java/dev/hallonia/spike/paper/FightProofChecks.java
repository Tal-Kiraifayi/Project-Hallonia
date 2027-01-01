package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HealthWatch;
import dev.hallonia.spike.paper.body.MobHunting;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Checks that prove two proof cases of the body test plan in the plan's own words: CMB-05 (being hit: a small knock
 * back, and the log shows "took ... damage") and CMB-02 (mobs go for it: the zombie walks to the companion and hits
 * it). The other two fight cases, CMB-03 and CMB-04, are asserted in {@code demo_fight} itself.
 *
 * <p>Every zombie is conjured by command on the arena's flat stone floor, which the harness lays. They prove what the
 * server does, not what a client draws: the red flash and the swing are for eyes.
 */
final class FightProofChecks {
    /** Less than this across in a tick is no progress: the steering's own "blocked" figure ({@code FollowSteering}). */
    private static final double NO_PROGRESS = 0.003;

    private FightProofChecks() {
    }

    static List<Check> all() {
        return List.of(
                new OnePlainHit(),
                new SpawnedZombieGoesForIt());
    }

    /**
     * CMB-05, "Watch it take a hit: red flash and a small knock back; the log shows "took ... damage"". The demo
     * companion stands beside its owner, who does not move. A zombie, spawned without the game's spawn extras (so no
     * weapon) and with its AI off, so it neither walks, targets nor hits again, stands one block from it on +X. On tick
     * 40 the zombie lands one plain hit through its own melee attack: the game's {@code Mob.doHurtTarget}, the call a
     * zombie's attack goal makes, so the damage is its attack attribute's and the push the game's own. Nothing targets
     * the companion, so it does not fight and its shield stays down.
     *
     * <p>Asserted: it comes to rest (moving less than {@link #NO_PROGRESS} a tick for at least the last 20 ticks of the
     * 60 watched) between 1.0 and 3.0 blocks from where it stood, away from the zombie: at least half of the move lies
     * along the line from the zombie through where it stood (the cosine of the angle between the two is at least 0.5);
     * its log has exactly one "took" line from
     * the hit on; that line is the plugin's form for it, {@code "took %.1f damage, %.1f left"} ({@code HealthWatch}),
     * filled with the health it had before the hit less its health right after, and its health right after; and the
     * amount the line gives is above 0. The bounds were chosen from five measured runs of this scene: moved 1.989
     * blocks,
     * at rest 17 ticks after the hit, one line "took 1.4 damage, 18.6 left". The amount is tied to what the hit did,
     * not
     * written in, so armour or difficulty may change it.
     *
     * @platform.paper zombie-hit: LivingEntity#attack on a mob calls the game's Mob.doHurtTarget
     * (CraftLivingEntity#attack,
     *     read on Paper's main branch). Tested headless.
     * @platform.neoforge zombie-hit: Mob.doHurtTarget(ServerLevel, Entity) would be called directly. Not built.
     * @platform.both fight-stand-in-owner: The owner is the check's stand-in, the plugin's own Owner interface with no
     *     player behind it; it stands still here, so nothing of a platform's player is used.
     */
    private static final class OnePlainHit extends ScriptedCompanionCheck implements Listener {
        private static final int ZOMBIE_AT = 30;
        private static final int HIT_AT = 40;
        private static final int WATCH_FOR = 60;
        /** At rest for the last this many ticks of the watch, at least: it has come to rest, not stopped by chance. */
        private static final int STILL_AT_THE_END = 20;
        /** "a small knock back" (CMB-05): moved, and small. Chosen from five measured runs (1.989 each). */
        private static final double NEAREST = 1.0;
        private static final double FARTHEST = 3.0;
        /** "away from the zombie": at least half of the move along the line from it through where it stood. Written here. */
        private static final double LEAST_COSINE = 0.5;
        /** The plugin's line for health lost ({@code HealthWatch}), written here. */
        private static final String TOOK_LINE = HealthWatch.TOOK_PREFIX + "%.1f damage, %.1f left";
        private final List<Double> moves = new ArrayList<>();
        private final List<String> damageEvents = new ArrayList<>();
        private Zombie zombie;
        private Location zombieAt;
        private Location standingAt;
        private Location last;
        private double healthBefore = Double.NaN;
        private double healthAfterHit = Double.NaN;
        private int heardBefore = -1;

        @Override
        public String id() {
            return "fight_one_plain_hit_pushes_and_is_logged";
        }

        @Override
        public String claim() {
            return "One zombie's plain hit on the standing demo companion moves them, and they come to rest between 1.0 and"
                    + " 3.0 blocks from where they stood, away from the zombie (a cosine of at least 0.5); their log has exactly one \"took\" line, giving"
                    + " the health the hit took, above 0, and the health left";
        }

        @Override
        public int timeoutTicks() {
            return HIT_AT + WATCH_FOR + 20;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (companion != null && event.getEntity().equals(body())) {
                damageEvents.add(Checks.fmt("%s %.2f, final %.2f, cancelled %b", event.getCause(), event.getDamage(),
                        event.getFinalDamage(), event.isCancelled()));
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ZOMBIE_AT) {
                Location at = body().getLocation();
                zombie = arena.mob(Zombie.class, at.getX() - arena.x(0) + 1.0, at.getZ() - arena.z(0));
                zombie.setAI(false);
            }
            if (tick == HIT_AT) {
                standingAt = body().getLocation();
                zombieAt = zombie.getLocation();
                last = standingAt;
                healthBefore = body().getHealth();
                heardBefore = said.size();
                zombie.attack(body());
                healthAfterHit = body().getHealth();
                return null;
            }
            if (tick < HIT_AT) {
                return null;
            }
            Location here = body().getLocation();
            moves.add(FollowSteering.horizontalDistance(last, here));
            last = here;
            if (tick < HIT_AT + WATCH_FOR) {
                return null;
            }
            return finish(verdictNow());
        }

        private Outcome verdictNow() {
            Location rest = body().getLocation();
            double moved = FollowSteering.horizontalDistance(standingAt, rest);
            double moveX = rest.getX() - standingAt.getX();
            double moveZ = rest.getZ() - standingAt.getZ();
            double lineX = standingAt.getX() - zombieAt.getX();
            double lineZ = standingAt.getZ() - zombieAt.getZ();
            // The cosine bound rests on the push following the line from the zombie through where it stood. That holds here
            // because the zombie is placed at +1 X, facing 90 degrees (Arena.mob). That the game pushes along that line is a
            // hypothesis: the game source was not read for it.
            double cosine = (moveX * lineX + moveZ * lineZ) / (Math.hypot(moveX, moveZ) * Math.hypot(lineX, lineZ));
            boolean away = cosine >= LEAST_COSINE;
            List<String> took = tookLines();
            String expected = Checks.fmt(TOOK_LINE, healthBefore - healthAfterHit, healthAfterHit);
            double amount = took.size() == 1 ? amountOf(took.getFirst()) : Double.NaN;
            // 60 moves, on the ticks HIT_AT + 1 to HIT_AT + 60. restTick is the first still tick, counted from the hit:
            // still from tick 41 on is 20 still ticks of 60, so 41 is the latest asked.
            int restBy = WATCH_FOR - STILL_AT_THE_END + 1;
            boolean atRest = restTick() <= restBy;
            boolean inBounds = moved >= NEAREST && moved <= FARTHEST;
            boolean oneLine = took.size() == 1;
            boolean lineRight = oneLine && took.getFirst().equals(expected);
            boolean amountAbove0 = amount > 0.0;
            String detail = Checks.fmt("at rest %d ticks after the hit (at most %d asked): %b; %.3f blocks from where it stood"
                            + " (%.1f to %.1f asked): %b; away from the zombie (cosine of the move with the line from it through"
                            + " where it stood %.3f, at least %.1f asked): %b; took lines %d (exactly 1 asked): %s; expected"
                            + " \"%s\": %b; amount %.1f, above 0: %b; %s", restTick(), restBy, atRest,
                    moved, NEAREST, FARTHEST, inBounds, cosine, LEAST_COSINE, away, took.size(), took, expected, lineRight,
                    amount, amountAbove0, figures());
            return verdict(atRest && inBounds && away && oneLine && lineRight && amountAbove0, detail);
        }

        private List<String> tookLines() {
            List<String> took = new ArrayList<>();
            if (heardBefore >= 0) {
                for (String line : said.subList(heardBefore, said.size())) {
                    if (line.startsWith(HealthWatch.TOOK_PREFIX)) {
                        took.add(line);
                    }
                }
            }
            return took;
        }

        /** The amount a line of the form "took 1.4 damage, 18.6 left" gives, or NaN. */
        private static double amountOf(String line) {
            String[] words = line.split(" ");
            try {
                return words.length > 1 ? Double.parseDouble(words[1]) : Double.NaN;
            } catch (NumberFormatException notANumber) {
                return Double.NaN;
            }
        }

        /** The first tick, counted from the hit, from which it moves less than {@link #NO_PROGRESS} a tick. */
        private int restTick() {
            int lastMoving = -1;
            for (int i = 0; i < moves.size(); i++) {
                lastMoving = moves.get(i) >= NO_PROGRESS ? i : lastMoving;
            }
            // moves[i] is the move seen on the tick HIT_AT + 1 + i.
            return lastMoving + 2;
        }

        private String figures() {
            return Checks.fmt("health before %.2f, right after the hit %.2f, at the end %.2f; damage events %s; zombie's attack"
                            + " %.1f, companion's armour %.1f; log after the hit: %s",
                    healthBefore, healthAfterHit, body().getHealth(), damageEvents,
                    zombie == null ? Double.NaN : zombie.getAttribute(Attribute.ATTACK_DAMAGE).getValue(),
                    body().getAttribute(Attribute.ARMOR).getValue(),
                    heardBefore < 0 ? "none yet" : String.join(" / ", said.subList(heardBefore, said.size())));
        }

        private Outcome finish(Outcome outcome) {
            HandlerList.unregisterAll(this);
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; " + figures()));
        }
    }

    /**
     * CMB-02, "Spawn a zombie and watch: the zombie walks to Ranger and hits it". A companion's body (a mannequin with
     * the companion's mark, as {@code zombie_hunt_goal} uses) stands at the arena's centre; it does not fight back. A
     * zombie is spawned 5 blocks from it as the world spawns one: with the game's spawn extras (so it may be a baby, a
     * jockey, or carry gear) and the spawn reason NATURAL. The check attaches nothing to it: the plugin's own listener,
     * {@code MobHunting}, the one the demo registers, is registered by this check for the spawn call alone and
     * unregistered at once, so it hears this zombie enter the world and no mob of another check. So the check proves
     * what
     * the listener does with a zombie the world adds; that the demo's start registers it is not proven here. The body
     * does not fight back, so whether a zombie lands a hit on Ranger themself, who does, is not proven by a check.
     *
     * <p>Asserted: the zombie takes the body as its target; its own attack lands on the body (a damage event from it,
     * not cancelled, with damage left after armour), and the body's health falls; and it was at least 2.0 blocks nearer
     * the body when it hit than when it was spawned (it walked to it). Printed, not asserted: whether the hunt goal was
     * on it as it entered the world, what kind
     * of zombie the spawn made, and the ticks of each step.
     *
     * @platform.paper mob-spawn-route: World#spawn with SpawnReason.NATURAL runs the game's Mob.finalizeSpawn (with the
     *     reason COMMAND, CraftRegionAccessor, read on Paper's main branch) and adds the mob with its passengers; the
     *     plugin's MobHunting hears it through EntityAddToWorldEvent. Tested headless.
     * @platform.neoforge mob-spawn-route: EntityType#spawn with EntitySpawnReason.NATURAL; the mod's MobHunting hears
     *     EntityJoinLevelEvent. Tested headless on the mod (the mod's BareBodyFightChecks, GitHub run 53082608062).
     */
    private static final class SpawnedZombieGoesForIt implements Check, Listener {
        private static final int SPAWN_DX = 5;
        private static final int LIMIT = 400;
        /** "walks to Ranger" (CMB-02): at least this much nearer the body when it hits than when spawned. Written here. */
        private static final double LEAST_CLOSING = 2.0;
        private Mannequin body;
        private Zombie zombie;
        private String kind = "";
        private boolean goalOnEntering;
        private double spawnDistance = Double.NaN;
        private double hitDistance = Double.NaN;
        private double healthBefore = Double.NaN;
        private int tick;
        private int targetedAt = -1;
        private int hitAt = -1;
        private String hit = "none";
        private boolean hitLanded;

        @Override
        public String id() {
            return "fight_spawned_zombie_goes_for_it_and_hits";
        }

        @Override
        public String claim() {
            return "A zombie spawned as the world spawns one, with nothing attached by the check (the plugin's hunting listener"
                    + " is registered by the check, only the plugin's listener; the goal itself is printed), takes a companion's"
                    + " body as its target, walks at least 2.0 blocks nearer it and hits it";
        }

        @Override
        public int timeoutTicks() {
            return LIMIT;
        }

        @Override
        public void start(Arena arena) {
            body = arena.mannequin(0, 0);
            healthBefore = body.getHealth();
            MobHunting hunting = new MobHunting();
            Bukkit.getPluginManager().registerEvents(hunting, JavaPlugin.getPlugin(SpikePlugin.class));
            try {
                zombie = arena.world.spawn(arena.at(SPAWN_DX, 0, 90.0F), Zombie.class,
                        fresh -> fresh.setRemoveWhenFarAway(false), CreatureSpawnEvent.SpawnReason.NATURAL);
            } finally {
                HandlerList.unregisterAll(hunting);
            }
            arena.track(zombie);
            Entity vehicle = zombie.getVehicle();
            if (vehicle != null) {
                arena.track(vehicle);
            }
            goalOnEntering = Bukkit.getMobGoals().getAllGoals(zombie).stream()
                    .anyMatch(goal -> goal.getKey().getNamespacedKey().getKey().equals("hunt_companion"));
            kind = Checks.fmt("baby %b, riding %s, holding %s", !zombie.isAdult(),
                    vehicle == null ? "nothing" : vehicle.getType(), zombie.getEquipment().getItemInMainHand().getType());
            spawnDistance = FollowSteering.horizontalDistance(zombie.getLocation(), body.getLocation());
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onHit(EntityDamageByEntityEvent event) {
            if (hitAt < 0 && event.getEntity().equals(body) && event.getDamager().equals(zombie)) {
                hitAt = tick;
                hitDistance = FollowSteering.horizontalDistance(zombie.getLocation(), body.getLocation());
                hitLanded = !event.isCancelled() && event.getFinalDamage() > 0.0;
                hit = Checks.fmt("%s %.2f, final %.2f, cancelled %b", event.getCause(), event.getDamage(),
                        event.getFinalDamage(), event.isCancelled());
            }
        }

        @Override
        public Outcome tick(Arena arena, int now) {
            tick = now;
            if (targetedAt < 0 && body.equals(zombie.getTarget())) {
                targetedAt = now;
            }
            if (hitAt < 0 || now <= hitAt) {
                return null;
            }
            boolean closedIn = spawnDistance - hitDistance >= LEAST_CLOSING;
            boolean hurt = body.getHealth() < healthBefore;
            String detail = Checks.fmt("targeted the body: %b (at tick %d); its attack landed at tick %d: %b (%s); health %.1f to"
                            + " %.1f, fell: %b; %.2f blocks off when spawned, %.2f when it hit, %.2f nearer (at least %.1f"
                            + " asked): %b; %s",
                    targetedAt >= 0, targetedAt, hitAt, hitLanded, hit, healthBefore, body.getHealth(), hurt, spawnDistance,
                    hitDistance, spawnDistance - hitDistance, LEAST_CLOSING, closedIn, figures());
            return finish(targetedAt >= 0 && hitLanded && hurt && closedIn ? Outcome.pass(detail) : Outcome.fail(detail));
        }

        private String figures() {
            return Checks.fmt("hunt goal on it as it entered the world: %b; the spawn made: %s", goalOnEntering, kind);
        }

        private Outcome finish(Outcome outcome) {
            HandlerList.unregisterAll(this);
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("no hit from the zombie in %d ticks; targeted the body: %b (at tick %d); %.2f"
                            + " blocks off when spawned, %.2f now; %s", LIMIT, targetedAt >= 0, targetedAt, spawnDistance,
                    FollowSteering.horizontalDistance(zombie.getLocation(), body.getLocation()), figures())));
        }
    }
}
