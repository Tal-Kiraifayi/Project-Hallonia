package dev.hallonia.spike;

import dev.hallonia.spike.core.EatingBody;
import dev.hallonia.spike.core.HungerDifficulty;
import dev.hallonia.spike.core.Position;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * A companion's mannequin, as the core's hunger and meals see it ({@link EatingBody}).
 *
 * @param dressing puts on it what its pack says it wears and holds
 * @platform.neoforge hunger-movement: The body's place at the session's tick, after the levels have ticked, against
 *     the tick before, with the steering's word on whether it was sprinting. Read, not run yet: Hypothesis
 *     (hunger_sprint_at_seven).
 * @platform.neoforge hunger-jump: Counted as on Paper, by the body leaving the ground moving up
 *     (Entity#getDeltaMovement) while the steering is jumping an obstacle; NeoForge's LivingJumpEvent is not used, so
 *     that one rule serves both. Hypothesis.
 * @platform.neoforge hunger-effect: LivingEntity#getEffect(MobEffects.HUNGER). Hypothesis.
 * @platform.neoforge hunger-hit-cost: LivingEntity#getLastDamageSource and DamageSource#getFoodExhaustion, read when
 *     the body's health has dropped. The game sets it on a hit that succeeded and forgets it after 40 ticks. Paper asks
 *     its event object whether that hit was charged already; here the drop in health alone says so, as damage sources
 *     are shared objects. Hypothesis (hunger_hit_cost).
 * @platform.neoforge hunger-health: LivingEntity#heal(float), which posts NeoForge's LivingHealEvent, and hurtServer
 *     with damageSources().starve(). Hypothesis (hunger_heals_when_fed).
 * @platform.neoforge hunger-world-rules: Level#getDifficulty and the game rule NATURAL_HEALTH_REGENERATION. The checks
 *     run on normal difficulty. Hypothesis.
 * @platform.neoforge eating: LivingEntity#startUsingItem(InteractionHand.MAIN_HAND) starts the meal, and isUsingItem
 *     turning false ends it, used up or not. Another mod that cancels NeoForge's LivingEntityUseItemEvent.Start leaves
 *     it unused, so the piece goes back. Hypothesis (eat_bread, hunger_eats_bread).
 */
record HungryMannequin(MannequinBody body, Consumer<MannequinBody> dressing) implements EatingBody<ItemStack> {
    private Mannequin mannequin() {
        return body.mannequin();
    }

    @Override
    public Position at() {
        return Levels.positionOf(mannequin());
    }

    @Override
    public boolean isOnTheGround() {
        return mannequin().onGround();
    }

    @Override
    public boolean isUnderWater() {
        return mannequin().isUnderWater();
    }

    @Override
    public boolean isInWater() {
        return mannequin().isInWater();
    }

    @Override
    public double upwardSpeed() {
        return mannequin().getDeltaMovement().y;
    }

    @Override
    public OptionalInt hungerEffect() {
        MobEffectInstance effect = mannequin().getEffect(MobEffects.HUNGER);
        return effect == null ? OptionalInt.empty() : OptionalInt.of(effect.getAmplifier());
    }

    @Override
    public double health() {
        return body.health();
    }

    @Override
    public double greatestHealth() {
        return body.greatestHealth();
    }

    @Override
    public void heal(float health) {
        mannequin().heal(health);
    }

    @Override
    public void starve(float health) {
        mannequin().hurtServer((ServerLevel) mannequin().level(), mannequin().damageSources().starve(), health);
    }

    @Override
    public HungerDifficulty difficulty() {
        return switch (mannequin().level().getDifficulty()) {
            case PEACEFUL -> HungerDifficulty.PEACEFUL;
            case EASY -> HungerDifficulty.EASY;
            case NORMAL -> HungerDifficulty.NORMAL;
            case HARD -> HungerDifficulty.HARD;
        };
    }

    @Override
    public boolean healsNaturally() {
        return ((ServerLevel) mannequin().level()).getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION);
    }

    @Override
    public float costOfTheLastHit() {
        DamageSource hit = mannequin().getLastDamageSource();
        return hit == null ? 0.0F : hit.getFoodExhaustion();
    }

    /** A copy: the game uses up the stack in its hand, and the meal keeps its own to know what was eaten. */
    @Override
    public void startEating(ItemStack piece) {
        mannequin().setItemSlot(EquipmentSlot.MAINHAND, piece.copy());
        mannequin().startUsingItem(InteractionHand.MAIN_HAND);
    }

    @Override
    public boolean isUsingAnItem() {
        return mannequin().isUsingItem();
    }

    @Override
    public void stopUsing() {
        mannequin().stopUsingItem();
    }

    @Override
    public boolean handIsEmptyOrHolds(Optional<ItemStack> remainder) {
        ItemStack inHand = mannequin().getMainHandItem();
        return inHand.isEmpty()
                || remainder.filter(left -> ItemStack.isSameItemSameComponents(inHand, left)).isPresent();
    }

    @Override
    public boolean hasAllEffectsOf(ItemStack food) {
        return FoodItems.effectsOf(food).stream().allMatch(mannequin()::hasEffect);
    }

    @Override
    public List<String> effectsNowOn(ItemStack food) {
        return FoodItems.effectsOf(food).stream().filter(mannequin()::hasEffect)
                .flatMap(effect -> effect.unwrapKey().stream()).map(key -> key.identifier().getPath()).toList();
    }

    @Override
    public void dress() {
        dressing.accept(body);
    }

    /** One the level does not hold at once (its chunk is going, or another mod refused it) counts as not dropped. */
    @Override
    public void drop(ItemStack item) {
        ServerLevel level = (ServerLevel) mannequin().level();
        ItemEntity dropped = new ItemEntity(level, mannequin().getX(), mannequin().getY(), mannequin().getZ(),
                item.copy());
        dropped.setDefaultPickUpDelay();
        if (!level.addFreshEntity(dropped) || level.getEntity(dropped.getUUID()) != dropped) {
            dropped.discard();
            throw new IllegalStateException("the dropped item did not come into the world");
        }
    }
}
