package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.GiveOrderCall;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Every case of {@code ai/order-argument-cases.json}, the list of {@code give_order} argument cases held once for the
 * game and the evaluation stand-in, meets the game's own argument checks (loop contract, section 3): the file is read
 * with the reader the endpoint reads a call with ({@link GsonJson}), each case's inputs are split as a call's are
 * ({@link GiveOrderCall#read}), a word outside the list is {@code refused_unknown_word} as the loop refuses it, and the
 * word's arguments are checked by {@link Order#checked}, which the one entry point ({@link CompanionOrders}) calls for
 * {@code refused_bad_argument}. {@code model} is taken out by the call's split, so it never reaches the argument check.
 * The stand-in's side is {@code ai/evaluation/test_standin_endpoint.py}.
 */
class OrderArgumentCasesTest {
    private static final String UNKNOWN_WORD = "refused_unknown_word";
    private static final String BAD_ARGUMENT = "refused_bad_argument";
    private static final String PASSES = "passes_argument_checks";

    /** The outcome of the argument checks for one call's inputs, in the contract's order: the word, then its arguments. */
    private static String argumentChecks(Map<String, ?> inputs) {
        GiveOrderCall call = GiveOrderCall.read(inputs);
        if (call.word().isEmpty()) {
            return UNKNOWN_WORD;
        }
        return Order.checked(call.word().get(), call.arguments()).isPresent() ? PASSES : BAD_ARGUMENT;
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyCaseMeetsTheGamesArgumentChecksAsTheContractGives() throws IOException {
        String file = System.getProperty("hallonia.orderArgumentCases");
        assertNotNull(file, "the argument cases' path was not given (-Dhallonia.orderArgumentCases)");
        Map<String, Object> data = (Map<String, Object>) new GsonJson().parse(Files.readString(Path.of(file)));
        assertTrue(data.get("version") instanceof Long version && version >= 1, "'version' must be a whole number from 1");
        assertEquals(List.of(UNKNOWN_WORD, BAD_ARGUMENT, PASSES), data.get("outcomes"));
        List<Map<String, Object>> cases = (List<Map<String, Object>>) data.get("cases");
        assertFalse(cases == null || cases.isEmpty(), "the file has no case");
        List<String> disagreeing = new ArrayList<>();
        for (Map<String, Object> testCase : cases) {
            Map<String, ?> inputs = (Map<String, ?>) testCase.get("inputs");
            String answered = argumentChecks(inputs);
            if (!answered.equals(testCase.get("expected"))) {
                disagreeing.add(testCase.get("name") + ": inputs " + new GsonJson().write(inputs) + ", expected "
                        + testCase.get("expected") + ", the game answered " + answered);
            }
        }
        assertEquals(List.of(), disagreeing, "cases the game's argument checks answer otherwise");
    }
}
