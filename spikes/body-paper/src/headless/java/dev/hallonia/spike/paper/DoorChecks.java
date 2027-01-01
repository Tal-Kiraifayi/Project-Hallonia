package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.world.CompanionDoors;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Gate;
import org.bukkit.entity.Pig;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Companions open wooden doors and fence gates on their way to their owner and close them again (issue 45; design in
 * {@code docs/doors-and-gates-design.md}; the owner's answers of 2026-12-31). A stone wall two blocks tall crosses the
 * arena, conjured by command, with a shut door in it: the only way from the companion, in the west, to their owner, who
 * is moved to the east side in one step. The owner is a stand-in, asked for as a stand-in player, and a stand-in for a
 * protection plugin hears each question. Every check watches the door, and ends by what it sees and not at a tick set
 * beforehand. Written to fail on the code before the change, where a shut door is a wall.
 * Passes in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
 */
final class DoorChecks {
    private static final int OWNER_START_DX = -7;
    private static final int OWNER_GOES_TO_DX = 6;
    private static final int OWNER_MOVES_AT = 20;
    /** How long what is not to change is watched, once it is as it should be. */
    private static final int WATCH_FOR = 30;

    private DoorChecks() {
    }

    static List<Check> all() {
        return List.of(new OpensADoor(), new LeavesACancelledDoorShut(), new OpensAGate(), new LeavesMetalDoorsShut(),
                new WaitsWhileAToolIsHeld(), new DoorThePluginOpensItself(), new OwnerAway(), new OwnerDead(),
                new AsksAgainAfterCome(), new OneLeafOfADoubleDoor(), new DoorTheOwnerLeftOpen(),
                new DoesNotCloseOnABody(), new ClosedWhenTheBodyGoes());
    }

    /** Ticks from the last that the door was wanted: the core's ten, and a few for the server to move a body. */
    private static boolean isTheCoresWait(int ticks) {
        return ticks >= OpenedDoors.UNWANTED_TICKS && ticks <= OpenedDoors.UNWANTED_TICKS + 4;
    }

    /** The wall with its door, the companion given their part in the doors, and what the door did, tick by tick. */
    private abstract static class DoorCheck extends ScriptedCompanionCheck {
        private final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        private final CompanionDoors doors = new CompanionDoors();
        private final List<Block> placed = new ArrayList<>();
        StandInPlayer player;
        RefusesOwner plugin;
        Block door;
        int arrivedAt = -1;
        int openings;
        int closings;
        private boolean wasOpen;
        private int lastMovedAt;
        private int ticksWithHalvesApart;

        /** The door in the wall, at dz 0; an oak door unless a check says otherwise. */
        Block putDoor(Arena arena) {
            return door(arena, Material.OAK_DOOR, 0, Door.Hinge.LEFT);
        }

        /** What this check stages, once the companion and the plugin, which allows, are there. */
        void script(Arena arena) {
        }

        /** Null while it goes on. */
        abstract Check.Outcome judge(Arena arena, int tick);

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        public final void start(Arena arena) {
            ending.onEnd(() -> placed.forEach(block -> block.setType(Material.AIR, false)));
            for (int dz = -6; dz <= 6; dz++) {
                arena.block(0, 1, dz, Material.STONE);
                arena.block(0, 2, dz, Material.STONE);
            }
            door = putDoor(arena);
            startCompanion(arena, OWNER_START_DX, 0);
            companion.opensDoorsOf(doors);
            player = new StandInPlayer(owner.location());
            owner.asksAs(player.asPlayer());
            plugin = RefusesOwner.guarding(door, player.id(), ending);
            plugin.allow();
            Checks.listen(doors);
            ending.onEnd(() -> HandlerList.unregisterAll(doors));
            script(arena);
        }

        /** Both halves of a shut door in the wall that is passed along x. */
        final Block door(Arena arena, Material kind, int dz, Door.Hinge hinge) {
            for (Bisected.Half half : Bisected.Half.values()) {
                Door data = (Door) kind.createBlockData();
                data.setFacing(BlockFace.EAST);
                data.setHinge(hinge);
                data.setHalf(half);
                placed.add(arena.blockWithoutUpdates(0, half == Bisected.Half.BOTTOM ? 1 : 2, dz, data));
            }
            return arena.at(0, dz, 0.0F).getBlock();
        }

        /** A shut gate that faces the companion, with nothing over it. */
        final Block gate(Arena arena) {
            Gate data = (Gate) Material.OAK_FENCE_GATE.createBlockData();
            data.setFacing(BlockFace.WEST);
            arena.block(0, 2, 0, Material.AIR);
            placed.add(arena.blockWithoutUpdates(0, 1, 0, data));
            return placed.getLast();
        }

        final void ownerAt(Location place) {
            owner.moveTo(place);
            player.moveTo(place);
        }

        /** Where the owner is on this tick: across the wall in one step, unless a check walks them there. */
        void moveOwner(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                ownerAt(arena.at(OWNER_GOES_TO_DX, 0, 90.0F));
            }
        }

        @Override
        final Check.Outcome observe(Arena arena, int tick, List<String> fresh) {
            moveOwner(arena, tick);
            doors.tick(Map.of(player.id(), Locations.position(owner.location())),
                    companion.onTheirWay(player.id()).stream().toList());
            lookAtTheDoor(tick);
            if (arrivedAt < 0 && tick > OWNER_MOVES_AT && distanceToOwner() <= FollowSteering.STOP_DISTANCE) {
                arrivedAt = tick;
            }
            Check.Outcome outcome = judge(arena, tick);
            if (outcome != null) {
                ending.end();
            }
            return outcome;
        }

        private void lookAtTheDoor(int tick) {
            boolean open = isOpen(door);
            if (open != wasOpen) {
                openings += open ? 1 : 0;
                closings += open ? 0 : 1;
                wasOpen = open;
                lastMovedAt = tick;
            }
            Block above = door.getRelative(0, 1, 0);
            if (door.getBlockData() instanceof Door && isOpen(above) != open) {
                ticksWithHalvesApart++;
            }
        }

        static boolean isOpen(Block block) {
            return block.getBlockData() instanceof Openable openable && openable.isOpen();
        }

        /** As a hand moves it: the other half follows. */
        static void move(Block door, boolean open) {
            Openable data = (Openable) door.getBlockData();
            data.setOpen(open);
            door.setBlockData(data, true);
        }

        private double distanceToOwner() {
            return FollowSteering.horizontalDistance(body().getLocation(), owner.location());
        }

        /** How far east of the wall the body is; in the west it is below 0. */
        final double bodyDx(Arena arena) {
            return body().getLocation().getX() - arena.x(0);
        }

        final int asked() {
            return plugin.allowed() + plugin.refusals();
        }

        /** With their owner, the door shut behind them, and so for a while. */
        final boolean isThroughAndTheDoorStaysShut(int tick) {
            return arrivedAt >= 0 && closings > 0 && !wasOpen && tick >= lastMovedAt + WATCH_FOR;
        }

        /** The door was opened once and shut once, both halves together, and the owner read nothing. */
        final boolean wentThroughOnceAndQuietly() {
            return openings == 1 && closings == 1 && ticksWithHalvesApart == 0 && owner.told().isEmpty();
        }

        final Check.Outcome judged(boolean asExpected, String detail) {
            return verdict(asExpected && plugin.strays().isEmpty(), Checks.fmt("%s; %s", detail, seen()));
        }

        private String seen() {
            return Checks.fmt("arrived at tick %d; the door opened %d and shut %d times, last at tick %d, its halves"
                            + " apart on %d ticks, now %s; questions: %d allowed, %d refused, wrong ones %s; owner"
                            + " told: %s; body at %s, its owner %.2f away; log: %s", arrivedAt, openings, closings,
                    lastMovedAt, ticksWithHalvesApart, door.getBlockData().getAsString(), plugin.allowed(),
                    plugin.refusals(), plugin.strays(), owner.told(), body().getLocation().toVector(),
                    distanceToOwner(), log());
        }

        @Override
        public final Check.Outcome onTimeout(Arena arena) {
            String detail = "timed out; " + seen();
            ending.end();
            return Check.Outcome.fail(detail);
        }

        @Override
        public final void onThrow(Arena arena) {
            ending.end();
        }
    }

    /** The first check of the change: the companion's own body would be judged a stranger, their owner is allowed. */
    private static final class OpensADoor extends DoorCheck {
        @Override
        public String id() {
            return "follow_opens_a_door_its_owner_may_use";
        }

        @Override
        public String claim() {
            return "Its owner behind a wall with one shut oak door, the demo companion asks once in its owner's name,"
                    + " opens both halves, reaches its owner, and the door is shut behind it and stays so; the owner"
                    + " reads nothing";
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && plugin.allowed() == 1 && plugin.refusals() == 0, "through");
        }
    }

    /** Its refused twin. Three searches and more come after the no, 40, 80 and 160 ticks apart at the longest. */
    private static final class LeavesACancelledDoorShut extends DoorCheck {
        private static final int THREE_SEARCHES_LATER = 300;
        private int toldAt = -1;
        private String sentence;

        @Override
        public String id() {
            return "follow_leaves_a_cancelled_door_shut";
        }

        @Override
        public String claim() {
            return "Where a plugin refuses its owner's right click on the only door, the demo companion asks once in"
                    + " 300 ticks and stands before it; the door never moves, and its owner reads one line: \"Ranger"
                    + " may not open a door on the way to you: this place is protected, or you may not build here."
                    + " They wait at\" and where it stands";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        void script(Arena arena) {
            plugin.refuse();
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (toldAt < 0) {
                if (!owner.told().isEmpty()) {
                    toldAt = tick;
                    Location at = body().getLocation();
                    sentence = Checks.fmt("Ranger may not open a door on the way to you: this place is protected, or"
                            + " you may not build here. They wait at %d %d %d.", at.getBlockX(), at.getBlockY(),
                            at.getBlockZ());
                }
                return null;
            }
            if (tick < toldAt + THREE_SEARCHES_LATER) {
                return null;
            }
            return judged(owner.told().equals(List.of(sentence)) && plugin.refusals() == 1 && openings == 0
                    && bodyDx(arena) < 0 && companion.steering().searches() >= 3, Checks.fmt("told at tick %d; %d"
                    + " searches; expected line: %s", toldAt, companion.steering().searches(), sentence));
        }
    }

    /** Also what the game and other mods hear of it: one opening, one closing. */
    private static final class OpensAGate extends DoorCheck implements Listener {
        private final List<GameEvent> heard = new ArrayList<>();
        private boolean openedAwayFromTheBody;

        @Override
        public String id() {
            return "follow_opens_and_closes_a_fence_gate";
        }

        @Override
        public String claim() {
            return "The same with a fence gate that faces the companion: it opens away from it, as for a player, is"
                    + " shut behind it, and the game is told of one opening and one closing";
        }

        @Override
        Block putDoor(Arena arena) {
            return gate(arena);
        }

        @Override
        void script(Arena arena) {
            Checks.listen(this);
            super.ending.onEnd(() -> HandlerList.unregisterAll(this));
        }

        @EventHandler
        public void onGameEvent(GenericGameEvent event) {
            if (event.getLocation().getBlock().equals(door) && (event.getEvent().equals(GameEvent.BLOCK_OPEN)
                    || event.getEvent().equals(GameEvent.BLOCK_CLOSE))) {
                heard.add(event.getEvent());
            }
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            openedAwayFromTheBody |= door.getBlockData() instanceof Gate gate && gate.isOpen()
                    && gate.getFacing() == BlockFace.EAST;
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && plugin.allowed() == 1 && openedAwayFromTheBody
                    && heard.equals(List.of(GameEvent.BLOCK_OPEN, GameEvent.BLOCK_CLOSE)), Checks.fmt("opened away from"
                    + " the body: %b; the game heard %s", openedAwayFromTheBody, heard));
        }
    }

    private static final class LeavesMetalDoorsShut extends DoorCheck {
        private Block iron;
        private int toldAt = -1;
        private boolean ironMoved;

        @Override
        public String id() {
            return "follow_leaves_copper_and_iron_doors_shut";
        }

        @Override
        public String claim() {
            return "With a copper door and an iron door in the wall and no other way, the demo companion opens neither,"
                    + " asks nothing, and says once that it cannot find a way";
        }

        @Override
        Block putDoor(Arena arena) {
            iron = door(arena, Material.IRON_DOOR, 2, Door.Hinge.LEFT);
            return door(arena, Material.COPPER_DOOR, 0, Door.Hinge.LEFT);
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            ironMoved |= isOpen(iron);
            toldAt = toldAt < 0 && !owner.told().isEmpty() ? tick : toldAt;
            if (toldAt < 0 || tick < toldAt + WATCH_FOR) {
                return null;
            }
            return judged(openings == 0 && !ironMoved && asked() == 0 && owner.told().size() == 1
                    && owner.told().getFirst().startsWith("Ranger cannot find a way to you. They wait at "),
                    "iron door moved: " + ironMoved);
        }
    }

    /**
     * A golden shovel, then a sign in the other hand: a click would start a claim, or put the sign up. A stick and a
     * wooden axe are tools of plugins too, but everyday items, and their click changes no block.
     */
    private static final class WaitsWhileAToolIsHeld extends DoorCheck {
        private int waitingSince = -1;
        private int putAwayAt = -1;
        private boolean signNow;
        private boolean askedOrMoved;

        @Override
        public String id() {
            return "follow_waits_at_a_door_while_its_owner_holds_a_tool";
        }

        @Override
        public String claim() {
            return "While its owner holds a golden shovel, and then a sign in the off hand, the demo companion stands"
                    + " at the shut door, asks nothing and says nothing; with a stick and a wooden axe in their hands"
                    + " instead it asks once, goes through and shuts the door";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        void script(Arena arena) {
            player.holds(new ItemStack(Material.GOLDEN_SHOVEL));
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (putAwayAt < 0) {
                askedOrMoved |= asked() > 0 || openings > 0;
                waitAndChangeHands(tick);
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(!askedOrMoved && wentThroughOnceAndQuietly() && plugin.allowed() == 1, Checks.fmt("waited"
                    + " at the door from tick %d, a stick and an axe instead at tick %d; asked or moved before: %b",
                    waitingSince, putAwayAt, askedOrMoved));
        }

        private void waitAndChangeHands(int tick) {
            if (!companion.steering().isWaitingAtADoor()) {
                waitingSince = -1;
                return;
            }
            waitingSince = waitingSince < 0 ? tick : waitingSince;
            if (tick < waitingSince + 2 * WATCH_FOR) {
                return;
            }
            if (signNow) {
                player.holds(new ItemStack(Material.STICK));
                player.holdsInOffHand(new ItemStack(Material.WOODEN_AXE));
                putAwayAt = tick;
            } else {
                player.holds(ItemStack.empty());
                player.holdsInOffHand(new ItemStack(Material.OAK_SIGN));
                signNow = true;
                waitingSince = tick;
            }
        }
    }

    /** As BlockLocker does for a door its player may use: the click is cancelled and the door opened. */
    private static final class DoorThePluginOpensItself extends DoorCheck {
        @Override
        public String id() {
            return "follow_goes_through_a_door_a_plugin_opened_itself";
        }

        @Override
        public String claim() {
            return "Where a plugin cancels its owner's right click and opens the door itself, the demo companion takes"
                    + " that for a yes: it goes through, and shuts the door behind it; the owner reads nothing";
        }

        @Override
        void script(Arena arena) {
            plugin.refuse();
            plugin.duringTheNextAsk(() -> move(door, true));
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && plugin.refusals() == 1, "through");
        }
    }

    /**
     * The player asked for is in another world, as an owner is who left while the companion was on their way; and then
     * back as a spectator, who may open no door for now.
     */
    private static final class OwnerAway extends DoorCheck {
        private World elsewhere;
        private Location here;
        private int waitingSince = -1;
        private int lookingOnFrom = -1;
        private int backAt = -1;
        private boolean askedOrMoved;

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_while_its_owner_is_away";
        }

        @Override
        public String claim() {
            return "While the player whose rights are asked is in another world, and then back as a spectator, the demo"
                    + " companion stands at the shut door, no question is raised and nothing is said; with the player"
                    + " back in survival it asks once, goes through and shuts it";
        }

        @Override
        void script(Arena arena) {
            elsewhere = Bukkit.getWorlds().stream().filter(world -> !world.equals(arena.world)).findFirst()
                    .orElseThrow();
        }

        @Override
        void moveOwner(Arena arena, int tick) {
            super.moveOwner(arena, tick);
            if (tick == OWNER_MOVES_AT) {
                here = owner.location();
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (backAt < 0) {
                askedOrMoved |= asked() > 0 || openings > 0;
                boolean waits = companion.steering().isWaitingAtADoor();
                waitingSince = !waits ? -1 : waitingSince < 0 ? tick : waitingSince;
                if (waits && tick >= waitingSince + 2 * WATCH_FOR) {
                    comeBack(tick);
                }
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(!askedOrMoved && wentThroughOnceAndQuietly() && plugin.allowed() == 1, Checks.fmt("waited"
                    + " from tick %d, the player a spectator here from tick %d, in survival from tick %d; asked or"
                    + " moved before that: %b", waitingSince, lookingOnFrom, backAt, askedOrMoved));
        }

        private void comeBack(int tick) {
            if (lookingOnFrom < 0) {
                lookingOnFrom = tick;
                player.plays(GameMode.SPECTATOR);
                player.moveTo(here);
                waitingSince = tick;
            } else {
                backAt = tick;
                player.plays(GameMode.SURVIVAL);
            }
        }
    }

    /**
     * The player asked for is dead where the companion stands at the shut door: the game ignores a dead player's
     * clicks, so nobody may be asked and the door stays shut; with the player alive again it asks once and goes
     * through. Tested in server run 170.
     */
    private static final class OwnerDead extends DoorCheck {
        private int waitingSince = -1;
        private int backAt = -1;
        private boolean askedOrMoved;

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_while_its_owner_is_dead";
        }

        @Override
        public String claim() {
            return "While the player whose rights are asked is dead, the demo companion stands at the shut door, no"
                    + " question is raised and nothing is said; with the player alive again it asks once, goes through"
                    + " and shuts it";
        }

        @Override
        void moveOwner(Arena arena, int tick) {
            super.moveOwner(arena, tick);
            if (tick == OWNER_MOVES_AT) {
                player.die();
            }
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (backAt < 0) {
                askedOrMoved |= asked() > 0 || openings > 0;
                boolean waits = companion.steering().isWaitingAtADoor();
                waitingSince = !waits ? -1 : waitingSince < 0 ? tick : waitingSince;
                if (waits && tick >= waitingSince + 2 * WATCH_FOR) {
                    backAt = tick;
                    player.revive();
                }
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(!askedOrMoved && wentThroughOnceAndQuietly() && plugin.allowed() == 1, Checks.fmt("waited"
                    + " from tick %d, the player dead until tick %d; asked or moved before that: %b", waitingSince,
                    backAt, askedOrMoved));
        }
    }

    /**
     * The owner is beyond what one search reaches when the door is refused. Well within the five minutes they come
     * near, call the companion, and go back the way the door bars.
     */
    private static final class AsksAgainAfterCome extends DoorCheck {
        /** More than the search's 32 blocks from the wall, and well within the 128 that a companion is kept moving. */
        private static final int FAR_DX = 45;
        private int toldAt = -1;
        private int calledAt = -1;
        private boolean came;

        @Override
        public String id() {
            return "follow_asks_again_at_a_refused_door_after_come";
        }

        @Override
        public String claim() {
            return "A door refused with its owner 45 blocks off: they read the door's line, not that it cannot keep up."
                    + " The door then allowed, and the companion brought by its owner's \"come\": as the owner goes"
                    + " back through the wall it asks about the door again, long before the five minutes are over,"
                    + " and follows them through";
        }

        @Override
        void moveOwner(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                ownerAt(arena.at(FAR_DX, 0, 90.0F));
            }
        }

        @Override
        void script(Arena arena) {
            plugin.refuse();
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (calledAt < 0) {
                toldAt = toldAt < 0 && !owner.told().isEmpty() ? tick : toldAt;
                if (toldAt >= 0 && tick >= toldAt + WATCH_FOR) { // A second line would have come by now.
                    calledAt = tick;
                    plugin.allow();
                    ownerAt(arena.at(OWNER_GOES_TO_DX, 0, 90.0F));
                    came = companion.comeToOwner();
                    ownerAt(arena.at(OWNER_START_DX, 0, Arena.FACING_PLUS_X));
                    arrivedAt = -1;
                }
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(came && plugin.refusals() == 1 && plugin.allowed() == 1 && openings == 1 && closings == 1
                    && bodyDx(arena) < 0 && owner.told().size() == 1
                    && owner.told().getFirst().startsWith("Ranger may not open a door on the way to you: "),
                    Checks.fmt("called at tick %d, came: %b", calledAt, came));
        }
    }

    private static final class OneLeafOfADoubleDoor extends DoorCheck {
        private Block other;
        private boolean otherMoved;

        @Override
        public String id() {
            return "follow_opens_one_leaf_of_a_double_door";
        }

        @Override
        public String claim() {
            return "Of two oak doors side by side the demo companion opens the one in its way and shuts it again; the"
                    + " other never moves";
        }

        @Override
        Block putDoor(Arena arena) {
            other = door(arena, Material.OAK_DOOR, 1, Door.Hinge.RIGHT);
            return super.putDoor(arena);
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            otherMoved |= isOpen(other);
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && plugin.allowed() == 1 && !otherMoved,
                    "the other leaf moved: " + otherMoved);
        }
    }

    /**
     * The owner's answer of 2026-12-26: "Yes, close it". They walk half a block a tick, open the door as they come to
     * it, go through and leave it open.
     */
    private static final class DoorTheOwnerLeftOpen extends DoorCheck {
        private static final double OPENS_FROM_DX = -1.5;

        @Override
        public String id() {
            return "door_its_owner_left_open_is_shut_behind_the_companion";
        }

        @Override
        public String claim() {
            return "Its owner opens the door with a click, goes through and leaves it open: the demo companion follows"
                    + " through it, asks nothing, and the door is shut behind it";
        }

        @Override
        void moveOwner(Arena arena, int tick) {
            double dx = OWNER_START_DX + (tick - OWNER_MOVES_AT) * 0.5;
            if (tick < OWNER_MOVES_AT || dx > OWNER_GOES_TO_DX) {
                return;
            }
            ownerAt(arena.at(dx, 0, Arena.FACING_PLUS_X));
            if (dx == OPENS_FROM_DX) {
                // As the server does it: the plugins hear the click while the door is shut, and then it opens.
                new PlayerInteractEvent(player.asPlayer(), Action.RIGHT_CLICK_BLOCK, null, door, BlockFace.WEST,
                        EquipmentSlot.HAND).callEvent();
                move(door, true);
            }
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (openings == 0) {
                arrivedAt = -1; // Beside their owner on the way to the door.
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && asked() == 1 && bodyDx(arena) > 0,
                    "through; one of the questions is the owner's own click");
        }
    }

    /** What the core's rule rests on is asked of the server here: which bodies reach into a shut door's space. */
    private static final class DoesNotCloseOnABody extends DoorCheck {
        private Pig animal;
        private int animalFrom = -1;
        private int animalGoneAt = -1;
        private int shutAt = -1;

        @Override
        public String id() {
            return "door_does_not_close_on_a_body";
        }

        @Override
        public String claim() {
            return "An animal stands in the doorway as the demo companion has gone through: the door stays open while"
                    + " it is there, and is shut within 14 ticks of its going, not before the tenth";
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (animalFrom < 0) {
                if (openings == 1 && bodyDx(arena) > 1.0) {
                    animalFrom = tick;
                    animal = arena.mob(Pig.class, 0, 0);
                    animal.setAI(false);
                }
                return null;
            }
            if (animalGoneAt < 0) {
                if (tick >= animalFrom + 2 * WATCH_FOR || closings > 0) {
                    animalGoneAt = tick;
                    animal.remove();
                }
                return null;
            }
            shutAt = shutAt < 0 && closings > 0 ? tick : shutAt;
            if (!isThroughAndTheDoorStaysShut(tick)) {
                return null;
            }
            int after = shutAt - animalGoneAt;
            return judged(wentThroughOnceAndQuietly() && isTheCoresWait(after), Checks.fmt("the animal stood there from"
                    + " tick %d to %d; shut %d ticks later", animalFrom, animalGoneAt, after));
        }
    }

    /** No order and no body holds a door: brought away from it, and with the plugin's stop. */
    private static final class ClosedWhenTheBodyGoes extends DoorCheck {
        private int broughtAt = -1;
        private int shutAt = -1;

        @Override
        public String id() {
            return "door_closed_when_the_body_goes";
        }

        @Override
        public String claim() {
            return "Brought to its owner as it has just opened the door, the demo companion leaves no open door behind:"
                    + " it is shut within 14 ticks, not before the tenth. Opened again on the way back, it is shut at"
                    + " once when the plugin's doors are stopped";
        }

        @Override
        Check.Outcome judge(Arena arena, int tick) {
            if (broughtAt < 0) {
                if (openings == 1 && companion.comeToOwner()) {
                    broughtAt = tick;
                }
                return null;
            }
            if (shutAt < 0) {
                if (closings == 1) {
                    shutAt = tick;
                    ownerAt(arena.at(OWNER_START_DX, 0, Arena.FACING_PLUS_X));
                }
                return null;
            }
            if (openings < 2) {
                return null;
            }
            super.doors.stop();
            return judged(isTheCoresWait(shutAt - broughtAt) && !isOpen(door) && !isOpen(door.getRelative(0, 1, 0))
                    && owner.told().isEmpty(), Checks.fmt("brought at tick %d, shut %d ticks later; opened again at"
                    + " tick %d, open after the stop: %b", broughtAt, shutAt - broughtAt, tick, isOpen(door)));
        }
    }
}
