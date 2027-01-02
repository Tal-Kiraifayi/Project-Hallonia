package dev.hallonia.spike.paper.pack;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.WritableBookContent;
import io.papermc.paper.text.Filtered;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * A copy of the Book of Life: a written book, which no villager or trader wants, that holds a writable book's pages, so
 * that its owner can write in it. It is known by our mark with its owner's id, never by its name or its text.
 *
 * @platform.paper book-item: ItemStack#setData with DataComponentTypes.WRITABLE_BOOK_CONTENT on a WRITTEN_BOOK, the mark
 *     in the item's persistent data. Tested on Paper in server run 199 at a0906d39 (life_book_is_wanted_by_nobody).
 * @platform.neoforge book-item: Not built: the mod keeps no decision log, so it has no Book of Life.
 */
public final class LifeBookItem {
    private static final NamespacedKey MARK = new NamespacedKey("hallonia", "book");

    private LifeBookItem() {
    }

    public static ItemStack copyFor(UUID ownerId, String title, List<String> pages) {
        ItemStack copy = new ItemStack(Material.WRITTEN_BOOK);
        copy.editMeta(meta -> {
            meta.displayName(Component.text(title).decoration(TextDecoration.ITALIC, false));
            meta.getPersistentDataContainer().set(MARK, PersistentDataType.STRING, ownerId.toString());
        });
        copy.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        // A written book has empty signed content by default, and the game copies any such book by crafting.
        copy.unsetData(DataComponentTypes.WRITTEN_BOOK_CONTENT);
        return with(pages, copy);
    }

    /** The same item with these pages; its name and every other piece of data stay. */
    public static ItemStack with(List<String> pages, ItemStack copy) {
        ItemStack renewed = copy.clone();
        renewed.setData(DataComponentTypes.WRITABLE_BOOK_CONTENT,
                WritableBookContent.writeableBookContent().addPages(pages));
        return renewed;
    }

    /** Whose companion's book this is a copy of; empty for anything else, an ordinary book of the same name too. */
    public static Optional<UUID> ownerOf(ItemStack item) {
        if (item == null || item.getType() != Material.WRITTEN_BOOK
                || !item.hasData(DataComponentTypes.WRITABLE_BOOK_CONTENT)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(item.getPersistentDataContainer().get(MARK, PersistentDataType.STRING))
                    .map(UUID::fromString);
        } catch (IllegalArgumentException forged) {
            return Optional.empty(); // no text in the mark, or no id
        }
    }

    public static List<String> pagesOf(ItemStack copy) {
        WritableBookContent content = copy.getData(DataComponentTypes.WRITABLE_BOOK_CONTENT);
        return content == null ? List.of() : content.pages().stream().map(Filtered::raw).toList();
    }

    /**
     * The copy an edit's data belong to. {@link BookMeta#getPages} is empty for a written book with a writable book's
     * pages: the server keeps them as data it doesn't know, and they are there again once the data are on an item.
     */
    public static ItemStack of(BookMeta edited) {
        ItemStack copy = new ItemStack(Material.WRITTEN_BOOK);
        copy.setItemMeta(edited);
        return copy;
    }
}
