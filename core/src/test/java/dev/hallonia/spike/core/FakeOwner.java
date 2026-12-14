package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A fake {@link Owner} for the tests: a place and a facing the test sets. The rules under test here only read where
 * the owner is and which way they face, so being told a line fails the test.
 */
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

    @Override
    public boolean isSneaking() {
        return false;
    }

    @Override
    public void tell(String line) {
        fail("the owner was told \"" + line + "\" by a rule that tells nobody");
    }
}
