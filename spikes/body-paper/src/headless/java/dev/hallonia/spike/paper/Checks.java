package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

/** The registry of every check, in the order each gets its arena, and the helpers more than one group of checks uses. */
final class Checks {
    private Checks() {
    }

    static List<Check> all() {
        if (Boolean.getBoolean(RecipeReloadCheck.PROPERTY)) {
            // A reload changes the whole server: these checks run alone, never among the others.
            List<Check> reloads = new ArrayList<>(RecipeReloadCheck.all());
            reloads.addAll(RecipeReloadChangedCheck.all());
            reloads.addAll(RecipeReloadRemovedCheck.all());
            reloads.addAll(RecipeReloadBegunWorkCheck.all());
            return reloads;
        }
        List<Check> checks = new ArrayList<>();
        checks.addAll(TargetingChecks.all());
        checks.addAll(MovementChecks.all());
        checks.addAll(SprintChecks.all());
        checks.addAll(CombatChecks.all());
        checks.addAll(DemoBodyChecks.all());
        checks.addAll(ItemUseChecks.all());
        checks.addAll(PluginRuleChecks.all());
        checks.addAll(TotemChecks.all());
        checks.addAll(DemoChecks.all());
        checks.addAll(HungerChecks.all());
        checks.addAll(CraftChecks.all());
        checks.addAll(GatherChecks.all());
        checks.addAll(TriageChecks.all());
        checks.addAll(ArrivalChecks.all());
        checks.addAll(WayRoundChecks.all());
        checks.addAll(WayTerrainChecks.all());
        checks.addAll(FollowFarChecks.all());
        checks.addAll(LoopChecks.all());
        checks.addAll(LoopWireChecks.all());
        checks.addAll(AiOrderChecks.all());
        checks.addAll(DeathAndReturnChecks.all());
        checks.addAll(BodyCountChecks.all());
        checks.addAll(AwayOrderChecks.all());
        checks.addAll(GameAsksChecks.all());
        checks.addAll(CompanionNameChecks.all());
        checks.addAll(AiGoneChecks.all());
        checks.addAll(AiLeaveChecks.all());
        checks.addAll(DecisionLogChecks.all());
        checks.addAll(DecisionLogGameChecks.all());
        checks.addAll(CompanionBookChecks.all());
        checks.addAll(JobAfterDeathChecks.all());
        checks.addAll(UnloadedChunkCheck.all());
        checks.addAll(RoomBesideUnloadedChunkCheck.all());
        // Last, so that no other check's arena moves.
        checks.addAll(FollowProofChecks.all());
        checks.addAll(FightProofChecks.all());
        checks.addAll(DefendPetsChecks.all());
        checks.addAll(RimReadChecks.all());
        // After every other check, for the same reason.
        checks.addAll(WayTerrainRuleChecks.all());
        // The core's presence with Paper's adapters, in a far chunk of its own, last for the same reason.
        checks.addAll(BodyMadeAsItsChunkBecomesFullCheck.all());
        // Decision 10: the presence slows remaking a body read as gone, in a far chunk of its own, last likewise.
        checks.addAll(PresenceSlowsRemakingCheck.all());
        // After every other check, so that no other check's arena moves.
        checks.add(SavedBodyChecks.atTheStart());
        checks.addAll(BodyEntryChecks.all());
        checks.addAll(SavedBodyChecks.all());
        checks.addAll(SummonRefusalChecks.all());
        checks.addAll(SessionTroubleChecks.all());
        checks.addAll(ItemMoveChecks.all());
        checks.addAll(CompanionRecordChecks.all());
        checks.addAll(MealThatThrowsChecks.all());
        checks.addAll(TickPartsChecks.all());
        // Last, so that no other check's arena moves.
        checks.addAll(SleepWalkChecks.all());
        checks.addAll(SleepPlaceChecks.all());
        checks.addAll(NightGuardChecks.all());
        checks.addAll(BedMarkChecks.all());
        checks.addAll(PutAwayChecks.all());
        checks.addAll(KitChecks.all());
        checks.addAll(NormalStartChecks.all());
        checks.addAll(OneMoveChecks.all());
        checks.addAll(ReturnWithARefusedHealthCheck.all());
        checks.addAll(ComeWithAFaultyBodyCheck.all());
        checks.addAll(BodyLeftAtALogOutCheck.all());
        checks.addAll(RealPlayerChecks.all());
        checks.addAll(ShadowRecordChecks.all());
        checks.addAll(JoinChecks.all());
        checks.addAll(SecondLoginChecks.all());
        checks.addAll(FreezeChecks.all());
        checks.addAll(WorkerMoveChecks.all());
        checks.addAll(StandstillChecks.all());
        checks.addAll(LeftOutPieceChecks.all());
        checks.addAll(DoubtChecks.all());
        checks.addAll(BackWhenAiTalksChecks.all());
        checks.addAll(WalkWhileNotTickedChecks.all());
        // Last but one: a check's arena is by its place in this list; the last is kept for #471.
        checks.addAll(SearchTurnChecks.all());
        // Last of all, so that no other check's arena moves: it walks a body in an arena of its own (#471).
        checks.addAll(RoomOverAWallInTheRowBelowCheck.all());
        // After even that one: they use no arena, only floors of their own in the End, so no arena moves.
        checks.addAll(OldFileChecks.all());
        // The same: the record's checks over the live record. How the shadow's own go once the shadow does:
        // ShadowRecordChecks.all.
        checks.addAll(ShadowRecordChecks.live());
        // Last of all, as it has an arena of its own.
        checks.addAll(BodyCountChecks.live());
        // After that one, so that its arena does not move: these use floors of their own in the End, no arena.
        checks.addAll(RequestScreenChecks.all());
        // Floors 169 to 171, no arena: what a screen closed for being out of reach gives back (issue 115).
        checks.addAll(RequestScreenReachItemsChecks.all());
        checks.addAll(WriteAfterAThrowChecks.all());
        // Two arenas of their own, after every other.
        checks.addAll(PutAwayChecks.last());
        checks.addAll(OneMoveChecks.last());
        // After every other, so that no arena moves: the request screen's reach (issue 115).
        checks.addAll(RequestReachChecks.all());
        checks.addAll(ProtectedFurnaceChecks.all());
        checks.addAll(ProtectedBlockChecks.all());
        checks.addAll(PickupAskChecks.all());
        checks.addAll(BedAskChecks.all());
        checks.addAll(SpawnProtectionChecks.all());
        checks.addAll(DoorChecks.all());
        checks.addAll(WayTerrainRuleChecks.last());
        // In a far chunk of its own, with no arena: a body another plugin refuses (HAL-DEF-34).
        checks.addAll(PresenceWaitsWhileRefusedCheck.all());
        // Floors 172 to 175, no arena: armour that a dispenser puts on a companion (HAL-DEF-42).
        checks.addAll(DispenserChecks.all());
        // After every other, so that no arena moves: the push of a hit in a running fight (CMB-05).
        checks.addAll(FightPushChecks.all());
        // The same: how many tool calls an AI's loop may make (loop contract, N16).
        checks.addAll(AiCallLimitChecks.all());
        // The same: what the AI app is told of a companion that does not come.
        checks.addAll(AiKnownErrorChecks.all());
        // The same: the Book of Life as an item. Eleven of them on floors 176 to 186.
        checks.addAll(LifeBookChecks.all());
        // After every other, so that no arena moves: a companion tramples no field (HAL-DEF-45).
        checks.addAll(FarmlandChecks.all());
        return checks;
    }

    static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    static boolean isHurt(LivingEntity entity) {
        AttributeInstance max = entity.getAttribute(Attribute.MAX_HEALTH);
        return entity.isDead() || (max != null && entity.getHealth() < max.getValue());
    }

    /**
     * True if the entity's box overlaps the collision shape of any block: it is inside it, at least in part. The block
     * under its lowest is asked too: a fence, a wall or a closed gate reaches half a block into the block above it.
     * Its box is taken in a little each way, so that standing on a block, or against one, is not being inside it.
     */
    static boolean isInsideABlock(LivingEntity entity) {
        BoundingBox box = entity.getBoundingBox();
        for (int x = (int) Math.floor(box.getMinX()); x < box.getMaxX(); x++) {
            for (int y = (int) Math.floor(box.getMinY()) - 1; y < box.getMaxY(); y++) {
                for (int z = (int) Math.floor(box.getMinZ()); z < box.getMaxZ(); z++) {
                    BoundingBox local = box.clone().shift(-x, -y, -z).expand(-1.0E-4);
                    if (entity.getWorld().getBlockAt(x, y, z).getCollisionShape().overlaps(local)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static DamageSource attackBy(LivingEntity attacker) {
        return DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(attacker)
                .withDirectEntity(attacker)
                .build();
    }

    static void listen(Listener listener) {
        Bukkit.getPluginManager().registerEvents(listener, JavaPlugin.getPlugin(SpikePlugin.class));
    }

    /** A bed with its foot at dx 0 and its head at dx 1. Returns the head block. */
    static Block placeBed(Arena arena, int dz, boolean occupied) {
        Block head = null;
        for (Bed.Part part : Bed.Part.values()) {
            Block block = arena.at(part == Bed.Part.HEAD ? 1 : 0, dz, 0.0F).getBlock();
            Bed bed = (Bed) Material.RED_BED.createBlockData();
            bed.setFacing(BlockFace.EAST);
            bed.setPart(part);
            bed.setOccupied(occupied);
            block.setBlockData(bed, false);
            head = part == Bed.Part.HEAD ? block : head;
        }
        return head;
    }
}
