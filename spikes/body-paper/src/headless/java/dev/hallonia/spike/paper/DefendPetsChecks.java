package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Fight;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * Checks of whom a companion defends besides itself and its owner (the owner, 2026-12-25: "Owner's pets too
 * (Recommended)"; issue 418). The pet is a wolf with its AI off, so it neither fights nor moves; the zombie has its AI
 * off too, so it keeps its target, never retaliates and never reaches the wolf: any damage the wolf takes is the
 * companion's. The wolf stands 2 blocks beside the companion and the zombie 8 blocks off, inside the notice range its
 * rule has for the companion and its owner.
 *
 * <p>The targets are set by the scene, not natural behaviour: a zombie strikes back at a wolf but does not hunt a
 * sitting one, and a pet's own AI is off here. What is proved is the companion's rule, not how mobs choose.
 *
 * @platform.paper defend-pets-checks: Wolf#setTamed, setOwner (an offline player's id) and setSitting, and
 *     Mob#setTarget on a zombie with its AI off. Tested headless: the defend_pets_ checks passed in 5 of 5 Paper runs
 *     of GitHub run 53082608062.
 * @platform.neoforge defend-pets-checks: TamableAnimal#setTame, setOwnerReference and setOrderedToSit, and
 *     Mob#setTarget, in the mod's FightChecks. Tested headless on the mod (GitHub run 53082608062).
 */
final class DefendPetsChecks {
    private static final double WOLF_DX = 2.0;
    private static final double ZOMBIE_DX = 8.0;
    /**
     * How long a scene is watched where nothing is to happen: well past the roughly 70 ticks the same scene takes with
     * an owner's wolf (about 8 blocks at 0.216 a tick, then three strikes 12 ticks apart). Written here.
     */
    private static final int WATCH_FOR = 150;

    private DefendPetsChecks() {
    }

    /** Whom the owner's wolf is after, or what is after it. */
    private enum WolfTarget { NONE, ZOMBIE }

    /** What is after the owner's wolf. */
    private enum Attacker { ZOMBIE, OWNERS_OTHER_WOLF, ANOTHER_PLAYERS_WOLF }

    static List<Check> all() {
        return List.of(
                new Scene("defend_pets_owners_sitting_wolf_is_defended", true, true, WolfTarget.NONE, Attacker.ZOMBIE),
                new Scene("defend_pets_another_players_wolf_is_left_alone", false, false, WolfTarget.NONE,
                        Attacker.ZOMBIE),
                new Scene("defend_pets_a_wolf_set_on_a_zombie_is_defended_not_hit", true, false, WolfTarget.ZOMBIE,
                        Attacker.ZOMBIE),
                new Scene("defend_pets_never_hits_one_of_the_owners_wolves_that_is_after_another", true, false,
                        WolfTarget.NONE, Attacker.OWNERS_OTHER_WOLF),
                new Scene("defend_pets_leaves_another_players_wolf_that_is_after_the_owners_wolf", true, false,
                        WolfTarget.NONE, Attacker.ANOTHER_PLAYERS_WOLF));
    }

    /**
     * One tamed wolf beside the companion and an attacker after the wolf, and what the companion does about it. The
     * attacker is a zombie, or with another tamed wolf, the owner's or another player's (a real pair in the game:
     * wolves can fight), which for a pet's sake the companion never turns on.
     */
    private static final class Scene extends ScriptedCompanionCheck implements Listener {
        private final String id;
        private final boolean ownedByTheOwner;
        private final boolean sitting;
        private final WolfTarget wolfTarget;
        private final Attacker attackerKind;
        private final List<String> wolfDamage = new ArrayList<>();
        private UUID wolfOwnerId;
        private Wolf wolf;
        private Mob attacker;
        private int attackerAt = -1;
        private boolean staged;
        private boolean attackerKeptItsTarget = true;
        private boolean attackerLived = true;
        private boolean afterTheWolfBeforeTheNotice;
        private boolean afterTheBodyAtNotice;
        private int noticedAt = -1;
        private double wolfHealthAtStart;

        Scene(String id, boolean ownedByTheOwner, boolean sitting, WolfTarget wolfTarget, Attacker attackerKind) {
            this.id = id;
            this.ownedByTheOwner = ownedByTheOwner;
            this.sitting = sitting;
            this.wolfTarget = wolfTarget;
            this.attackerKind = attackerKind;
        }

        /** The companion is to deal with the attacker, rather than leave it. */
        private boolean companionActs() {
            return ownedByTheOwner && attackerKind == Attacker.ZOMBIE;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            String wolfIs = (sitting ? "a sitting" : "a standing") + " tamed wolf of "
                    + (ownedByTheOwner ? "its owner" : "another player")
                    + (wolfTarget == WolfTarget.ZOMBIE ? ", set on the zombie," : "")
                    ;
            String attackerIs = switch (attackerKind) {
                case ZOMBIE -> "a zombie";
                case OWNERS_OTHER_WOLF -> "another tamed wolf of the owner's";
                case ANOTHER_PLAYERS_WOLF -> "another player's tamed wolf";
            };
            String scene = "With " + wolfIs + " beside the demo companion and " + attackerIs
                    + " after the wolf (set by the scene), ";
            return companionActs()
                    ? scene + "the companion notices the zombie, strikes only it, kills it, and the wolf takes no"
                            + " damage and is never named in a strike line"
                    : scene + "the companion for " + WATCH_FOR + " ticks notices no opponent and strikes nothing";
        }

        @Override
        public int timeoutTicks() {
            return companionActs() ? 400 : 20 + WATCH_FOR;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            Checks.listen(this);
        }

        @Override
        public void onThrow(Arena arena) {
            HandlerList.unregisterAll(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (wolf != null && event.getEntity().equals(wolf)) {
                wolfDamage.add(Checks.fmt("%s %.2f", event.getCause(), event.getFinalDamage()));
            }
        }

        /** What the attacker was after on the last look before the companion's own tick that first notices it. */
        @Override
        void beforeCompanionTick(int tick) {
            if (attacker != null && noticedAt < 0) {
                afterTheWolfBeforeTheNotice = wolf.equals(attacker.getTarget());
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 5) {
                put(arena);
                return null;
            }
            if (attacker == null) {
                return null;
            }
            attackerKeptItsTarget &= attacker.isDead() || wolf.equals(attacker.getTarget());
            attackerLived &= !attacker.isDead();
            if (noticedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(Fight.OPPONENT_PREFIX))) {
                noticedAt = tick;
                afterTheBodyAtNotice = body().equals(attacker.getTarget());
            }
            if (companionActs()) {
                return attacker.isDead() ? conclude(tick) : null;
            }
            return tick - attackerAt >= WATCH_FOR ? conclude(tick) : null;
        }

        private void put(Arena arena) {
            double bodyDx = body().getLocation().getX() - arena.x(0);
            double bodyDz = body().getLocation().getZ() - arena.z(0);
            wolfOwnerId = ownedByTheOwner ? owner.id() : UUID.randomUUID();
            wolf = arena.mob(Wolf.class, bodyDx, bodyDz + WOLF_DX);
            wolf.setTamed(true);
            wolf.setOwner(Bukkit.getOfflinePlayer(wolfOwnerId));
            wolf.setSitting(sitting);
            wolf.setAI(false);
            wolfHealthAtStart = wolf.getHealth();
            if (attackerKind != Attacker.ZOMBIE) {
                Wolf other = arena.mob(Wolf.class, bodyDx + ZOMBIE_DX, bodyDz);
                other.setTamed(true);
                other.setOwner(Bukkit.getOfflinePlayer(
                        attackerKind == Attacker.OWNERS_OTHER_WOLF ? owner.id() : UUID.randomUUID()));
                other.setAI(false);
                attacker = other;
            } else {
                Zombie zombie = arena.mob(Zombie.class, bodyDx + ZOMBIE_DX, bodyDz);
                zombie.setAI(false);
                attacker = zombie;
            }
            attacker.setTarget(wolf);
            switch (wolfTarget) {
                case ZOMBIE -> wolf.setTarget(attacker);
                case NONE -> { }
            }
            attackerAt = 5;
            staged = wolf.isTamed() && wolf.isSitting() == sitting && wolfOwnerId.equals(wolf.getOwnerUniqueId())
                    && wolf.equals(attacker.getTarget()) && wolfHealthAtStart > 0
                    && (wolfTarget != WolfTarget.ZOMBIE || attacker.equals(wolf.getTarget()))
                    && attackerIsAsSet();
        }

        private boolean attackerIsAsSet() {
            return !(attacker instanceof Wolf other) || other.isTamed() && other.getOwnerUniqueId() != null
                    && (attackerKind == Attacker.OWNERS_OTHER_WOLF) == owner.id().equals(other.getOwnerUniqueId());
        }

        private Outcome conclude(int tick) {
            HandlerList.unregisterAll(this);
            int strikes = timesSaid("struck");
            long onTheAttacker = said.stream().filter(line -> line.startsWith(Fight.STRUCK_PREFIX + "ZOMBIE")).count();
            String seen = Checks.fmt("staged (wolf owner id as given, tamed, sitting %b, the targets as the scene sets"
                            + " them, wolf health above 0): %b; the attacker stayed after the wolf throughout: %b,"
                            + " and alive: %b,"
                            + " after the wolf just before the notice: %b; the"
                            + " opponent noticed at tick %d, with the attacker after the companion body then:"
                            + " %b; %d strikes, %d of them on the zombie; the attacker is %s; the wolf took %s,"
                            + " health %.1f of %.1f at the start; at tick %d",
                    sitting, staged, attackerKeptItsTarget, attackerLived, afterTheWolfBeforeTheNotice, noticedAt,
                    afterTheBodyAtNotice, strikes, onTheAttacker,
                    attacker.isDead() ? "dead" : "alive", wolfDamage, wolf.getHealth(), wolfHealthAtStart, tick);
            if (!companionActs()) {
                return verdict(staged && attackerKeptItsTarget && attackerLived && noticedAt < 0
                        && strikes == 0 && wolfDamage.isEmpty(), seen);
            }
            boolean right = staged && afterTheWolfBeforeTheNotice && noticedAt >= 0
                    && !afterTheBodyAtNotice && strikes > 0
                    && onTheAttacker == strikes && wolfDamage.isEmpty() && wolf.getHealth() == wolfHealthAtStart;
            return verdict(right, seen);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("no verdict in time; log: " + log() + "; the wolf took " + wolfDamage);
        }
    }
}
