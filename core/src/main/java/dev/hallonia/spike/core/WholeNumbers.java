package dev.hallonia.spike.core;

/**
 * The one rule for a whole number in a range, as a settings file gives it, which both settings readers ask: the AI
 * loop's and the companion's. A whole number is what the file loaded as an Integer, Long, Short or Byte; a number with
 * a fraction, a text or a list is not, even if it reads as one. Both ends of the range are in it. Each reader keeps its
 * own words for what it refuses.
 */
public final class WholeNumbers {
    private WholeNumbers() {
    }

    /** True if {@code given} is a whole number from {@code lowest} to {@code highest}. */
    public static boolean isInRange(Object given, long lowest, long highest) {
        boolean whole = given instanceof Integer || given instanceof Long || given instanceof Short
                || given instanceof Byte;
        return whole && ((Number) given).longValue() >= lowest && ((Number) given).longValue() <= highest;
    }
}
