package dev.hallonia.spike;

import dev.hallonia.spike.core.AskedDoor;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionLog;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The core's {@link Doors} over the server's levels, the twin of the Paper plugin's {@code WorldDoors}: before a door
 * is opened the other mods are asked for the companion's owner, and then it is looked at again ({@link AskedDoor});
 * closing asks nobody. A door in a chunk that is not loaded is none, and nothing is loaded to ask.
 *
 * <p>Nobody is asked, and the door stays shut, while the owner is offline, dead or in another level, is a spectator, or
 * holds in either hand a golden shovel or a sign, which a click would use.
 *
 * <p>What another mod's listener throws ends here, with one line in the log: as the owner is asked for, it is a no,
 * remembered as any other, so the line comes once for a door and not on every tick; as a door moves, the door is taken
 * for what the level says it is then, so one that was opened is shut again later.
 *
 * @param server the server whose levels these are
 * @param owner the companion's owner, looked up at each ask; empty while they are offline
 * @param log where a listener's throw is written
 * @platform.neoforge doors: DoorBlock#setOpen on the lower half, from which the upper half follows, with the door's own
 *     sound and game event; for a gate what FenceGateBlock#useWithoutItem does for a player: turned away from a body
 *     that it faces, set with the flags 10, its own openSound or closeSound, and BLOCK_OPEN or BLOCK_CLOSE, with no
 *     entity as its source. The space of a closed door is Level#getEntities in the boxes of its collision shape. Tested
 *     headless (GitHub run
 *     53077029701): doors and a gate open and shut, a gate opened away from the body, the game's events heard as
 *     opening and closing, one leaf of a double door, and a door kept open while an animal stands in it. The
 *     sounds and the flags 10 are not read by any check: Hypothesis.
 * @platform.neoforge listener-throws: NeoForge's bus passes a listener's throw on to who posted the event: in
 *     net.neoforged:bus 8.0.5, EventBus#post catches it, has it logged with its stack trace, and throws it again. A
 *     moving door posts PlayLevelSoundEvent.AtPosition (ServerLevel#playSeededSound) and VanillaGameEvent
 *     (ServerLevel#gameEvent), both after the block has changed. So each is caught here. The bus read in its source;
 *     the catching Tested headless with a stand-in listener that throws as the door opens and as it shuts
 *     (follow_shuts_a_door_though_a_listener_throws, GitHub run 53077029701): the door was shut behind the body.
 * @platform.paper listener-throws: The server logs what a listener threw and goes on with the next, so the plugin
 *     catches nothing at its doors. Hypothesis: the server's event manager was not read for this.
 * @platform.neoforge protected-places: for a door only: PlayerInteractEvent.RightClickBlock for the owner's
 *     ServerPlayer, the main hand on the top of the lower half, posted on NeoForge.EVENT_BUS; cancelled, or
 *     getUseBlock FALSE, is a no. The event has no place for "no item": it reads what the owner holds, which a mod that
 *     listens may act on (on Paper the event says no item, and only a plugin that reads the owner's inventory can).
 *     Tested headless with a stand-in listener (GitHub run 53077029701): a cancelled click and a
 *     getUseBlock FALSE each leave the door shut; with a real protection mod not run: Hypothesis.
 * @platform.neoforge spawn-protection: for a door only: ServerLevel#mayInteract, which the game asks before a player's
 *     click: MinecraftServer#isUnderSpawnProtection, and the world border, which Paper's side does not ask. Read in the
 *     26.3 source. The border is Tested headless (follow_leaves_a_door_shut_beyond_the_worlds_border, GitHub run
 *     53077029701: no mod was asked and the door stayed shut); the spawn's protection needs an operator on the list
 *     and is not run: Hypothesis.
 * @platform.neoforge game-mode-limits: for a door only: a spectator may use none (Entity#isSpectator); breaking and
 *     planting are not built.
 * @platform.neoforge held-tools: LivingEntity#getMainHandItem and #getOffhandItem, Items.GOLDEN_SHOVEL, ItemTags.SIGNS
 *     and ItemTags.HANGING_SIGNS: Paper's list, which names a plugin's tool; no mod's tool was looked for. Tested
 *     headless for a golden shovel and a
 *     sign in the off hand (follow_waits_at_a_door_while_its_owner_holds_a_tool, GitHub run 53077029701); hanging
 *     signs and a mod's tool are not run: Hypothesis.
 */
record LevelDoors(Supplier<MinecraftServer> server, Supplier<Optional<ServerPlayer>> owner, SessionLog log)
        implements Doors {
    /** For the server's one list of opened doors, which opens none itself: it has nobody to ask for. */
    static LevelDoors openingNone(Supplier<MinecraftServer> server, SessionLog log) {
        return new LevelDoors(server, Optional::empty, log);
    }

    /** As the core names the door whose lower half is here. */
    static Place placeOf(ServerLevel level, BlockPos lower) {
        return new Place(Levels.nameOf(level), new Cell(lower.getX(), lower.getY(), lower.getZ()));
    }

    @Override
    public boolean isClosedAndOpenable(Place place) {
        return at(place).filter(HandDoor::isShut).isPresent();
    }

    @Override
    public Optional<Place> doorAt(String world, Cell cell) {
        return levelOf(new Place(world, cell)).flatMap(level -> HandDoor.in(level, posOf(cell))
                .map(door -> placeOf(level, door.lower())));
    }

    @Override
    public Opening open(Place place, Cell cameFrom) {
        return levelOf(place).map(level -> new Asked(this, place, level, cameFrom).openAsItsOwner())
                .orElse(Opening.NOT_NOW);
    }

    private record Asked(LevelDoors doors, Place place, ServerLevel level, Cell cameFrom) implements AskedDoor {
        @Override
        public boolean canBeAskedNow() {
            return ownerHere().filter(player -> !player.isSpectator() && !holdsWhatAClickUses(player)).isPresent();
        }

        /** An owner who has gone by the end of the question was judged at the wrong place: no yes. */
        @Override
        public boolean mayUse() {
            BlockPos door = posOf(place.cell());
            return ownerHere().filter(player -> doors.noModObjectsToAClick(player, level, door)).isPresent()
                    && ownerHere().isPresent();
        }

        @Override
        public Now look() {
            return doors.at(place).map(door -> door.isShut() ? Now.SHUT : Now.OPEN).orElse(Now.GONE);
        }

        @Override
        public void swingOpen() {
            doors.at(place).ifPresent(door -> doors.swing(door, true, walkingFrom(cameFrom, place.cell())));
        }

        @Override
        public String data() {
            return level.getBlockState(posOf(place.cell())).toString();
        }

        /** A dead player stays in their level until they respawn, and may click nothing. */
        private Optional<ServerPlayer> ownerHere() {
            return doors.owner.get().filter(player -> player.level() == level && player.isAlive());
        }
    }

    private boolean noModObjectsToAClick(ServerPlayer player, ServerLevel level, BlockPos door) {
        if (!level.mayInteract(player, door)) {
            return false;
        }
        PlayerInteractEvent.RightClickBlock click = new PlayerInteractEvent.RightClickBlock(player,
                InteractionHand.MAIN_HAND, door,
                new BlockHitResult(Vec3.upFromBottomCenterOf(door, 1.0), Direction.UP, door, false));
        try {
            NeoForge.EVENT_BUS.post(click);
        } catch (RuntimeException threw) {
            log.trouble("SPIKE|demo|a listener threw as the owner was asked for at " + named(level, door)
                    + ", so the answer is no", threw);
            return false;
        }
        return !click.isCanceled() && !click.getUseBlock().isFalse();
    }

    private static boolean holdsWhatAClickUses(ServerPlayer player) {
        return isUsedByAClick(player.getMainHandItem()) || isUsedByAClick(player.getOffhandItem());
    }

    private static boolean isUsedByAClick(ItemStack item) {
        return item.is(Items.GOLDEN_SHOVEL) || item.is(ItemTags.SIGNS) || item.is(ItemTags.HANGING_SIGNS);
    }

    @Override
    public void close(Place place) {
        at(place).filter(door -> !door.isShut()).ifPresent(door -> swing(door, false, Direction.EAST));
    }

    @Override
    public Optional<String> dataAt(Place place) {
        return levelOf(place).map(level -> level.getBlockState(posOf(place.cell())).toString());
    }

    /** A spectator follows nobody through a door. */
    @Override
    public List<Position> playersNear(Place place) {
        return Levels.named(server.get(), place.world()).map(level -> level.players().stream()
                .filter(player -> !player.isSpectator()).map(LevelDoors::positionOf).toList()).orElse(List.of());
    }

    static Position positionOf(ServerPlayer player) {
        return new Position(Levels.nameOf(player.level()), player.getX(), player.getY(), player.getZ());
    }

    @Override
    public Space spaceWhenClosed(Place place) {
        HandDoor lower = at(place).orElse(null);
        if (lower == null) {
            return Space.UNKNOWN;
        }
        return isTaken(lower) || HandDoor.in(lower.level(), lower.lower().above())
                .filter(above -> above.lower().equals(lower.lower())).filter(LevelDoors::isTaken).isPresent()
                ? Space.TAKEN : Space.FREE;
    }

    /** Whether anything alive reaches into what this half of a door, or this gate, fills when it is shut. */
    private static boolean isTaken(HandDoor half) {
        return half.asIf(false).getCollisionShape(half.level(), half.half()).toAabbs().stream()
                .map(box -> box.move(half.half()))
                .anyMatch(box -> !half.level().getEntities((Entity) null, box,
                        body -> body instanceof LivingEntity && !body.isSpectator()).isEmpty());
    }

    /** Moves it; a listener that throws as it moves ends nothing else. */
    private void swing(HandDoor door, boolean open, Direction walking) {
        try {
            move(door, open, walking);
        } catch (RuntimeException threw) {
            log.trouble("SPIKE|demo|something threw as " + named(door.level(), door.lower()) + " was "
                    + (open ? "opened" : "shut"), threw);
        }
    }

    private static String named(ServerLevel level, BlockPos door) {
        return "the door at " + door.toShortString() + " in " + Levels.nameOf(level);
    }

    /** Set open or shut, never the other way round from what it is; {@code walking} turns an opening gate only. */
    private static void move(HandDoor door, boolean open, Direction walking) {
        ServerLevel level = door.level();
        BlockPos pos = door.lower();
        if (door.state().getBlock() instanceof DoorBlock block) {
            block.setOpen(null, level, door.state(), pos, open);
        } else if (door.state().getBlock() instanceof FenceGateBlock gate) {
            BlockState moved = door.asIf(open);
            if (open && moved.getValue(FenceGateBlock.FACING) == walking.getOpposite()) {
                moved = moved.setValue(FenceGateBlock.FACING, walking);
            }
            level.setBlock(pos, moved, 10);
            level.playSound(null, pos, open ? gate.openSound : gate.closeSound, SoundSource.BLOCKS, 1.0F,
                    level.getRandom().nextFloat() * 0.1F + 0.9F);
            level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        }
    }

    /** The way a body goes that comes from this cell beside the door. */
    private static Direction walkingFrom(Cell cameFrom, Cell door) {
        int dx = Integer.signum(door.x() - cameFrom.x());
        if (dx != 0) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return door.z() >= cameFrom.z() ? Direction.SOUTH : Direction.NORTH;
    }

    /** The door whose lower half is here. */
    private Optional<HandDoor> at(Place place) {
        BlockPos pos = posOf(place.cell());
        return levelOf(place).flatMap(level -> HandDoor.in(level, pos)).filter(door -> door.lower().equals(pos));
    }

    /** The place's level; empty if that, or the place's chunk in it, is not loaded. */
    private Optional<ServerLevel> levelOf(Place place) {
        Cell cell = place.cell();
        return Levels.named(server.get(), place.world())
                .filter(level -> FullChunks.isFull(level, cell.x() >> 4, cell.z() >> 4));
    }

    private static BlockPos posOf(Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }
}
