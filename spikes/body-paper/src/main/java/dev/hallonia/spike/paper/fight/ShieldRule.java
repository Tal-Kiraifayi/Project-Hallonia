package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.paper.body.Companions;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.set.RegistryKeySet;
import java.util.function.BiConsumer;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * Makes a companion's raised shield stop hits on Paper.
 *
 * <p>The game works out a block for any living entity, but Paper's damage event keeps that block only when
 * the entity is a player, so a mannequin behind a raised shield takes the full hit (Paper 26.3 build 273;
 * the shield_alone_blocks check records it). This applies the game's rule here instead, from the shield's
 * own data: the delay before it counts, the arc it covers, and the damage types that get past it.
 *
 * <p>Left out: an axe knocking the shield aside. If Paper starts keeping the block for every living entity,
 * shield_alone_blocks will pass and this class can go.
 *
 * @platform.paper shield-block: Needed. Paper's damage event keeps a shield block only for players, so this
 *     listener applies the block from the shield's own data. Tested. Remove when shield_alone_blocks passes.
 * @platform.neoforge shield-block: Not needed. The game's own blocking runs for any living entity.
 *     Read from code; not run yet: Hypothesis (shield_alone_blocks on the mod).
 */
public final class ShieldRule implements Listener {
    private final BiConsumer<Mannequin, Double> onBlocked;

    /** {@code onBlocked} is told which body blocked and how much damage it stopped. */
    public ShieldRule(BiConsumer<Mannequin, Double> onBlocked) {
        this.onBlocked = onBlocked;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Mannequin body) || !Companions.isCompanion(body)) {
            return;
        }
        BlocksAttacks shield = raisedShield(body);
        if (shield == null) {
            return;
        }
        double blocked = blockedDamage(shield, body, event.getDamageSource(), event.getDamage());
        if (blocked <= 0.0) {
            return;
        }
        event.setDamage(event.getDamage() - blocked);
        if (shield.blockSound() != null) {
            Location at = body.getLocation();
            body.getWorld().playSound(Sound.sound(shield.blockSound(), Sound.Source.NEUTRAL, 1.0F, 1.0F), at.getX(), at.getY(), at.getZ());
        }
        onBlocked.accept(body, blocked);
    }

    /** The data of the shield the body is holding up, once it has been up long enough to count; otherwise null. */
    private static BlocksAttacks raisedShield(Mannequin body) {
        if (!ShieldArm.isRaised(body)) {
            return null;
        }
        BlocksAttacks shield = body.getActiveItem().getData(DataComponentTypes.BLOCKS_ATTACKS);
        boolean upLongEnough = shield != null && body.getActiveItemUsedTime() >= Math.round(shield.blockDelaySeconds() * 20.0F);
        return upLongEnough ? shield : null;
    }

    private static double blockedDamage(BlocksAttacks shield, Mannequin body, DamageSource source, double damage) {
        TypedKey<DamageType> type = keyOf(source.getDamageType());
        if (contains(shield.bypassedBy(), type) || isPiercingArrow(source)) {
            return 0.0;
        }
        double angle = angleFromFacing(body, source.getSourceLocation());
        double blocked = 0.0;
        for (DamageReduction reduction : shield.damageReductions()) {
            boolean insideArc = angle <= Math.toRadians(reduction.horizontalBlockingAngle());
            boolean rightType = reduction.type() == null || reduction.type().contains(type);
            if (insideArc && rightType) {
                blocked += Math.clamp(reduction.base() + reduction.factor() * damage, 0.0, damage);
            }
        }
        return Math.clamp(blocked, 0.0, damage);
    }

    /** The horizontal angle, in radians, between where the body looks and where the hit comes from. */
    private static double angleFromFacing(Mannequin body, Location from) {
        if (from == null) {
            return Math.PI;
        }
        Location here = body.getLocation();
        double yaw = Math.toRadians(here.getYaw());
        double towardsX = from.getX() - here.getX();
        double towardsZ = from.getZ() - here.getZ();
        double length = Math.hypot(towardsX, towardsZ);
        if (length == 0.0) {
            return Math.PI;
        }
        double dot = (-Math.sin(yaw) * towardsX + Math.cos(yaw) * towardsZ) / length;
        return Math.acos(Math.clamp(dot, -1.0, 1.0));
    }

    private static boolean isPiercingArrow(DamageSource source) {
        return source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0;
    }

    private static boolean contains(RegistryKeySet<DamageType> types, TypedKey<DamageType> type) {
        return types != null && types.contains(type);
    }

    private static TypedKey<DamageType> keyOf(DamageType type) {
        return TypedKey.create(RegistryKey.DAMAGE_TYPE,
                RegistryAccess.registryAccess().getRegistry(RegistryKey.DAMAGE_TYPE).getKeyOrThrow(type));
    }
}
