package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * A companion of the session that was killed comes back in one new body, and an owner who leaves, joins again, changes
 * world or has a second login meanwhile, or a server that stops, never leaves two. Where it comes back and what holds
 * it is {@link RespawnTest}'s. The lines are the owner's words, written out.
 */
class CompanionSessionReturnTest {
    private static final String WORLD = "world";
    private static final String NETHER = "nether";
    private static final UUID ID = UUID.nameUUIDFromBytes("returns".getBytes(StandardCharsets.UTF_8));
    private static final UUID OTHER_ID = UUID.nameUUIDFromBytes("another".getBytes(StandardCharsets.UTF_8));
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private static final Standing BED = new Standing(new Position(WORLD, 10.5, 1.0, 0.5), NORTH);
    /** From the first tick dead: 5 seconds, then the tick that tries. */
    private static final int BACK_AFTER = 101;
    /** Ticks dead when something happens to its owner, and the ticks from then until it is back. */
    private static final int MEANWHILE = 50;
    private static final int THE_REST = BACK_AFTER - MEANWHILE;
    private static final int A_SECOND = 20;
    private static final String WELCOME = "Wren is your companion.";
    private static final String KILLED = "Wren was killed. They come back at your bed in 5 seconds, once no monster is"
            + " within 10 blocks there.";
    private static final String BACK = "Wren is resurrected now at your bed.";
    private static final String TICK_THREW = "T|Wren|its tick threw";

    private final List<String> log = new ArrayList<>();
    private final List<FakeBody> made = new ArrayList<>();
    private final List<FakeReturnWorld> returns = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(new Position(WORLD, 0.5, 1.0, 0.5), NORTH);
    private final SessionWords words = new SessionWords("Wren", "T|", JoinLines::welcome);
    private final Ground ground = new FakeGround().with(WORLD, new BlockWorld().floor(-20, -20, 20, 20))
            .with(NETHER, new BlockWorld().floor(-20, -20, 20, 20));
    private final Function<String, BodyMaker<FakeBody>> bodies = name -> this::bodyAt;
    private final MemberMaker<Owner, SessionCompanion<FakeBody>> maker = SessionCompanion.maker(words, bodies, ground,
            WayTurns.unlimited(), (FakeBody body) -> {
            }, this::returnFor, log::add);
    private final CompanionSession<Owner, SessionCompanion<FakeBody>> session = new CompanionSession<>(words, maker,
            new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), SessionListener.none(), log::add,
            Duration.ZERO, () -> Instant.EPOCH);

    private Optional<FakeBody> bodyAt(Standing standing) {
        made.add(new FakeBody("body " + (made.size() + 1), standing, new ArrayList<>()));
        return Optional.of(made.getLast());
    }

    private ReturnWorld returnFor(OwnerSeat<Owner> seat) {
        returns.add(new FakeReturnWorld(seat).sleptIn(BED));
        return returns.getLast();
    }

    private void tickTimes(int times) {
        for (int i = 0; i < times; i++) {
            session.tick();
        }
    }

    /** The companion joined and was killed, and this many ticks have passed since. */
    private void deadFor(int ticks) {
        session.joined(ID, owner);
        made.getFirst().killed();
        tickTimes(ticks);
    }

    private List<FakeBody> inTheWorld() {
        return made.stream().filter(FakeBody::isInTheWorld).toList();
    }

    @Test
    void killedItComesBackInOneNewBodyAtItsOwnersBed() {
        deadFor(BACK_AFTER - 1);
        assertEquals(1, made.size(), "bodies made before the 5 seconds were over");
        tickTimes(1);
        assertAll(
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertEquals(2, made.size(), "bodies made"),
                () -> assertEquals(BED, made.getLast().standing()),
                () -> assertEquals(FakeBody.GREATEST_HEALTH, made.getLast().health(), "its health"),
                () -> assertSame(made.getLast(), session.companionOf(ID).orElseThrow().body().orElse(null)),
                () -> assertEquals(List.of(WELCOME, KILLED, BACK), owner.told()));
    }

    /** Given while it is dead, as on Paper (N4): its owner far from the bed it comes back at, it stands there. */
    @Test
    void anOrderToHoldGivenWhileItIsDeadIsKeptOverTheReturn() {
        deadFor(MEANWHILE);
        SessionCompanion<FakeBody> companion = session.companionOf(ID).orElseThrow();
        assertEquals(Optional.empty(), companion.whyNoOrderIsTaken(), "it takes the order");
        companion.order(Stance.Order.HOLD);
        tickTimes(THE_REST);
        assertEquals(2, made.size(), "the scene: it is back");
        made.getLast().lives();
        tickTimes(1);
        assertEquals(Optional.empty(), made.getLast().walks, "on hold");
        companion.order(Stance.Order.FOLLOW);
        made.getLast().lives();
        tickTimes(1);
        assertTrue(made.getLast().walks.isPresent(), "following, 10 blocks from its owner");
    }

    @Test
    void killedAgainItComesBackAgain() {
        deadFor(BACK_AFTER);
        made.getLast().killed();
        tickTimes(BACK_AFTER);
        assertAll(
                () -> assertEquals(3, made.size(), "bodies made"),
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertEquals(List.of(WELCOME, KILLED, BACK, KILLED, BACK), owner.told()));
    }

    /** An owner who leaves ends the return with their visit; the next join is beside them, with one body. */
    @Test
    void anOwnerWhoLeavesWhileItIsDeadHasNoBodyLeftAndOneBesideThemWhenTheyJoinAgain() {
        deadFor(MEANWHILE);
        session.left(ID);
        tickTimes(2 * BACK_AFTER);
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made while they are away"),
                () -> assertEquals(List.of(), inTheWorld(), "the bodies in the world while they are away"));
        session.joined(ID, owner);
        tickTimes(2 * BACK_AFTER);
        assertAll(
                () -> assertEquals(2, made.size(), "bodies made"),
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertTrue(made.getLast().standing().at().squaredDistanceTo(owner.position()) <= 9.0,
                        "beside them: " + made.getLast().standing()),
                () -> assertEquals(List.of(WELCOME, KILLED, WELCOME), owner.told()));
    }

    /** Killed, and its owner leaves before its next tick, so that no return has begun. */
    @Test
    void anOwnerWhoLeavesInTheTickItIsKilledLeavesNoBody() {
        deadFor(0);
        session.left(ID);
        tickTimes(BACK_AFTER);
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made"),
                () -> assertEquals(List.of(), inTheWorld(), "the bodies in the world"));
    }

    @Test
    void aSecondLoginWhileItIsDeadHearsThatItIsBackAndThereIsOneBody() {
        deadFor(MEANWHILE);
        FakeOwner again = new FakeOwner(owner.position(), NORTH);
        session.joined(ID, again);
        tickTimes(THE_REST);
        assertAll(
                () -> assertEquals(2, made.size(), "bodies made"),
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertFalse(owner.told().contains(BACK), "the first login told"),
                () -> assertEquals(BACK, again.told().getLast(), "the second login told"));
    }

    @Test
    void anOwnerWhoGoesToTheNetherWhileItIsDeadHasItBesideThemThere() {
        deadFor(MEANWHILE);
        owner.moveTo(new Position(NETHER, 5.5, 1.0, 5.5), NORTH);
        returns.getLast().ownerInNetherOrEnd();
        tickTimes(THE_REST);
        assertAll(
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertEquals(2, made.size(), "bodies made"),
                () -> assertEquals(NETHER, made.getLast().standing().at().world()),
                () -> assertEquals("Wren is resurrected now at your side.", owner.told().getLast()));
    }

    /** Its owner dies too: that does not hold it, and it comes back at their bed. */
    @Test
    void anOwnerWhoDiesWhileItIsDeadHasItBackAtTheirBed() {
        deadFor(MEANWHILE);
        returns.getLast().ownerDead(true);
        tickTimes(THE_REST);
        assertAll(
                () -> assertEquals(List.of(made.getLast()), inTheWorld(), "the bodies in the world"),
                () -> assertEquals(BED, made.getLast().standing()));
    }

    @Test
    void aServerThatStopsWhileItIsDeadLeavesNoBodyAndMakesNone() {
        deadFor(MEANWHILE);
        session.stopping();
        tickTimes(BACK_AFTER);
        assertAll(
                () -> assertEquals(1, made.size(), "bodies made"),
                () -> assertEquals(List.of(), inTheWorld(), "the bodies in the world"));
    }

    /** What a try throws is one trouble of this companion: another owner's goes on, and this one is back later. */
    @Test
    void aReturnThatThrowsEndsNothingElseAndIsTriedAgain() {
        deadFor(BACK_AFTER - 1);
        FakeOwner other = new FakeOwner(new Position(WORLD, -10.5, 1.0, 0.5), NORTH);
        session.joined(OTHER_ID, other);
        FakeBody othersBody = made.getLast();
        returns.getFirst().throwWhenAskedForTheRespawnPoint(true);
        other.sneak(true);
        tickTimes(1 + 2 * A_SECOND);
        assertAll(
                () -> assertEquals(2, made.size(), "bodies made while it throws"),
                () -> assertEquals(1, log.stream().filter(line -> line.startsWith(TICK_THREW)).count(),
                        "the trouble logged: " + log),
                () -> assertTrue(othersBody.isInTheWorld(), "the other owner's body in the world"),
                () -> assertEquals(Pose.SNEAKING, othersBody.pose(), "the other owner's companion goes on"));
        returns.getFirst().throwWhenAskedForTheRespawnPoint(false);
        tickTimes(A_SECOND);
        assertAll(
                () -> assertEquals(3, made.size(), "bodies made"),
                () -> assertEquals(BED, made.getLast().standing()),
                () -> assertEquals(BACK, owner.told().getLast()));
    }
}
