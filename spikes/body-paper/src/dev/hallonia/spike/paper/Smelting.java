package dev.hallonia.spike.paper;

import java.util.Set;

/**
 * What a furnace turns into one item, as plain data: every item id that smelts into {@code makes}, over
 * all the furnace recipes that do. One input item gives one result.
 */
record Smelting(String makes, Set<String> accepts) {
}
