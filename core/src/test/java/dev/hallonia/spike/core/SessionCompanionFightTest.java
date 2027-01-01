package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link SessionCompanion} and its part in fights. Expectations from the order of a tick of Paper's companion
 * ({@code DemoCompanion.tick}): the cooldown, the cubes' touch, a fight within the leash, otherwise following or
 * holding, and the pose last. Walking does not move the body, which stands at x 0.5 with its owner 6 blocks east.
 */
class SessionCompanionFightTest {
    private static final String WORLD = "world";
    private static final UUID ID = new UUID(0, 1);
    private static final Position HERE = new Position(WORLD, 0.5, 1.0, 0.5);

    private final FakeOwner owner = new FakeOwner(HERE.offset(6.0, 0.0, 0.0), new Facing(0.0F, 0.0F));
    private final List<FakeBody> made = new ArrayList<>();
    private final List<FakeFightingBody> fighters = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private final FakeFoe zombie = new FakeFoe("ZOMBIE", HERE, 2.0).afterTheCompanion();
    private Consumer<FakeBody> touch = body -> {
    };
    private CompanionSession<Owner, SessionCompanion<FakeBody>> session;

    @BeforeEach
    void joined() {
        zombie.health = 1000.0;
        SessionWords words = new SessionWords("Wren", "T|", JoinLines::welcome);
        Ground ground = new FakeGround().with(WORLD, new BlockWorld().floor(-40, -40, 40, 40));
        Function<String, BodyMaker<FakeBody>> bodies = name -> standing -> {
            made.add(new FakeBody(name, standing, new ArrayList<>()));
            return Optional.of(made.getLast());
        };
        session = new CompanionSession<>(words, SessionCompanion.maker(words, bodies, ground, WayTurns.unlimited(),
                (FakeBody body) -> {
                }, (OwnerSeat<Owner> seat) -> new FakeReturnWorld(seat), log::add),
                new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), SessionListener.none(), log::add,
                Duration.ZERO, () -> Instant.EPOCH);
        session.joined(ID, owner);
        made.getFirst().moveTo(new Standing(HERE, new Facing(0.0F, 0.0F)));
        log.clear();
    }

    private SessionCompanion<FakeBody> companion() {
        return session.companionOf(ID).orElseThrow();
    }

    /** Its part in fights, and a zombie 2 blocks off that is after it. */
    private FakeFightingBody fightsAZombie() {
        companion().fights(body -> {
            fighters.add(new FakeFightingBody(body.standing().at()));
            fighters.getLast().sees(zombie);
            return fighters.getLast();
        }, body -> touch.accept(body));
        return fighters.getLast();
    }

    private void tick() {
        made.getLast().lives();
        session.tick();
    }

    private long strikes() {
        return log.stream().filter(line -> line.contains("struck ZOMBIE")).count();
    }

    @Test
    void withNoPartInFightsItFollowsPastAMobThatIsAfterIt() {
        tick();
        assertEquals(Optional.of(Gait.WALKING), made.getLast().walks);
        assertEquals(Optional.empty(), companion().opponent());
    }

    @Test
    void theAttackerHasItsAttentionAndNotItsOwner() {
        FakeFightingBody fighter = fightsAZombie();
        owner.sneak(true);
        tick();
        assertEquals(Optional.empty(), made.getLast().walks, "its owner is 6 blocks off");
        assertEquals(Optional.of(zombie), companion().opponent());
        assertEquals(List.of("T|Wren|opponent ZOMBIE at 2.0 blocks",
                "T|Wren|struck ZOMBIE for 7.0, it has 993.0 left"), log);
        assertEquals(Pose.STANDING, made.getLast().pose(), "upright in a fight, though its owner sneaks");
        tick();
        assertTrue(fighter.shieldUp);
    }

    @Test
    void withNobodyLeftItLowersItsShieldAndFollows() {
        FakeFightingBody fighter = fightsAZombie();
        tick();
        tick();
        fighter.near.clear();
        tick();
        assertFalse(fighter.shieldUp);
        assertEquals(Optional.of(Gait.WALKING), made.getLast().walks);
        assertEquals(Optional.empty(), companion().opponent());
    }

    @Test
    void onHoldItFightsFromItsPost() {
        fightsAZombie();
        companion().order(Stance.Order.HOLD);
        zombie.at = HERE.offset(6.0, 0.0, 0.0);
        tick();
        assertEquals(Optional.empty(), made.getLast().walks, "a mob out of reach");
        assertEquals(0, strikes());
        zombie.at = HERE.offset(2.0, 0.0, 0.0);
        tick();
        assertEquals(1, strikes(), "in reach");
    }

    @Test
    void followingItClosesIn() {
        fightsAZombie();
        owner.moveTo(HERE.offset(1.0, 0.0, 0.0), new Facing(0.0F, 0.0F));
        zombie.at = HERE.offset(6.0, 0.0, 0.0);
        tick();
        assertEquals(Optional.of(Gait.WALKING), made.getLast().walks);
    }

    /** "A fight never pulls the companion further from its owner than this; past it, following wins." */
    @Test
    void pastTheLeashItFollowsAndFightsNothing() {
        FakeFightingBody fighter = fightsAZombie();
        tick();
        owner.moveTo(HERE.offset(17.0, 0.0, 0.0), new Facing(0.0F, 0.0F));
        tick();
        assertEquals(Optional.empty(), companion().opponent());
        assertFalse(fighter.shieldUp);
        assertTrue(made.getLast().walks.isPresent());
        assertEquals(1, strikes(), "the one within the leash");
    }

    @Test
    void aTouchThatKillsItEndsItsTick() {
        fightsAZombie();
        touch = FakeBody::killed;
        tick();
        assertEquals(0, strikes());
        assertEquals(Optional.empty(), made.getLast().walks);
    }

    @Test
    void lookingThatThrowsCountsAsNobodyAndAStrikeThatThrowsAsNoFight() {
        FakeFightingBody fighter = fightsAZombie();
        fighter.refusesToLook = true;
        tick();
        assertEquals(Optional.of(Gait.WALKING), made.getLast().walks, "looking threw");
        fighter.refusesToLook = false;
        fighter.refusesToSwing = true;
        tick();
        assertEquals(Optional.of(Gait.WALKING), made.getLast().walks, "the swing threw");
    }

    /** No tick comes while it waits for its owner's second login, nor once it is put away. */
    @Test
    void waitingItLowersItsShield() {
        FakeFightingBody fighter = fightsAZombie();
        tick();
        tick();
        assertTrue(fighter.shieldUp, "the scene");
        companion().pause();
        assertFalse(fighter.shieldUp);
    }

    /** "It outlives each body, so the strike cooldown carries over"; "a new body has no opponent yet". */
    @Test
    void aNewBodyFightsOnWithTheSameCooldownAndNoOpponent() {
        fightsAZombie();
        tick();
        made.getLast().goneWithItsChunk();
        log.clear();
        tick();
        assertEquals(2, fighters.size(), "its second body fights too");
        assertTrue(log.contains("T|Wren|opponent ZOMBIE at 2.0 blocks"), "noted again");
        assertEquals(0, strikes(), "struck a tick ago");
        for (int i = 0; i < 11; i++) {
            tick();
        }
        assertEquals(1, strikes());
    }

    @Test
    void aBodyThatSeesNobodyFightsNobody() {
        FightingBody<Foe> peaceful = FightingBody.seeingNobody();
        assertEquals(List.of(), peaceful.mobsWithin(100.0));
        assertThrows(IllegalStateException.class, peaceful::at);
    }
}
