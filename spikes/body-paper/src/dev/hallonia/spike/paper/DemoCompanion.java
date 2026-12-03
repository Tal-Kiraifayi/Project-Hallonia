package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.Comparator;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;

/**
 * One companion for the visual demo: a mannequin that follows its owner, fights back and carries a pack.
 * The body is never saved with the world; it exists only while this object does.
 */
final class DemoCompanion {
    enum Order { FOLLOW, HOLD }

    static final String NAME = "Ranger";
    private static final double REACH = 3.0;
    private static final int TICKS_BETWEEN_STRIKES = 12;
    private static final int RESPAWN_TICKS = 100;
    private static final double SPAWN_DISTANCE = 2.0;

    private final Player owner;
    private final CompanionPack pack = new CompanionPack(NAME);
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);
    private Order order = Order.FOLLOW;
    private Mannequin body;
    private FollowSteering steering;
    private int strikeCooldown;
    private int respawnCountdown;

    DemoCompanion(Player owner) {
        this.owner = owner;
        spawnBody();
    }

    CompanionPack pack() {
        return pack;
    }

    boolean hasBody(Mannequin candidate) {
        return candidate.equals(body);
    }

    void order(Order newOrder) {
        order = newOrder;
    }

    void skin(ResolvableProfile newSkin) {
        skin = newSkin;
        body.setProfile(newSkin);
    }

    void pose(Pose pose) {
        body.setPose(pose);
    }

    void swing() {
        body.swingMainHand();
    }

    void dress() {
        pack.dress(body);
    }

    void comeToOwner() {
        body.teleport(besideOwner());
    }

    void remove() {
        body.remove();
    }

    void tick() {
        if (body.isDead()) {
            waitThenRespawn();
            return;
        }
        strikeCooldown = Math.max(0, strikeCooldown - 1);
        Mob attacker = nearestAttacker();
        if (attacker != null) {
            fight(attacker);
        } else if (order == Order.HOLD) {
            steering.stop();
        } else if (!steering.tick(owner.getLocation())) {
            comeToOwner();
        }
    }

    private void fight(Mob attacker) {
        steering.stop();
        float yaw = FollowSteering.yawTowards(body.getLocation(), attacker.getLocation());
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        if (strikeCooldown > 0) {
            return;
        }
        strikeCooldown = TICKS_BETWEEN_STRIKES;
        body.swingMainHand();
        // The vanilla attack call deals nothing from a mannequin, so damage goes through a damage source.
        double damage = body.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
        attacker.damage(damage, DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(body)
                .withDirectEntity(body)
                .build());
    }

    /** The nearest mob within reach that is after the companion or its owner. */
    private Mob nearestAttacker() {
        Location here = body.getLocation();
        return body.getNearbyEntities(REACH, REACH, REACH).stream()
                .filter(Mob.class::isInstance)
                .map(Mob.class::cast)
                .filter(mob -> !mob.isDead() && (body.equals(mob.getTarget()) || owner.equals(mob.getTarget())))
                .min(Comparator.comparingDouble(mob -> mob.getLocation().distanceSquared(here)))
                .orElse(null);
    }

    private void waitThenRespawn() {
        if (respawnCountdown == 0) {
            respawnCountdown = RESPAWN_TICKS;
            owner.sendMessage(Component.text(NAME + " was killed and will be back in 5 seconds."));
            return;
        }
        respawnCountdown--;
        if (respawnCountdown == 0) {
            spawnBody();
        }
    }

    private void spawnBody() {
        body = spawnBody(besideOwner(), skin);
        pack.dress(body);
        steering = new FollowSteering(body);
    }

    /** A named, skinned body that can deal weapon damage and is never saved with the world. */
    static Mannequin spawnBody(Location at, ResolvableProfile skin) {
        return at.getWorld().spawn(at, Mannequin.class, false, fresh -> {
            fresh.addScoreboardTag(Arena.COMPANION_TAG);
            fresh.setPersistent(false);
            fresh.customName(Component.text(NAME));
            fresh.setCustomNameVisible(true);
            fresh.setDescription(null);
            fresh.setProfile(skin);
            fresh.registerAttribute(Attribute.ATTACK_DAMAGE);
        });
    }

    private Location besideOwner() {
        Location at = owner.getLocation();
        double radians = Math.toRadians(at.getYaw());
        at.add(-Math.sin(radians) * SPAWN_DISTANCE, 0.0, Math.cos(radians) * SPAWN_DISTANCE);
        at.setYaw(at.getYaw() + 180.0F);
        at.setPitch(0.0F);
        return at;
    }
}
