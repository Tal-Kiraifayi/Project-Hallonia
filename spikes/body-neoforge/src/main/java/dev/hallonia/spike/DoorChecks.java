package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import com.mojang.authlib.GameProfile;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Companions open wooden doors and fence gates on their way to their owner and close them again, on the mod: the names,
 * scenes and bounds of the Paper plugin's {@code DoorChecks} (docs/doors-and-gates-design.md; the owner's answers of
 * 2026-12-31), written out here. A stone wall two blocks tall crosses the arena, conjured by command, with a shut door
 * in it: the only way from the companion, in the west, to their owner, who is moved to the east side in one step. The
 * owner is asked for as a player who is on no list of the server's, and a stand-in for a protection mod hears each
 * question. Every check watches the door, and ends by what it sees and not at a tick set beforehand.
 *
 * <p>Paper's {@code follow_asks_again_at_a_refused_door_after_come} is not here: the mod has no {@code come}. The last
 * four are the mod's own: NeoForge's event has a second way to say no, the game is asked about its border, and the bus
 * passes on what a listener throws.
 *
 * @platform.neoforge stand-in-player: NeoForge's FakePlayer, made in a level and never added to it or to the player
 *     list, with its place, hands and game mode set; so the list's own answers (an owner who is offline) are not shown
 *     here (not run). It answered the door questions of every door check (GitHub run 53077029701).
 */
final class DoorChecks {
    private static final int OWNER_GOES_TO_DX = 6;
    /** How long what is not to change is watched, once it is as it should be. */
    private static final int WATCH_FOR = 30;

    private DoorChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new OpensADoor(held), new LeavesACancelledDoorShut(held), new OpensAGate(held),
                new LeavesMetalDoorsShut(held), new WaitsWhileAToolIsHeld(held), new DoorTheModOpensItself(held),
                new OwnerAway(held), new OneLeafOfADoubleDoor(held), new DoorTheOwnerLeftOpen(held),
                new DoesNotCloseOnABody(held), new ClosedWhenTheBodyGoes(held), new DoorWhoseUseIsDenied(held),
                new DoorBeyondTheBorder(held), new QuestionThatThrows(held), new ListenerThatThrows(held));
    }

    /** Ticks from the last that the door was wanted: the core's ten, and a few for the server to move a body. */
    private static boolean isTheCoresWait(int ticks) {
        return ticks >= OpenedDoors.UNWANTED_TICKS && ticks <= OpenedDoors.UNWANTED_TICKS + 4;
    }

    /** The wall with its door, the companion given their part in the doors, and what the door did, tick by tick. */
    private abstract static class DoorCheck extends FollowChecks.Following {
        private final List<Object> listeners = new ArrayList<>();
        private ServerLevel level;
        CompanionDoors doors;
        /** Whose rights are asked; the check's owner, as a player. */
        ServerPlayer player;
        RefusesOwner mod;
        BlockPos door;
        int openings;
        int closings;
        private boolean wasOpen;
        private int lastMovedAt;
        private int ticksWithHalvesApart;

        DoorCheck(HeldBodies held) {
            super(held);
        }

        /** The door in the wall, at dz 0; an oak door unless a check says otherwise. */
        BlockPos putDoor(Arena arena) {
            return door(arena, Blocks.OAK_DOOR, 0, DoorHingeSide.LEFT);
        }

        /** What this check stages, once the mod that hears the questions, which allows, is there. */
        void stage(Arena arena) {
        }

        /** Null while it goes on. */
        abstract Outcome judge(Arena arena, int tick);

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        final void build(Arena arena) {
            level = arena.level;
            for (int dz = -Arena.HALF_WIDTH; dz <= Arena.HALF_WIDTH; dz++) {
                arena.block(0, 1, dz, Blocks.STONE.defaultBlockState());
                arena.block(0, 2, dz, Blocks.STONE.defaultBlockState());
            }
            door = putDoor(arena);
            player = playerIn(level);
            player.setPos(arena.x(OWNER_START_DX), FEET, arena.z(0));
            doors = new CompanionDoors(level::getServer, owner -> Optional.ofNullable(player), lines::add);
            mod = new RefusesOwner(id, door);
            hears(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, doors::onClick);
            hears(EventPriority.NORMAL, PlayerInteractEvent.RightClickBlock.class, mod::onClick);
            stage(arena);
        }

        /** The owner as a player in this level, in survival. */
        final ServerPlayer playerIn(ServerLevel where) {
            ServerPlayer standIn = new FakePlayer(where, new GameProfile(id, "DoorCheckOwner"));
            standIn.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            return standIn;
        }

        /** Until the check ends, whether it passed, failed or threw. */
        final <E extends Event> void hears(EventPriority priority, Class<E> kind, Consumer<E> listener) {
            listeners.add(listener);
            NeoForge.EVENT_BUS.addListener(priority, kind, listener);
        }

        @Override
        void letGo(ServerLevel where) {
            listeners.forEach(NeoForge.EVENT_BUS::unregister);
            listeners.clear();
            super.letGo(where);
        }

        @Override
        final CompanionSession<Owner, SessionCompanion<MannequinBody>> session(MinecraftServer server) {
            return session(server, new LevelGround(server), doors);
        }

        /** Both halves of a shut door in the wall that is passed along x. */
        final BlockPos door(Arena arena, Block kind, int dz, DoorHingeSide hinge) {
            for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
                arena.blockWithoutUpdates(0, half == DoubleBlockHalf.LOWER ? 1 : 2, dz, kind.defaultBlockState()
                        .setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HINGE, hinge)
                        .setValue(DoorBlock.HALF, half));
            }
            return arena.pos(0, 1, dz);
        }

        /** A shut gate that faces the companion, with nothing over it. */
        final BlockPos gate(Arena arena) {
            arena.block(0, 2, 0, Blocks.AIR.defaultBlockState());
            return arena.blockWithoutUpdates(0, 1, 0, Blocks.OAK_FENCE_GATE.defaultBlockState()
                    .setValue(FenceGateBlock.FACING, Direction.WEST));
        }

        final void ownerAt(Arena arena, double dx) {
            moveOwner(arena, dx, 0, 0);
            player.setPos(arena.x(dx), FEET, arena.z(0));
        }

        /** Where the owner is on this tick: across the wall in one step, unless a check walks them there. */
        @Override
        void script(Arena arena, int tick) {
            if (tick == OWNER_MOVES_AT) {
                ownerAt(arena, OWNER_GOES_TO_DX);
            }
        }

        @Override
        final Outcome observe(Arena arena, int tick) {
            doors.tick();
            lookAtTheDoor(tick);
            noteArrival(tick, OWNER_MOVES_AT);
            return judge(arena, tick);
        }

        private void lookAtTheDoor(int tick) {
            boolean open = isOpen(door);
            if (open != wasOpen) {
                openings += open ? 1 : 0;
                closings += open ? 0 : 1;
                wasOpen = open;
                lastMovedAt = tick;
            }
            if (level.getBlockState(door).getBlock() instanceof DoorBlock && isOpen(door.above()) != open) {
                ticksWithHalvesApart++;
            }
        }

        final boolean isOpen(BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            return state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
        }

        /** As a hand moves it: the other half follows. */
        final void openByHand(BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            ((DoorBlock) state.getBlock()).setOpen(null, level, state, pos, true);
        }

        /** How far east of the wall the body is; in the west it is below 0. */
        final double bodyDx(Arena arena) {
            return body().getX() - arena.x(0);
        }

        final int asked() {
            return mod.allowed() + mod.refusals();
        }

        /** The log's lines of a listener that threw, and of a companion's tick that did. */
        final List<String> loggedThrows() {
            return lines.stream().filter(line -> line.contains(" threw")).toList();
        }

        /** With their owner, the door shut behind them, and so for a while. */
        final boolean isThroughAndTheDoorStaysShut(int tick) {
            return arrivedAt >= 0 && closings > 0 && !wasOpen && tick >= lastMovedAt + WATCH_FOR;
        }

        /** The door was opened once and shut once, both halves together, and the owner read nothing. */
        final boolean wentThroughOnceAndQuietly() {
            return openings == 1 && closings == 1 && ticksWithHalvesApart == 0 && told().isEmpty();
        }

        /** What the owner read but for the welcome, also that of a second join. */
        final List<String> told() {
            return owner.told().stream().filter(line -> !line.equals(WELCOME)).toList();
        }

        final Outcome judged(boolean asExpected, String detail) {
            answers.record(fmt("%s; %s", detail, seen()), asExpected && mod.strays().isEmpty());
            return finish(level);
        }

        private String seen() {
            return fmt("arrived at tick %d; the door opened %d and shut %d times, last at tick %d, its halves apart on"
                            + " %d ticks, now %s; questions: %d allowed, %d refused, wrong ones %s; owner told: %s;"
                            + " body at %s, its owner %.2f away; log: %s", arrivedAt, openings, closings, lastMovedAt,
                    ticksWithHalvesApart, level.getBlockState(door), mod.allowed(), mod.refusals(), mod.strays(),
                    told(), body().position(), gap(), lines);
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return judged(false, "timed out");
        }
    }

    /** The first check of the change: only its owner's name is asked, and they are allowed. */
    private static final class OpensADoor extends DoorCheck {
        OpensADoor(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_opens_a_door_its_owner_may_use";
        }

        @Override
        public String claim() {
            return "Its owner behind a wall with one shut oak door, the companion asks once in its owner's name,"
                    + " opens both halves, reaches its owner, and the door is shut behind it and stays so; the owner"
                    + " reads nothing";
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && mod.allowed() == 1 && mod.refusals() == 0, "through");
        }
    }

    /** One no at the only door. Three searches and more come after it, 40, 80 and 160 ticks apart at the longest. */
    private abstract static class StaysShutAfterOneNo extends DoorCheck {
        private static final int THREE_SEARCHES_LATER = 300;
        private int toldAt = -1;
        private String sentence;

        StaysShutAfterOneNo(HeldBodies held) {
            super(held);
        }

        /** Whether the questions the mods heard are those of this one no. */
        boolean isAskedOnce() {
            return mod.refusals() == 1 && mod.allowed() == 0;
        }

        /** Whether the log has of this no what it should; nothing threw, unless a check says otherwise. */
        boolean isLoggedRight() {
            return loggedThrows().isEmpty();
        }

        @Override
        public final int timeoutTicks() {
            return 600;
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (toldAt < 0) {
                if (!told().isEmpty()) {
                    toldAt = tick;
                    sentence = fmt("Ranger may not open a door on the way to you: this place is protected, or"
                            + " you may not build here. They wait at %d %d %d.", body().getBlockX(),
                            body().getBlockY(), body().getBlockZ());
                }
                return null;
            }
            if (tick < toldAt + THREE_SEARCHES_LATER) {
                return null;
            }
            int searches = steering().searches();
            return judged(told().equals(List.of(sentence)) && isAskedOnce() && isLoggedRight()
                    && openings == 0 && bodyDx(arena) < 0 && searches >= 3,
                    fmt("told at tick %d; %d searches; expected line: %s", toldAt, searches, sentence));
        }
    }

    /** The refused twin of the first. */
    private static final class LeavesACancelledDoorShut extends StaysShutAfterOneNo {
        LeavesACancelledDoorShut(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_a_cancelled_door_shut";
        }

        @Override
        public String claim() {
            return "Where a mod cancels its owner's right click on the only door, the companion asks once in"
                    + " 300 ticks and stands before it; the door never moves, and its owner reads one line: \"Ranger"
                    + " may not open a door on the way to you: this place is protected, or you may not build here."
                    + " They wait at\" and where it stands";
        }

        @Override
        void stage(Arena arena) {
            mod.refuse();
        }
    }

    /** As a mod does that lets the item in the hand be used, but not the block. */
    private static final class DoorWhoseUseIsDenied extends StaysShutAfterOneNo {
        DoorWhoseUseIsDenied(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_whose_use_a_mod_denies";
        }

        @Override
        public String claim() {
            return "Where a mod does not cancel its owner's right click on the only door but denies the use of the"
                    + " block, that is a no as well: one question in 300 ticks, the door never moves, and its owner"
                    + " reads the line of a refused door once";
        }

        @Override
        void stage(Arena arena) {
            mod.denyTheBlock();
        }
    }

    /**
     * The game's own no to a click, before any mod is asked. Its border is set round the world's middle only while this
     * check's companion and doors are ticked, and back before the next check's turn.
     */
    private static final class DoorBeyondTheBorder extends StaysShutAfterOneNo {
        private static final double SMALL = 1.0;
        private WorldBorder border;
        private double size;
        private boolean isSmall;

        DoorBeyondTheBorder(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_beyond_the_worlds_border";
        }

        @Override
        public String claim() {
            return "Where the only door is beyond the world's border, the game lets its owner use nothing: no mod is"
                    + " asked, the door never moves in 300 ticks, and its owner reads the line of a refused door once";
        }

        @Override
        void script(Arena arena, int tick) {
            super.script(arena, tick);
            border = arena.level.getWorldBorder();
            size = border.getSize();
            border.setSize(SMALL);
            isSmall = true;
            if (border.isWithinBounds(door)) {
                throw new IllegalStateException("the door is within the small border");
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            setBack();
            return super.judge(arena, tick);
        }

        @Override
        void letGo(ServerLevel where) {
            setBack();
            super.letGo(where);
        }

        private void setBack() {
            if (isSmall) {
                isSmall = false;
                border.setSize(size);
            }
        }

        @Override
        boolean isAskedOnce() {
            return asked() == 0;
        }
    }

    /** A listener that fails is no yes, and it ends neither the companion's tick nor the companion. */
    private static final class QuestionThatThrows extends StaysShutAfterOneNo {
        QuestionThatThrows(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_whose_question_throws";
        }

        @Override
        public String claim() {
            return "Where a mod's listener throws as its owner's right click on the only door is asked about, that is"
                    + " a no: one question in 300 ticks, one line in the log, the door never moves, its owner reads"
                    + " the line of a refused door once, and the companion keeps its body";
        }

        @Override
        void stage(Arena arena) {
            hears(EventPriority.LOW, PlayerInteractEvent.RightClickBlock.class, event -> {
                if (event.getEntity().getUUID().equals(id)) {
                    throw new IllegalStateException("staged: the question");
                }
            });
        }

        @Override
        boolean isAskedOnce() {
            return mod.allowed() == 1 && mod.refusals() == 0;
        }

        @Override
        boolean isLoggedRight() {
            return loggedThrows().equals(List.of("SPIKE|demo|a listener threw as the owner was asked for at the door"
                    + " at " + door.toShortString() + " in minecraft:overworld, so the answer is no:"
                    + " java.lang.IllegalStateException: staged: the question"));
        }
    }

    /** The bus passes on what a listener throws: at the opening to the companion, at the shutting to the game. */
    private static final class ListenerThatThrows extends DoorCheck {
        private int threw;

        ListenerThatThrows(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_shuts_a_door_though_a_listener_throws";
        }

        @Override
        public String claim() {
            return "Where a mod's listener throws as the door opens, and again as it shuts, the companion goes"
                    + " through all the same, the door is shut behind it and stays so, neither throw leaves the doors,"
                    + " and the log has one line for each";
        }

        @Override
        void stage(Arena arena) {
            hears(EventPriority.NORMAL, VanillaGameEvent.class, event -> {
                GameEvent what = event.getVanillaEvent().value();
                if (event.getLevel() == arena.level && BlockPos.containing(event.getEventPosition()).equals(door)
                        && (what == GameEvent.BLOCK_OPEN.value() || what == GameEvent.BLOCK_CLOSE.value())) {
                    threw++;
                    throw new IllegalStateException("staged: the door");
                }
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            String where = "SPIKE|demo|something threw as the door at " + door.toShortString()
                    + " in minecraft:overworld was ";
            String why = ": java.lang.IllegalStateException: staged: the door";
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && mod.allowed() == 1 && threw == 2
                    && loggedThrows().equals(List.of(where + "opened" + why, where + "shut" + why)),
                    "the listener threw " + threw + " times");
        }
    }

    /** Also what the game and other mods hear of it: one opening, one closing. */
    private static final class OpensAGate extends DoorCheck {
        private final List<String> heard = new ArrayList<>();
        private boolean openedAwayFromTheBody;

        OpensAGate(HeldBodies held) {
            super(held);
        }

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
        BlockPos putDoor(Arena arena) {
            return gate(arena);
        }

        @Override
        void stage(Arena arena) {
            hears(EventPriority.NORMAL, VanillaGameEvent.class, event -> {
                GameEvent what = event.getVanillaEvent().value();
                boolean opens = what == GameEvent.BLOCK_OPEN.value();
                if (event.getLevel() == arena.level && BlockPos.containing(event.getEventPosition()).equals(door)
                        && (opens || what == GameEvent.BLOCK_CLOSE.value())) {
                    heard.add(opens ? "opening" : "closing");
                }
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            BlockState gate = arena.level.getBlockState(door);
            openedAwayFromTheBody |= isOpen(door) && gate.getValue(FenceGateBlock.FACING) == Direction.EAST;
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && mod.allowed() == 1 && openedAwayFromTheBody
                    && heard.equals(List.of("opening", "closing")), fmt("opened away from the body: %s; the game heard"
                    + " %s", yesNo(openedAwayFromTheBody), heard));
        }
    }

    private static final class LeavesMetalDoorsShut extends DoorCheck {
        private BlockPos iron;
        private int toldAt = -1;
        private boolean ironMoved;

        LeavesMetalDoorsShut(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_copper_and_iron_doors_shut";
        }

        @Override
        public String claim() {
            return "With a copper door and an iron door in the wall and no other way, the companion opens neither,"
                    + " asks nothing, and says once that it cannot find a way";
        }

        @Override
        BlockPos putDoor(Arena arena) {
            iron = door(arena, Blocks.IRON_DOOR, 2, DoorHingeSide.LEFT);
            return door(arena, Blocks.COPPER_DOOR.weathering().unaffected(), 0, DoorHingeSide.LEFT);
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            ironMoved |= isOpen(iron);
            toldAt = toldAt < 0 && !told().isEmpty() ? tick : toldAt;
            if ((toldAt < 0 || tick < toldAt + WATCH_FOR) && openings == 0) {
                return null;
            }
            return judged(openings == 0 && !ironMoved && asked() == 0 && told().size() == 1
                    && told().getFirst().startsWith("Ranger cannot find a way to you. They wait at "),
                    "iron door moved: " + yesNo(ironMoved));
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

        WaitsWhileAToolIsHeld(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_waits_at_a_door_while_its_owner_holds_a_tool";
        }

        @Override
        public String claim() {
            return "While its owner holds a golden shovel, and then a sign in the off hand, the companion stands"
                    + " at the shut door, asks nothing and says nothing; with a stick and a wooden axe in their hands"
                    + " instead it asks once, goes through and shuts the door";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        void stage(Arena arena) {
            player.setItemInHand(InteractionHand.MAIN_HAND, Items.GOLDEN_SHOVEL.getDefaultInstance());
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (putAwayAt < 0) {
                askedOrMoved |= asked() > 0 || openings > 0;
                waitAndChangeHands(tick);
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(!askedOrMoved && wentThroughOnceAndQuietly() && mod.allowed() == 1, fmt("waited"
                    + " at the door from tick %d, a stick and an axe instead at tick %d; asked or moved before: %s",
                    waitingSince, putAwayAt, yesNo(askedOrMoved)));
        }

        private void waitAndChangeHands(int tick) {
            if (!steering().isWaitingAtADoor()) {
                waitingSince = -1;
                return;
            }
            waitingSince = waitingSince < 0 ? tick : waitingSince;
            if (tick < waitingSince + 2 * WATCH_FOR) {
                return;
            }
            if (signNow) {
                player.setItemInHand(InteractionHand.MAIN_HAND, Items.STICK.getDefaultInstance());
                player.setItemInHand(InteractionHand.OFF_HAND, Items.WOODEN_AXE.getDefaultInstance());
                putAwayAt = tick;
            } else {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, Items.OAK_SIGN.getDefaultInstance());
                signNow = true;
                waitingSince = tick;
            }
        }
    }

    /** As the plugin BlockLocker does for a door its player may use: the click is cancelled and the door opened. */
    private static final class DoorTheModOpensItself extends DoorCheck {
        DoorTheModOpensItself(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_goes_through_a_door_a_plugin_opened_itself";
        }

        @Override
        public String claim() {
            return "Where a mod cancels its owner's right click and opens the door itself, the companion takes"
                    + " that for a yes: it goes through, and shuts the door behind it; the owner reads nothing";
        }

        @Override
        void stage(Arena arena) {
            mod.refuse();
            mod.duringTheNextAsk(() -> openByHand(door));
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && mod.refusals() == 1, "through");
        }
    }

    /**
     * The player asked for is in another level, as an owner is who left while the companion was on their way; then back
     * as a spectator, who may open no door for now; and then dead, which Paper's check of this name does not stage.
     */
    private static final class OwnerAway extends DoorCheck {
        private ServerPlayer here;
        private int waitingSince = -1;
        private int lookingOnFrom = -1;
        private int deadFrom = -1;
        private int backAt = -1;
        private boolean askedOrMoved;

        OwnerAway(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_leaves_a_door_shut_while_its_owner_is_away";
        }

        @Override
        public String claim() {
            return "While the player whose rights are asked is in another level, then back as a spectator, and then"
                    + " dead, the companion stands at the shut door, no question is raised and nothing is said; with"
                    + " the player alive in survival it asks once, goes through and shuts it";
        }

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        void script(Arena arena, int tick) {
            super.script(arena, tick);
            if (tick == OWNER_MOVES_AT) {
                here = player;
                for (ServerLevel other : arena.level.getServer().getAllLevels()) {
                    if (other != arena.level) {
                        player = playerIn(other);
                        return;
                    }
                }
                throw new IllegalStateException("the server has no other level");
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (backAt < 0) {
                askedOrMoved |= asked() > 0 || openings > 0;
                boolean waits = steering().isWaitingAtADoor();
                waitingSince = !waits ? -1 : waitingSince < 0 ? tick : waitingSince;
                if (waits && tick >= waitingSince + 2 * WATCH_FOR) {
                    comeBack(tick);
                }
                return null;
            }
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(!askedOrMoved && wentThroughOnceAndQuietly() && mod.allowed() == 1, fmt("waited"
                    + " from tick %d, the player a spectator here from tick %d, dead from tick %d, alive from tick"
                    + " %d; asked or moved before that: %s", waitingSince, lookingOnFrom, deadFrom, backAt,
                    yesNo(askedOrMoved)));
        }

        private void comeBack(int tick) {
            if (lookingOnFrom < 0) {
                lookingOnFrom = tick;
                player = here;
                player.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
                waitingSince = tick;
            } else if (deadFrom < 0) {
                deadFrom = tick;
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                player.setHealth(0.0F);
                waitingSince = tick;
            } else {
                backAt = tick;
                player.setHealth(player.getMaxHealth());
            }
        }
    }

    private static final class OneLeafOfADoubleDoor extends DoorCheck {
        private BlockPos other;
        private boolean otherMoved;

        OneLeafOfADoubleDoor(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "follow_opens_one_leaf_of_a_double_door";
        }

        @Override
        public String claim() {
            return "Of two oak doors side by side the companion opens the one in its way and shuts it again; the"
                    + " other never moves";
        }

        @Override
        BlockPos putDoor(Arena arena) {
            other = door(arena, Blocks.OAK_DOOR, 1, DoorHingeSide.RIGHT);
            return super.putDoor(arena);
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            otherMoved |= isOpen(other);
            return !isThroughAndTheDoorStaysShut(tick) ? null
                    : judged(wentThroughOnceAndQuietly() && mod.allowed() == 1 && !otherMoved,
                    "the other leaf moved: " + yesNo(otherMoved));
        }
    }

    /**
     * The owner's answer of 2026-12-26: "Yes, close it". They walk half a block a tick, open the door as they come to
     * it, go through and leave it open.
     */
    private static final class DoorTheOwnerLeftOpen extends DoorCheck {
        private static final double OPENS_FROM_DX = -1.5;

        DoorTheOwnerLeftOpen(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "door_its_owner_left_open_is_shut_behind_the_companion";
        }

        @Override
        public String claim() {
            return "Its owner opens the door with a click, goes through and leaves it open: the companion follows"
                    + " through it, asks nothing, and the door is shut behind it";
        }

        @Override
        void script(Arena arena, int tick) {
            double dx = OWNER_START_DX + (tick - OWNER_MOVES_AT) * 0.5;
            if (tick < OWNER_MOVES_AT || dx > OWNER_GOES_TO_DX) {
                return;
            }
            ownerAt(arena, dx);
            if (dx == OPENS_FROM_DX) {
                // As the server does it: the mods hear the click while the door is shut, and then it opens.
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND,
                        door, new BlockHitResult(Vec3.atCenterOf(door), Direction.WEST, door, false)));
                openByHand(door);
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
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

        DoesNotCloseOnABody(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "door_does_not_close_on_a_body";
        }

        @Override
        public String claim() {
            return "An animal stands in the doorway as the companion has gone through: the door stays open while"
                    + " it is there, and is shut within 14 ticks of its going, not before the tenth";
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (animalFrom < 0) {
                if (openings == 1 && bodyDx(arena) > 1.0) {
                    animalFrom = tick;
                    animal = arena.mob(EntityTypes.PIG, 0, 0);
                    animal.setNoAi(true);
                }
                return null;
            }
            if (animalGoneAt < 0) {
                if (tick >= animalFrom + 2 * WATCH_FOR || closings > 0) {
                    animalGoneAt = tick;
                    animal.discard();
                }
                return null;
            }
            shutAt = shutAt < 0 && closings > 0 ? tick : shutAt;
            if (!isThroughAndTheDoorStaysShut(tick)) {
                return null;
            }
            int after = shutAt - animalGoneAt;
            return judged(wentThroughOnceAndQuietly() && isTheCoresWait(after), fmt("the animal stood there from"
                    + " tick %d to %d; shut %d ticks later", animalFrom, animalGoneAt, after));
        }
    }

    /**
     * No order and no body holds a door: gone from it, and with the server's stop. On Paper the body goes as its owner
     * brings it to them; the mod has no such command, so here its owner leaves and joins again, and the companion
     * stands where it stood, before the door.
     */
    private static final class ClosedWhenTheBodyGoes extends DoorCheck {
        private int leftAt = -1;
        private int shutAt = -1;

        ClosedWhenTheBodyGoes(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "door_closed_when_the_body_goes";
        }

        @Override
        public String claim() {
            return "Its owner leaving as it has just opened the door, the companion leaves no open door behind:"
                    + " it is shut within 14 ticks, not before the tenth. Opened again once its owner has joined"
                    + " again, it is shut at once when the mod's doors are stopped";
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (leftAt < 0) {
                if (openings == 1) {
                    leftAt = tick;
                    session.left(id);
                }
                return null;
            }
            if (shutAt < 0) {
                if (closings == 1) {
                    shutAt = tick;
                    bodies = 2;
                    session.joined(id, owner);
                }
                return null;
            }
            if (openings < 2) {
                return null;
            }
            doors.stop();
            boolean openAfter = isOpen(door) || isOpen(door.above());
            return judged(isTheCoresWait(shutAt - leftAt) && !openAfter && told().isEmpty(), fmt("left at tick"
                    + " %d, shut %d ticks later; opened again at tick %d, open after the stop: %s", leftAt,
                    shutAt - leftAt, tick, yesNo(openAfter)));
        }
    }
}
