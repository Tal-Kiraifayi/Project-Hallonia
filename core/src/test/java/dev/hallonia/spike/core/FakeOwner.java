package dev.hallonia.spike.core;

/** A fake {@link Owner} for the tests: a place and a facing the test sets. */
final class FakeOwner implements Owner {
    private final Position at;
    private final Facing looks;

    FakeOwner(Position at, Facing looks) {
        this.at = at;
        this.looks = looks;
    }

    @Override
    public Position position() {
        return at;
    }

    @Override
    public Facing facing() {
        return looks;
    }
}
