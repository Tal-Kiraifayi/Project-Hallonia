package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.AskedDoor.Now;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link AskedDoor}. Expectations from docs/doors-and-gates-design.md, D3 ("Not now") and D6. */
class AskedDoorTest {
    private final List<String> done = new ArrayList<>();
    private boolean canBeAsked = true;
    private boolean allowed = true;
    private Now now = Now.SHUT;
    /** What another plugin does inside the question. */
    private Runnable duringTheQuestion = () -> { };
    private final AskedDoor door = new AskedDoor() {
        @Override
        public boolean canBeAskedNow() {
            return canBeAsked;
        }

        @Override
        public boolean mayUse() {
            done.add("asked");
            duringTheQuestion.run();
            return allowed;
        }

        @Override
        public Now look() {
            return now;
        }

        @Override
        public void swingOpen() {
            done.add("opened");
            now = Now.OPEN;
        }

        @Override
        public String data() {
            return now.name();
        }
    };

    @Test
    void anAllowedDoorIsAskedAboutOnceAndOpened() {
        assertEquals(Doors.Opening.opened("OPEN"), door.openAsItsOwner());
        assertEquals(List.of("asked", "opened"), done);
    }

    @Test
    void aForbiddenDoorStaysShut() {
        allowed = false;
        assertEquals(Doors.Opening.FORBIDDEN, door.openAsItsOwner());
        assertEquals(List.of("asked"), done);
    }

    @Test
    void nobodyIsAskedWhileTheOwnerCannotBe() {
        canBeAsked = false;
        assertEquals(Doors.Opening.NOT_NOW, door.openAsItsOwner());
        assertEquals(List.of(), done);
    }

    /** BlockLocker cancels the click and opens the door itself. */
    @Test
    void aDoorThatStandsOpenAfterANoIsOpenAndNotMovedAgain() {
        allowed = false;
        duringTheQuestion = () -> now = Now.OPEN;
        assertEquals(Doors.Opening.opened("OPEN"), door.openAsItsOwner());
        assertEquals(List.of("asked"), done);
    }

    @Test
    void aDoorThatIsGoneAfterTheQuestionIsNotOpenedAndNotRefused() {
        duringTheQuestion = () -> now = Now.GONE;
        assertEquals(Doors.Opening.NOT_NOW, door.openAsItsOwner());
        assertEquals(List.of("asked"), done);
    }

    @Test
    void anOwnerWhoWentWhileTheyWereAskedHasRefusedNothing() {
        allowed = false;
        duringTheQuestion = () -> canBeAsked = false;
        assertEquals(Doors.Opening.NOT_NOW, door.openAsItsOwner());
        assertEquals(List.of("asked"), done);
    }
}
