package dev.hallonia.spike.core;

/**
 * The owner a companion of the session is given: it passes every ask on to the login it holds now. The companion and
 * all it is made of hold the seat, never a login, so a new login of the same owner takes the seat and the companion
 * answers them from then on.
 */
final class OwnerSeat implements Owner {
    private Owner login;

    OwnerSeat(Owner login) {
        this.login = login;
    }

    void take(Owner newLogin) {
        login = newLogin;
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
