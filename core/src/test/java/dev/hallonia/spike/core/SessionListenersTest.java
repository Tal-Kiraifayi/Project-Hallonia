package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** "Each is told of everything, in this order, whatever the ones before it threw; then the first throw goes on." */
class SessionListenersTest {
    private static final UUID ID = new UUID(0, 1);

    private final List<String> told = new ArrayList<>();
    private final SessionListeners<Owner, SessionMember> both =
            new SessionListeners<>(List.of(new Writes("first"), new Writes("second")));
    private boolean firstThrows;

    private final class Writes implements SessionListener<Owner, SessionMember> {
        private final String name;

        Writes(String name) {
            this.name = name;
        }

        private void write(String what) {
            told.add(name + " " + what);
            if (firstThrows && name.equals("first")) {
                throw new IllegalStateException("staged");
            }
        }

        @Override
        public void made(UUID id, SessionMember member, OwnerSeat<Owner> owner, Made how) {
            write("made " + how);
        }

        @Override
        public void ended(UUID id, Ended how) {
            write("ended " + how);
        }

        @Override
        public void waits(UUID id) {
            write("waits");
        }

        @Override
        public void isBack(UUID id) {
            write("is back");
        }

        @Override
        public void isPutAway(UUID id, long number) {
            write("is put away " + number);
        }

        @Override
        public void cameBack(UUID id) {
            write("came back");
        }

        @Override
        public void didNotCome(UUID id, Owner owner, KnownError why) {
            write("did not come " + why.code());
        }

        @Override
        public void leftWithNobody(UUID id) {
            write("left with nobody");
        }
    }

    @Test
    void eachIsToldOfEverythingInOrder() {
        both.made(ID, null, null, SessionListener.Made.JOINED);
        both.waits(ID);
        both.isBack(ID);
        both.isPutAway(ID, 3);
        both.cameBack(ID);
        both.ended(ID, SessionListener.Ended.LEFT);
        both.didNotCome(ID, null, KnownError.UNKNOWN);
        both.leftWithNobody(ID);
        assertEquals(List.of("first made JOINED", "second made JOINED", "first waits", "second waits", "first is back",
                "second is back", "first is put away 3", "second is put away 3", "first came back",
                "second came back", "first ended LEFT", "second ended LEFT", "first did not come unknown",
                "second did not come unknown", "first left with nobody", "second left with nobody"), told);
    }

    @Test
    void oneThatThrowsKeepsNothingFromTheNext() {
        firstThrows = true;
        assertThrows(IllegalStateException.class, () -> both.waits(ID));
        assertEquals(List.of("first waits", "second waits"), told);
    }
}
