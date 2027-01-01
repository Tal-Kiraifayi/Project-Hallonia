package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import com.mojang.authlib.GameProfile;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * A companion that is killed comes back, through the mod's session: where, when, what its owner is told, and that
 * there are never two bodies of it, whatever its owner does meanwhile. The first four have the names, scenes and
 * bounds of the Paper plugin's checks; the others are the mod's own. Every line is written out here. After the kill
 * each check goes on by what it sees, and not at a tick set beforehand.
 *
 * <p>Not staged: a respawn anchor, which the game lets nobody set in the overworld, where the arenas are, and a real
 * player's own death and respawn screen; both have played cases.
 *
 * @platform.neoforge stand-in-player: NeoForge's FakePlayer, as in DoorChecks, with ServerPlayer#setRespawnPosition
 *     holds the respawn point in the two checks that read a real bed. Tested: both passed (GitHub run 53079240361).
 */
final class ReturnChecks {
    private static final String ONCE_SAFE = " in 5 seconds, once no monster is within 10 blocks there.";
    private static final String KILLED_AT_BED = "Ranger was killed. They come back at your bed" + ONCE_SAFE;
    private static final String BACK_AT_BED = "Ranger is resurrected now at your bed.";
    private static final String BACK_AT_SIDE = "Ranger is resurrected now at your side.";
    private static final String MONSTERS = "Ranger cannot resurrect until monsters are gone";
    /** Ticks from the kill by which it is to be back where nothing holds it: 5 seconds, and one try a second. */
    private static final int BACK_WITHIN = 130;
    private static final int A_SECOND = 20;
    /** How long its owner waits, once told that it was killed, before they do something. */
    private static final int MEANWHILE = 5;

    private ReturnChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new AtTheBed(held), new NotWhileAMonsterIsNear(held), new BesideAnOwnerFarFromHome(held),
                new TellsItsOwnerOnce(held), new RespawnPointRead(held), new AtTheWorldsSpawn(held),
                new OwnerLeavesAndJoinsAgain(held), new OwnerGoesToTheEnd(held), new SessionStops(held));
    }

    /** Both halves of a red bed, its head here and its foot one block to +Z; beds have no neighbour to react to. */
    private static void putBed(KeptPlaceChecks.SetBlocks blocks, Arena arena, BlockPos head) {
        BlockState bed = Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        blocks.set(arena, head, bed.setValue(BedBlock.PART, BedPart.HEAD));
        blocks.set(arena, head.south(), bed.setValue(BedBlock.PART, BedPart.FOOT));
    }

    /** A player on no list, in this level, whose respawn point the checks set. */
    private static ServerPlayer playerIn(ServerLevel level, UUID id) {
        return new FakePlayer(level, new GameProfile(id, "ReturnCheckOwner"));
    }

    private static ServerPlayer.RespawnConfig pointAt(ResourceKey<Level> dimension, BlockPos pos, float yaw,
            boolean forced) {
        return new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(dimension, pos, yaw, 0.0F), forced);
    }

    private static double across(Position a, Position b) {
        return HorizontalDistance.between(a.x(), a.z(), b.x(), b.z());
    }

    /** One owner and their companion, which is killed: the bodies are counted after each of the session's ticks. */
    private abstract static class Returning extends SessionCheck {
        static final int OWNER_DX = -7;
        private static final int KILLED_AT = 5;
        final UUID id = idOf(id());
        final KeptPlaceChecks.SetBlocks blocks = new KeptPlaceChecks.SetBlocks();
        CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        CheckOwner owner;
        MannequinBody killed;
        int killedAt = -1;
        /** The tick a second body was first seen made. */
        int backAt = -1;
        private int mostAtOnce;

        Returning(HeldBodies held) {
            super(held);
        }

        /** The scene and the owner who joins in it. */
        abstract CheckOwner joins(Arena arena);

        /** What is seen after the session's tick, from the second tick on: an outcome, or null to go on. */
        abstract Outcome observe(Arena arena, int tick);

        /** What happens before the session's tick: it is killed, unless a check says more. */
        void script(Arena arena, int tick) {
            if (tick == KILLED_AT) {
                kill(arena, tick);
            }
        }

        void tickSession(Arena arena) {
            session.tick();
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 2 * BACK_WITHIN;
        }

        @Override
        final Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                session = session(arena.level.getServer());
                owner = joins(arena);
                session.joined(id, owner);
                if (made.size() != 1) {
                    answers.cannotStage(fmt("%d bodies made by the join, lines %s", made.size(), lines));
                }
                return answers.staged() ? null : finish(arena.level);
            }
            script(arena, tick);
            tickSession(arena);
            mostAtOnce = Math.max(mostAtOnce, bodiesInTheWorld());
            if (backAt < 0 && made.size() > 1) {
                backAt = tick;
            }
            return answers.staged() ? observe(arena, tick) : finish(arena.level);
        }

        final void kill(Arena arena, int tick) {
            killed = made.getLast();
            killed.mannequin().kill(arena.level);
            killedAt = tick;
            if (!killed.isDead()) {
                answers.cannotStage("the body is not dead after the game's kill");
            }
        }

        final int bodiesInTheWorld() {
            return (int) made.stream().filter(MannequinBody::isInTheWorld).count();
        }

        /** Their bed at these offsets, as a stand-in: no block is there, and nothing is loaded to answer. */
        static Optional<Home> bedAt(Arena arena, double dx, double dz) {
            Position at = new Position(OVERWORLD, arena.x(dx), FEET, arena.z(dz));
            return Optional.of(new Home(Optional.of(new Standing(at, new Facing(0.0F, 0.0F))), "your bed"));
        }

        final Position bodyAt() {
            return made.getLast().standing().at();
        }

        final boolean wasTold(String line) {
            return owner.told().contains(line);
        }

        /** What this owner heard after the welcome, to be these lines and no other. */
        final void recordTold(List<String> expected) {
            List<String> told = owner.told();
            List<String> since = told.subList(Math.min(1, told.size()), told.size());
            answers.record(fmt("owner told: %s (%s)", since, expected), since.equals(expected));
        }

        /** So many bodies made, never two in the world after a tick, and nothing left of the one killed. */
        final void recordBodies(int expected) {
            answers.record(fmt("bodies made: %d (%d)", made.size(), expected), made.size() == expected);
            answers.record(fmt("most in the world at once: %d (1)", mostAtOnce), mostAtOnce == 1);
            boolean there = killed.isInTheWorld();
            answers.record(fmt("the killed body in the world %s, its id held %s (no, no)", yesNo(there),
                    yesNo(isHeld(killed))), !there && !isHeld(killed));
        }

        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                blocks.restore();
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.record(fmt("timed out; killed at tick %d, back at tick %d, bodies made %d, owner told %s", killedAt,
                    backAt, made.size(), owner == null ? "nothing" : owner.told()), false);
            return finish(arena.level);
        }
    }

    /**
     * A real bed in the arena, 20 blocks from the owner, asked of a player who slept there. Seen too: the new body
     * wears the kit, and the killed one has dropped nothing, so that nothing is there twice.
     */
    private static final class AtTheBed extends Returning {
        private static final int WALKS_WITHIN = 300;
        private static final double STOP = 3.0;
        private static final Map<EquipmentSlot, Item> KIT = Map.of(
                EquipmentSlot.HEAD, Items.IRON_HELMET,
                EquipmentSlot.CHEST, Items.IRON_CHESTPLATE,
                EquipmentSlot.LEGS, Items.IRON_LEGGINGS,
                EquipmentSlot.FEET, Items.IRON_BOOTS,
                EquipmentSlot.MAINHAND, Items.IRON_SWORD,
                EquipmentSlot.OFFHAND, Items.SHIELD);
        private BlockPos head;
        private double fromBed;
        private Vec3 last;
        private double mostInOneTick;

        AtTheBed(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "demo_return_at_respawn_point";
        }

        @Override
        public String claim() {
            return "Killed beside its owner, the companion comes back at their bed 20 blocks away, not beside them, its"
                    + " owner told so, in one new body with full health and the kit on, and walks to them on foot";
        }

        @Override
        public int timeoutTicks() {
            return super.timeoutTicks() + WALKS_WITHIN;
        }

        @Override
        CheckOwner joins(Arena arena) {
            head = arena.pos(-12, 1, 2);
            putBed(blocks, arena, head);
            ServerPlayer player = playerIn(arena.level, id);
            player.setRespawnPosition(pointAt(Level.OVERWORLD, head, 0.0F, false), false);
            CheckOwner sleeper = ownerAt(arena, 8, 0);
            sleeper.respawnsAt(() -> PlayerOwner.respawnPointOf(player));
            return sleeper;
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (backAt < 0) {
                return null;
            }
            Vec3 at = made.getLast().mannequin().position();
            if (tick == backAt) {
                fromBed = HorizontalDistance.between(at.x(), at.z(), head.getX() + 0.5, head.getZ() + 0.5);
                last = at;
                recordTheNewBody(arena);
            }
            mostInOneTick = Math.max(mostInOneTick, at.distanceTo(last));
            last = at;
            if (HorizontalDistance.between(at.x(), at.z(), arena.x(8), arena.z(0)) > STOP) {
                return null;
            }
            answers.record(fmt("killed at tick %d, back at tick %d, %.2f blocks from the bed's head (1.5 at most)",
                    killedAt, backAt, fromBed), fromBed <= 1.5);
            answers.record(fmt("walked to its owner in %d ticks (%d at most), most moved in a tick %.3f (1.0 at most)",
                    tick - backAt, WALKS_WITHIN, mostInOneTick), tick > backAt && tick - backAt <= WALKS_WITHIN
                    && mostInOneTick <= 1.0);
            recordTold(List.of(KILLED_AT_BED, BACK_AT_BED));
            recordBodies(2);
            return finish(arena.level);
        }

        private void recordTheNewBody(Arena arena) {
            MannequinBody body = made.getLast();
            List<EquipmentSlot> without = KIT.keySet().stream()
                    .filter(slot -> !body.mannequin().getItemBySlot(slot).is(KIT.get(slot))).sorted().toList();
            int lying = arena.level.getEntitiesOfClass(ItemEntity.class,
                    AABB.ofSize(new Vec3(arena.x(0), FEET + 2, arena.z(0)), 32, 8, 14)).size();
            answers.record(fmt("health %.1f (20.0), slots without their piece of the kit: %s ([]), items lying in the"
                    + " arena: %d (0)", body.health(), without, lying), body.health() == 20.0 && without.isEmpty()
                    && lying == 0);
        }
    }

    /**
     * A zombie that only stands 8 blocks from the bed, near the end of the 10 that hold a return; once it is gone its
     * owner is dead, which holds nothing.
     */
    private static final class NotWhileAMonsterIsNear extends Returning {
        private static final int BED_DX = OWNER_DX + 2;
        private static final int MONSTER_DX = BED_DX + 8;
        /** Two more tries after the one that found the monster. */
        private static final int WATCHED = 2 * A_SECOND + 5;
        private Zombie monster;
        private int heldSince = -1;
        private int goneAt = -1;

        NotWhileAMonsterIsNear(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "demo_safe_return";
        }

        @Override
        public String claim() {
            return "After dying, the companion does not come back while a monster is within 10 blocks of its owner's"
                    + " bed, its owner told so once, and appears at the bed within a second once none is, though its"
                    + " owner is dead then";
        }

        @Override
        CheckOwner joins(Arena arena) {
            monster = arena.mob(EntityTypes.ZOMBIE, MONSTER_DX, 0);
            monster.setNoAi(true);
            CheckOwner sleeper = ownerAt(arena, OWNER_DX, 0);
            sleeper.respawnsAt(() -> bedAt(arena, BED_DX, 0));
            return sleeper;
        }

        @Override
        void script(Arena arena, int tick) {
            super.script(arena, tick);
            if (heldSince >= 0 && goneAt < 0 && tick >= heldSince + WATCHED) {
                if (!monster.isAlive()) {
                    answers.cannotStage("the monster was gone before the check took it out");
                }
                monster.discard();
                owner.die();
                goneAt = tick;
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (heldSince < 0 && wasTold(MONSTERS)) {
                heldSince = tick;
            }
            if (backAt < 0) {
                return null;
            }
            double fromBed = across(bodyAt(), new Position(OVERWORLD, arena.x(BED_DX), FEET, arena.z(0)));
            answers.record(fmt("killed at tick %d, held since tick %d, the monster gone and its owner dead at tick %d,"
                    + " back at tick %d (after it, within %d ticks)", killedAt, heldSince, goneAt, backAt, A_SECOND),
                    goneAt >= 0 && backAt - goneAt <= A_SECOND);
            answers.record(fmt("%.2f blocks from its owner's bed (under 0.01)", fromBed), fromBed < 0.01);
            long delayed = lines.stream().filter(line -> line.startsWith(LINE + "return delayed")).count();
            answers.record(fmt("the delay logged %d times (1)", delayed), delayed == 1);
            recordTold(List.of(KILLED_AT_BED, MONSTERS, BACK_AT_BED));
            recordBodies(2);
            return finish(arena.level);
        }
    }

    /** The bed 400 blocks off, in a chunk that nothing has loaded: it is measured, and nothing is loaded there. */
    private static final class BesideAnOwnerFarFromHome extends Returning {
        private static final int OFF = 400;
        private static final double BESIDE = 5.0;

        BesideAnOwnerFarFromHome(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "demo_return_beside_an_owner_far_from_home";
        }

        @Override
        public String claim() {
            return "Killed with its owner 400 blocks from their bed, the companion comes back beside its owner, who is"
                    + " told so; the bed is looked up once for the line told and once in the try, and its chunk is not"
                    + " loaded to stand there";
        }

        @Override
        CheckOwner joins(Arena arena) {
            CheckOwner sleeper = ownerAt(arena, OWNER_DX, 0);
            sleeper.respawnsAt(() -> bedAt(arena, 0, OFF));
            return sleeper;
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (backAt < 0) {
                return null;
            }
            double fromOwner = across(bodyAt(), owner.position());
            BlockPos bed = arena.pos(0, 1, OFF);
            boolean full = FullChunks.isFull(arena.level, bed.getX() >> 4, bed.getZ() >> 4);
            answers.record(fmt("killed at tick %d, back at tick %d, %.1f blocks from its owner (under %.0f)", killedAt,
                    backAt, fromOwner, BESIDE), fromOwner < BESIDE);
            answers.record(fmt("the respawn point read %d times (2), the bed's chunk loaded: %s (no)",
                    owner.respawnPointReads(), yesNo(full)), owner.respawnPointReads() == 2 && !full);
            recordTold(List.of("Ranger was killed. They come back at your side" + ONCE_SAFE, BACK_AT_SIDE));
            recordBodies(2);
            return finish(arena.level);
        }
    }

    /** Watched for two seconds after the return: a line told in each tick or each try is heard by then. */
    private static final class TellsItsOwnerOnce extends Returning {
        TellsItsOwnerOnce(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "demo_return_tells_its_owner_once";
        }

        @Override
        public String claim() {
            return "Back at its owner's bed after dying, the companion's owner is told once that it was killed and once"
                    + " that it is resurrected now at their bed, and nothing more";
        }

        @Override
        CheckOwner joins(Arena arena) {
            CheckOwner sleeper = ownerAt(arena, OWNER_DX, 0);
            sleeper.respawnsAt(() -> bedAt(arena, OWNER_DX + 2, 0));
            return sleeper;
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (backAt < 0 || tick < backAt + 2 * A_SECOND) {
                return null;
            }
            answers.note(fmt("killed at tick %d, back at tick %d", killedAt, backAt));
            recordTold(List.of(KILLED_AT_BED, BACK_AT_BED));
            recordBodies(2);
            return finish(arena.level);
        }
    }

    /** What the adapter reads of a player's respawn point, one case after another in one tick. */
    private static final class RespawnPointRead extends SessionCheck {
        private final KeptPlaceChecks.SetBlocks blocks = new KeptPlaceChecks.SetBlocks();

        RespawnPointRead(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "respawn_point_read_as_the_game_has_it";
        }

        @Override
        public String claim() {
            return "A player's respawn point is read as the game would use it: none set, none; a bed, beside it and"
                    + " called their bed; the bed gone, none; a forced point, in its block and called their respawn"
                    + " point; one in a level that is not loaded, none";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerPlayer player = playerIn(arena.level, idOf(id()));
            none("none set", player);
            BlockPos head = arena.pos(0, 1, 0);
            putBed(blocks, arena, head);
            player.setRespawnPosition(pointAt(Level.OVERWORLD, head, 0.0F, false), false);
            read("a bed", player, "your bed", head, 1.5);
            blocks.restore();
            none("the bed gone", player);
            player.setRespawnPosition(pointAt(Level.OVERWORLD, head, 90.0F, true), false);
            read("a forced point", player, "your respawn point", head, 0.01);
            ResourceKey<Level> nowhere = ResourceKey.create(Registries.DIMENSION,
                    Identifier.parse("hallonia_spike:not_loaded"));
            player.setRespawnPosition(pointAt(nowhere, head, 0.0F, true), false);
            none("in a level that is not loaded", player);
            return finish(arena.level);
        }

        private void none(String scene, ServerPlayer player) {
            Optional<Home> point = PlayerOwner.respawnPointOf(player);
            answers.record(fmt("%s: %s (none)", scene, point.map(Home::called).orElse("none")), point.isEmpty());
        }

        private void read(String scene, ServerPlayer player, String called, BlockPos block, double within) {
            Optional<Home> point = PlayerOwner.respawnPointOf(player);
            Position at = point.flatMap(Home::at).map(Standing::at).orElse(null);
            if (at == null) {
                answers.record(fmt("%s: none (%s)", scene, called), false);
                return;
            }
            double off = HorizontalDistance.between(at.x(), at.z(), block.getX() + 0.5, block.getZ() + 0.5);
            answers.record(fmt("%s: %s in %s, %.2f blocks from its block's middle (%s in %s, %.2f at most)", scene,
                    point.get().called(), at.world(), off, called, OVERWORLD, within),
                    point.get().called().equals(called) && at.world().equals(OVERWORLD) && off <= within);
        }

        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                blocks.restore();
            }
        }
    }

    /**
     * The server's spawn is set to a place in the arena for each of the session's ticks only and set back in the same
     * server tick, as the checks run side by side on one server.
     */
    private static final class AtTheWorldsSpawn extends Returning {
        private static final int SPAWN_DX = -12;

        AtTheWorldsSpawn(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_return_at_the_worlds_spawn";
        }

        @Override
        public String claim() {
            return "Killed while its owner has no respawn point, the companion comes back at the world's spawn 20"
                    + " blocks away, its owner told so";
        }

        @Override
        CheckOwner joins(Arena arena) {
            return ownerAt(arena, 8, 0);
        }

        @Override
        void tickSession(Arena arena) {
            MinecraftServer server = arena.level.getServer();
            LevelData.RespawnData before = server.getWorldData().overworldData().getRespawnData();
            server.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD, arena.pos(SPAWN_DX, 1, 0), 0.0F, 0.0F));
            try {
                super.tickSession(arena);
            } finally {
                server.setRespawnData(before);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (backAt < 0) {
                return null;
            }
            double fromSpawn = across(bodyAt(), new Position(OVERWORLD, arena.x(SPAWN_DX), FEET, arena.z(0)));
            answers.record(fmt("killed at tick %d, back at tick %d, %.2f blocks from the world's spawn (under 0.01)",
                    killedAt, backAt, fromSpawn), fromSpawn < 0.01);
            recordTold(List.of("Ranger was killed. They come back at the world's spawn" + ONCE_SAFE,
                    "Ranger is resurrected now at the world's spawn."));
            recordBodies(2);
            return finish(arena.level);
        }
    }

    /** The owner leaves while it is dead and joins again elsewhere; watched until the old return would have come. */
    private static final class OwnerLeavesAndJoinsAgain extends Returning {
        private int toldAt = -1;
        private int leftAt = -1;
        private int joinedAt = -1;

        OwnerLeavesAndJoinsAgain(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_owner_leaves_in_its_return_and_joins_again";
        }

        @Override
        public String claim() {
            return "Its owner having left while it was dead, no body of the companion is left; when they join again it"
                    + " is beside them and alive, not at their bed, and no second body comes of the old return";
        }

        @Override
        CheckOwner joins(Arena arena) {
            return sleeperAt(arena, OWNER_DX, 0);
        }

        private CheckOwner sleeperAt(Arena arena, double dx, double dz) {
            CheckOwner sleeper = ownerAt(arena, dx, dz);
            sleeper.respawnsAt(() -> bedAt(arena, OWNER_DX + 2, 0));
            return sleeper;
        }

        @Override
        void script(Arena arena, int tick) {
            super.script(arena, tick);
            if (toldAt >= 0 && leftAt < 0 && tick >= toldAt + MEANWHILE) {
                session.left(id);
                leftAt = tick;
                answers.record(fmt("its owner left at tick %d: bodies in the world %d (0), its id held %s (no)", tick,
                        bodiesInTheWorld(), yesNo(isHeld(killed))), bodiesInTheWorld() == 0 && !isHeld(killed));
            } else if (leftAt >= 0 && joinedAt < 0 && tick >= leftAt + MEANWHILE) {
                answers.record(fmt("bodies made before they joined again: %d (1)", made.size()), made.size() == 1);
                recordTold(List.of(KILLED_AT_BED));
                owner = sleeperAt(arena, 8, 2);
                session.joined(id, owner);
                joinedAt = tick;
                recordBeside(arena);
            }
        }

        /** An owner facing +X has it beside them in the middle of the block 2 along +X. */
        private void recordBeside(Arena arena) {
            double fromBeside = across(bodyAt(), new Position(OVERWORLD, arena.x(10), FEET, arena.z(2)));
            MannequinBody body = made.getLast();
            answers.record(fmt("joined again at tick %d: %.2f blocks from the place beside them (under 0.01), dead %s"
                    + " (no), health %.1f (20.0)", joinedAt, fromBeside, yesNo(body.isDead()), body.health()),
                    fromBeside < 0.01 && !body.isDead() && body.health() == 20.0);
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (toldAt < 0 && wasTold(KILLED_AT_BED)) {
                toldAt = tick;
            }
            if (joinedAt < 0 || tick < joinedAt + BACK_WITHIN) {
                return null;
            }
            answers.record(fmt("dead %d ticks after: %s (no)", tick - joinedAt, yesNo(made.getLast().isDead())),
                    !made.getLast().isDead());
            recordTold(List.of());
            recordBodies(2);
            return finish(arena.level);
        }
    }

    /**
     * The owner goes to the End while it is dead: on a floor of the check's own in the empty ring round the End's
     * island, in a chunk held for the check. The floor is taken out and the chunk let go on every way out.
     */
    private static final class OwnerGoesToTheEnd extends Returning {
        private static final String END = "minecraft:the_end";
        private static final int WAIT = 200;
        private static final BlockPos FLOOR = new BlockPos(648, Arena.FLOOR_Y, 648);
        private static final ChunkPos CHUNK = new ChunkPos(FLOOR.getX() >> 4, FLOOR.getZ() >> 4);
        private ServerLevel end;
        private int toldAt = -1;
        private boolean wentThere;

        OwnerGoesToTheEnd(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_owner_goes_to_the_end_in_its_return";
        }

        @Override
        public String claim() {
            return "Its owner having gone to the End while it was dead, the companion comes back beside them there, in"
                    + " one body, and not at their bed, which is not even looked up then";
        }

        @Override
        public int timeoutTicks() {
            return WAIT + super.timeoutTicks();
        }

        @Override
        CheckOwner joins(Arena arena) {
            end = arena.level.getServer().getLevel(Level.END);
            if (end == null) {
                answers.cannotStage("the server has no End");
            } else {
                end.setChunkForced(CHUNK.x(), CHUNK.z(), true);
            }
            CheckOwner sleeper = ownerAt(arena, OWNER_DX, 0);
            sleeper.respawnsAt(() -> bedAt(arena, OWNER_DX + 2, 0));
            return sleeper;
        }

        @Override
        void script(Arena arena, int tick) {
            if (killedAt < 0) {
                if (end.areEntitiesActuallyLoadedAndTicking(CHUNK)) {
                    layFloor();
                    kill(arena, tick);
                } else if (tick > WAIT) {
                    answers.cannotStage("the End's chunk never loaded and ticking");
                }
            } else if (toldAt >= 0 && !wentThere && tick >= toldAt + MEANWHILE) {
                owner.moveTo(new Position(END, FLOOR.getX() + 0.5, FEET, FLOOR.getZ() + 0.5));
                wentThere = true;
            }
        }

        private void layFloor() {
            Arena there = new Arena(end, 0); // For its level only: the floor is given by the level's own coordinates.
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    blocks.set(there, FLOOR.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                }
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (toldAt < 0 && wasTold(KILLED_AT_BED)) {
                toldAt = tick;
            }
            if (backAt < 0 || tick < backAt + 2 * A_SECOND) {
                return null;
            }
            Position at = bodyAt();
            double fromOwner = across(at, owner.position());
            answers.record(fmt("killed at tick %d, back at tick %d in %s, %.1f blocks from its owner (%s, under 5)",
                    killedAt, backAt, at.world(), fromOwner, END), at.world().equals(END) && fromOwner < 5.0);
            answers.record(fmt("the respawn point read %d times (1: as it was killed, and not for an owner in the End)",
                    owner.respawnPointReads()), owner.respawnPointReads() == 1);
            recordTold(List.of(KILLED_AT_BED, BACK_AT_SIDE));
            recordBodies(2);
            return finish(arena.level);
        }

        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                if (end != null) {
                    end.setChunkForced(CHUNK.x(), CHUNK.z(), false);
                }
            }
        }
    }

    /** The session stops between the death and the return, as it does when the server stops. */
    private static final class SessionStops extends Returning {
        private int toldAt = -1;
        private int stoppedAt = -1;

        SessionStops(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_stops_in_its_return";
        }

        @Override
        public String claim() {
            return "The session having stopped while the companion was dead, no body of it is left and none comes back";
        }

        @Override
        CheckOwner joins(Arena arena) {
            CheckOwner sleeper = ownerAt(arena, OWNER_DX, 0);
            sleeper.respawnsAt(() -> bedAt(arena, OWNER_DX + 2, 0));
            return sleeper;
        }

        @Override
        void script(Arena arena, int tick) {
            super.script(arena, tick);
            if (toldAt >= 0 && stoppedAt < 0 && tick >= toldAt + MEANWHILE) {
                session.stopping();
                stoppedAt = tick;
                answers.record(fmt("stopped at tick %d: bodies in the world %d (0)", tick, bodiesInTheWorld()),
                        bodiesInTheWorld() == 0);
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (toldAt < 0 && wasTold(KILLED_AT_BED)) {
                toldAt = tick;
            }
            if (stoppedAt < 0 || tick < stoppedAt + BACK_WITHIN) {
                return null;
            }
            recordTold(List.of(KILLED_AT_BED));
            recordBodies(1);
            return finish(arena.level);
        }
    }
}
