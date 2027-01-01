package dev.hallonia.spike.core;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Several listeners where the session takes one: each is told of everything, in this order, whatever the ones before it
 * threw; then the first throw goes on to the session, which logs it.
 */
public record SessionListeners<O extends Owner, M extends SessionMember>(List<SessionListener<O, M>> each)
        implements SessionListener<O, M> {
    @Override
    public void made(UUID id, M member, OwnerSeat<O> owner, Made how) {
        tell(listener -> listener.made(id, member, owner, how));
    }

    @Override
    public void ended(UUID id, Ended how) {
        tell(listener -> listener.ended(id, how));
    }

    @Override
    public void waits(UUID id) {
        tell(listener -> listener.waits(id));
    }

    @Override
    public void isBack(UUID id) {
        tell(listener -> listener.isBack(id));
    }

    @Override
    public void isPutAway(UUID id, long number) {
        tell(listener -> listener.isPutAway(id, number));
    }

    @Override
    public void cameBack(UUID id) {
        tell(listener -> listener.cameBack(id));
    }

    @Override
    public void didNotCome(UUID id, O owner, KnownError why) {
        tell(listener -> listener.didNotCome(id, owner, why));
    }

    @Override
    public void leftWithNobody(UUID id) {
        tell(listener -> listener.leftWithNobody(id));
    }

    private void tell(Consumer<SessionListener<O, M>> what) {
        EachTried tried = new EachTried();
        each.forEach(listener -> tried.run(() -> what.accept(listener)));
        tried.passOn();
    }
}
