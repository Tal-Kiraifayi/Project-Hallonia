package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Every outcome's and every effect's name, written out as the loop contract's section 3 writes it, in that order: a name
 * the AI reads cannot change without this test changing with it.
 */
class OutcomeNamesTest {
    @Test
    void everyOutcomeIsNamedAsTheContractNamesIt() {
        assertEquals(List.of(
                        "refused_no_companion",
                        "refused_more_than_one_companion",
                        "refused_unknown_event",
                        "refused_second_order",
                        "refused_stale",
                        "refused_unknown_word",
                        "refused_bad_argument",
                        "refused_unloaded",
                        "refused_not_arrived",
                        "refused_pack_not_saved",
                        "done",
                        "started",
                        "starts_after_unit",
                        "refused_backlog_full",
                        "refused_items_in_doubt",
                        "resumed",
                        "nothing_waiting",
                        "busy",
                        "waiting_out_of_range",
                        "no_change"),
                Arrays.stream(Outcome.values()).map(Outcome::wire).toList());
    }

    @Test
    void everyEffectIsNamedAsTheContractNamesIt() {
        assertEquals(List.of(
                        "job_set_aside",
                        "job_stopped",
                        "waiting_errand_set_aside",
                        "waiting_errand_dropped",
                        "told_out_of_range"),
                Arrays.stream(Effect.values()).map(Effect::wire).toList());
    }
}
