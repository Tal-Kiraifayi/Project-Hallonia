package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.Skins;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.ItemStack;

/** Checks that prove the demo's body: what the server accepts, the follow steering, the spawned body and the pack's worn row. */
final class DemoBodyChecks {
    private DemoBodyChecks() {
    }

    static List<Check> all() {
        return List.of(
                new SwingPoseAndScreens(),
                new FollowOverWall(),
                new DemoBody(),
                new PackWornRow());
    }

    private static final class SwingPoseAndScreens implements Check {
        private Mannequin mannequin;

        @Override
        public String id() {
            return "swing_pose_and_screens";
        }

        @Override
        public String claim() {
            return "The server accepts an arm swing, a sleeping pose, a name, a hidden label and a built-in skin, and can create an inventory and a trade screen";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            mannequin = arena.mannequin(0, 0);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick == 1) {
                mannequin.swingMainHand();
                mannequin.setPose(Pose.SLEEPING);
                mannequin.customName(Component.text("Ranger"));
                mannequin.setDescription(null);
                mannequin.setProfile(Skins.builtIn(Skins.DEFAULT_BUILT_IN));
                new CompanionPack("Ranger").dress(mannequin);
                Bukkit.createInventory(null, 45, Component.text("Ranger's pack"));
                Bukkit.createMerchant(Component.text("Ranger"));
                return null;
            }
            if (tick < 5) {
                return null;
            }
            boolean sleeping = mannequin.getPose() == Pose.SLEEPING;
            boolean skinned = mannequin.getProfile().skinPatch().body() != null;
            String detail = "no call threw; pose still sleeping after 4 ticks: " + sleeping
                    + "; label hidden: " + (mannequin.getDescription() == null)
                    + "; built-in skin kept: " + skinned;
            return sleeping && skinned ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    // ---- demo steering ----

    /** The steering the visual demo uses, proven without a client: follow a leader over a wall and stop short of it. */
    private static final class FollowOverWall implements Check {
        private static final int WALL_DX = -3;
        private FollowSteering steering;
        private Mannequin follower;
        private Mannequin leader;
        private int arrivedAtTick = -1;

        @Override
        public String id() {
            return "follow_over_wall";
        }

        @Override
        public String claim() {
            return "The demo steering follows a leader 18 blocks away over a full-block wall and stops about 3 blocks short";
        }

        @Override
        public int timeoutTicks() {
            return 240;
        }

        @Override
        public void start(Arena arena) {
            for (int dz = -6; dz <= 6; dz++) {
                arena.block(WALL_DX, 1, dz, Material.STONE);
            }
            follower = arena.mannequin(-10, 0);
            leader = arena.mannequin(8, 0);
            steering = new FollowSteering(follower);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            steering.tick(leader.getLocation());
            double distance = FollowSteering.horizontalDistance(follower.getLocation(), leader.getLocation());
            if (arrivedAtTick < 0 && distance <= FollowSteering.STOP_DISTANCE) {
                arrivedAtTick = tick;
            }
            if (arrivedAtTick < 0 || tick < arrivedAtTick + 40) {
                return null;
            }
            boolean overWall = follower.getLocation().getX() > arena.x(WALL_DX) + 1.0;
            boolean stoppedShort = distance > 1.5 && distance <= FollowSteering.STOP_DISTANCE;
            String detail = Checks.fmt("arrived at tick %d, standing %.2f blocks from the leader 40 ticks later, over the wall: %b",
                    arrivedAtTick, distance, overWall);
            return overWall && stoppedShort ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("never arrived; %.2f blocks from the leader",
                    FollowSteering.horizontalDistance(follower.getLocation(), leader.getLocation())));
        }
    }

    /** The body the visual demo spawns on join, proven without a client so a join does not fail on first use. */
    private static final class DemoBody implements Check {
        private Mannequin body;

        @Override
        public String id() {
            return "demo_body";
        }

        @Override
        public String claim() {
            return "The demo's body spawns named, skinned and unsaved, and its pack's iron kit shows on the body and in its attack damage";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(0, 0, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            CompanionPack pack = new CompanionPack("Ranger");
            pack.giveIronKit(new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X)), line -> { });
            pack.dress(body);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 3) {
                return null;
            }
            double attack = body.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
            Material helmet = body.getEquipment().getHelmet().getType();
            Material held = body.getEquipment().getItemInMainHand().getType();
            boolean ok = !body.isPersistent() && body.isCustomNameVisible() && attack == 7.0
                    && helmet == Material.IRON_HELMET && held == Material.IRON_SWORD;
            String detail = Checks.fmt("saved with world: %b, name shown: %b, helmet %s, holding %s, attack damage %.1f",
                    body.isPersistent(), body.isCustomNameVisible(), helmet, held, attack);
            return ok ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /** The pack screen's worn row, without a client: gear put in the wrong slot ends up worn in the right one. */
    private static final class PackWornRow implements Check {
        private static final int HELMET_SLOT = 36;
        private static final int CHESTPLATE_SLOT = 37;
        private static final int BOOTS_SLOT = 39;
        private Mannequin body;
        private CompanionPack pack;
        private boolean refusedWrongSlot;
        private boolean shieldWentOn;
        private int homeless;

        @Override
        public String id() {
            return "pack_worn_row";
        }

        @Override
        public String claim() {
            return "A helmet put in the boots slot is worn as a helmet, a block put in the helmet slot goes to the pack, and slot markers are never worn";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.track(CompanionBody.spawn(arena.held, "Ranger", arena.at(0, 0, Arena.FACING_PLUS_X),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            pack = new CompanionPack("Ranger");
            pack.getInventory().setItem(BOOTS_SLOT, new ItemStack(Material.IRON_HELMET));
            pack.getInventory().setItem(HELMET_SLOT, new ItemStack(Material.DIRT));
            homeless = pack.tidy().size();
            refusedWrongSlot = !pack.wear(CHESTPLATE_SLOT, new ItemStack(Material.IRON_BOOTS));
            shieldWentOn = pack.wearIfFree(new ItemStack(Material.SHIELD));
            pack.dress(body);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < 3) {
                return null;
            }
            Material helmet = typeOf(body.getEquipment().getHelmet());
            Material chestplate = typeOf(body.getEquipment().getChestplate());
            Material boots = typeOf(body.getEquipment().getBoots());
            Material offHand = typeOf(body.getEquipment().getItemInOffHand());
            boolean dirtInPack = pack.getInventory().first(Material.DIRT) >= 0 && pack.getInventory().first(Material.DIRT) < HELMET_SLOT;
            boolean ok = helmet == Material.IRON_HELMET && chestplate == Material.AIR && boots == Material.AIR
                    && offHand == Material.SHIELD && dirtInPack && refusedWrongSlot && shieldWentOn && homeless == 0;
            String detail = Checks.fmt("wearing helmet %s, chestplate %s, boots %s, off hand %s; dirt moved to pack: %b, boots refused in chestplate slot: %b, left over: %d",
                    helmet, chestplate, boots, offHand, dirtInPack, refusedWrongSlot, homeless);
            return ok ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private static Material typeOf(ItemStack item) {
            return item == null ? Material.AIR : item.getType();
        }
    }
}
