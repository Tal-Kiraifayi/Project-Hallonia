package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Aim;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.Fight;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * What a companion of the mod's session fights, and how it strikes. The first six have the names, scenes and bounds of
 * the Paper plugin's checks; the others are the mod's own. Every number a check asks for is written out here, so that a
 * retuned rule fails it. What a mob is after is set by the scene but in {@code demo_fight}; what the game does to a
 * bare body is asked in {@link BareBodyFightChecks}.
 *
 * @platform.neoforge defend-pets-checks: TamableAnimal#setTame, setOwnerReference with a player's id and
 *     setOrderedToSit, and Mob#setTarget on a zombie with its AI off. Tested: the defend_pets_ checks passed (GitHub
 *     run 53082608062).
 */
final class FightChecks {
    private static final String STRUCK = Fight.STRUCK_PREFIX;
    /** "the log shows "struck ZOMBIE for 7.0"" (CMB-04); the comma ends the amount. */
    private static final String STRUCK_A_ZOMBIE = Fight.STRUCK_PREFIX + "ZOMBIE for 7.0,";

    private FightChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new WalksUpAndKills(held),
                new PetScene("defend_pets_owners_sitting_wolf_is_defended", held, Wolves.OWNERS, true, After.ZOMBIE),
                new PetScene("defend_pets_another_players_wolf_is_left_alone", held, Wolves.ANOTHER_PLAYERS, false,
                        After.ZOMBIE),
                new PetScene("defend_pets_a_wolf_set_on_a_zombie_is_defended_not_hit", held, Wolves.OWNERS, false,
                        After.THE_ZOMBIE_IT_IS_SET_ON),
                new PetScene("defend_pets_never_hits_one_of_the_owners_wolves_that_is_after_another", held,
                        Wolves.OWNERS, false, After.OWNERS_OTHER_WOLF),
                new PetScene("defend_pets_leaves_another_players_wolf_that_is_after_the_owners_wolf", held,
                        Wolves.OWNERS, false, After.ANOTHER_PLAYERS_WOLF),
                new DefendsItsOwner(held), new NotPastTheLeash(held), new ListenerThrowsAtAHit(held),
                new HurtByAMagmaCubesTouch(held));
    }

    /** The push of a hit in a running fight, apart so that these arenas come after every other. */
    static List<Check> pushes(HeldBodies held) {
        return List.of(new HitInAFight(held, false), new HitInAFight(held, true));
    }

    /** The companion given its part in fights, as the play start gives it, and what it said of them. */
    private abstract static class Fighting extends FollowChecks.Following {
        static final int MOB_ARRIVES_AT = 10;
        private int linesRead;
        /** The fight's lines since the last tick, without the prefix and the name. */
        List<String> fresh = List.of();
        final List<String> strikes = new ArrayList<>();
        int noticedAt = -1;

        Fighting(HeldBodies held) {
            super(held);
        }

        /** Null while it goes on. */
        abstract Outcome judge(Arena arena, int tick);

        @Override
        final CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session(MinecraftServer server) {
            return session(server, new LevelGround(server), new CompanionFights(lines::add));
        }

        @Override
        final Outcome observe(Arena arena, int tick) {
            String prefix = LINE_PREFIX + NAME + "|";
            fresh = lines.subList(linesRead, lines.size()).stream().filter(line -> line.startsWith(prefix))
                    .map(line -> line.substring(prefix.length())).toList();
            linesRead = lines.size();
            fresh.stream().filter(line -> line.startsWith(STRUCK)).forEach(strikes::add);
            if (noticedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(Fight.OPPONENT_PREFIX))) {
                noticedAt = tick;
            }
            return judge(arena, tick);
        }

        /** A zombie that neither moves, strikes back nor chooses for itself. */
        final Zombie standingZombie(Arena arena, double dx, LivingEntity isAfter) {
            Zombie zombie = arena.mob(EntityTypes.ZOMBIE, dx, 0);
            zombie.setNoAi(true);
            zombie.setTarget(isAfter);
            return zombie;
        }
    }

    /**
     * Paper's demo_fight. The zombie takes the companion as its target by the hunting goal the check gives it, and is
     * held where it was put until the first strike, its movement speed made 0, so that the walk to it is the
     * companion's own; if it moved more than 0.01 blocks by then the scene was not staged.
     */
    private static final class WalksUpAndKills extends Fighting {
        private static final Identifier HOLD = Identifier.fromNamespaceAndPath("hallonia", "demo_fight_hold");
        private static final double HELD_WITHIN = 0.01;
        /** The rule's reach, 3.0, and the slack under the walk it asks for, as in Paper's check. */
        private static final double STRIKE_REACH = 3.0;
        private static final double WALK_SLACK = 1.5;
        private static final double WORST_AIM = 1.0;
        /** Three strikes 12 ticks apart leave 22 ticks between them, and the walk comes before. */
        private static final int LEAST_SHIELD_TICKS = 20;
        private Zombie zombie;
        private Vec3 startedAt;
        private Vec3 zombiePutAt;
        private double walkedToFirstStrike = -1;
        private double zombieMoved;
        private boolean wasItsTarget;
        private int shieldTicks;
        private int shieldDownTicks;
        private boolean shieldUpOnAStrike;
        private boolean crouchedBefore;
        private boolean inFight;
        private boolean stoodThroughout = true;
        private double worstAim;
        private int deadAt = -1;

        WalksUpAndKills(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "demo_fight";
        }

        @Override
        public String claim() {
            return "The companion, crouched beside its owner, stands up when a zombie hunts it, walks to that zombie"
                    + " facing it, at least the start distance less its reach of 3.0 less 1.5 blocks before its first"
                    + " strike, strikes it at least 3 times, each strike logged as \"struck ZOMBIE for 7.0\", its"
                    + " shield up except on the ticks it strikes, and kills it; then the shield is down and it is in no"
                    + " fight";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        void script(Arena arena, int tick) {
            owner.sneak(true);
            wasItsTarget |= zombie != null && strikes.isEmpty() && zombie.getTarget() == body();
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick < MOB_ARRIVES_AT) {
                crouchedBefore |= body().getPose() == Pose.CROUCHING;
                return null;
            }
            if (tick == MOB_ARRIVES_AT) {
                put(arena);
                return null;
            }
            fresh.forEach(line -> inFight = line.startsWith(Fight.OPPONENT_PREFIX) || inFight && !line.equals(Fight.NO_OPPONENT));
            if (walkedToFirstStrike < 0 && !strikes.isEmpty()) {
                noteFirstStrike();
            }
            if (!zombie.isAlive()) {
                deadAt = deadAt < 0 ? tick : deadAt;
                return tick < deadAt + 2 ? null : conclude(arena);
            }
            if (inFight) {
                boolean struck = fresh.stream().anyMatch(line -> line.startsWith(STRUCK));
                boolean shieldUp = ShieldArm.isRaised(body());
                shieldTicks += shieldUp ? 1 : 0;
                shieldDownTicks += !shieldUp && !struck ? 1 : 0;
                shieldUpOnAStrike |= struck && shieldUp;
                stoodThroughout &= body().getPose() == Pose.STANDING;
                float wanted = Aim.yaw(body().getX(), body().getZ(), zombie.getX(), zombie.getZ());
                worstAim = Math.max(worstAim, Math.abs(Mth.wrapDegrees(body().getYRot() - wanted)));
            }
            return null;
        }

        private void put(Arena arena) {
            startedAt = body().position();
            zombie = arena.mob(EntityTypes.ZOMBIE, OWNER_START_DX + 10, 0);
            zombie.getAttribute(Attributes.MOVEMENT_SPEED).addTransientModifier(
                    new AttributeModifier(HOLD, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            HuntCompanionGoal.attachTo(zombie, lines::add);
            zombiePutAt = zombie.position();
        }

        private void noteFirstStrike() {
            walkedToFirstStrike = across(startedAt, body().position());
            zombieMoved = across(zombiePutAt, zombie.position());
            zombie.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(HOLD);
        }

        private Outcome conclude(Arena arena) {
            if (!wasItsTarget || zombieMoved > HELD_WITHIN) {
                answers.cannotStage(fmt("the zombie was after the body %s, and moved %.2f blocks before the first"
                        + " strike", yesNo(wasItsTarget), zombieMoved));
            }
            double asked = across(startedAt, zombiePutAt) - STRIKE_REACH - WALK_SLACK;
            answers.record(fmt("crouched before %s, stood through the fight %s", yesNo(crouchedBefore),
                    yesNo(stoodThroughout)), crouchedBefore && stoodThroughout);
            answers.record(fmt("walked %.2f blocks to its first strike (at least %.2f)", walkedToFirstStrike, asked),
                    walkedToFirstStrike >= asked && walkedToFirstStrike >= 1.0);
            answers.record(fmt("worst aim %.1f degrees off the zombie (at most %.1f)", worstAim, WORST_AIM),
                    worstAim <= WORST_AIM);
            answers.record(fmt("strikes %s (at least 3, each \"%s\")", strikes, STRUCK_A_ZOMBIE), strikes.size() >= 3
                    && strikes.stream().allMatch(line -> line.startsWith(STRUCK_A_ZOMBIE)));
            answers.record(fmt("shield up in %d ticks (at least %d), down in %d without a strike (0), up on a tick it"
                    + " struck %s (no)", shieldTicks, LEAST_SHIELD_TICKS, shieldDownTicks, yesNo(shieldUpOnAStrike)),
                    shieldTicks >= LEAST_SHIELD_TICKS && shieldDownTicks == 0 && !shieldUpOnAStrike);
            boolean shieldUp = ShieldArm.isRaised(body());
            answers.record(fmt("after the kill in a fight %s (no), shield up %s (no)", yesNo(inFight), yesNo(shieldUp)),
                    !inFight && !shieldUp);
            answers.note(fmt("its health %.1f", body().getHealth()));
            return finish(arena.level);
        }
    }

    /** Whose the wolf beside the companion is. */
    private enum Wolves { OWNERS, ANOTHER_PLAYERS }

    /** What is after that wolf. */
    private enum After { ZOMBIE, THE_ZOMBIE_IT_IS_SET_ON, OWNERS_OTHER_WOLF, ANOTHER_PLAYERS_WOLF }

    /**
     * Paper's five scenes of whom it defends besides itself and its owner (the owner, 2026-12-25: "Owner's pets too
     * (Recommended)"; issue 418): a tamed wolf 2 blocks beside the companion, and an attacker of it 8 blocks off. All
     * have their AI off, so any damage the wolf takes is the companion's.
     */
    private static final class PetScene extends Fighting {
        private static final double WOLF_DZ = 2.0;
        private static final double ATTACKER_DX = 8.0;
        /** How long a scene is watched where nothing is to happen: past the about 70 ticks the same scene takes. */
        private static final int WATCH = 150;
        private final String name;
        private final Wolves whose;
        private final boolean sitting;
        private final After after;
        private final List<String> wolfDamage = new ArrayList<>();
        private Wolf wolf;
        private Mob attacker;

        /** The name is set before {@code super}, which makes the owner's id of it ({@link FollowChecks.Following}). */
        PetScene(String name, HeldBodies held, Wolves whose, boolean sitting, After after) {
            this.name = name;
            super(held);
            this.whose = whose;
            this.sitting = sitting;
            this.after = after;
        }

        /** The attacker is a zombie after a wolf of the owner's: then the companion deals with it. */
        private boolean companionActs() {
            return whose == Wolves.OWNERS && attackerIsAZombie();
        }

        private boolean attackerIsAZombie() {
            return after == After.ZOMBIE || after == After.THE_ZOMBIE_IT_IS_SET_ON;
        }

        @Override
        public String id() {
            return name;
        }

        @Override
        public String claim() {
            return "With " + (sitting ? "a sitting" : "a standing") + " tamed wolf of "
                    + (whose == Wolves.OWNERS ? "its owner" : "another player") + " beside the companion and "
                    + switch (after) {
                        case ZOMBIE -> "a zombie";
                        case THE_ZOMBIE_IT_IS_SET_ON -> "the zombie it is set on";
                        case OWNERS_OTHER_WOLF -> "another tamed wolf of the owner's";
                        case ANOTHER_PLAYERS_WOLF -> "another player's tamed wolf";
                    } + " after the wolf (set by the scene), " + (companionActs()
                            ? "the companion strikes only the zombie and kills it, and the wolf takes no damage"
                            : "the companion for " + WATCH + " ticks notices no opponent and strikes nothing");
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        void script(Arena arena, int tick) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick == MOB_ARRIVES_AT) {
                put(arena);
            }
            if (tick <= MOB_ARRIVES_AT) {
                return null;
            }
            if (attacker.isAlive() && attacker.getTarget() != wolf) {
                answers.cannotStage(fmt("the attacker was after %s at tick %d", attacker.getTarget(), tick));
                return finish(arena.level);
            }
            boolean over = companionActs() ? !attacker.isAlive() : tick >= MOB_ARRIVES_AT + WATCH;
            return over ? conclude(arena) : null;
        }

        private void put(Arena arena) {
            owner.isKnownBy(id);
            double bodyDx = body().getX() - arena.x(0);
            double bodyDz = body().getZ() - arena.z(0);
            wolf = tamed(arena, bodyDx, bodyDz + WOLF_DZ, whose == Wolves.OWNERS);
            wolf.setOrderedToSit(sitting);
            wolf.setInSittingPose(sitting);
            attacker = attackerIsAZombie() ? standingZombie(arena, bodyDx + ATTACKER_DX, wolf)
                    : tamed(arena, bodyDx + ATTACKER_DX, bodyDz, after == After.OWNERS_OTHER_WOLF);
            attacker.setTarget(wolf);
            if (after == After.THE_ZOMBIE_IT_IS_SET_ON) {
                wolf.setTarget(attacker);
                if (wolf.getTarget() != attacker) {
                    answers.cannotStage("the wolf is not after the zombie");
                }
            }
            hears(EventPriority.NORMAL, LivingDamageEvent.Post.class, event -> {
                if (event.getEntity() == wolf) {
                    wolfDamage.add(fmt("%.2f", event.getHealthDamage()));
                }
            });
        }

        private Wolf tamed(Arena arena, double dx, double dz, boolean byTheOwner) {
            Wolf tamed = arena.mob(EntityTypes.WOLF, dx, dz);
            tamed.setNoAi(true);
            tamed.setTame(true, true);
            tamed.setOwnerReference(EntityReference.of(byTheOwner ? id : idOf("another player")));
            return tamed;
        }

        private Outcome conclude(Arena arena) {
            answers.record(fmt("the wolf took %s (nothing), alive %s", wolfDamage, yesNo(wolf.isAlive())),
                    wolfDamage.isEmpty() && wolf.isAlive());
            if (companionActs()) {
                answers.record(fmt("noticed at tick %d, strikes %s (each on the zombie)", noticedAt, strikes),
                        noticedAt >= 0 && !strikes.isEmpty()
                                && strikes.stream().allMatch(line -> line.startsWith(Fight.STRUCK_PREFIX + "ZOMBIE ")));
            } else {
                answers.record(fmt("noticed at tick %d (never, -1), strikes %s (none), the attacker alive %s",
                        noticedAt, strikes, yesNo(attacker.isAlive())),
                        noticedAt < 0 && strikes.isEmpty() && attacker.isAlive());
            }
            return finish(arena.level);
        }
    }

    /** The mod's own: a mob is after its owner, and not after the companion. A stand-in bears the owner's id. */
    private static final class DefendsItsOwner extends Fighting {
        private Zombie zombie;

        DefendsItsOwner(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_a_mob_that_is_after_its_owner";
        }

        @Override
        public String claim() {
            return "The companion notices, strikes and kills a zombie that is after its owner and not after itself, the"
                    + " owner known by their id";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        void script(Arena arena, int tick) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick == MOB_ARRIVES_AT) {
                LivingEntity standIn = arena.mannequin(OWNER_START_DX, 0, Arena.FACING_PLUS_X);
                owner.isKnownBy(standIn.getUUID());
                zombie = standingZombie(arena, OWNER_START_DX + 10, standIn);
                if (zombie.getTarget() != standIn) {
                    answers.cannotStage("the zombie is not after the stand-in");
                }
            }
            if (tick <= MOB_ARRIVES_AT || zombie.isAlive()) {
                return null;
            }
            answers.record(fmt("noticed at tick %d, strikes %s (each on the zombie), the zombie dead", noticedAt,
                    strikes), noticedAt >= 0 && !strikes.isEmpty()
                    && strikes.stream().allMatch(line -> line.startsWith(STRUCK_A_ZOMBIE)));
            return finish(arena.level);
        }
    }

    /**
     * The mod's own: past its leash of 16 blocks from its owner it lets a mob be that it could strike where it stands,
     * and goes after its owner. By the time it is within the leash again the mob is beyond the 10 blocks it notices.
     */
    private static final class NotPastTheLeash extends Fighting {
        private static final int JOINS_AT_DX = -13;
        /** The companion stands at dx -11, so its owner is then 25 blocks from it. */
        private static final int OWNER_GOES_TO_DX = 14;
        private static final int ZOMBIE_DX = -14;
        private Zombie zombie;

        NotPastTheLeash(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_not_past_the_leash";
        }

        @Override
        public String claim() {
            return "With its owner 25 blocks away, past the leash of 16, the companion neither notices nor strikes a"
                    + " zombie 3 blocks off that is after it, and walks to its owner";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        Position ownerJoinsAt(Arena arena) {
            return new Position(OVERWORLD, arena.x(JOINS_AT_DX), FEET, arena.z(0));
        }

        @Override
        void script(Arena arena, int tick) {
            if (tick == MOB_ARRIVES_AT) {
                moveOwner(arena, OWNER_GOES_TO_DX, 0, 0);
                zombie = standingZombie(arena, ZOMBIE_DX, body());
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            noteArrival(tick, MOB_ARRIVES_AT);
            if (arrivedAt < 0) {
                return null;
            }
            if (zombie.getTarget() != body()) {
                answers.cannotStage("the zombie is no longer after the companion");
            }
            answers.record(fmt("beside its owner at tick %d; noticed at tick %d (never, -1), strikes %s (none), the"
                    + " zombie's health %.1f (20.0)", arrivedAt, noticedAt, strikes, zombie.getHealth()),
                    noticedAt < 0 && strikes.isEmpty() && zombie.getHealth() == 20.0F);
            return finish(arena.level);
        }
    }

    /**
     * The mod's own: NeoForge's bus passes a listener's throw on to who posted the event, so a hit that another mod's
     * listener throws at must end neither the tick nor the companion ({@link Contained}). The listener throws at every
     * hit on the zombie until three were struck, then lets them through.
     */
    private static final class ListenerThrowsAtAHit extends Fighting {
        private static final String THREW = "something threw at a companion's hit";
        private static final int THROWS = 3;
        private Zombie zombie;
        private int threw;

        ListenerThrowsAtAHit(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_goes_on_when_a_listener_throws_at_a_hit";
        }

        @Override
        public String claim() {
            return "While another mod's listener throws at the companion's hits, 3 times, the companion keeps its body"
                    + " and goes on striking, with one line in the log for the three; then it kills the zombie";
        }

        @Override
        public int timeoutTicks() {
            return 400;
        }

        @Override
        void script(Arena arena, int tick) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick == MOB_ARRIVES_AT) {
                zombie = standingZombie(arena, OWNER_START_DX + 6, body());
                hears(EventPriority.NORMAL, LivingIncomingDamageEvent.class, this::onHit);
            }
            if (tick <= MOB_ARRIVES_AT || zombie.isAlive()) {
                return null;
            }
            long logged = lines.stream().filter(line -> line.contains(THREW)).count();
            answers.record(fmt("the listener threw %d times (%d), lines of it in the log %d (1)", threw, THROWS,
                    logged),
                    threw == THROWS && logged == 1);
            answers.record(fmt("strikes %s (at least %d)", strikes, THROWS + 3), strikes.size() >= THROWS + 3);
            answers.record(fmt("bodies made %d (1), the zombie dead", made.size()), made.size() == 1);
            return finish(arena.level);
        }

        private void onHit(LivingIncomingDamageEvent event) {
            if (event.getEntity() == zombie && threw < THROWS) {
                threw++;
                throw new IllegalStateException("staged by the check");
            }
        }
    }

    /**
     * The mod's own: the companion of the session is given the touch of cubes, and a magma cube's counts. The cube is
     * after nobody, so the companion neither fights it nor raises its shield; its AI is off, and it stands in the body.
     */
    private static final class HurtByAMagmaCubesTouch extends Fighting {
        private AbstractCubeMob cube;

        HurtByAMagmaCubesTouch(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "fight_a_magma_cubes_touch_hurts_it";
        }

        @Override
        public String claim() {
            return "A magma cube that touches the companion of a session hurts it, in its iron kit, and the companion"
                    + " does not strike a cube that is after nobody";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        void script(Arena arena, int tick) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick == MOB_ARRIVES_AT) {
                cube = arena.mob(EntityTypes.MAGMA_CUBE, body().getX() - arena.x(0), body().getZ() - arena.z(0));
                cube.setSize(2, true);
                cube.setNoAi(true);
            }
            if (body().getHealth() >= body().getMaxHealth()) {
                return null;
            }
            answers.record(fmt("health %.2f of %.1f at tick %d (after tick %d)", body().getHealth(),
                    body().getMaxHealth(), tick, MOB_ARRIVES_AT), tick > MOB_ARRIVES_AT);
            answers.record(fmt("strikes %s (none)", strikes), strikes.isEmpty());
            return finish(arena.level);
        }
    }

    /**
     * Paper's two scenes of CMB-05 in a running fight (its FightPushChecks), measured by the game's rule
     * ({@code LivingEntity#hurtServer}, 26.3 source). A hit pushes at 0.4 and flashes red. But a hit that a shield
     * stops whole neither pushes nor flashes, and it starts the half second in which the next hit only counts for what
     * it takes over the last one: that next hit takes its health and, again, neither pushes nor flashes.
     *
     * <p>The companion fights a zombie of 200 health 3 blocks in front of it, so it stands, strikes every 12 ticks and
     * has its shield up in between. A second zombie, after nobody, stands one block off, behind and to the side, and
     * lands one plain hit; in the other scene the opponent's hit on the shield comes 4 ticks before it. The push ends
     * within reach of the opponent, so the companion has no cause to walk.
     */
    private static final class HitInAFight extends Fighting {
        private static final int WATCH_FOR = 60;
        private static final int STILL_FOR = 20;
        private static final double OPPONENT_DX = 3.0;
        /** One block from the companion, 127 degrees off where it looks: a shield covers 90 to each side. */
        private static final double HITTER_DX = -0.6;
        private static final double HITTER_DZ = 0.8;
        private static final float OPPONENTS_HEALTH = 200.0F;
        private static final int AFTER_THE_BLOCK = 4;
        /** With more than this left of a hit's 20 ticks, the next only counts for what it takes over that one. */
        private static final int SHORTENED_ABOVE = 10;
        /** The rule at 0.4 on stone, worked out by Paper's MovementChecks#pushDistance, and that check's tolerance. */
        private static final double PUSH_BY_THE_RULE = 1.989;
        private static final double TOLERANCE = 0.10;
        private static final double MOST_SIDEWAYS = 0.05;
        private static final double NOT_MOVED = 0.01;
        /** Five strikes fit in the 60 ticks watched; the one before the hit may push the first back. */
        private static final int LEAST_STRIKES_AFTER = 3;
        private final boolean afterABlock;
        private Zombie opponent;
        private Zombie hitter;
        private Vec3 last;
        private Vec3 stoodAt;
        private int blockedAt = -1;
        private int hitAt = -1;
        private int strikesBefore;
        private int shortenedFor;
        private float healthAtFirst;
        private float healthBefore;
        private float healthAfter;
        private double mostMoveWhileStill;
        private boolean lostItsOpponent;

        /** The scene is set before {@code super}, which makes the owner's id of it ({@link FollowChecks.Following}). */
        HitInAFight(HeldBodies held, boolean afterABlock) {
            this.afterABlock = afterABlock;
            super(held);
        }

        @Override
        public String id() {
            return afterABlock ? "fight_a_hit_right_after_a_blocked_one_hurts_and_does_not_push"
                    : "fight_a_hit_in_a_fight_pushes_as_the_rule";
        }

        @Override
        public String claim() {
            return afterABlock
                    ? "In a fight, a plain hit from behind 4 ticks after one its shield stopped takes the companion's"
                            + " health and does not move it, as the game has it, and the fight goes on"
                    : "In a fight, in its kit and with its shield up, the companion is pushed by one plain hit from"
                            + " behind as far as the game's rule at 0.4 works out (within 0.10 blocks), and the fight"
                            + " goes on";
        }

        @Override
        public int timeoutTicks() {
            return MOB_ARRIVES_AT + 60 + WATCH_FOR + 20;
        }

        @Override
        void script(Arena arena, int tick) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (tick < MOB_ARRIVES_AT) {
                return null;
            }
            if (tick == MOB_ARRIVES_AT) {
                putFoes(arena);
                last = body().position();
                return null;
            }
            double moved = across(last, body().position());
            last = body().position();
            if (hitAt < 0) {
                hitOnceReady(arena, tick, moved < FollowChecks.NO_PROGRESS);
                return null;
            }
            lostItsOpponent |= fresh.contains(Fight.NO_OPPONENT);
            if (tick > hitAt + WATCH_FOR - STILL_FOR) {
                mostMoveWhileStill = Math.max(mostMoveWhileStill, moved);
            }
            return tick < hitAt + WATCH_FOR ? null : conclude(arena);
        }

        private void putFoes(Arena arena) {
            double dx = body().getX() - arena.x(0);
            double dz = body().getZ() - arena.z(0);
            opponent = standingZombie(arena, dx + OPPONENT_DX, body());
            opponent.getAttribute(Attributes.MAX_HEALTH).setBaseValue(OPPONENTS_HEALTH);
            opponent.setHealth(OPPONENTS_HEALTH);
            hitter = arena.mob(EntityTypes.ZOMBIE, dx + HITTER_DX, dz + HITTER_DZ);
            hitter.setNoAi(true);
            healthAtFirst = body().getHealth();
        }

        private void hitOnceReady(Arena arena, int tick, boolean still) {
            if (blockedAt >= 0) {
                if (tick == blockedAt + AFTER_THE_BLOCK) {
                    land(arena, tick);
                }
                return;
            }
            if (strikes.isEmpty() || !still || !body().isBlocking()) {
                return;
            }
            if (afterABlock) {
                opponent.doHurtTarget(arena.level, body());
                blockedAt = tick;
            } else {
                land(arena, tick);
            }
        }

        private void land(Arena arena, int tick) {
            hitAt = tick;
            stoodAt = body().position();
            strikesBefore = strikes.size();
            shortenedFor = body().damageCooldownTime;
            healthBefore = body().getHealth();
            hitter.doHurtTarget(arena.level, body());
            healthAfter = body().getHealth();
        }

        private Outcome conclude(Arena arena) {
            boolean cooldownAsMeant = afterABlock ? shortenedFor > SHORTENED_ABOVE : shortenedFor == 0;
            double armour = body().getAttributeValue(Attributes.ARMOR);
            double resistance = body().getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            if (!cooldownAsMeant || healthBefore != healthAtFirst || armour <= 0.0 || resistance != 0.0) {
                answers.cannotStage(fmt("ticks left of the last hit's invulnerability %d, health %.2f and %.2f right"
                        + " before the hit, armour %.1f, knockback resistance %.1f", shortenedFor, healthAtFirst,
                        healthBefore, armour, resistance));
            }
            Vec3 line = stoodAt.subtract(hitter.position());
            Vec3 move = body().position().subtract(stoodAt);
            double length = Math.hypot(line.x, line.z);
            double pushed = (move.x * line.x + move.z * line.z) / length;
            double sideways = Math.abs(move.x * line.z - move.z * line.x) / length;
            double expected = afterABlock ? 0.0 : PUSH_BY_THE_RULE;
            double within = afterABlock ? NOT_MOVED : TOLERANCE;
            answers.record(fmt("pushed %.3f blocks away from the zombie that hit it, the rule gives %.3f (within %.2f),"
                    + " sideways %.3f (at most %.2f)", pushed, expected, within, sideways, MOST_SIDEWAYS),
                    Math.abs(pushed - expected) <= within && sideways <= MOST_SIDEWAYS);
            answers.record(fmt("moved at most %.4f in a tick of the last %d (under %.3f)", mostMoveWhileStill,
                    STILL_FOR, FollowChecks.NO_PROGRESS), mostMoveWhileStill < FollowChecks.NO_PROGRESS);
            answers.record(fmt("health %.2f to %.2f by the hit (less)", healthBefore, healthAfter),
                    healthAfter < healthBefore);
            int strikesAfter = strikes.size() - strikesBefore;
            answers.record(fmt("strikes after the hit %d (at least %d), lost its opponent %s (no)", strikesAfter,
                    LEAST_STRIKES_AFTER, yesNo(lostItsOpponent)), strikesAfter >= LEAST_STRIKES_AFTER
                    && !lostItsOpponent && opponent.isAlive());
            return finish(arena.level);
        }
    }
}
