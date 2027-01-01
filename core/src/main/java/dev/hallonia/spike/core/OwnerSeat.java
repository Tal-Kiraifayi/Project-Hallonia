package dev.hallonia.spike.core;

/**
 * The owner a companion of the session is given: it passes every ask on to the login it holds now. The companion and
 * all it is made of hold the seat, never a login, so a new login of the same owner takes the seat and the companion
 * answers them from then on.
 *
 * @param <O> the platform's own owner, which may answer more than the core asks ({@link #login})
 */
public final class OwnerSeat<O extends Owner> implements Owner {
    private O login;

    OwnerSeat(O login) {
        this.login = login;
    }

    void take(O newLogin) {
        login = newLogin;
    }

    /** The login in the seat now, for what only the platform asks. Ask each time: a new login may take the seat. */
    public O login() {
        return login;
    }

    @Override
    public Position position() {
        return login.position();
    }

    @Override
    public Facing facing() {
        return login.facing();
    }

    @Override
    public boolean isSneaking() {
        return login.isSneaking();
    }

    @Override
    public void tell(String line) {
        login.tell(line);
    }
}
