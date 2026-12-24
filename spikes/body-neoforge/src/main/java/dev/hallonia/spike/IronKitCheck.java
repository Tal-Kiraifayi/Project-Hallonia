package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A companion the session makes wears the iron kit, on every body: the first, the one made after its owner left and came
 * back, and the one made again after a body went with its chunk. The owner joins on a floor of the check's own 80 blocks
 * from the arena, its chunk held by the check's own forced chunk, and the first body is read at once. The owner leaves
 * and joins again: that body is read at once. The session is then ticked each tick until the level finds that body, the
 * chunk is let go, and the session is ticked until the body is gone with its chunk and the chunk is not full; the chunk
 * is forced again and the session ticked until it makes a body again, which is read. Each wait is bounded, and a bound
 * passed is "cannot stage". The six expected are written here as slot, item and count, never read from the kit, and
 * each is to be as the game makes it new: a stack with any value of its own (wear, a name, an enchantment) reads "not
 * as new". The body's attack damage is written as read in each stage, and not judged. On every way out, a timeout and a
 * throw included, each body made is taken out and the chunk is let go.
 */
final class IronKitCheck extends SessionCheck {
    private static final int OFF = 80;
    private static final int WAIT = 100;
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final List<Worn> EXPECTED = List.of(
            new Worn(EquipmentSlot.HEAD, "minecraft:iron_helmet", 1),
            new Worn(EquipmentSlot.CHEST, "minecraft:iron_chestplate", 1),
            new Worn(EquipmentSlot.LEGS, "minecraft:iron_leggings", 1),
            new Worn(EquipmentSlot.FEET, "minecraft:iron_boots", 1),
            new Worn(EquipmentSlot.MAINHAND, "minecraft:iron_sword", 1),
            new Worn(EquipmentSlot.OFFHAND, "minecraft:shield", 1));
    private final UUID id = idOf("iron kit");
    private CompanionSession<Owner, SessionCompanion<MannequinBody>> session;
    private CheckOwner owner;
    private ChunkPos floor;
    private boolean forced;
    private int phase;
    private int mark;
    private MannequinBody second;

    IronKitCheck(HeldBodies held) {
        super(held);
    }

    @Override
    public String id() {
        return "session_companion_wears_the_iron_kit";
    }

    @Override
    public String claim() {
        return "A companion the session makes wears the iron kit: helmet, chestplate, leggings and boots, a sword in the"
                + " main hand and a shield in the off hand.";
    }

    @Override
    public int timeoutTicks() {
        return 4 * WAIT + 5;
    }

    @Override
    Outcome step(Arena arena, int tick) {
        ServerLevel level = arena.level;
        BlockPos middle = arena.pos(0, 0, 0);
        int waited = tick - mark;
        switch (phase) {
            case 0 -> {
                floor = new ChunkPos(middle.getX() >> 4, (middle.getZ() + OFF) >> 4);
                level.setChunkForced(floor.x(), floor.z(), true);
                forced = true;
                return next(tick, 1);
            }
            case 1 -> {
                if (!level.areEntitiesActuallyLoadedAndTicking(floor)) {
                    return waitOr(level, waited, "the floor's chunk loaded and ticking: no");
                }
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos at = middle.offset(dx, 0, OFF + dz);
                        arena.blockWithoutUpdates(at, STONE);
                        for (int dy = 1; dy <= 3; dy++) {
                            arena.blockWithoutUpdates(at.above(dy), AIR);
                        }
                    }
                }
                session = session(level.getServer());
                owner = new CheckOwner(new Position(OVERWORLD, middle.getX() + 0.5, FEET, middle.getZ() + OFF + 0.5),
                        lines);
                session.joined(id, owner);
                MannequinBody first = bodyOf(session, id).orElse(null);
                if (first == null) {
                    answers.cannotStage("no body was made on the floor");
                    return finish(level);
                }
                judge("the first body", first);
                session.left(id);
                session.joined(id, owner);
                second = bodyOf(session, id).orElse(null);
                if (second == null || made.size() != 2) {
                    answers.cannotStage(fmt("the join after the leave: %d bodies made in all, the body %s", made.size(),
                            second == null ? "none" : "there"));
                    return finish(level);
                }
                judge("the body after the leave and the join", second);
                return next(tick, 2);
            }
            case 2 -> {
                session.tick();
                if (level.getEntity(second.mannequin().getUUID()) != second.mannequin()) {
                    return waitOr(level, waited, "the body found by its level: no");
                }
                level.setChunkForced(floor.x(), floor.z(), false);
                forced = false;
                return next(tick, 3);
            }
            case 3 -> {
                session.tick();
                boolean gone = bodyOf(session, id).isEmpty();
                boolean full = FullChunks.isFull(level, floor.x(), floor.z());
                if (!gone || full) {
                    return waitOr(level, waited, fmt("the body gone with its chunk %s, the chunk full %s",
                            yesNo(gone), yesNo(full)));
                }
                level.setChunkForced(floor.x(), floor.z(), true);
                forced = true;
                return next(tick, 4);
            }
            case 4 -> {
                session.tick();
                MannequinBody again = bodyOf(session, id).orElse(null);
                if (again == null) {
                    return waitOr(level, waited, "the body made again: no");
                }
                if (made.size() != 3) {
                    answers.cannotStage(fmt("%d bodies made in all, where 3 were to be", made.size()));
                    return finish(level);
                }
                judge("the body made again after one went with its chunk", again);
                session.stopping();
                return finish(level);
            }
            default -> throw new IllegalStateException("phase " + phase);
        }
    }

    /** Writes what the body wears, the six slots in order, against the six expected; and its attack damage, as read. */
    private void judge(String which, MannequinBody body) {
        String read = kitRead(body);
        String expected = kitExpected();
        answers.record(fmt("%s wears: %s (%s)", which, read, expected), read.equals(expected));
        boolean has = body.mannequin().getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE);
        String damage = has ? String.valueOf(body.mannequin().getAttributeValue(Attributes.ATTACK_DAMAGE))
                : "no such attribute";
        answers.note(fmt("attack damage of %s, as read: %s", which, damage));
    }

    /** What the body wears, the six slots in order, as read: for the checks that judge a new body's kit. */
    static String kitRead(MannequinBody body) {
        return String.join(", ", EXPECTED.stream().map(worn -> describe(worn.slot(), body)).toList());
    }

    /** What the six slots are to read, as written here. */
    static String kitExpected() {
        return String.join(", ", EXPECTED.stream().map(Worn::text).toList());
    }

    private static String describe(EquipmentSlot slot, MannequinBody body) {
        ItemStack stack = body.mannequin().getItemBySlot(slot);
        String worn = new Worn(slot, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount()).text();
        return stack.getComponentsPatch().isEmpty() ? worn : worn + " (not as new)";
    }

    private Outcome waitOr(ServerLevel level, int waited, String conditions) {
        if (waited < WAIT) {
            return null;
        }
        answers.cannotStage(fmt("phase %d after %d ticks: %s", phase, waited, conditions));
        return finish(level);
    }

    private Outcome next(int tick, int nextPhase) {
        mark = tick;
        phase = nextPhase;
        return null;
    }

    @Override
    void letGo(ServerLevel level) {
        super.letGo(level);
        if (forced) {
            forced = false;
            level.setChunkForced(floor.x(), floor.z(), false);
        }
    }

    /** A slot and what is in it: the item's id and how many. */
    private record Worn(EquipmentSlot slot, String item, int count) {
        String text() {
            return slot.getName() + " " + item + " x" + count;
        }
    }
}
