package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.AskedDoor;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Gate;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * The core's {@link Doors} over the server's worlds. Before one is opened the companion's owner is asked for
 * ({@link ProtectedPlaces#mayUse}, on its lower half), as for every block a companion uses; closing asks nobody, as the
 * server asks nobody when a villager closes one. Then it looks again ({@link AskedDoor}): BlockLocker refuses the
 * click and opens the door itself. A door in a chunk that is not loaded is none, and nothing is loaded to ask.
 *
 * <p>Nobody is asked, and the door stays shut, while the owner is offline or in another world, is a spectator,
 * is dead ({@link ProtectedPlaces#ignoresClicks}) or holds something that a click would use
 * ({@link ProtectedPlaces#holdsWhatAClickUses}).
 *
 * @platform.paper doors: Block#setBlockData with physics on the lower half, from which the upper half follows, as in
 *     the game's DoorBlock#setOpen; a gate that faces the body is turned away from it, as FenceGateBlock#useWithoutItem
 *     does for a player. The API plays nothing for it, so World#playSound with the key of the wood's own sound, volume
 *     1, pitch 0.9 to 1, and World#sendGameEvent with BLOCK_OPEN or BLOCK_CLOSE, with no entity as its source. The
 *     space of a closed door is World#getNearbyEntities in the boxes of BlockData#getCollisionShape. Tested headless
 *     (GitHub run 53057686986, 5 of 5): an oak door's two halves opened and shut together, one leaf of a double door,
 *     a gate opened away from the body with one opening and one closing heard as game events, and a door kept open
 *     while an animal stood in it. The sounds are read by no check: Hypothesis.
 * @platform.neoforge doors: DoorBlock#setOpen and a gate's own state, with the owner's ServerPlayer asked first, in
 *     the mod's LevelDoors. Tested headless on the mod (GitHub run 53077029701).
 */
final class WorldDoors implements Doors {
    private final Supplier<Optional<ProtectedPlaces>> owner;

    /** For one companion: {@code owner} answers with what their owner may do. */
    WorldDoors(Supplier<ProtectedPlaces> owner) {
        this.owner = () -> Optional.of(owner.get());
    }

    private WorldDoors() {
        this.owner = Optional::empty;
    }

    /** For the server's one list of opened doors, which opens none itself: it has nobody to ask for. */
    static WorldDoors openingNone() {
        return new WorldDoors();
    }

    @Override
    public boolean isClosedAndOpenable(Place place) {
        return at(place).filter(HandDoor::isShut).isPresent();
    }

    @Override
    public Optional<Place> doorAt(String world, Cell cell) {
        return blockAt(new Place(world, cell)).flatMap(HandDoor::in).map(door -> placeOf(door.lower()));
    }

    static Place placeOf(Block lower) {
        return new Place(lower.getWorld().getName(), new Cell(lower.getX(), lower.getY(), lower.getZ()));
    }

    @Override
    public Opening open(Place place, Cell cameFrom) {
        Block door = blockAt(place).orElse(null);
        ProtectedPlaces places = owner.get().orElse(null);
        return door == null || places == null ? Opening.NOT_NOW
                : new Asked(place, door, places, cameFrom).openAsItsOwner();
    }

    private record Asked(Place place, Block door, ProtectedPlaces places, Cell cameFrom) implements AskedDoor {
        /** A spectator and a dead owner may open nothing for now, which says nothing of this door. */
        @Override
        public boolean canBeAskedNow() {
            return places.canBeAskedAbout(door) && places.mayGoOnUsing(door)
                    && !places.ignoresClicks() && !places.holdsWhatAClickUses();
        }

        @Override
        public boolean mayUse() {
            return places.mayUse(door);
        }

        @Override
        public Now look() {
            return at(place).map(now -> now.isShut() ? Now.SHUT : Now.OPEN).orElse(Now.GONE);
        }

        @Override
        public void swingOpen() {
            at(place).ifPresent(shut -> swing(shut, true, walkingFrom(cameFrom, place.cell())));
        }

        @Override
        public String data() {
            return door.getBlockData().getAsString();
        }
    }

    @Override
    public void close(Place place) {
        at(place).filter(door -> !door.isShut()).ifPresent(door -> swing(door, false, BlockFace.SELF));
    }

    @Override
    public Optional<String> dataAt(Place place) {
        return blockAt(place).map(block -> block.getBlockData().getAsString());
    }

    /** A spectator follows nobody through a door. */
    @Override
    public List<Position> playersNear(Place place) {
        World world = Bukkit.getWorld(place.world());
        return world == null ? List.of() : world.getPlayers().stream().filter(WorldDoors::isInTheWorld)
                .map(player -> Locations.position(player.getLocation())).toList();
    }

    @Override
    public Space spaceWhenClosed(Place place) {
        HandDoor lower = at(place).orElse(null);
        if (lower == null) {
            return Space.UNKNOWN;
        }
        return isTaken(lower) || HandDoor.in(lower.lower().getRelative(0, 1, 0))
                .filter(above -> above.lower().equals(lower.lower())).filter(WorldDoors::isTaken).isPresent()
                ? Space.TAKEN : Space.FREE;
    }

    /** Whether anything alive reaches into what this half of a door, or this gate, fills when it is shut. */
    private static boolean isTaken(HandDoor half) {
        Block block = half.half();
        return half.asIf(false).getCollisionShape(block.getLocation()).getBoundingBoxes().stream()
                .map(box -> box.clone().shift(block.getX(), block.getY(), block.getZ()))
                .anyMatch(box -> !block.getWorld().getNearbyEntities(box, body -> body instanceof LivingEntity
                        && (!(body instanceof Player player) || isInTheWorld(player))).isEmpty());
    }

    private static boolean isInTheWorld(Player player) {
        return player.getGameMode() != GameMode.SPECTATOR;
    }

    /** Set open or shut, never the other way round from what it is; heard and told to the game as a player's. */
    private static void swing(HandDoor door, boolean open, BlockFace walking) {
        BlockData moved = door.asIf(open);
        if (open && moved instanceof Gate gate && gate.getFacing() == walking.getOppositeFace()) {
            gate.setFacing(walking);
        }
        Block block = door.lower();
        block.setBlockData(moved, true);
        World world = block.getWorld();
        world.playSound(block.getLocation().toCenterLocation(), soundOf(block, open), SoundCategory.BLOCKS, 1.0F,
                0.9F + (float) Math.random() * 0.1F);
        world.sendGameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE,
                new Vector(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5));
    }

    /** The key of the sound the game plays for this door: bamboo, cherry and the Nether's woods have their own. */
    private static String soundOf(Block door, boolean open) {
        String kind = door.getType().name();
        boolean gate = door.getBlockData() instanceof Gate;
        String wood = kind.startsWith("BAMBOO_") ? "bamboo_wood_" : kind.startsWith("CHERRY_") ? "cherry_wood_"
                : kind.startsWith("CRIMSON_") || kind.startsWith("WARPED_") ? "nether_wood_" : gate ? "" : "wooden_";
        return "minecraft:block." + wood + (gate ? "fence_gate" : "door") + (open ? ".open" : ".close");
    }

    /** The way a body goes that comes from this cell beside the door. */
    private static BlockFace walkingFrom(Cell cameFrom, Cell door) {
        int dx = Integer.signum(door.x() - cameFrom.x());
        if (dx != 0) {
            return dx > 0 ? BlockFace.EAST : BlockFace.WEST;
        }
        return door.z() >= cameFrom.z() ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    /** The door whose lower half is here. */
    private static Optional<HandDoor> at(Place place) {
        return blockAt(place).flatMap(block -> HandDoor.in(block).filter(door -> door.lower().equals(block)));
    }

    /** Empty in a world, or a chunk, that is not loaded. */
    private static Optional<Block> blockAt(Place place) {
        World world = Bukkit.getWorld(place.world());
        Cell cell = place.cell();
        return world == null || !world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4) ? Optional.empty()
                : Optional.of(world.getBlockAt(cell.x(), cell.y(), cell.z()));
    }
}
