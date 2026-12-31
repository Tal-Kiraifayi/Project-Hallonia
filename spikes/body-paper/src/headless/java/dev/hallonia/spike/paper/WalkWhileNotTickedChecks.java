package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.errand.Approach;
import dev.hallonia.spike.paper.errand.GatherWood;
import java.util.List;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/** An errand given while the server does not tick the companion's body, as in land made that moment (issue 469). */
final class WalkWhileNotTickedChecks {
    private WalkWhileNotTickedChecks() {
    }

    static List<Check> all() {
        return List.of(new OrderWhileNotTicked());
    }

    /**
     * Known issue HAL-DEF-28. An order to gather a log, given while the body stands in a chunk that is loaded in full
     * and not ticked, for longer than a walk's allowance; then the chunk is ticked. The companion, its owner and a
     * 4-log oak stand in chunk z 3 of the arena, all conjured by command ({@link HeldArea}).
     *
     * <p>How the body is held without ticks: the check's own ticket builds the floor and is then let go, which leaves
     * the chunk to the arena's forced chunks. They reach to chunk z 1 at ticket level 31, so chunk z 3, two further, is
     * at 33: full, its entities valid, below entity ticking. It is watched all the same: on every tick from the order
     * until the ticket is held again, the body's age must be the one it had at the order, or the check fails as "cannot
     * stage". The errand is given only once the chunk is below entity ticking and the age has stood still for a tick.
     *
     * <p>Asserted: the errand is still in hand after {@link #HELD_FOR} ticks without a tick of the body; once it is
     * ticked the companion fells the whole oak and stops for the count reached; it set off for one tree, once, and
     * never said that it cannot get to it. The ticks from the ticket held again to the body's first tick are printed
     * only: the land round the chunk may have to be made first.
     */
    private static final class OrderWhileNotTicked extends ScriptedCompanionCheck {
        private static final int AREA_DZ = 48;
        private static final int TREE_DX = 2;
        private static final int TREE_DZ = 50;
        private static final int LOGS = 4;
        private static final int START_AT = 5;
        /** Longer than the walk's whole allowance of ticks, by three seconds. */
        private static final int HELD_FOR = Approach.MOST_WALKING_TICKS + 60;
        /** Caps, not waits: for the chunk to drop below entity ticking, and for the body to be ticked again. */
        private static final int STILL_WITHIN = 200;
        private static final int TICKED_WITHIN = 600;
        /** As the gathering checks allow a 4-log oak: the walk, the felling, the drops and the replanting. */
        private static final int FELLED_WITHIN = 500;
        private static final double ITEM_REACH = 8.0;
        private static final String SETS_OFF = "going to the oak tree";
        private static final String CANNOT_GET_THERE = "cannot get to the ";
        private HeldArea area;
        private Block foot;
        private GatherWood errand;
        private int ageAtLastLook = -1;
        private int orderedAt = -1;
        private int ageAtOrder;
        private Chunk.LoadLevel levelAtOrder;
        private int heldAgainAt = -1;
        private int tickedAt = -1;

        @Override
        public String id() {
            return "gather_order_while_the_body_is_not_ticked_still_fells_the_tree";
        }

        @Override
        public String claim() {
            return "Sent for a log while the server does not tick its body, for longer than a walk may take, the"
                    + " companion keeps its errand, and once its body is ticked it goes to the oak and fells it";
        }

        @Override
        public int timeoutTicks() {
            return STILL_WITHIN + HELD_FOR + TICKED_WITHIN + FELLED_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, AREA_DZ);
            foot = GatherChecks.GatherCheck.plantTree(arena, TREE_DX, TREE_DZ, LOGS);
            removeItems();
            startCompanion(arena, -3, AREA_DZ - 3);
            companion.pack().getInventory().addItem(new ItemStack(Material.IRON_AXE),
                    new ItemStack(Material.OAK_SAPLING));
            area.letGo();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (body() == null || !body().isValid()) {
                return finish(Outcome.fail("cannot stage: no valid body at tick " + tick + "; log: " + log()));
            }
            int age = body().getTicksLived();
            boolean aged = age != ageAtLastLook;
            ageAtLastLook = age;
            if (orderedAt < 0) {
                return orderOnceStill(arena, tick, aged);
            }
            if (heldAgainAt < 0) {
                return whileHeld(tick, age);
            }
            if (tickedAt < 0) {
                if (!aged) {
                    return tick <= heldAgainAt + TICKED_WITHIN ? null : finish(Outcome.fail(Checks.fmt("cannot stage:"
                            + " the body was not ticked within %d ticks of the ticket held again; %s", TICKED_WITHIN,
                            story())));
                }
                tickedAt = tick;
            }
            return hasFinished() ? finish(judge(tick)) : null;
        }

        /** Gives the errand on the first tick on which the chunk is below entity ticking and the body did not age. */
        private Outcome orderOnceStill(Arena arena, int tick, boolean aged) {
            Location at = body().getLocation();
            Chunk.LoadLevel level = arena.loadLevel(at.getBlockX() >> 4, at.getBlockZ() >> 4);
            if (tick < START_AT || aged || level == Chunk.LoadLevel.ENTITY_TICKING) {
                return tick < STILL_WITHIN ? null : finish(Outcome.fail(Checks.fmt("cannot stage: %d ticks after its"
                        + " ticket was let go the body is still ticked: aged %b, its chunk %s", tick, aged, level)));
            }
            errand = new GatherWood(1);
            companion.start(errand);
            orderedAt = tick;
            ageAtOrder = ageAtLastLook;
            levelAtOrder = level;
            return null;
        }

        private Outcome whileHeld(int tick, int age) {
            if (age != ageAtOrder) {
                return finish(Outcome.fail(Checks.fmt("cannot stage: the body was ticked %d ticks after the order, its"
                        + " age %d; %s", tick - orderedAt, age, story())));
            }
            if (hasFinished()) {
                return finish(Outcome.fail(Checks.fmt("the errand ended %d ticks after the order, the body not ticked"
                        + " once; %s", tick - orderedAt, story())));
            }
            if (tick < orderedAt + HELD_FOR) {
                return null;
            }
            if (!isOnTheWalk()) {
                return finish(Outcome.fail(Checks.fmt("cannot stage: %d ticks after the order the errand is not on"
                        + " its walk: in hand %b, set off %d times, %d of %d logs standing; %s", tick - orderedAt,
                        isInHand(), timesSaid(SETS_OFF), GatherChecks.GatherCheck.logsStanding(foot, LOGS), LOGS,
                        story())));
            }
            area.hold();
            heldAgainAt = tick;
            return null;
        }

        /** The errand is the one in hand, it has set off for the oak once, and the oak is whole. */
        private boolean isOnTheWalk() {
            return isInHand() && timesSaid(SETS_OFF) == 1
                    && GatherChecks.GatherCheck.logsStanding(foot, LOGS) == LOGS;
        }

        private boolean isInHand() {
            return companion.workload().inHand().orElse(null) == errand;
        }

        private boolean hasFinished() {
            return timesSaid("errand finished: " + errand.name()) > 0;
        }

        private Outcome judge(int tick) {
            int standing = GatherChecks.GatherCheck.logsStanding(foot, LOGS);
            int setOff = timesSaid(SETS_OFF);
            int gaveUp = timesSaid(CANNOT_GET_THERE);
            boolean countReached = timesSaid("gather stopped: " + GatherWood.Stop.COUNT_REACHED.forLog()) == 1;
            boolean pass = standing == 0 && setOff == 1 && gaveUp == 0 && countReached;
            return verdict(pass, Checks.fmt("finished at tick %d, %d ticks after the body was ticked again; %d of %d"
                    + " logs standing; set off for an oak %d times (1 asked), said it cannot get there %d times (0"
                    + " asked); stopped for the count reached: %b; %s", tick, tick - tickedAt, standing, LOGS, setOff,
                    gaveUp, countReached, story()));
        }

        /** For every detail: how the body was held, and what the companion said. */
        private String story() {
            return Checks.fmt("the errand given at tick %d, the body's age %d, its chunk %s; ticket held again at tick"
                    + " %d; body ticked from tick %d (-1: not yet); log: %s", orderedAt, ageAtOrder, levelAtOrder,
                    heldAgainAt, tickedAt, log());
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; " + story()));
        }

        @Override
        public void onThrow(Arena arena) {
            putBack();
        }

        private Outcome finish(Outcome outcome) {
            putBack();
            return outcome;
        }

        /** Takes away the tree, what lies there and the floor, and lets the chunk go. */
        private void putBack() {
            if (area == null) {
                return;
            }
            area.hold();
            if (foot != null) {
                for (int dy = 0; dy <= LOGS; dy++) {
                    foot.getRelative(0, dy, 0).setType(Material.AIR, false);
                }
                foot.getRelative(1, LOGS, 0).setType(Material.AIR, false);
                removeItems();
            }
            area.putBack();
        }

        /** The world is kept from run to run: what an earlier run left lying would be picked up as this run's. */
        private void removeItems() {
            foot.getWorld().getNearbyEntitiesByType(Item.class, foot.getLocation(), ITEM_REACH).forEach(Item::remove);
        }
    }
}
