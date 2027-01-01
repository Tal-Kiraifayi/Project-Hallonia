package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link SessionCompanion} and what it carries ({@link Carried}): when it is dressed, and when its pack shuts. */
class SessionCompanionCarriesTest {
    private static final String WORLD = "world";
    private static final UUID ID = new UUID(0, 1);
    private static final Standing HERE = new Standing(new Position(WORLD, 0.5, 1.0, 0.5), new Facing(0.0F, 0.0F));

    private final FakeOwner owner = new FakeOwner(HERE.at(), HERE.facing());
    private final List<FakeBody> made = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private final Pack pack = new Pack();
    private CompanionSession<Owner, SessionCompanion<FakeBody>> session;

    /** Which bodies it dressed, and whether its owner may use it. */
    private static final class Pack implements Carried<FakeBody> {
        private final List<FakeBody> dressed = new ArrayList<>();
        private boolean open = true;
        private boolean throwing;

        @Override
        public void dress(FakeBody body) {
            if (throwing) {
                throw new IllegalStateException("dressing throws");
            }
            dressed.add(body);
        }

        @Override
        public boolean wasClicked() {
            return false;
        }

        @Override
        public void opens() {
            open = true;
        }

        @Override
        public void shuts() {
            open = false;
        }
    }

    @BeforeEach
    void joined() {
        SessionWords words = new SessionWords("Wren", "T|", JoinLines::welcome);
        Ground ground = new FakeGround().with(WORLD, new BlockWorld().floor(-40, -40, 40, 40));
        session = new CompanionSession<>(words, SessionCompanion.maker(words, name -> standing -> {
            made.add(new FakeBody(name, standing, new ArrayList<>()));
            return Optional.of(made.getLast());
        }, ground, WayTurns.unlimited(), (FakeBody body) -> {
        }, (OwnerSeat<Owner> seat) -> new FakeReturnWorld(seat).sleptIn(HERE), log::add),
                new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), SessionListener.none(), log::add,
                Duration.ZERO, () -> Instant.EPOCH);
        session.joined(ID, owner);
        companion().carries(pack);
    }

    private SessionCompanion<FakeBody> companion() {
        return session.companionOf(ID).orElseThrow();
    }

    @Test
    void theBodyThatIsThereIsDressedAtOnce() {
        assertEquals(List.of(made.getFirst()), pack.dressed);
    }

    @Test
    void aLivingBodyIsDressedInEachTick() {
        made.getFirst().lives();
        session.tick();
        made.getFirst().lives();
        session.tick();
        assertEquals(3, pack.dressed.size());
    }

    @Test
    void theBodyAfterADeathIsDressedToo() {
        made.getFirst().killed();
        for (int tick = 0; tick < 200 && made.size() == 1; tick++) {
            session.tick();
        }
        assertEquals(2, made.size());
        assertNotSame(made.getFirst(), made.getLast());
        assertEquals(made.getLast(), pack.dressed.getLast());
        assertTrue(pack.open, "a death shuts nothing");
    }

    @Test
    void dressingThatThrowsStopsNeitherTheWalkNorTheTick() {
        owner.moveTo(new Position(WORLD, 6.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
        made.getFirst().moveTo(HERE);
        pack.throwing = true;
        made.getFirst().lives();
        session.tick();
        assertEquals(Optional.of(Gait.WALKING), made.getFirst().walks);
    }

    @Test
    void itShutsAsItsOwnerLeaves() {
        session.left(ID);
        assertFalse(pack.open);
    }

    @Test
    void itShutsAsItLeavesByItselfAndOpensAsItComesBack() {
        session.putAway(ID, new PutAwayLines("not yet", "away"));
        assertFalse(pack.open);
        session.comeBack(ID, session.putAwayNumber(ID).orElseThrow());
        assertTrue(pack.open);
    }
}
