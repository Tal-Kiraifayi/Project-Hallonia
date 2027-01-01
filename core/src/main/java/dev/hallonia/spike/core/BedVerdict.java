package dev.hallonia.spike.core;

import dev.hallonia.spike.core.AskedOnce.Answer;

/**
 * What a companion does with the bed it stands beside, once it has been asked whether its owner may use it (issue 511,
 * beds). Other plugins' listeners run inside the question, so what they left is judged with the answer.
 *
 * <table>
 *   <caption>The rule, the first row that holds</caption>
 *   <tr><th>After the question</th><th>Verdict</th></tr>
 *   <tr><td>A no, whatever else has changed</td><td>{@link #CLOSED_FOR_THE_NIGHT}: not asked about again until the owner
 *       is up</td></tr>
 *   <tr><td>It is not going to that bed any more: dead, its body gone, or its sleep ended</td>
 *       <td>{@link #NOT_WANTED}: nothing is done with the answer</td></tr>
 *   <tr><td>The owner could not be asked</td><td>{@link #LEFT_FOR_THE_ROUND}: a no for now, and no refusal</td></tr>
 *   <tr><td>A yes, but the bed or the body is not as it was</td><td>{@link #LEFT_FOR_THE_ROUND}, as a bed that is
 *       taken on the way</td></tr>
 *   <tr><td>A yes, and all is as it was</td><td>{@link #LIE_DOWN}, on this tick: the yes is not kept</td></tr>
 * </table>
 */
public enum BedVerdict {
    LIE_DOWN,
    LEFT_FOR_THE_ROUND,
    CLOSED_FOR_THE_NIGHT,
    NOT_WANTED;

    /**
     * @param stillGoingThere the body is alive, and the sleep still asked for and on its way to that bed
     * @param asItWas the bed is still there, empty and facing the same way, the body where it stood, and no monster near
     */
    public static BedVerdict after(Answer answer, boolean stillGoingThere, boolean asItWas) {
        if (answer == Answer.NO) {
            return CLOSED_FOR_THE_NIGHT;
        }
        if (!stillGoingThere) {
            return NOT_WANTED;
        }
        return answer == Answer.YES && asItWas ? LIE_DOWN : LEFT_FOR_THE_ROUND;
    }
}
