package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.ItemLine;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import org.junit.jupiter.api.Test;

/**
 * Issue 201: an item in a line the owner is told is a translatable component with the item's translation key, so each
 * player reads the game's own name for it; the amount is plain text before it. The keys come from a stand-in here: the
 * game's own are asked on a server.
 */
class OwnerLinesTest {
    private static String keyOf(String id) {
        return id.equals("nothing") ? null : "item.test." + id;
    }

    @Test
    void anItemIsATranslatableComponentWithItsKeyAndTheAmountIsTextBeforeIt() {
        Component line = OwnerLines.component(ItemLine.of("Ranger crafted ").count(4, "oak_planks").then("."),
                OwnerLinesTest::keyOf);
        assertEquals("Ranger crafted 4 \u00d7 {item.test.oak_planks}.", OwnerLines.flat(line));
        TranslatableComponent item = line.children().stream().filter(TranslatableComponent.class::isInstance)
                .map(TranslatableComponent.class::cast).findFirst().orElseThrow();
        assertEquals("item.test.oak_planks", item.key());
        assertEquals("4 \u00d7 ", ((TextComponent) line.children().get(1)).content());
    }

    @Test
    void anIdTheGameHasNoItemForIsShownAsTheId() {
        Component line = OwnerLines.component(ItemLine.of("").item("nothing"), OwnerLinesTest::keyOf);
        assertEquals("nothing", OwnerLines.flat(line));
    }

    @Test
    void aListKeepsTheOrderOfItsItemsAndTheirAmounts() {
        ItemLine list = ItemLine.of("from ").count(3, "oak_planks").then(", ").count(2, "stick");
        assertEquals("from 3 \u00d7 {item.test.oak_planks}, 2 \u00d7 {item.test.stick}",
                OwnerLines.flat(OwnerLines.component(list, OwnerLinesTest::keyOf)));
    }
}
