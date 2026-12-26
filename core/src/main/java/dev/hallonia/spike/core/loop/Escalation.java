package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionEvents.Decision;
import java.util.Locale;
import java.util.Objects;

/**
 * Who is asked when the companion events table escalates (spike E-06, section 5, rows 6, 13 and 14, and its escalation
 * target: "the AI, as an event through the wait tool, when an AI session drives the bot; the owner, in chat, when none
 * does"). The table decides whether to escalate; this decides who is asked, in one method, {@link #whoIsAsked}, from
 * the table's answer and whether an AI drives the companion, and nothing the table did not decide (the Epic 0 design,
 * S0.2.3). The game carries the answer out.
 */
public final class Escalation {
    /** What the table was asked about, as the escalation needs it. */
    public sealed interface Raised {
        /** The event's name in lower case, for example {@code owner_far}: {@code no_row_matches}'s {@code what}. */
        String what();

        /** The table's event, with no more to carry. Not for an ended errand, which carries how it ended. */
        static Raised of(CompanionEvents.Event event) {
            return new Named(event.name().toLowerCase(Locale.ROOT));
        }

        /** An errand ended by its own tick, and how: row 6's {@code goal_finished} fields (loop contract, section 2). */
        record ErrandEnded(EventDetail.GoalFinished ending) implements Raised {
            public ErrandEnded {
                Objects.requireNonNull(ending, "ending");
            }

            @Override
            public String what() {
                return of(CompanionEvents.Event.ERRAND_ENDED).what();
            }
        }

        /** An order the owner gave in the game, typed or chosen on the request screen, that the triage table cannot weigh. */
        record TypedOrder(String word) implements Raised {
            public TypedOrder {
                Objects.requireNonNull(word, "word");
            }

            @Override
            public String what() {
                return of(CompanionEvents.Event.NEW_ORDER).what();
            }
        }

        /** Any other event, by its name. */
        record Named(String what) implements Raised {
            public Named {
                Objects.requireNonNull(what, "what");
            }
        }
    }

    /** Who is asked, and with what. */
    public sealed interface Asked {
        /**
         * The AI, as an event through the wait tool. {@code withNoAi} is who would be asked instead should the AI go
         * before the event is delivered (loop contract, N7 and section 6): only row 14 has one, and every other event
         * asks nobody. It is never sent; the loop keeps it with the queued event ({@link QueuedEvent}).
         */
        record TheAi(EventDetail event, Asked withNoAi) implements Asked {
            public TheAi {
                Objects.requireNonNull(event, "event");
                Objects.requireNonNull(withNoAi, "withNoAi");
                if (withNoAi instanceof TheAi) {
                    throw new IllegalArgumentException("with no AI, row 14 cannot ask the AI");
                }
            }

            /** An event whose no-AI answer is nobody (every kind but row 14's). */
            public TheAi(EventDetail event) {
                this(event, new Nobody());
            }
        }

        /** The owner, in chat, with the line an order the triage table cannot weigh has always had. */
        record TheOwner(String orderWord) implements Asked {
        }

        /** Nobody. */
        record Nobody() implements Asked {
        }
    }

    private static final Asked NOBODY = new Asked.Nobody();

    private Escalation() {
    }

    /**
     * Who is asked about what the table answered. Only the table's three escalating answers ask anyone:
     * <ul>
     *   <li>"Escalate: goal finished" (row 6): the AI gets {@code goal_finished} with how the errand ended.</li>
     *   <li>"Escalate: timer" (row 13): the AI gets {@code timer}.</li>
     *   <li>"Escalate" (row 14, no row matches): the AI gets {@code no_row_matches}, its {@code what} the event's
     *   name. The answer keeps who would be asked with no AI, for an AI that goes before the event is delivered
     *   (loop contract, N7).</li>
     * </ul> With no AI driving the companion (open point f2; decision 28, extended to rows 6, 13 and 14 by the Epic 0
     * design's S0.2.3 (Proposed), for a companion the calls do not act on), rows 6 and 13 ask nobody; row 14 goes to
     * the owner in chat as today's ask-the-owner does, which is for an order word the triage table cannot weigh, and
     * for any other event asks nobody: its one line in the server's log is written where the table is asked, whoever is
     * asked (E-06, row 14: "today {@code ASK_OWNER} for orders only, and for the other events one line in the server's
     * log"). Every other answer is the companion's own to carry out (rows 1 to 5a) and asks nobody.
     *
     * <p>Nothing here asks where the companion is: an errand cannot end by its own tick while they are away, since with no
     * body their tick returns before any work.
     *
     * @param decision the table's answer, as it gave it
     * @param raised what the table was asked about
     * @param driven whether an AI drives this companion ({@link Loop#drives})
     * @throws IllegalArgumentException for "escalate: goal finished" about anything but an ended errand
     */
    public static Asked whoIsAsked(Decision decision, Raised raised, boolean driven) {
        return switch (decision) {
            case ESCALATE_GOAL_FINISHED -> goalFinished(raised, driven);
            case ESCALATE_TIMER -> driven ? new Asked.TheAi(new EventDetail.Timer()) : NOBODY;
            case NO_ROW -> driven
                    ? new Asked.TheAi(new EventDetail.NoRowMatches(raised.what()), noRowWithNoAi(raised))
                    : noRowWithNoAi(raised);
            case USE_TRIAGE, SET_JOB_ASIDE, STOP_JOB_FOR_GOOD, CARRY_ON, START_NEXT, TAKE_UP_OLDEST_NEAR, WAIT_FOR_OWNER_NEAR ->
                    NOBODY;
        };
    }

    private static Asked goalFinished(Raised raised, boolean driven) {
        if (!(raised instanceof Raised.ErrandEnded ended)) {
            throw new IllegalArgumentException("\"escalate: goal finished\" is the answer to an ended errand, not " + raised);
        }
        return driven ? new Asked.TheAi(ended.ending()) : NOBODY;
    }

    private static Asked noRowWithNoAi(Raised raised) {
        return raised instanceof Raised.TypedOrder order ? new Asked.TheOwner(order.word()) : NOBODY;
    }
}
