package dev.hallonia.spike.paper.fight;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.hallonia.spike.paper.owner.Owner;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner, 2026-12-25, "Owner's pets too (Recommended)" for whom a companion defends: itself, its owner
 * and the animals its owner has tamed, by the limits and in the order it has for itself and its owner (the nearest
 * attacker first); villagers, livestock and other players' animals stay as they were, and it never turns on its owner's
 * own pets. "Tamed by its owner" is the game's own tamed state and owner id, a sitting pet too.
 */
class FightDefendsPetsTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final World WORLD = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
            new Class<?>[] {World.class}, (proxy, method, args) -> switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                default -> null;
            });

    private static final World OTHER_WORLD = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
            new Class<?>[] {World.class}, (proxy, method, args) -> method.getName().equals("equals")
                    ? proxy == args[0] : method.getName().equals("hashCode") ? System.identityHashCode(proxy) : null);

    @Test
    void aMobAfterTheOwnersTamedWolfIsFought() {
        Scene scene = new Scene();
        Wolf wolf = scene.wolf(true, OWNER, 0);
        Zombie zombie = scene.mob(Zombie.class, 3, wolf);
        assertSame(zombie, scene.attacker());
    }

    @Test
    void aMobAfterAnotherPlayersWolfIsLeftAlone() {
        Scene scene = new Scene();
        scene.mob(Zombie.class, 3, scene.wolf(true, UUID.randomUUID(), 0));
        assertNull(scene.attacker());
    }

    @Test
    void aMobAfterAnUntamedWolfIsLeftAloneWhateverOwnerIdItCarries() {
        Scene scene = new Scene();
        scene.mob(Zombie.class, 3, scene.wolf(false, null, 0));
        scene.mob(Zombie.class, 3, scene.wolf(false, OWNER, 1));
        assertNull(scene.attacker());
    }

    @Test
    void aTamedAnimalWithNoOwnerIsNotTheOwnersPet() {
        Scene scene = new Scene();
        scene.mob(Zombie.class, 3, scene.wolf(true, null, 0));
        assertNull(scene.attacker());
    }

    @Test
    void forAPetsSakeItNeverTurnsOnATamedAnimalAGolemOrAVillager() {
        for (Class<? extends Mob> kind : List.of(Wolf.class, IronGolem.class, Villager.class, WanderingTrader.class)) {
            Scene scene = new Scene();
            Wolf mine = scene.wolf(true, OWNER, 0);
            Mob attacker = scene.mob(kind, 3, mine);
            if (attacker instanceof Wolf other) {
                scene.tame(other, UUID.randomUUID());
            }
            assertNull(scene.attacker(), kind.getSimpleName());
        }
    }

    @Test
    void aPetThatIsNoLongerValidOrIsInAnotherWorldIsNotDefended() {
        Scene gone = new Scene();
        Wolf removed = gone.wolf(true, OWNER, 0);
        gone.mob(Zombie.class, 3, removed);
        ((Fake) Proxy.getInvocationHandler(removed)).valid = false;
        assertNull(gone.attacker());
        Scene elsewhere = new Scene();
        Wolf away = elsewhere.wolf(true, OWNER, 0);
        elsewhere.mob(Zombie.class, 3, away);
        ((Fake) Proxy.getInvocationHandler(away)).world = OTHER_WORLD;
        assertNull(elsewhere.attacker());
    }

    @Test
    void anOwnersWolfThatIsAfterTheCompanionOrItsOwnerIsFoughtAsOnMain() {
        Scene scene = new Scene();
        Wolf angry = scene.wolf(true, OWNER, 3);
        angry.setTarget(scene.body);
        assertSame(angry, scene.attacker());
    }

    @Test
    void whatIsAfterTheCompanionOrItsOwnerIsFoughtWhateverItIs() {
        Scene scene = new Scene();
        IronGolem golem = scene.mob(IronGolem.class, 3, scene.body);
        assertSame(golem, scene.attacker());
    }

    @Test
    void anAngeredWildAnimalAfterThePetIsFought() {
        Scene scene = new Scene();
        Wolf wild = scene.wolf(false, null, 3);
        wild.setTarget(scene.wolf(true, OWNER, 0));
        assertSame(wild, scene.attacker());
    }

    @Test
    void aMobAfterAVillagerOrLivestockIsLeftAlone() {
        Scene scene = new Scene();
        scene.mob(Zombie.class, 3, scene.mob(Villager.class, 0, null));
        scene.mob(Zombie.class, 3, scene.mob(Cow.class, 1, null));
        assertNull(scene.attacker());
    }

    @Test
    void theOwnersWolfIsNeverTheOneFought() {
        // A wolf set on a zombie that is after nobody, and two of the owner's wolves going at each other.
        Scene scene = new Scene();
        Zombie zombie = scene.mob(Zombie.class, 3, null);
        scene.wolf(true, OWNER, 2).setTarget(zombie);
        Wolf first = scene.wolf(true, OWNER, 4);
        Wolf second = scene.wolf(true, OWNER, 5);
        first.setTarget(second);
        second.setTarget(first);
        assertNull(scene.attacker());
    }

    @Test
    void aMobThatTheOwnersWolfFightsAndThatFightsBackIsFought() {
        Scene scene = new Scene();
        Wolf wolf = scene.wolf(true, OWNER, 0);
        Skeleton skeleton = scene.mob(Skeleton.class, 4, wolf);
        wolf.setTarget(skeleton);
        assertSame(skeleton, scene.attacker());
    }

    @Test
    void theNearestAttackerOfTheCompanionOrOfAPetComesFirst() {
        Scene scene = new Scene();
        Wolf wolf = scene.wolf(true, OWNER, 0);
        Skeleton afterTheWolf = scene.mob(Skeleton.class, 6, wolf);
        Zombie afterTheBody = scene.mob(Zombie.class, 2, scene.body);
        assertSame(afterTheBody, scene.attacker());
        afterTheBody.setTarget(null);
        assertSame(afterTheWolf, scene.attacker());
        Zombie nearerAfterTheWolf = scene.mob(Zombie.class, 1, wolf);
        assertSame(nearerAfterTheWolf, scene.attacker());
    }

    @Test
    void aMobNotAfterAnyOneItDefendsIsLeftAloneBesideAPetThatWentForItFirst() {
        Scene scene = new Scene();
        Wolf wolf = scene.wolf(true, OWNER, 0);
        wolf.setTarget(scene.mob(Zombie.class, 3, null));
        assertNull(scene.attacker());
    }

    /** One body and what it sees; each entity is a proxy that answers only what the rule asks. */
    private static final class Scene {
        private final List<Entity> seen = new ArrayList<>();
        private final Mannequin body = new Fake(Mannequin.class, 0, seen).as(Mannequin.class);

        Wolf wolf(boolean tamed, UUID owner, double at) {
            Fake fake = new Fake(Wolf.class, at, seen);
            fake.tamed = tamed;
            fake.owner = owner;
            return add(fake.as(Wolf.class));
        }

        <T extends Mob> T mob(Class<T> type, double at, Entity target) {
            Fake fake = new Fake(type, at, seen);
            fake.target = target;
            return add(fake.as(type));
        }

        void tame(Wolf wolf, UUID owner) {
            Fake fake = (Fake) Proxy.getInvocationHandler(wolf);
            fake.tamed = true;
            fake.owner = owner;
        }

        private <T extends Entity> T add(T entity) {
            seen.add(entity);
            return entity;
        }

        Mob attacker() {
            Owner owner = (Owner) Proxy.newProxyInstance(Owner.class.getClassLoader(), new Class<?>[] {Owner.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "hasId" -> OWNER.equals(args[0]);
                        case "isTargetOf" -> false;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            return new Fight(owner, null, line -> { }).nearestAttacker(body);
        }
    }

    private static final class Fake implements InvocationHandler {
        private final Object self;
        private final double at;
        private final List<Entity> seen;
        private Entity target;
        private boolean tamed;
        private UUID owner;
        private boolean valid = true;
        private World world = WORLD;

        Fake(Class<?> type, double at, List<Entity> seen) {
            this.at = at;
            this.seen = seen;
            this.self = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, this);
        }

        <T> T as(Class<T> type) {
            return type.cast(self);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            return switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "fake at " + at;
                case "getLocation" -> new Location(world, at, 0, 0);
                case "isDead" -> false;
                case "isValid" -> valid;
                case "getType" -> org.bukkit.entity.EntityType.ZOMBIE;
                case "getWorld" -> world;
                case "getTarget" -> target;
                case "setTarget" -> {
                    target = (Entity) args[0];
                    yield null;
                }
                case "isTamed" -> tamed;
                case "getOwnerUniqueId" -> owner;
                case "getNearbyEntities" -> seen;
                default -> throw new UnsupportedOperationException(method.getName());
            };
        }
    }
}
