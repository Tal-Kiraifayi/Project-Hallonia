package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.OwnerPages;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.LifeBookItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The Book of Life as its owner has it (the book's design, sections 5 and 6): read in the pack's window, taken out of
 * it as a copy, renewed while they hold one, and written in. The book in the pack is only shown, so nothing leaves it.
 *
 * @platform.paper book-edit: PlayerEditBookEvent's new data, put on an item, hold the new pages, though
 *     BookMeta#getPages is empty. The game itself changes only a writable book, and after the event it puts the item it
 *     had before back into the slot, so a copy is renewed a tick later, and Player#updateInventory puts the writer's
 *     client right (life_book_edit_event_hands_over_the_pages).
 * @platform.neoforge book-edit: Not built.
 * @platform.paper book-read-in-place: The window is closed and Player#openBook shows the pages, a tick after the click.
 *     Not yet seen in a client.
 * @platform.neoforge book-read-in-place: Not built.
 */
final class LifeBooks implements Listener {
    /** Between two renewals of a held copy, and two copies taken by one player: a second. */
    static final int PAUSE_TICKS = 20;
    private final Plugin plugin;
    private final CompanionRoster companions;
    private final LoopCompanions loop;
    private final CompanionSettings settings;
    private final Map<UUID, Integer> lastCopyAt = new HashMap<>();
    /** What the owner's pages may have been in the copy they opened last, until they have written in it. */
    private final Map<UUID, List<OwnerPages>> opened = new HashMap<>();
    private final Map<Hand, Renewed> renewed = new HashMap<>();
    private int ticks;

    private record Hand(UUID ownerId, EquipmentSlot slot) {
    }

    /** The last renewal of what is in a hand: its tick, and the owner's pages the copy had before it. */
    private record Renewed(int tick, OwnerPages before) {
    }

    LifeBooks(Plugin plugin, CompanionRoster companions, LoopCompanions loop, CompanionSettings settings) {
        this.plugin = plugin;
        this.companions = companions;
        this.loop = loop;
        this.settings = settings;
    }

    /** The log is read now, so that the book can be had at the first click. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPackOpened(InventoryOpenEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack
                && companions.ownsPack(event.getPlayer(), pack)) {
            pages(event.getPlayer().getUniqueId(), LifeBook.PAGES_IN_A_COPY);
        }
    }

    /** Before the pack's own handler at HIGHEST, to which the book's place is a filler: it takes nothing in. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBookClicked(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)
                || event.getRawSlot() != CompanionPack.BOOK_SLOT || !Items.isNothing(event.getCursor())
                || !(event.getWhoClicked() instanceof Player owner) || pack.movesNothing()
                || !companions.ownsPack(owner, pack)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClick() == ClickType.LEFT) {
            giveCopy(owner, pack);
        } else if (event.getClick() == ClickType.RIGHT) {
            pagesOrWhyNot(owner, LifeBook.PAGES_IN_THE_PACK).ifPresent(pages -> readInPlace(owner, pages));
        }
    }

    private void giveCopy(Player owner, CompanionPack pack) {
        int now = Bukkit.getCurrentTick();
        Integer last = lastCopyAt.get(owner.getUniqueId());
        if (last == null || now - last >= PAUSE_TICKS) {
            pagesOrWhyNot(owner, LifeBook.PAGES_IN_A_COPY).ifPresent(pages -> {
                lastCopyAt.put(owner.getUniqueId(), now);
                owner.setItemOnCursor(LifeBookItem.copyFor(owner.getUniqueId(), pack.bookTitle(), pages));
            });
        }
    }

    private void readInPlace(Player owner, List<String> pages) {
        Book book = Book.book(Component.empty(), Component.empty(),
                pages.stream().<Component>map(Component::text).toList());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (companions.isThePresentLogin(owner)) {
                owner.closeInventory();
                owner.openBook(book);
            }
        });
    }

    private Optional<List<String>> pagesOrWhyNot(Player owner, int most) {
        Optional<List<String>> pages = pages(owner.getUniqueId(), most);
        if (pages.isEmpty()) {
            owner.sendMessage(Component.text(LifeBook.NOT_READ_YET));
        }
        return pages;
    }

    /** Empty with no companion, and until the log was read for the first time. */
    private Optional<List<String>> pages(UUID ownerId, int most) {
        DemoCompanion companion = companions.of(ownerId);
        return companion == null ? Optional.empty()
                : loop.lifeBook(ownerId, companion.name(), settings.bookShowsPlacesAndWords()).map(log ->
                        LifeBook.pages(companion.name(), log, companion.pack().ownerPages(), settings, most));
    }

    /** Each server tick, with the owners who are here; the copies they hold are renewed once a second. */
    void tick(Stream<Player> owners) {
        ticks++;
        if (ticks % PAUSE_TICKS == 0) {
            owners.forEach(this::renewHeld);
        }
    }

    private void renewHeld(Player owner) {
        renew(owner, EquipmentSlot.HAND);
        renew(owner, EquipmentSlot.OFF_HAND);
    }

    /** Only the pages are set, and only if they differ: each change is sent to all who see the hand. */
    private void renew(Player owner, EquipmentSlot hand) {
        ItemStack held = owner.getInventory().getItem(hand);
        if (isCopyOf(owner, held)) {
            List<String> before = LifeBookItem.pagesOf(held);
            pages(owner.getUniqueId(), LifeBook.PAGES_IN_A_COPY).filter(pages -> !pages.equals(before))
                    .ifPresent(pages -> {
                        owner.getInventory().setItem(hand, LifeBookItem.with(pages, held));
                        renewed.put(new Hand(owner.getUniqueId(), hand),
                                new Renewed(Bukkit.getCurrentTick(), OwnerPages.in(before)));
                    });
        }
    }

    private static boolean isCopyOf(Player owner, ItemStack item) {
        return LifeBookItem.ownerOf(item).filter(owner.getUniqueId()::equals).isPresent();
    }

    /**
     * Their client opens the copy as it shows it, and it may be renewed in the hand while they write. A renewal of the
     * last second may not have reached the client, so the pages before it count too. Not those of an older one: an
     * owner who takes their last text away would else get it back.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCopyOpened(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && isCopyOf(event.getPlayer(), event.getItem())) {
            UUID ownerId = event.getPlayer().getUniqueId();
            List<OwnerPages> mayShow = new ArrayList<>(List.of(OwnerPages.in(LifeBookItem.pagesOf(event.getItem()))));
            Renewed last = renewed.get(new Hand(ownerId, event.getHand()));
            if (last != null && Bukkit.getCurrentTick() - last.tick() <= PAUSE_TICKS) {
                mayShow.add(last.before());
            }
            opened.put(ownerId, mayShow);
        }
    }

    /**
     * "Done" or "Sign" in any copy. Only the owner's own six pages are taken, and nothing of another player's. The new
     * data of a signed copy have no writable pages, so they are no copy any more and nothing is taken. The event's
     * isSigning says nothing here: it is true for every written book. The copy is renewed a tick later: the game puts
     * the item from before the event back into the hand once all handlers have run.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCopyWritten(PlayerEditBookEvent event) {
        Player writer = event.getPlayer();
        ItemStack before = LifeBookItem.of(event.getPreviousBookMeta());
        if (LifeBookItem.ownerOf(before).isEmpty()) {
            return;
        }
        if (isCopyOf(writer, before) && companions.isThePresentLogin(writer)) {
            ItemStack after = LifeBookItem.of(event.getNewBookMeta());
            if (isCopyOf(writer, after)) {
                keep(writer, before, LifeBookItem.pagesOf(after));
            } else {
                writer.sendMessage(Component.text(LifeBook.NOT_SIGNED));
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            renewHeld(writer);
            writer.updateInventory();
        });
    }

    private void keep(Player writer, ItemStack before, List<String> written) {
        DemoCompanion companion = companions.of(writer.getUniqueId());
        List<OwnerPages> asOpened = Optional.ofNullable(opened.remove(writer.getUniqueId()))
                .orElseGet(() -> List.of(OwnerPages.in(LifeBookItem.pagesOf(before))));
        if (companion == null || companion.pack().standstill().isPresent()) {
            writer.sendMessage(Component.text(LifeBook.NOT_KEPT));
            return;
        }
        OwnerPages.Edit edit = companion.pack().ownerPages().edited(asOpened, written);
        companion.pack().ownerPagesAre(edit.pages());
        companions.recordNow(writer.getUniqueId());
        edit.cut().forEach(page -> writer.sendMessage(Component.text(LifeBook.cutLine(page))));
        edit.unread().forEach(page -> writer.sendMessage(Component.text(LifeBook.unreadLine(page))));
    }

    /** Their companion ended: nothing of them is kept here. */
    void ended(UUID ownerId) {
        lastCopyAt.remove(ownerId);
        opened.remove(ownerId);
        renewed.keySet().removeIf(hand -> hand.ownerId().equals(ownerId));
    }
}
