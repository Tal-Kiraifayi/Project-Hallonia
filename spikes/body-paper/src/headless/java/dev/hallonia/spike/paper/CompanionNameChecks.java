package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.loop.OrderWord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

/**
 * The companion's name is the one they were given when they were made, and every line that names them carries it: no
 * line builds its name from anywhere else. The demo gives its companion one name; these checks give another, so that a
 * line still naming the demo's companion shows (known issue M8: the name is passed in).
 *
 * <p>Expected values are written out here, from the lines the gathering, triage and arrival checks read in full, with the
 * other name in the place the companion's name always has.
 */
final class CompanionNameChecks {
    private CompanionNameChecks() {
    }

    static List<Check> all() {
        return List.of(new LinesCarryTheNameGiven());
    }

    /**
     * A companion named "Wren", made by the checks' one maker beside a stand-in owner. Set-up, conjured by command in the
     * headless arena, as the gathering checks build theirs: one oak with a trunk of 6 logs and a branch above them, 7 logs
     * of which they can reach 6 from the ground, so they leave it standing and stop; and the pit of lava the arrival checks
     * use, beyond the arena's edge, over which no ground is beside the owner. On tick 5 the owner's typed order {@code gather
     * wood 1} goes through the one entry point ({@link CompanionOrders}). When the errand has ended, the owner stands over
     * the pit and calls the companion with {@code /companion come} ({@link DemoCompanion#comeToOwner}): there is no ground
     * beside them, and they hear the waiting line. In the same tick they are asked to craft a stick, given straight to
     * them as the request screen gives an errand; with no planks in their pack they refuse it on their next tick, and the
     * owner hears the refusal ({@link Report}). Then the name plate, the request screen's title ({@link RequestMenu#title})
     * and the snapshot's {@code companion.name} are read.
     */
    private static final class LinesCarryTheNameGiven extends ScriptedCompanionCheck {
        private static final String NAME = "Wren";
        private static final String DEMO_NAME = "Ranger";
        private static final int ORDER_AT = 5;
        private static final int TRUNK = 6;
        /** The trunk's 6 logs and one branch log beside the top of the trunk and one higher. */
        private static final int LOGS = TRUNK + 1;
        private static final int IN_REACH = 6;
        private static final String WILL_GATHER = "Wren will gather 1 logs from trees within 16 blocks of you. They take only a"
                + " tree they can take whole, and replant it. /companion follow brings them back to you and sets the job aside"
                + " until /companion resume.";
        private static final String STOPPED = "Wren has stopped gathering wood: there is no tree they can cut within 16 blocks"
                + " of you. They picked up 0 logs.";
        private static final String WAITING = "Wren is waiting: there is no ground under you they can stand on.";
        private static final String CANNOT_CRAFT = "Wren cannot craft stick: they need 2 more planks of any kind.";
        private final List<Block> pit = new ArrayList<>();
        private int calledAt = -1;
        private Block foot;
        private Block branch;

        @Override
        public String id() {
            return "companion_name_is_given_when_made";
        }

        @Override
        public String claim() {
            return "A demo companion made with the name Wren: the owner's gather order, the tree they left standing, the"
                    + " errand's stop line with its tally, the waiting line on come and a refused craft all carry Wren, as do"
                    + " the name plate, the request screen's title and the snapshot's companion.name, and none says Ranger";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            GatherChecks.GatherCheck.removeItems(arena);
            foot = GatherChecks.GatherCheck.plantTree(arena, GatherChecks.GatherCheck.TREE_DX, 0, TRUNK);
            branch = foot.getRelative(1, TRUNK, 0);
            branch.setType(Material.OAK_LOG, false);
            pit.addAll(ArrivalChecks.WaitsForGround.lavaPit(arena));
            startCompanion(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X), NAME);
            companion.pack().getInventory().addItem(new ItemStack(Material.IRON_AXE, 1), new ItemStack(Material.OAK_SAPLING, 1));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == ORDER_AT) {
                CompanionOrders.apply(companion, OrderWord.GATHER, Map.of("kind", "wood", "count", 1L),
                        CompanionOrders.WhenRefused.TYPED);
            }
            if (timesSaid("errand finished: ") == 0) {
                return null;
            }
            if (calledAt < 0) {
                calledAt = tick;
                owner.moveTo(ArrivalChecks.WaitsForGround.overThePit(arena));
                companion.comeToOwner();
                companion.start(new CraftErrand("stick", 1, RecipeBook.ofServer()));
                return null;
            }
            if (timesSaid("errand finished: ") < 2) {
                return null;
            }
            String plate = body() == null ? "no body" : plain(body().customName());
            String title = RequestMenu.of(companion.name(), companion.pack(), new Stock(), RecipeBook.ofServer()).title();
            Object snapshotName = ((Map<?, ?>) CompanionSnapshot.of(companion, owner).toMap().get("companion")).get("name");
            List<String> told = owner.told();
            tidyUp();
            String leftStanding = "Wren left the oak at " + GatherChecks.GatherCheck.place(foot) + " standing: it has " + LOGS
                    + " logs and Wren can reach " + IN_REACH + " from the ground. They only take a tree they can take whole.";
            List<String> seen = new ArrayList<>(told);
            seen.add(plate);
            seen.add(title);
            seen.add(String.valueOf(snapshotName));
            boolean everyOneNamesWren = seen.stream().allMatch(text -> text.contains(NAME) && !text.contains(DEMO_NAME));
            String detail = Checks.fmt("owner told: %s; name plate: %s; request screen's title: %s; snapshot's companion.name:"
                    + " %s; log: %s", told, plate, title, snapshotName, log());
            return verdict(everyOneNamesWren && told.equals(List.of(WILL_GATHER, leftStanding, STOPPED, WAITING, CANNOT_CRAFT))
                    && plate.equals(NAME) && title.equals("Wren can make") && NAME.equals(snapshotName), detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            tidyUp();
            return Outcome.fail("the errands had not finished after " + timeoutTicks() + " ticks; owner told: " + owner.told()
                    + "; log: " + log());
        }

        private static String plain(Component text) {
            return text == null ? "none" : PlainTextComponentSerializer.plainText().serialize(text);
        }

        /**
         * What this check conjured is taken down: the tree, which reaches above the roof, and the pit, so that neither stays
         * in the world, which is kept from run to run ({@link Arena}).
         */
        private void tidyUp() {
            for (int dy = 0; dy <= TRUNK + 1; dy++) {
                foot.getRelative(0, dy, 0).setType(Material.AIR, false);
            }
            branch.setType(Material.AIR, false);
            pit.forEach(block -> block.setType(Material.AIR));
        }
    }
}
