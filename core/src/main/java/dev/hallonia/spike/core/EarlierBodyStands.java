package dev.hallonia.spike.core;

/** No body is made, as one of this owner's earlier companion still stands: {@link KnownError#EARLIER_BODY}. */
final class EarlierBodyStands extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    EarlierBodyStands() {
        super("a body of this owner's earlier companion is not out of the world yet");
    }
}
