package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.SecondLoginWait.Login;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Whether a leaving player's id is one a waiting login of the same account is about to take over. */
class SecondLoginWaitTest {
    private static final Set<String> ACCEPTED = Set.of("WAITING_FOR_DUPE_DISCONNECT", "VERIFYING");
    private static final UUID LEAVING = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static boolean found(UUID leaving, Login... logins) {
        return SecondLoginWait.isSecondLogin(leaving, List.of(logins), ACCEPTED);
    }

    private static Login login(String state, UUID id) {
        return new Login(state, Optional.ofNullable(id));
    }

    @Test
    void aLoginWaitingForTheDuplicatesDisconnectWithTheSameIdIsASecondLogin() {
        assertTrue(found(LEAVING, login("WAITING_FOR_DUPE_DISCONNECT", LEAVING)));
    }

    /** The old connection was already closed: the logout comes before the new login's state is set. */
    @Test
    void aLoginStillVerifyingWithTheSameIdIsASecondLogin() {
        assertTrue(found(LEAVING, login("VERIFYING", LEAVING)));
    }

    @Test
    void aLoginInAnyOtherStateIsNot() {
        for (String state : List.of("HELLO", "KEY", "AUTHENTICATING", "NEGOTIATING", "PROTOCOL_SWITCHING",
                "ACCEPTED")) {
            assertFalse(found(LEAVING, login(state, LEAVING)), state);
        }
    }

    @Test
    void aWaitingLoginOfAnotherIdIsNot() {
        assertFalse(found(LEAVING, login("WAITING_FOR_DUPE_DISCONNECT", OTHER)));
    }

    @Test
    void aWaitingLoginWithNoProfileYetIsNot() {
        assertFalse(found(LEAVING, login("WAITING_FOR_DUPE_DISCONNECT", null)));
    }

    @Test
    void noLoginsIsNot() {
        assertFalse(found(LEAVING));
    }

    @Test
    void oneMatchAmongSeveralLoginsIsEnough() {
        assertTrue(found(LEAVING, login("WAITING_FOR_DUPE_DISCONNECT", OTHER), login("HELLO", LEAVING),
                login("WAITING_FOR_DUPE_DISCONNECT", LEAVING)));
    }

    @Test
    void noAcceptedStateIsNone() {
        assertFalse(SecondLoginWait.isSecondLogin(LEAVING,
                List.of(login("WAITING_FOR_DUPE_DISCONNECT", LEAVING)), Set.of()));
    }
}
