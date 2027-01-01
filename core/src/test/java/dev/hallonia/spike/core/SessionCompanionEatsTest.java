package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link SessionCompanion} and its food ({@link Nourishment}): when it eats, when a meal ends, and what is stored. */
class SessionCompanionEatsTest {
    private static final String WORLD = "world";
    private static final UUID ID = new UUID(0, 1);
    private static final Standing HERE = new Standing(new Position(WORLD, 0.5, 1.0, 0.5), new Facing(0.0F, 0.0F));

    private final FakeOwner owner = new FakeOwner(HERE.at(), HERE.facing());
    private final List<FakeBody> made = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private final FakeMealGame game = new FakeMealGame();
    private final Pack pack = new Pack();
    private CompanionSession<Owner, SessionCompanion<FakeBody>> session;
    private Nourishment<FakeBody, String> nourishment;

    private static final class Pack implements Carried<FakeBody> {
        private int dressings;
        private boolean clicked;

        @Override
        public void dress(FakeBody body) {
            dressings++;
        }

        @Override
        public boolean wasClicked() {
            boolean was = clicked;
            clicked = false;
            return was;
        }

        @Override
        public void opens() {
        }

        @Override
        public void shuts() {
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
                Duration.ofSeconds(10), () -> Instant.EPOCH);
        session.joined(ID, owner);
        companion().carries(pack);
        nourishment = eats(companion());
    }

    private Nourishment<FakeBody, String> eats(SessionCompanion<FakeBody> companion) {
        return companion.eats(game, game, body -> {
            game.health = body.health();
            return game;
        });
    }

    private SessionCompanion<FakeBody> companion() {
        return session.companionOf(ID).orElseThrow();
    }

    private void tick() {
        made.getLast().lives();
        session.tick();
    }

    private void beginsToEatBread() {
        game.pack.add("bread");
        nourishment.hunger().set(10, 0.0F);
        tick();
        assertEquals("bread", game.hand, "the scene");
    }

    @Test
    void hungryItEatsAndIsNotDressedMeanwhile() {
        beginsToEatBread();
        int before = pack.dressings;
        tick();
        assertEquals(before, pack.dressings);
        game.mealRunsOut();
        tick();
        assertEquals(15, nourishment.hunger().foodLevel());
        assertEquals("sword", game.hand);
    }

    @Test
    void aClickInItsPackEndsTheMeal() {
        beginsToEatBread();
        nourishment.hunger().set(20, 0.0F);
        pack.clicked = true;
        int before = pack.dressings;
        tick();
        assertEquals(List.of("bread"), game.pack);
        assertEquals(before + 1, pack.dressings);
    }

    @Test
    void tooHungryItDoesNotSprint() {
        Steering steering = companion().steering().orElseThrow();
        owner.moveTo(new Position(WORLD, 20.5, 1.0, 0.5), new Facing(0.0F, 0.0F));
        nourishment.hunger().set(7, 0.0F);
        tick();
        assertTrue(steering.isSprinting());
        nourishment.hunger().set(6, 0.0F);
        tick();
        assertFalse(steering.isSprinting());
        assertTrue(steering.isWalking());
    }

    @Test
    void aHitCostsWhatItsDamageSays() {
        game.health = 18.0;
        tick();
        assertEquals(0.1F, nourishment.hunger().exhaustion(), 0.0001F);
    }

    @Test
    void aDeathEndsTheMealAndItComesBackFed() {
        beginsToEatBread();
        made.getFirst().killed();
        session.tick();
        assertEquals(List.of("bread"), game.pack);
        assertEquals(KeptCondition.fed(List.of()), nourishment.condition(), "stored as it will come back");
        for (int tick = 0; tick < 200 && made.size() == 1; tick++) {
            session.tick();
        }
        assertEquals(2, made.size());
        assertEquals(20, nourishment.hunger().foodLevel());
        assertEquals(5.0F, nourishment.hunger().saturation());
    }

    @Test
    void whatIsStoredHoldsThePieceInItsHand() {
        beginsToEatBread();
        made.getFirst().hurtTo(7.0);
        assertEquals(new KeptCondition<>(List.of("bread"), 10, 0.0, OptionalDouble.of(7.0)), nourishment.condition());
    }

    @Test
    void itIsAsItWent() {
        nourishment.isAsItWent(new KeptCondition<>(List.of("bread"), 12, 3.0, OptionalDouble.of(7.0)));
        assertEquals(7.0, made.getFirst().health());
        assertEquals(new KeptCondition<>(List.of("bread"), 12, 3.0, OptionalDouble.of(7.0)), nourishment.condition());
        tick();
        assertEquals(List.of(), owner.told().stream().filter(line -> line.contains("hungry")).toList());
    }

    @Test
    void aStoredHealthOfNoneKillsNobody() {
        nourishment.isAsItWent(new KeptCondition<>(List.of(), 20, 5.0, OptionalDouble.of(0.0)));
        assertEquals(20.0, made.getFirst().health());
    }

    @Test
    void aNewLoginsRecordHasTheWordButForTheHealth() {
        beginsToEatBread();
        made.getFirst().hurtTo(7.0);
        nourishment.becomes(new KeptCondition<>(List.of("stew"), 20, 5.0, OptionalDouble.of(20.0)));
        assertEquals(new KeptCondition<>(List.of("stew"), 20, 5.0, OptionalDouble.of(7.0)), nourishment.condition());
    }

    @Test
    void waitingForASecondLoginItEatsNoMore() {
        beginsToEatBread();
        session.leftForSecondLogin(ID);
        assertEquals(List.of("bread"), game.pack);
        assertFalse(game.using);
    }

    @Test
    void asItsOwnerLeavesAPieceWithNoRoomInThePackGoesToThem() {
        beginsToEatBread();
        game.rows = 0;
        List<String> taken = new ArrayList<>();
        nourishment.stopEatingAndGive((piece, refused) -> {
            taken.add(piece);
            return PutAwayLines.Place.INVENTORY;
        });
        assertEquals(List.of("bread"), taken);
        assertEquals(List.of(), nourishment.condition().beside());
        assertEquals("Wren's pack is full: what was left of their meal is in your inventory.", owner.told().getLast());
    }

    @Test
    void whatItsOwnerDoesNotTakeIsKeptBesideThePackOnce() {
        beginsToEatBread();
        game.rows = 0;
        nourishment.stopEatingAndGive((piece, refused) -> {
            throw new IllegalStateException("gone");
        });
        assertEquals(List.of("bread"), nourishment.condition().beside());
        assertEquals("Wren's pack is full: what was left of their meal could not be put anywhere: they keep it.",
                owner.told().getLast());
    }

    @Test
    void theOneThatTakesItsPlaceGoesOnWithItsHunger() {
        nourishment.hunger().set(9, 2.0F);
        nourishment.hunger().exhaust(1.5F);
        Nourishment<FakeBody, String> next = eats(companion());
        next.takesOver(nourishment);
        assertEquals(9, next.hunger().foodLevel());
        assertEquals(1.5F, next.hunger().exhaustion());
    }
}
