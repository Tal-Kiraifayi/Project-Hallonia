package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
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
 * @platform.paper defend-pets-checks: Wolf#setTamed, setOwner (an offline player's id) and setSitting, and
 *     Mob#setTarget on a zombie with its AI off. Hypothesis: not yet run on a server.
 * @platform.neoforge defend-pets-checks: TamableAnimal#tame and setOrderedToSit. Not built.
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

    static List<Check> all() {
        return List.of(
                new Scene("defend_pets_owners_sitting_wolf_is_defended", true, true, false),
                new Scene("defend_pets_another_players_wolf_is_left_alone", false, false, false),
                new Scene("defend_pets_a_wolf_set_on_a_zombie_is_defended_not_hit", true, false, true));
    }

    /** One tamed wolf beside the companion, a zombie that is after the wolf, and what the companion does about it. */
    private static final class Scene extends ScriptedCompanionCheck implements Listener {
        private final String id;
        private final boolean ownedByTheOwner;
        private final boolean sitting;
        private final boolean wolfGoesForZombie;
        private final List<String> wolfDamage = new ArrayList<>();
        private Wolf wolf;
        private Zombie zombie;
        private int zombieAt = -1;
        private boolean zombieAfterTheWolf;
        private boolean zombieAfterTheBodyAtNotice;
        private int noticedAt = -1;
        private double wolfHealthAtStart;

        Scene(String id, boolean ownedByTheOwner, boolean sitting, boolean wolfGoesForZombie) {
            this.id = id;
            this.ownedByTheOwner = ownedByTheOwner;
            this.sitting = sitting;
            this.wolfGoesForZombie = wolfGoesForZombie;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            String wolfIs = (sitting ? "a sitting" : "a standing") + " tamed wolf of " + (ownedByTheOwner
                    ? "its owner" : "another player") + (wolfGoesForZombie ? ", set on the zombie," : "");
            return ownedByTheOwner
                    ? "With " + wolfIs + " beside the demo companion and a zombie after the wolf, the companion"
                            + " notices the zombie, strikes only it, kills it,"
                            + " and the wolf takes no damage and is never named in a strike line"
                    : "With " + wolfIs + " beside the demo companion and a zombie after the wolf, the companion for "
                            + WATCH_FOR + " ticks notices no opponent and strikes nothing";
        }

        @Override
        public int timeoutTicks() {
            return ownedByTheOwner ? 400 : 20 + WATCH_FOR;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (wolf != null && event.getEntity().equals(wolf)) {
                wolfDamage.add(Checks.fmt("%s %.2f", event.getCause(), event.getFinalDamage()));
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == 5) {
                putWolfAndZombie(arena);
                return null;
            }
            if (zombie == null) {
                return null;
            }
            if (noticedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith("opponent "))) {
                noticedAt = tick;
                zombieAfterTheBodyAtNotice = body().equals(zombie.getTarget());
            }
            if (ownedByTheOwner) {
                return zombie.isDead() ? conclude(tick) : null;
            }
            return tick - zombieAt >= WATCH_FOR ? conclude(tick) : null;
        }

        private void putWolfAndZombie(Arena arena) {
            double bodyDx = body().getLocation().getX() - arena.x(0);
            double bodyDz = body().getLocation().getZ() - arena.z(0);
            wolf = arena.mob(Wolf.class, bodyDx, bodyDz + WOLF_DX);
            wolf.setTamed(true);
            wolf.setOwner(Bukkit.getOfflinePlayer(ownedByTheOwner ? owner.id() : UUID.randomUUID()));
            wolf.setSitting(sitting);
            wolf.setAI(false);
            wolfHealthAtStart = wolf.getHealth();
            zombie = arena.mob(Zombie.class, bodyDx + ZOMBIE_DX, bodyDz);
            zombie.setAI(false);
            zombie.setTarget(wolf);
            if (wolfGoesForZombie) {
                wolf.setTarget(zombie);
            }
            zombieAt = 5;
            zombieAfterTheWolf = wolf.equals(zombie.getTarget());
        }

        private Outcome conclude(int tick) {
            HandlerList.unregisterAll(this);
            int strikes = timesSaid("struck");
            long strikesOnTheZombie = said.stream().filter(line -> line.startsWith("struck ZOMBIE")).count();
            boolean staged = zombieAfterTheWolf && wolf.isTamed() && wolf.isSitting() == sitting
                    && wolfHealthAtStart > 0;
            String seen = Checks.fmt("staged (zombie after the wolf, wolf tamed, sitting %b): %b; the opponent noticed"
                            + " at tick %d, with the zombie after the companion's body at that moment: %b;"
                            + " %d strikes, %d of them on the zombie; the zombie is %s; the wolf took %s, health"
                            + " %.1f of %.1f at the start; at tick %d",
                    sitting, staged, noticedAt, zombieAfterTheBodyAtNotice, strikes, strikesOnTheZombie,
                    zombie.isDead() ? "dead" : "alive", wolfDamage, wolf.getHealth(), wolfHealthAtStart, tick);
            if (!ownedByTheOwner) {
                return verdict(staged && noticedAt < 0 && strikes == 0, seen);
            }
            boolean right = staged && noticedAt >= 0 && !zombieAfterTheBodyAtNotice && strikes > 0
                    && strikesOnTheZombie == strikes && wolfDamage.isEmpty() && wolf.getHealth() == wolfHealthAtStart;
            return verdict(right, seen);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("no verdict in time; log: " + log() + "; the wolf took " + wolfDamage);
        }
    }
}
