package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/** A fake {@link Owner} for the tests: a place and a facing the test sets, and every line they are told. */
final class FakeOwner implements Owner {
    private final List<String> told = new ArrayList<>();
    private Position at;
    private Facing looks;
    private boolean sneaking;

    FakeOwner(Position at, Facing looks) {
        this.at = at;
        this.looks = looks;
    }

    void moveTo(Position where, Facing nowLooks) {
        at = where;
        looks = nowLooks;
    }

    void sneak(boolean nowSneaking) {
        sneaking = nowSneaking;
    }

    List<String> told() {
        return told;
    }

    @Override
    public Position position() {
        return at;
    }

    @Override
    public Facing facing() {
        return looks;
    }

    @Override
    public boolean isSneaking() {
        return sneaking;
    }

    @Override
    public void tell(String line) {
        told.add(line);
    }
}
