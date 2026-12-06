package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;

/** Checks that prove damage, retaliation, the attack-damage attribute and armour on a mannequin. */
final class CombatChecks {
    private CombatChecks() {
    }

    static List<Check> all() {
        return List.of(
                new DamageAndRetaliation(),
                new AttackAttribute(),
                new ArmorReduces());
    }

    private static final class DamageAndRetaliation implements Check {
        private Mannequin mannequin;
        private Mob zombie;
        private String strike = "";

        @Override
        public String id() {
            return "damage_and_retaliation";
        }

        @Override
        public String claim() {
            return "attack() does nothing on a mannequin; a damage source naming it hurts the mob, and the mob fights back";
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            zombie = arena.mob(Zombie.class, 4, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 5) {
                double before = zombie.getHealth();
                mannequin.attack(zombie);
                double afterAttack = zombie.getHealth();
                zombie.damage(4.0, Checks.attackBy(mannequin));
                strike = Checks.fmt("attack() dealt %.1f; damage source dealt %.1f", before - afterAttack, afterAttack - zombie.getHealth());
                if (afterAttack != before || zombie.getHealth() >= afterAttack) {
                    return Outcome.fail(strike);
                }
            }
            if (tick > 5 && mannequin.equals(zombie.getTarget()) && Checks.isHurt(mannequin)) {
                return Outcome.pass(strike + "; zombie hit back at tick " + tick);
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(strike + "; zombie never hit back, target set: " + mannequin.equals(zombie.getTarget()));
        }
    }

    private static final class AttackAttribute implements Check {
        private Mannequin mannequin;
        private boolean presentByDefault;
        private double bareHanded;

        @Override
        public String id() {
            return "attack_damage_attribute";
        }

        @Override
        public String claim() {
            return "An attack-damage attribute can be registered on the mannequin, and a held sword raises it";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
            presentByDefault = mannequin.getAttribute(Attribute.ATTACK_DAMAGE) != null;
            if (!presentByDefault) {
                mannequin.registerAttribute(Attribute.ATTACK_DAMAGE);
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            AttributeInstance attack = mannequin.getAttribute(Attribute.ATTACK_DAMAGE);
            if (attack == null) {
                return Outcome.fail("registerAttribute did not add the attribute");
            }
            if (tick == 1) {
                bareHanded = attack.getValue();
                mannequin.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
                return null;
            }
            if (tick < 6) {
                return null;
            }
            String detail = Checks.fmt("present by default: %b; bare-handed %.1f, with iron sword %.1f",
                    presentByDefault, bareHanded, attack.getValue());
            return attack.getValue() > bareHanded ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    private static final class ArmorReduces implements Check {
        private Mannequin bare;
        private Mannequin armoured;
        private Mannequin attacker;

        @Override
        public String id() {
            return "armour_reduces_damage";
        }

        @Override
        public String claim() {
            return "Worn armour reduces the damage a mannequin takes";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            bare = arena.mannequin(0, -3);
            armoured = arena.mannequin(0, 3);
            attacker = arena.mannequin(6, 0);
            armoured.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
            armoured.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            armoured.getEquipment().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
            armoured.getEquipment().setBoots(new ItemStack(Material.IRON_BOOTS));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 6) {
                return null;
            }
            double bareLoss = hit(bare);
            double armouredLoss = hit(armoured);
            String detail = Checks.fmt("10 damage: bare lost %.1f, in iron armour lost %.1f", bareLoss, armouredLoss);
            return bareLoss > 0 && armouredLoss < bareLoss ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private double hit(Mannequin target) {
            double before = target.getHealth();
            target.damage(10.0, Checks.attackBy(attacker));
            return before - target.getHealth();
        }
    }
}
